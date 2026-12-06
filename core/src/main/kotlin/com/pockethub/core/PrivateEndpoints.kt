package com.pockethub.core

import java.net.InetAddress
import java.net.URI

object PrivateEndpoints {
    fun parse(value: String): URI {
        val uri = runCatching { URI(value.trim()) }.getOrElse { throw IllegalArgumentException("Enter a valid http:// or https:// address") }
        require(uri.scheme in setOf("http", "https") && !uri.host.isNullOrBlank()) { "Enter a complete http:// or https:// address" }
        require(uri.rawUserInfo == null && uri.rawQuery == null && uri.rawFragment == null) { "Credentials, query strings and fragments are not allowed in server URLs" }
        require(uri.port == -1 || uri.port in 1..65535) { "Invalid port" }
        return uri
    }
    fun isPrivate(address: InetAddress): Boolean {
        if (address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress) return true
        val bytes = address.address
        return if (bytes.size == 4) {
            val a = bytes[0].toInt() and 255
            val b = bytes[1].toInt() and 255
            a == 100 && b in 64..127 // Tailscale CGNAT space
        } else {
            bytes.size == 16 && (bytes[0].toInt() and 254) == 252 // IPv6 ULA (includes Tailscale)
        }
    }
}
