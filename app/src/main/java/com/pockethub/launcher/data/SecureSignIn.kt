package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.InetAddress
import java.net.NetworkInterface

/** Sends a password over an encrypted route when there is one: https, or this handheld's Tailscale connection. */
object SecureSignIn {
    /** [encrypted]: the password went over https or Tailscale. */
    data class Result(val token: String, val encrypted: Boolean)

    /**
     * Signs in with [login], through [tailscaleUrl] first when [baseUrl] is a plain LAN address of the same server.
     * Falls back to [baseUrl] only when the Tailscale one can't be used.
     */
    suspend fun login(baseUrl: String, tailscaleUrl: String, isSafe: suspend (String) -> Boolean = ::isProtected, login: suspend (String) -> String): Result {
        if (isSafe(baseUrl)) return Result(login(baseUrl), true)
        if (tailscaleUrl.isNotBlank() && tailscaleUrl.trimEnd('/') != baseUrl.trimEnd('/') && isSafe(tailscaleUrl)) {
            try { return Result(login(tailscaleUrl), true) } catch (unreachable: IOException) {
                // An answer such as "wrong password" stands; only an unreachable server is worth a second address.
                if (unreachable.message.orEmpty().startsWith("HTTP ")) throw unreachable
            }
        }
        return Result(login(baseUrl), false)
    }

    private suspend fun isProtected(url: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val uri = PrivateEndpoints.parse(url)
            uri.scheme == "https" || (PrivateEndpoints.isTailscale(InetAddress.getByName(uri.host)) && connectedToTailscale())
        }.getOrDefault(false)
    }

    private fun connectedToTailscale(): Boolean = NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp }
        .any { network -> network.inetAddresses.toList().any(PrivateEndpoints::isTailscale) }
}
