package com.pockethub.launcher.data

import com.pockethub.core.PcPower
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import java.io.IOException
import java.net.ServerSocket
import java.time.ZoneOffset
import kotlin.test.*

/** The PocketHub PC app as the handheld reaches it, against a fake app on MockWebServer. */
class PocketHubPcTest {
    private val token = "a".repeat(64)
    private fun link(server: MockWebServer) = LivePocketHubPc(server.url("/").toString().trimEnd('/'), 2)

    private val example = """{"schema":1,"service":"pockethub-pc","version":"0.1.12","pcName":"GAMING-PC",
        "power":{"state":"awake","appUptimeSec":5230,"userIdleSec":41},
        "apollo":{"ready":true,"service":"running","version":"7.1.431.-1","hostId":"8F3C-1",
          "watchdog":{"enabled":true,"health":"ok","lastRestartAt":null,"restartsLastHour":0}},
        "stream":{"active":true,"game":{"uuid":"C5E1","name":"Hades"},"client":"Pocket Max","since":"2026-12-15T09:12:03+00:00"},
        "autoSleep":{"enabled":true,"idleMinutes":20,"sleepAt":null}}"""

    @Test fun pairingSendsTheDigitsAndKeepsTheToken() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"token":"$token","deviceId":"0123456789abcdef","pcName":"GAMING-PC"}"""))
            val pairing = link(server).pair(" 482 913 ", "Pocket Max")
            assertEquals(PcAppPairing(token, "GAMING-PC"), pairing)
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/pair", request.path)
            val body = JSONObject(request.body.readUtf8())
            assertEquals("482913", body.getString("code"))
            assertEquals("Pocket Max", body.getString("deviceName"))
        }
    }

    @Test fun aWrongCodeAndAClosedWindowSayWhatToDo() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"wrong_code","message":"That code is not right."}"""))
            server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"pairing_closed"}"""))
            assertFailsWith<PocketHubPc.WrongCode> { link(server).pair("111111", "Pocket Max") }
            assertFailsWith<PocketHubPc.PairingClosed> { link(server).pair("111111", "Pocket Max") }
        }
    }

    @Test fun aCodeMustBeSixDigitsBeforeAnythingIsSent() = runTest {
        MockWebServer().use { server ->
            assertFailsWith<IllegalArgumentException> { link(server).pair("12345", "Pocket Max") }
            assertFailsWith<IllegalArgumentException> { link(server).pair("12a456", "Pocket Max") }
            assertEquals(0, server.requestCount)
        }
        assertEquals("482913", PocketHubPc.code("482-913"))
    }

    @Test fun aRemovedHandheldIsToldToPairAgain() = runTest {
        MockWebServer().use { server ->
            repeat(2) { server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}""")) }
            assertFailsWith<PocketHubPc.Unpaired> { link(server).status(token) }
            assertFailsWith<PocketHubPc.Unpaired> { link(server).sleep(token) }
            assertEquals("Bearer $token", server.takeRequest().getHeader("Authorization"))
        }
    }

    @Test fun launchSendsTheGameAndTheStreamSize() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(202).setBody("""{"accepted":true,"state":"starting"}"""))
            server.enqueue(MockResponse().setBody("""{"accepted":true,"state":"ready","alreadyRunning":true}"""))
            assertFalse(link(server).launch(token, PcLaunchRequest("UUID-1", 1920, 1080, 120)))
            assertTrue(link(server).launch(token, PcLaunchRequest("UUID-1", 1920, 1080, 120)))
            val request = server.takeRequest()
            assertEquals("/v1/games/launch", request.path)
            assertEquals("Bearer $token", request.getHeader("Authorization"))
            val body = JSONObject(request.body.readUtf8())
            assertEquals("UUID-1", body.getString("uuid"))
            assertEquals(1920, body.getInt("width")); assertEquals(1080, body.getInt("height")); assertEquals(120, body.getInt("fps"))
            assertTrue(body.getBoolean("replace"))
        }
    }

    @Test fun launchAndKillErrorsSayWhatToDo() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"apollo_login_missing","message":"Save Apollo's web login in PocketHub PC first."}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(409).setBody("""{"error":"nothing_running","message":"Nothing is running on the PC."}"""))
            server.enqueue(MockResponse().setResponseCode(502).setBody("""{"error":"kill_failed","message":"Windows didn't let PocketHub end Hades."}"""))
            val login = assertFailsWith<PocketHubPc.NeedsApolloLogin> { link(server).launch(token, PcLaunchRequest("U", 1280, 720, 60)) }
            assertEquals("Save Apollo's web login in PocketHub PC first.", login.message)
            assertTrue(assertFailsWith<PocketHubPc.Refused> { link(server).launch(token, PcLaunchRequest("U", 1280, 720, 60)) }.message!!.contains("Update PocketHub PC"))
            assertFailsWith<PocketHubPc.NothingRunning> { link(server).kill(token) }
            assertEquals("Windows didn't let PocketHub end Hades.", assertFailsWith<PocketHubPc.Refused> { link(server).kill(token) }.message)
        }
    }

    @Test fun killSaysWhichProcessItEnded() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"killed":true,"apolloClosed":true,"process":{"name":"Hades","pid":42}}"""))
            server.enqueue(MockResponse().setBody("""{"killed":false,"apolloClosed":true,"process":null}"""))
            assertEquals("Hades", link(server).kill(token))
            assertNull(link(server).kill(token))
            assertEquals("/v1/games/kill", server.takeRequest().path)
        }
    }

    @Test fun statusReadsTheLaunchAndTheGameProcess() {
        val status = PocketHubPcStatus.parse(example.trim().dropLast(1) + ""","launch":{"state":"starting","uuid":"C5E1","name":null,"message":null,"since":"x"},
            "gameProcess":{"name":"Hades","pid":42,"responding":false}}""")
        assertEquals(PocketHubPcStatus.Launch(PocketHubPcStatus.LaunchState.STARTING, "C5E1", null, null), status.launch)
        assertEquals(PocketHubPcStatus.GameProcess("Hades", false), status.gameProcess)
        assertEquals(false, status.report().gameResponding)
        val older = PocketHubPcStatus.parse(example)
        assertNull(older.launch); assertNull(older.gameProcess); assertNull(older.report().gameResponding)
    }

    @Test fun unpairDeletesThePairingAndA401MeansAlreadyGone() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(204))
            server.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized"}"""))
            server.enqueue(MockResponse().setResponseCode(404))
            link(server).unpair(token)
            val request = server.takeRequest()
            assertEquals("DELETE", request.method); assertEquals("/v1/pair", request.path)
            assertEquals("Bearer $token", request.getHeader("Authorization"))
            link(server).unpair(token)
            // An older PocketHub PC without the route.
            assertFailsWith<IOException> { link(server).unpair(token) }
        }
    }

    @Test fun sleepIsAcceptedOrProbablySentWhenTheLineDropsAfterSending() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(202).setBody("""{"accepted":true,"delayMs":2000}"""))
            link(server).sleep(token)
            assertEquals("/v1/sleep", server.takeRequest().path)
            // The PC went to sleep before it answered.
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            link(server).sleep(token)
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.DISCONNECT_AFTER_REQUEST))
            link(server).sleep(token)
            assertEquals(3, server.requestCount)
        }
    }

    @Test fun sleepThatNeverLeftTheHandheldFails() = runTest {
        val port = ServerSocket(0).use { it.localPort }
        assertFailsWith<IOException> { LivePocketHubPc("http://127.0.0.1:$port", 2).sleep(token) }
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(500))
            assertFailsWith<IOException> { link(server).sleep(token) }
        }
    }

    @Test fun statusIsReadLeniently() {
        val status = PocketHubPcStatus.parse(example)
        assertEquals("GAMING-PC", status.pcName)
        assertTrue(status.apolloReady); assertFalse(status.sleeping)
        assertEquals(PocketHubPcStatus.ApolloService.RUNNING, status.apolloService)
        assertEquals(PocketHubPcStatus.Watchdog.OK, status.watchdog)
        assertEquals("8F3C-1", status.hostId)
        assertTrue(status.streamActive)
        assertEquals("C5E1", status.gameUuid); assertEquals("Hades", status.gameName)
        assertNull(status.sleepAt)

        val odd = PocketHubPcStatus.parse("""{"pcName":"PC","newField":{"x":1},"apollo":{"ready":false,"service":"paused_by_admin",
            "watchdog":{"health":"thinking"}},"stream":{"active":false,"game":null},"power":{"state":"sleeping"}}""")
        assertEquals(PocketHubPcStatus.ApolloService.OTHER, odd.apolloService)
        assertEquals(PocketHubPcStatus.Watchdog.OTHER, odd.watchdog)
        assertNull(odd.gameUuid); assertNull(odd.gameName); assertTrue(odd.sleeping)
        assertNull(PocketHubPcStatus.parse("{}").hostId)
    }

    @Test fun statusExplainsWhyApolloCannotStream() {
        val base = PocketHubPcStatus.parse(example).copy(apolloReady = false)
        val restarting = PocketHubPc.pcStatus(false, base.copy(watchdog = PocketHubPcStatus.Watchdog.RECOVERING))!!
        assertEquals(PcPower.ON, restarting.power); assertFalse(restarting.streamReady)
        assertEquals("Apollo is restarting…", restarting.detail)
        assertEquals("Hades", restarting.pcApp?.gameName)
        assertEquals("PC is on, but Apollo is stopped", PocketHubPc.pcStatus(false, base.copy(apolloService = PocketHubPcStatus.ApolloService.STOPPED))!!.detail)
        assertEquals("Your PC is going to sleep", PocketHubPc.pcStatus(false, base.copy(sleeping = true))!!.detail)
        // Neither answered: UpSnap decides, so failure never reads as Off here.
        assertNull(PocketHubPc.pcStatus(false, null))
        val ready = PocketHubPc.pcStatus(true, base.copy(sleepAt = "2026-12-15T21:40:00+00:00"), ZoneOffset.ofHours(1))!!
        assertTrue(ready.streamReady)
        assertEquals("Apollo is ready to stream · PC sleeps at 22:40", ready.detail)
    }

    @Test fun livePcStatusAsksThePcAppFirstAndFallsBackWhenItForgetsUs() = runTest {
        MockWebServer().use { apollo -> MockWebServer().use { app ->
            apollo.enqueue(MockResponse().setResponseCode(503))
            app.enqueue(MockResponse().setBody(example.replace("\"ready\":true", "\"ready\":false").replace("\"health\":\"ok\"", "\"health\":\"recovering\"")))
            val settings = HubSettings(demo = false, readinessUrl = apollo.url("/serverinfo").toString(), upsnapUrl = apollo.url("/").toString(), deviceId = "apollo1")
            var unpaired = 0
            val state = LivePcStatus(settings, "read-token", null, link(app), { token }, { unpaired++ }).observe()
            assertEquals(PcPower.ON, state.power)
            assertEquals("Apollo is restarting…", state.detail)
            assertEquals(0, unpaired)

            app.enqueue(MockResponse().setResponseCode(401))
            apollo.enqueue(MockResponse().setResponseCode(503))
            apollo.enqueue(MockResponse().setBody("""{"status":"offline"}"""))
            val fallback = LivePcStatus(settings, "read-token", null, link(app), { token }, { unpaired++ }).observe()
            assertEquals(PcPower.OFF, fallback.power)
            assertNull(fallback.pcApp)
            assertEquals(1, unpaired)
        } }
    }

    @Test fun thePcAppIsOnEachRoutesPcAddress() {
        assertEquals("http://192.168.1.100:47880", PocketHubPc.baseUrl("http://192.168.1.100:47989/serverinfo", 47880))
        assertEquals("http://100.83.184.83:5000", PocketHubPc.baseUrl("100.83.184.83", 5000))
        assertEquals("http://[fd7a:115c:a1e0::1]:47880", PocketHubPc.baseUrl("http://[fd7a:115c:a1e0::1]:47989/serverinfo", 47880))
        assertEquals("", PocketHubPc.baseUrl("", 47880))
        val settings = HubSettings(readinessUrl = "http://100.83.184.83:47989/serverinfo", homeReadinessUrl = "http://192.168.1.100:47989/serverinfo", pcAppPort = 47881)
        assertEquals("http://192.168.1.100:47881", settings.activeProfile(PlayLocation.HOME).pcAppUrl())
        assertEquals(47881, HubSettings.fromJson(settings.json()).pcAppPort)
        assertEquals(PocketHubPc.DEFAULT_PORT, HubSettings.fromJson("""{"pcAppPort":0}""").pcAppPort)
    }

    private val hadesArt = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 1, 2, 3)
    private val hadesSha = PcLibraryContract.sha256(hadesArt)

    @Test fun theLibraryIsReadLenientlyAndARevisionAsksForChangesOnly() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"schema":1,"revision":"r1","source":"apollo","problem":null,"games":[
                {"id":"D1","name":"Desktop","uuid":"D1","playniteId":null,"cover":"$hadesSha","desktop":true},
                {"id":"C5E1","name":"Hades","uuid":"C5E1","playniteId":"0f6c2f1e-1111-2222-3333-444455556666","cover":"$hadesSha","desktop":false},
                {"id":"name:celeste","name":"Celeste","uuid":null,"cover":"not-a-hash"},
                {"id":"","name":"No id"}, {"id":"C5E1","name":"Duplicate"}, 7, {"id":"X","name":"Future","extra":{"a":1}}]}"""))
            server.enqueue(MockResponse().setResponseCode(304))
            val library = link(server).library(token, null)!!
            assertEquals("r1", library.revision)
            assertEquals(listOf("Desktop", "Hades", "Celeste", "Future"), library.games.map { it.name })
            assertTrue(library.games[0].desktop)
            assertEquals("0f6c2f1e-1111-2222-3333-444455556666", library.games[1].playniteId)
            assertEquals(hadesSha, library.games[1].cover)
            assertNull(library.games[2].cover)
            assertNull(library.games[2].uuid)
            assertEquals("Bearer $token", server.takeRequest().getHeader("Authorization"))

            assertNull(link(server).library(token, "r1"))
            val again = server.takeRequest()
            assertEquals("/v1/library", again.path)
            assertEquals("\"r1\"", again.getHeader("If-None-Match"))
        }
    }

    @Test fun boxArtMustMatchItsHash() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(okio.Buffer().write(hadesArt)))
            server.enqueue(MockResponse().setBody("something else"))
            server.enqueue(MockResponse().setResponseCode(401))
            assertContentEquals(hadesArt, link(server).cover(token, hadesSha))
            assertEquals("/v1/library/covers/$hadesSha", server.takeRequest().path)
            assertFailsWith<IOException> { link(server).cover(token, hadesSha) }
            assertFailsWith<PocketHubPc.Unpaired> { link(server).cover(token, hadesSha) }
            assertFailsWith<IllegalArgumentException> { link(server).cover(token, "../secret") }
        }
    }

    @Test fun eventsArriveInOrderUntilTheLineCloses() = runTest {
        MockWebServer().use { server ->
            val status = example.replace("\n", " ").replace("\"autoSleep\"", "\"library\":{\"revision\":\"r7\",\"games\":2},\"autoSleep\"")
            server.enqueue(MockResponse().setHeader("Content-Type", "text/event-stream").setBody(
                "retry: 5000\nevent: hello\ndata: $status\n\n" +
                ": ping\n\n" +
                "event: stream\ndata: {\"active\":false,\"game\":{\"uuid\":\"C5E1\",\"name\":\"Hades\"},\"client\":null,\"since\":null}\n\n" +
                "event: future\ndata: {}\n\n" +
                "event: library\ndata: {\"revision\":\"r8\",\"games\":3}\n\n"))
            server.enqueue(MockResponse().setResponseCode(401))
            val events = mutableListOf<PcAppEvent>()
            link(server).events(token) { events += it }
            assertEquals(3, events.size)
            val hello = events[0] as PcAppEvent.Hello
            assertEquals("r7", hello.status.libraryRevision)
            assertEquals("GAMING-PC", hello.status.pcName)
            assertEquals(PcAppEvent.Stream(false, "C5E1", "Hades"), events[1])
            assertEquals(PcAppEvent.Library("r8"), events[2])
            assertEquals("text/event-stream", server.takeRequest().getHeader("Accept"))
            assertFailsWith<PocketHubPc.Unpaired> { link(server).events(token) { } }
        }
    }

    @Test fun eventReaderJoinsDataLinesAndSkipsComments() {
        val reader = PocketHubPc.EventReader()
        assertNull(reader.line(": hello"))
        assertNull(reader.line("event: library"))
        assertNull(reader.line("data: {\"revision\":"))
        assertNull(reader.line("data: \"r9\"}"))
        assertEquals(PcAppEvent.Library("r9"), reader.line(""))
        assertNull(reader.line(""))
        assertNull(reader.line("data: not json"))
        assertNull(reader.line(""))
    }

    @Test fun readsWhatPlayniteKnowsAboutAGame() {
        val library = PocketHubPc.library("""{"revision":"r","games":[
            {"id":"H","name":"Hades","playnite":{"installed":true,"installing":false,"playtimeSec":7200,"playCount":3,
                "lastPlayed":"2026-12-20T20:00:00+00:00","genres":["Action"," ","Roguelike"],"source":"Steam"}},
            {"id":"C","name":"Celeste","playnite":{"installed":false,"installing":true,"playtimeSec":-5,"lastPlayed":null,"genres":null}},
            {"id":"M","name":"Manual","playnite":null}]}""")
        val at = java.time.Instant.parse("2026-12-20T20:00:00Z").toEpochMilli()
        assertEquals(PlayniteFacts(true, false, 7_200_000, at, listOf("Action", "Roguelike"), "Steam"), library.games[0].playnite)
        assertEquals(PlayniteFacts(installed = false, installing = true), library.games[1].playnite)
        assertNull(library.games[2].playnite)
    }
}
