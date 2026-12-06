package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Dns
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

object PrivateHttp {
    fun client(timeoutSeconds: Int = 5): OkHttpClient = OkHttpClient.Builder()
        // OkHttp may skip its Dns implementation for literal IPs, so validate those too.
        .addInterceptor { chain ->
            val addresses = Dns.SYSTEM.lookup(chain.request().url.host)
            if (addresses.isEmpty() || addresses.any { !PrivateEndpoints.isPrivate(it) }) throw IOException("Only LAN/Tailscale server addresses are allowed")
            chain.proceed(chain.request())
        }
        .dns(object : Dns {
            override fun lookup(hostname: String): List<java.net.InetAddress> {
                val resolved = Dns.SYSTEM.lookup(hostname)
                if (resolved.isEmpty() || resolved.any { !PrivateEndpoints.isPrivate(it) }) throw IOException("Only LAN/Tailscale server addresses are allowed")
                return resolved
            }
        })
        .followRedirects(false).followSslRedirects(false)
        .addNetworkInterceptor { chain ->
            val address = chain.connection()?.route()?.socketAddress?.address
            if (address == null || !PrivateEndpoints.isPrivate(address)) throw IOException("Connection is outside LAN/Tailscale")
            chain.proceed(chain.request())
        }
        .connectTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        .readTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        .callTimeout(timeoutSeconds.toLong(), TimeUnit.SECONDS)
        .retryOnConnectionFailure(false).build()

    suspend fun response(client: OkHttpClient, request: Request): Response = suspendCancellableCoroutine { continuation ->
        val call = client.newCall(request)
        continuation.invokeOnCancellation { call.cancel() }
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) { if (continuation.isActive) continuation.resumeWithException(e) }
            override fun onResponse(call: Call, response: Response) {
                continuation.resume(response) { _, value, _ -> value.close() }
            }
        })
    }
    suspend fun text(client: OkHttpClient, request: Request, limit: Int = 65_536): String = response(client, request).use { response ->
        if (!response.isSuccessful) throw IOException("HTTP ${response.code}. ${if (response.code in listOf(401, 403)) "Sign in again or check permissions." else "Server request failed."}")
        val input = response.body?.byteStream() ?: throw IOException("Empty response")
        val bytes = input.use { it.readBytesBounded(limit) }
        String(bytes, Charsets.UTF_8)
    }
}
fun java.io.InputStream.readBytesBounded(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) break
        if (output.size() + count > limit) throw IOException("Response exceeds allowed size")
        output.write(buffer, 0, count)
    }
    return output.toByteArray()
}
