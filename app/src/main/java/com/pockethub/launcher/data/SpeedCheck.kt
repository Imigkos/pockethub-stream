package com.pockethub.launcher.data

import com.pockethub.core.Failures
import com.pockethub.core.catching
import java.io.IOException
import java.net.InetAddress

/** How this handheld reaches the PC, as `GET /v1/connection` on the PC app reports it. */
data class PcConnection(val path: Path, val relayRegion: String? = null) {
    enum class Path {
        LAN, TAILSCALE_DIRECT, TAILSCALE_PEER_RELAY, TAILSCALE_RELAY,
        /** This end uses Tailscale but the PC sees a home address: another device at home (a subnet router) passes it on. */
        TAILSCALE_ROUTER,
        UNKNOWN,
    }

    /** Relayed connections are the ones worth a warning. */
    val relayed: Boolean get() = path == Path.TAILSCALE_RELAY

    fun describe(): String = when (path) {
        Path.LAN -> "Home network, straight to the PC"
        Path.TAILSCALE_DIRECT -> "Tailscale, direct to the PC"
        Path.TAILSCALE_PEER_RELAY -> "Tailscale, passed on by another of your devices (peer relay)"
        Path.TAILSCALE_RELAY -> "Tailscale, relayed through its ${relayRegion?.let { "\"$it\" server" } ?: "servers"}. Relayed is usually slower and can make a stream stutter. " +
            "Another network, such as a different Wi-Fi or mobile data, may connect directly."
        Path.TAILSCALE_ROUTER -> "Tailscale to another device at home, then on to the PC. The PC can't tell if that is direct or relayed."
        Path.UNKNOWN -> "The PC couldn't tell if Tailscale is direct or relayed"
    }

    companion object {
        /** [path] as the PC app words it; [local] is this handheld's own address on that connection. */
        fun of(path: String, relayRegion: String?, local: InetAddress?): PcConnection {
            val known = when (path) {
                "lan" -> if (isTailscale(local)) Path.TAILSCALE_ROUTER else Path.LAN
                "tailscale_direct" -> Path.TAILSCALE_DIRECT
                "tailscale_peer_relay" -> Path.TAILSCALE_PEER_RELAY
                "tailscale_relay" -> Path.TAILSCALE_RELAY
                else -> Path.UNKNOWN
            }
            return PcConnection(known, relayRegion?.takeIf { known == Path.TAILSCALE_RELAY && Regex("[A-Za-z0-9-]{1,20}").matches(it) })
        }

        /** 100.64.0.0/10 or fd7a:115c:a1e0::/48, the addresses Tailscale gives its devices. */
        private fun isTailscale(address: InetAddress?): Boolean {
            val b = address?.address?.map { it.toInt() and 255 } ?: return false
            return if (b.size == 4) b[0] == 100 && b[1] in 64..127 else b.take(6) == listOf(0xfd, 0x7a, 0x11, 0x5c, 0xa1, 0xe0)
        }
    }
}

/**
 * Settings' speed test. Times a download from the PC itself through the PocketHub PC app, then asks how the two are
 * connected. When the PC can't be tested it says why and times the home server instead, which sits next to the PC.
 * Never wakes the PC.
 */
class SpeedCheck(
    private val pc: PocketHubPcLink,
    private val pcUrl: String,
    private val pcToken: String,
    private val homeUrl: String,
    private val homeToken: String,
    private val revoked: () -> Unit = {},
    private val measure: suspend (url: String, token: String) -> Double = { url, token -> ConnectionSpeed.measure(url, token) },
) {
    suspend fun run(): SpeedState {
        val problem = if (pcUrl.isBlank() || pcToken.isBlank()) "Pair with PocketHub PC under Advanced to test the PC itself."
        else catching { testPc() }.fold({ return it }, ::explain)
        if (homeUrl.isBlank() || homeToken.isBlank()) return SpeedState(message = problem)
        return catching { measure(homeUrl, homeToken) }.fold(
            { result(it).copy(message = problem) },
            { SpeedState(message = "$problem ${Failures.describe(it, "Couldn't reach the home server either")}") })
    }

    private suspend fun testPc(): SpeedState {
        if (!pc.health()) throw IOException("Not PocketHub PC")
        val mbps = measure(pcUrl, pcToken)
        // Asked after the download: Tailscale starts relayed and moves to a direct path once there is traffic.
        val connection = catching { pc.connection(pcToken) }.getOrNull()
        return result(mbps).copy(fromPc = true, connection = connection)
    }

    private fun explain(error: Throwable): String = when ((error as? ConnectionSpeed.Refused)?.code) {
        401 -> { revoked(); "Your PC doesn't know this handheld any more. Pair again under Advanced." }
        404 -> "Update PocketHub PC on your PC to test the PC itself."
        null -> "Your PC didn't answer. It may be asleep."
        else -> "PocketHub PC couldn't run the test."
    }

    private fun result(mbps: Double) = SpeedState(mbps = mbps, recommendedMbps = ConnectionSpeed.recommend(mbps))
}
