package com.pockethub.launcher.data

import com.pockethub.core.PcPower
import com.pockethub.core.ConnectionMode
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.*

class ProfilesAndStatusTest {
    @Test fun consolePreferencesRoundTripAndUnknownThemesDoNotEraseConnections() {
        val original = HubSettings(demo = false, deviceId = "apollo1", readinessUrl = "http://100.83.184.83:47989/serverinfo",
            connectionMode = ConnectionMode.HOME, theme = ConsoleTheme.EMBER, keepAwake = true, reducedMotion = true, checkUpdatesOnStart = false, artworkDimPercent = 35, navigationSounds = false)
        assertEquals(original, HubSettings.fromJson(original.json()))
        val future = HubSettings.fromJson(original.json().replace("EMBER", "A_FUTURE_THEME"))
        assertEquals(ConsoleTheme.MIDNIGHT, future.theme)
        assertEquals(original.readinessUrl, future.readinessUrl)
        assertEquals(original.deviceId, future.deviceId)
    }
    @Test fun oldSettingsKeepWorkingRemoteAddressAndSelectedDevice() {
        val settings = HubSettings.fromJson("""{"demo":false,"readinessUrl":"http://100.83.184.83:47989/serverinfo","deviceId":"apollo1"}""")
        assertEquals(PlayLocation.REMOTE, settings.location)
        assertEquals("http://100.83.184.83:47989/serverinfo", settings.activeProfile().readinessUrl)
        assertEquals("apollo1", settings.deviceId)
        assertEquals("", settings.copy(location = PlayLocation.HOME).activeProfile().readinessUrl)
        assertEquals(50, settings.artworkDimPercent)
        assertTrue(settings.navigationSounds)
    }
    @Test fun invalidArtworkDimmingClampsWithoutErasingTheConnection() {
        val source = HubSettings(demo = false, readinessUrl = "http://100.83.184.83:47989/serverinfo", deviceId = "apollo1")
        for ((value, expected) in listOf(-999 to 20, 999 to 85)) {
            val restored = HubSettings.fromJson(org.json.JSONObject(source.json()).put("artworkDimPercent", value).toString())
            assertEquals(expected, restored.artworkDimPercent)
            assertEquals(source.readinessUrl, restored.readinessUrl)
            assertEquals(source.deviceId, restored.deviceId)
            assertFalse(restored.demo)
        }
    }
    @Test fun profileRoundTripSwitchesBothPcAndWakeServiceWithoutLosingOtherSettings() {
        val original = HubSettings(demo = false, deviceId = "apollo1", readinessUrl = "http://100.83.184.83:47989/serverinfo",
            homeReadinessUrl = "http://192.168.1.100:47989/serverinfo", homeUpsnapUrl = "http://192.168.1.104:8091", location = PlayLocation.HOME)
        val restored = HubSettings.fromJson(original.json())
        assertEquals(original, restored)
        assertEquals(original.homeReadinessUrl, restored.activeProfile().readinessUrl)
        assertEquals(original.homeUpsnapUrl, restored.activeProfile().upsnapUrl)
        assertEquals(original.readinessUrl, restored.copy(location = PlayLocation.REMOTE).activeProfile().readinessUrl)
        assertEquals(original.upsnapUrl, restored.copy(homeUpsnapUrl = "").activeProfile().upsnapUrl)
    }
    @Test fun pollingUsesReadOnlyRecordAndDoesNotWakeOfflinePc() = runTest {
        MockWebServer().use { apollo -> MockWebServer().use { upsnap ->
            apollo.enqueue(MockResponse().setResponseCode(503))
            upsnap.enqueue(MockResponse().setBody("""{"status":"offline"}"""))
            val settings = HubSettings(demo = false, readinessUrl = apollo.url("/serverinfo").toString(),
                upsnapUrl = upsnap.url("/").toString(), deviceId = "apollo1")
            val state = LivePcStatus(settings, "read-token", null).observe()
            assertEquals(PcPower.OFF, state.power); assertFalse(state.streamReady)
            val request = upsnap.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/collections/devices/records/apollo1", request.path)
            assertEquals("Bearer read-token", request.getHeader("Authorization"))
            assertEquals(1, upsnap.requestCount)
        } }
    }
    @Test fun unreachableOrUnauthorizedStatusNeverClaimsPcOff() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setResponseCode(401))
            val settings = HubSettings(demo = false, readinessUrl = server.url("/serverinfo").toString(),
                upsnapUrl = server.url("/").toString(), deviceId = "apollo1")
            assertEquals(PcPower.UNKNOWN, LivePcStatus(settings, "expired-token", null).observe().power)
        }
    }
    @Test fun awakePcWithStoppedStreamingServiceIsStillOn() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setBody("""{"status":"online"}"""))
            val settings = HubSettings(demo = false, readinessUrl = server.url("/serverinfo").toString(),
                upsnapUrl = server.url("/").toString(), deviceId = "apollo1")
            val state = LivePcStatus(settings, "token", null).observe()
            assertEquals(PcPower.ON, state.power); assertFalse(state.streamReady)
        }
    }
}
