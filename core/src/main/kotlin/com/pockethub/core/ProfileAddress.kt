package com.pockethub.core

import java.net.URI

object ProfileAddress {
    /** Accept an IP/hostname, optionally with a port, or preserve an explicit service URL. */
    fun serverInfo(value: String): String {
        val raw = value.trim()
        if (raw.isEmpty()) return ""
        if (raw.contains("://")) { PrivateEndpoints.parse(raw); return raw }
        val address = URI("http://$raw")
        require(address.host != null && address.rawUserInfo == null && address.rawPath.isNullOrEmpty() && address.rawQuery == null && address.rawFragment == null) {
            "Enter a PC IP/hostname or a complete serverinfo URL"
        }
        val host = address.host.let { if (it.contains(':') && !it.startsWith('[')) "[$it]" else it }
        val url = "http://$host:${if (address.port == -1) 47989 else address.port}/serverinfo"
        PrivateEndpoints.parse(url)
        return url
    }
}
