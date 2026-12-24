package com.pockethub.launcher.data

import com.pockethub.core.ConnectionMode
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import kotlin.test.*

class ConnectionDiagnosticsTest {
    private val xml = """<root status_code="200"><appversion>1</appversion><uniqueid>apollo-test</uniqueid><hostname>Apollo</hostname></root>"""
    @Test fun healthyServicesUseOnlyGetAndAnAsleepPcDoesNotMakeWakeServiceFail() = runTest {
        MockWebServer().use { pc -> MockWebServer().use { wake -> MockWebServer().use { updates ->
            pc.enqueue(MockResponse().setBody(xml))
            wake.enqueue(MockResponse().setBody("""{"status":"offline"}"""))
            updates.enqueue(MockResponse().setBody("""{"sessions":[]}"""))
            val settings = HubSettings(demo = false, connectionMode = ConnectionMode.REMOTE, readinessUrl = pc.url("/serverinfo").toString(),
                upsnapUrl = wake.url("/").toString(), deviceId = "apollo1", updateUrl = updates.url("/").toString())
            val report = ConnectionDiagnostics(settings, "apollo-test", { "wake-read" }, "update-read").run()
            assertEquals("Remote", report.location)
            assertTrue(report.rows.all { it.level == DiagnosticLevel.READY })
            assertContains(report.rows[1].detail, "off or asleep")
            val streamRequest = pc.takeRequest(); val wakeRequest = wake.takeRequest(); val updateRequest = updates.takeRequest()
            assertEquals(listOf("GET", "GET", "GET"), listOf(streamRequest.method, wakeRequest.method, updateRequest.method))
            assertEquals("/api/collections/devices/records/apollo1", wakeRequest.path)
            assertEquals("Bearer wake-read", wakeRequest.getHeader("Authorization"))
            assertEquals("Bearer update-read", updateRequest.getHeader("Authorization"))
            assertEquals("/v1/stream-stats?limit=1", updateRequest.path)
            assertEquals(1, wake.requestCount)
        } } }
    }
    @Test fun rejectedSignInIsExplainedWithoutEchoingTheTokenOrResponseBody() = runTest {
        MockWebServer().use { pc -> MockWebServer().use { wake ->
            pc.enqueue(MockResponse().setResponseCode(503))
            wake.enqueue(MockResponse().setResponseCode(401).setBody("secret-must-not-be-in-report"))
            val settings = HubSettings(demo = false, connectionMode = ConnectionMode.REMOTE, readinessUrl = pc.url("/serverinfo").toString(),
                upsnapUrl = wake.url("/").toString(), deviceId = "apollo1")
            val report = ConnectionDiagnostics(settings, null, { "secret-must-not-be-in-report" }, "").run()
            assertEquals(DiagnosticLevel.UNAVAILABLE, report.rows[1].level)
            assertContains(report.rows[1].detail, "Sign-in was rejected")
            assertFalse(report.toString().contains("secret-must-not-be-in-report"))
            assertEquals(DiagnosticLevel.INFO, report.rows[2].level)
        } }
    }
    @Test fun pocketHubPcIsCheckedOnlyOncePaired() = runTest {
        MockWebServer().use { app ->
            app.enqueue(MockResponse().setBody("""{"pcName":"GAMING-PC","version":"0.1.54","apollo":{"ready":true,"service":"running","watchdog":{"health":"ok"}}}"""))
            app.enqueue(MockResponse().setBody("""{"pcName":"GAMING-PC","apollo":{"ready":false,"service":"stopped","watchdog":{"health":"waiting"}}}"""))
            app.enqueue(MockResponse().setResponseCode(401))
            val settings = HubSettings(demo = false, connectionMode = ConnectionMode.REMOTE)
            val link = LivePocketHubPc(app.url("/").toString().trimEnd('/'), 2)
            suspend fun check(token: String) = ConnectionDiagnostics(settings, null, { "" }, "", { link }, token).run().rows.singleOrNull { it.title == "PocketHub PC" }

            assertNull(check(""))
            assertEquals(0, app.requestCount)
            val fine = check("pc-token")!!
            assertEquals(DiagnosticLevel.READY to "GAMING-PC answered (version 0.1.54)", fine.level to fine.detail)
            assertEquals("GET", app.takeRequest().method)
            assertEquals(DiagnosticLevel.READY, check("pc-token")!!.level)
            val removed = check("pc-token")!!
            assertEquals(DiagnosticLevel.ATTENTION, removed.level)
            assertContains(removed.detail, "Pair again")
        }
    }
    @Test fun demoDoesNotLookUpCredentialsOrMakeLiveRequests() = runTest {
        val report = ConnectionDiagnostics(HubSettings(demo = true), null, { error("Demo read a real credential") }, "").run()
        assertEquals("Demo", report.location)
        assertEquals(3, report.rows.size)
        assertTrue(report.rows.all { it.level == DiagnosticLevel.INFO })
    }
    @Test fun missingConfigurationPointsToSetupInsteadOfClaimingServicesAreOffline() = runTest {
        val report = ConnectionDiagnostics(HubSettings(demo = false, connectionMode = ConnectionMode.REMOTE), null, { "" }, "").run()
        assertEquals(listOf(DiagnosticLevel.ATTENTION, DiagnosticLevel.ATTENTION, DiagnosticLevel.INFO), report.rows.map { it.level })
    }
    @Test fun aDifferentPcIsNotReportedReady() = runTest {
        MockWebServer().use { pc ->
            pc.enqueue(MockResponse().setBody(xml))
            val settings = HubSettings(demo = false, connectionMode = ConnectionMode.REMOTE, readinessUrl = pc.url("/serverinfo").toString())
            val report = ConnectionDiagnostics(settings, "different-host", { "" }, "").run()
            assertEquals(DiagnosticLevel.ATTENTION, report.rows[0].level)
            assertContains(report.rows[0].detail, "UUID")
        }
    }
}
