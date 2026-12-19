package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong

data class SpeedState(val busy: Boolean = false, val mbps: Double? = null, val recommendedMbps: Int? = null, val message: String = "")

/**
 * Times a download from the home server (GET /v1/speedtest): hserver sits next to the PC, so away from home this is
 * roughly what the home upload can carry to the handheld, the limit for a stream.
 */
object ConnectionSpeed {
    /** Download speed in Mbps over [streams] parallel downloads for up to [seconds]. */
    suspend fun measure(baseUrl: String, token: String, seconds: Double = 6.0, streams: Int = 3,
        client: OkHttpClient = PrivateHttp.client(12)): Double = withContext(Dispatchers.IO) {
        require(baseUrl.isNotBlank() && token.isNotBlank()) { "Set up the home server under Advanced to test speed" }
        PrivateEndpoints.parse(baseUrl)
        val url = baseUrl.trim().trimEnd('/') + "/v1/speedtest?mb=32"
        val total = AtomicLong()
        val start = System.nanoTime()
        val deadline = start + (seconds * 1e9).toLong()
        coroutineScope {
            repeat(streams) {
                launch {
                    PrivateHttp.response(client, Request.Builder().url(url).header("Authorization", "Bearer $token").build()).use { response ->
                        if (response.code == 404) throw IOException("The home server is too old to test speed. Update it (bridge install.sh) and try again.")
                        if (!response.isSuccessful) throw IOException("The home server answered HTTP ${response.code}")
                        val input = response.body?.byteStream() ?: throw IOException("Empty response")
                        val buffer = ByteArray(65_536)
                        while (System.nanoTime() < deadline) {
                            ensureActive()
                            val read = input.read(buffer)
                            if (read < 0) break
                            total.addAndGet(read.toLong())
                        }
                    }
                }
            }
        }
        val elapsed = ((System.nanoTime() - start) / 1e9).coerceAtLeast(0.1)
        total.get() * 8 / elapsed / 1e6
    }

    /**
     * A stream bitrate for [mbps] of measured download: 60% of it, so loss bursts and other traffic leave room,
     * rounded down to 5 Mbps steps from 10 up, between 3 and 150 Mbps.
     */
    fun recommend(mbps: Double): Int {
        val usable = (mbps * 0.6).toInt()
        val rounded = if (usable >= 10) usable - usable % 5 else usable
        return rounded.coerceIn(3, 150)
    }
}
