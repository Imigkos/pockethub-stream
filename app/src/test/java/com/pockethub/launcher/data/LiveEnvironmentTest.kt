package com.pockethub.launcher.data

import com.pockethub.core.ConnectionMode
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.*

/** Apollo's readiness probe, the two wake paths (UpSnap and the private bridge) and home/remote detection. */
class LiveEnvironmentTest {
    private val host = "0F8FAD5B-D9CB-469F-A165-70867728950E"
    private fun serverInfo(uuid: String = host) =
        """<?xml version="1.0"?><root status_code="200"><hostname>Gaming PC</hostname><appversion>7.1.431.-1</appversion><uniqueid>$uuid</uniqueid></root>"""
    private fun closedAddress(): String = MockWebServer().run { start(); val url = url("/serverinfo").toString(); shutdown(); url }

    @Test fun apolloAnsweringWithTheExpectedHostIsReady() = runTest {
        MockWebServer().use { apollo ->
            apollo.enqueue(MockResponse().setBody(serverInfo()))
            val probe = LiveEnvironment(HubSettings(demo = false, readinessUrl = apollo.url("/serverinfo").toString()), "", host.lowercase()).probe()
            assertTrue(probe.ready, probe.detail)
            assertEquals("Streaming service responded · Gaming PC", probe.detail)
            val request = apollo.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("no-store", request.getHeader("Cache-Control"))
        }
    }

    @Test fun anotherPcOrAnErrorPageIsNotReady() = runTest {
        MockWebServer().use { apollo ->
            apollo.enqueue(MockResponse().setBody(serverInfo("11111111-2222-3333-4444-555555555555")))
            apollo.enqueue(MockResponse().setResponseCode(503))
            val environment = LiveEnvironment(HubSettings(demo = false, readinessUrl = apollo.url("/serverinfo").toString()), "", host)
            assertEquals("Apollo host UUID does not match the imported game", environment.probe().detail)
            assertFalse(environment.probe().ready)
        }
    }

    @Test fun anUnreachablePcIsNotReadyInsteadOfAnError() = runTest {
        val probe = LiveEnvironment(HubSettings(demo = false, readinessUrl = closedAddress(), requestSeconds = 1), "", null).probe()
        assertFalse(probe.ready)
        assertTrue(probe.detail.isNotBlank())
    }

    @Test fun aMissingApolloAddressIsASetupErrorAndAPublicOneIsNeverContacted() = runTest {
        assertFailsWith<IllegalArgumentException> { LiveEnvironment(HubSettings(demo = false), "", null).probe() }
        val public = LiveEnvironment(HubSettings(demo = false, readinessUrl = "http://8.8.8.8:47989/serverinfo"), "", null).probe()
        assertEquals(com.pockethub.core.Probe(false, "Only LAN/Tailscale server addresses are allowed"), public)
    }

    @Test fun upSnapWakeSendsOneRequestForTheSelectedDevice() = runTest {
        MockWebServer().use { upsnap ->
            upsnap.enqueue(MockResponse().setBody("{}"))
            val settings = HubSettings(demo = false, upsnapUrl = upsnap.url("/").toString(), deviceId = "apollo1", backend = WakeBackend.UPSNAP)
            LiveEnvironment(settings, "upsnap-token", null).wake()
            val request = upsnap.takeRequest()
            assertEquals("/api/upsnap/wake/apollo1?async=true", request.path)
            assertEquals("Bearer upsnap-token", request.getHeader("Authorization"))
            assertEquals(1, upsnap.requestCount)
        }
    }

    @Test fun bridgeWakeIsOneAuthorizedPost() = runTest {
        MockWebServer().use { bridge ->
            bridge.enqueue(MockResponse().setBody("""{"ok":true}"""))
            val settings = HubSettings(demo = false, bridgeUrl = bridge.url("/").toString(), backend = WakeBackend.BRIDGE)
            LiveEnvironment(settings, "bridge-token", null).wake()
            val request = bridge.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/wake", request.path)
            assertEquals("Bearer bridge-token", request.getHeader("Authorization"))
            assertEquals(1, bridge.requestCount)
        }
    }

    @Test fun bridgeWakeWithoutATokenSendsNothing() = runTest {
        MockWebServer().use { bridge ->
            val settings = HubSettings(demo = false, bridgeUrl = bridge.url("/").toString(), backend = WakeBackend.BRIDGE)
            assertFailsWith<IllegalArgumentException> { LiveEnvironment(settings, "", null).wake() }
            assertEquals(0, bridge.requestCount)
        }
    }

    // Home detection has a 2 s budget in real time; runTest's virtual clock would use it up at once, so these run in real time.
    @Test fun autoPicksHomeWhenApolloAnswersOnTheHomeAddress() = runBlocking {
        MockWebServer().use { home ->
            home.enqueue(MockResponse().setBody(serverInfo()))
            val settings = HubSettings(demo = false, connectionMode = ConnectionMode.AUTO, readinessUrl = closedAddress(),
                homeReadinessUrl = home.url("/serverinfo").toString())
            assertEquals(PlayLocation.HOME, LiveRouteResolver(settings, { "" }, host).resolve())
        }
    }

    @Test fun autoPicksHomeForASleepingPcThatHomeUpSnapCanSee() = runBlocking {
        MockWebServer().use { upsnap ->
            upsnap.enqueue(MockResponse().setBody("""{"status":"offline"}"""))
            val settings = HubSettings(demo = false, connectionMode = ConnectionMode.AUTO, readinessUrl = closedAddress(),
                homeReadinessUrl = closedAddress(), homeUpsnapUrl = upsnap.url("/").toString(), deviceId = "apollo1")
            assertEquals(PlayLocation.HOME, LiveRouteResolver(settings, { if (it == settings.homeUpsnapUrl) "home-token" else "" }, host).resolve())
            assertEquals("Bearer home-token", upsnap.takeRequest().getHeader("Authorization"))
        }
    }

    @Test fun autoFallsBackToRemoteWhenNothingAnswersAtHome() = runBlocking {
        val settings = HubSettings(demo = false, connectionMode = ConnectionMode.AUTO, readinessUrl = closedAddress(), homeReadinessUrl = closedAddress())
        assertEquals(PlayLocation.REMOTE, LiveRouteResolver(settings, { "" }, host).resolve())
    }
}
