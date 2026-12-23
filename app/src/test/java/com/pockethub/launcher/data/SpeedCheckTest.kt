package com.pockethub.launcher.data

import com.pockethub.launcher.controller.FakePcApp
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.IOException
import java.net.InetAddress
import kotlin.test.*

/** The connection check against the PC itself, and what it falls back to. */
class SpeedCheckTest {
    private val pcUrl = "http://100.83.184.83:47880"
    private val homeUrl = "http://100.96.25.125:8092"
    private val relayed = PcConnection(PcConnection.Path.TAILSCALE_RELAY, "fra")
    private val measured = mutableListOf<String>()

    private fun pc(failure: Exception? = null) = object : PocketHubPcLink by FakePcApp(pcUrl).also({ it.failure = failure }) {
        override suspend fun connection(token: String): PcConnection? { measured += "connection"; return relayed }
    }
    private fun check(pc: PocketHubPcLink = pc(), token: String = "pc-token", home: String = homeUrl, revoked: () -> Unit = {},
        speed: (String) -> Double = { 50.0 }) =
        SpeedCheck(pc, pcUrl, token, home, if (home.isBlank()) "" else "read-token", revoked) { url, _ -> measured += url; speed(url) }

    @Test fun timesThePcThenAsksHowItIsConnected() = runTest {
        val state = check().run()
        assertEquals(listOf(pcUrl, "connection"), measured)
        assertEquals(SpeedState(mbps = 50.0, recommendedMbps = 30, fromPc = true, connection = relayed), state)
    }

    @Test fun anAsleepPcFallsBackToTheHomeServerAndSaysSo() = runTest {
        val state = check(pc(IOException("Failed to connect"))).run()
        assertEquals(listOf(homeUrl), measured)
        assertFalse(state.fromPc)
        assertNull(state.connection)
        assertEquals(50.0, state.mbps)
        assertContains(state.message, "asleep")
    }

    @Test fun anOldPcAppAndARemovedPairingSayWhatToDo() = runTest {
        val old = check { url -> if (url == pcUrl) throw ConnectionSpeed.Refused(404, "") else 20.0 }.run()
        assertContains(old.message, "Update PocketHub PC")
        assertEquals(20.0, old.mbps)
        var revoked = 0
        val removed = check(revoked = { revoked++ }) { url -> if (url == pcUrl) throw ConnectionSpeed.Refused(401, "") else 20.0 }.run()
        assertContains(removed.message, "Pair again")
        assertEquals(1, revoked)
    }

    @Test fun withoutAPairingOrAHomeServerItOnlyExplains() = runTest {
        val state = check(token = "", home = "").run()
        assertTrue(measured.isEmpty())
        assertNull(state.mbps)
        assertContains(state.message, "Pair with PocketHub PC")
    }

    @Test fun readsThePathFromThePc() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"schema":1,"path":"tailscale_relay","client":"100.101.102.103","relayRegion":"fra"}"""))
            server.enqueue(MockResponse().setBody("""{"schema":1,"path":"lan","client":"192.168.1.50","relayRegion":null}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(401))
            val link = LivePocketHubPc(server.url("/").toString().trimEnd('/'), 2)
            assertEquals(relayed, link.connection("token"))
            assertEquals(PcConnection(PcConnection.Path.LAN), link.connection("token"))
            assertNull(link.connection("token"))
            assertFailsWith<PocketHubPc.Unpaired> { link.connection("token") }
            val request = server.takeRequest()
            assertEquals("/v1/connection", request.path)
            assertEquals("Bearer token", request.getHeader("Authorization"))
        }
    }

    @Test fun aHomeAddressReachedOverTailscaleIsNotCalledTheHomeNetwork() {
        fun lan(local: String) = PcConnection.of("lan", null, InetAddress.getByName(local)).path
        assertEquals(PcConnection.Path.TAILSCALE_ROUTER, lan("100.101.102.103"))
        assertEquals(PcConnection.Path.TAILSCALE_ROUTER, lan("fd7a:115c:a1e0::9"))
        assertEquals(PcConnection.Path.LAN, lan("192.168.1.50"))
        assertEquals(PcConnection.Path.UNKNOWN, PcConnection.of("something_new", null, null).path)
        assertNull(PcConnection.of("tailscale_direct", "fra", null).relayRegion)
    }
}
