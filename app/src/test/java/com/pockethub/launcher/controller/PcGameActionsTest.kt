package com.pockethub.launcher.controller

import com.pockethub.launcher.data.PcAppPairing
import com.pockethub.launcher.data.PcKillResult
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.PocketHubPcStatus
import kotlinx.coroutines.test.runTest
import java.net.ConnectException
import kotlin.test.*

class PcGameActionsTest {
    private val pairing = PcAppPairing("a".repeat(64), "GAMING-PC")
    private val size = PcGameActions.StreamSize(1920, 1080, 120)

    private class Fixture(paired: PcAppPairing?) {
        val notices = UserNotices()
        val credentials = FakeCredentials(pcApp = paired)
        val access = PcAppAccess(credentials, notices)
        val links = FakeLinks()
        var now = 0L
        val actions = PcGameActions(links, access, pause = { now += it }, clock = { now })
        val lines = mutableListOf<String>()
        fun app(location: PlayLocation = PlayLocation.REMOTE): FakePcApp = links.pcApp(liveSettings.activeProfile(location)) as FakePcApp
    }

    private fun status(launch: String?): Result<PocketHubPcStatus> =
        Result.success(PocketHubPcStatus.parse("""{"pcName":"GAMING-PC","launch":${launch ?: "null"}}"""))

    private suspend fun Fixture.start(uuid: String? = "UUID-1", config: com.pockethub.launcher.data.HubSettings = liveSettings) =
        actions.startFirst(liveSettings.activeProfile(), config, uuid, "Hades", size) { lines += it }

    @Test fun startsTheGameAtTheStreamSizeAndWaitsUntilItIsUp() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().statuses += status("""{"state":"starting","uuid":"uuid-1"}""")
        fixture.app().statuses += status("""{"state":"starting","uuid":"uuid-1"}""")
        fixture.app().statuses += status("""{"state":"ready","uuid":"uuid-1","name":"Hades"}""")

        assertEquals(PcGameActions.Started.READY, fixture.start())
        val request = fixture.app().launches.single()
        assertEquals(listOf("UUID-1", "1920", "1080", "120"), listOf(request.uuid, "${request.width}", "${request.height}", "${request.fps}"))
        assertFalse(request.replace, "another game is closed only when the person agreed")
        assertEquals(3, fixture.app().calls.count { it == "status" })
        assertEquals("Starting Hades on your PC…", fixture.lines.first())
        assertTrue(fixture.lines.last().contains("up on your PC"))
    }

    @Test fun aGameAlreadyRunningOpensTheStreamAtOnce() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().alreadyRunning = true
        assertEquals(PcGameActions.Started.ALREADY_RUNNING, fixture.start())
        assertFalse("status" in fixture.app().calls)
    }

    @Test fun skipsWhenNotPairedTurnedOffOrWithoutAnAppUuid() = runTest {
        assertEquals(PcGameActions.Started.SKIPPED, Fixture(null).start())
        val fixture = Fixture(pairing)
        assertEquals(PcGameActions.Started.SKIPPED, fixture.start(config = liveSettings.copy(pcStartFirst = false)))
        assertEquals(PcGameActions.Started.SKIPPED, fixture.start(uuid = null))
        assertTrue(fixture.app().launches.isEmpty())
    }

    @Test fun fallsBackToTheNormalStartWhenThePcCannotStartIt() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().launchFailure = PocketHubPc.NeedsApolloLogin("Save Apollo's web login in PocketHub PC first.")
        assertEquals(PcGameActions.Started.FELL_BACK, fixture.start())
        assertTrue(fixture.lines.last().startsWith("Save Apollo's web login"))

        val failed = Fixture(pairing)
        failed.app().statuses += status("""{"state":"failed","uuid":"UUID-1","message":"Cannot find requested application"}""")
        assertEquals(PcGameActions.Started.FELL_BACK, failed.start())
        assertTrue(failed.lines.last().startsWith("Cannot find requested application"))
    }

    @Test fun aPcThatStopsAnsweringFallsBackAfterThreeMisses() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().statuses += Result.failure(ConnectException("Failed to connect"))
        assertEquals(PcGameActions.Started.FELL_BACK, fixture.start())
        assertEquals(3, fixture.app().calls.count { it == "status" })
    }

    @Test fun aSlowGameStillOpensTheStreamWhenTheWaitRunsOut() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().statuses += status("""{"state":"starting","uuid":"UUID-1"}""")
        assertEquals(PcGameActions.Started.READY, fixture.start())
        assertTrue(fixture.now >= PcGameActions.WAIT_MS)
    }

    @Test fun anUnpairedHandheldForgetsThePcAndFallsBack() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().launchFailure = PocketHubPc.Unpaired()
        assertEquals(PcGameActions.Started.FELL_BACK, fixture.start())
        assertNull(fixture.credentials.pcApp)
    }

    @Test fun forceCloseTriesTheOtherRouteWhenTheFirstIsUnreachable() = runTest {
        val fixture = Fixture(pairing)
        fixture.app(PlayLocation.REMOTE).failure = ConnectException("Failed to connect")
        val said = fixture.actions.forceClose(liveSettings, liveSettings.activeProfile(PlayLocation.REMOTE), "Hades")
        assertEquals("Force closed Hades on your PC", said)
        assertTrue(fixture.app(PlayLocation.HOME).calls.any { it.startsWith("kill") })
    }

    @Test fun forceCloseSaysWhenTheGameWasAlreadyGoneAndStopsOnARefusal() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().killFailure = PocketHubPc.NothingRunning()
        assertEquals("Hades already closed on your PC", fixture.actions.forceClose(liveSettings, liveSettings.activeProfile(), "Hades"))

        fixture.app().killFailure = PocketHubPc.Refused("kill_failed", "Windows didn't let PocketHub end Hades.")
        assertFailsWith<PocketHubPc.Refused> { fixture.actions.forceClose(liveSettings, liveSettings.activeProfile(), "Hades") }
        assertFalse(fixture.app(PlayLocation.HOME).calls.any { it.startsWith("kill") })
    }

    @Test fun forceCloseSaysWhenOnlyApolloClosedTheGame() = runTest {
        val fixture = Fixture(pairing)
        fixture.app().killed = PcKillResult(null, "Windows didn't let PocketHub end Hades.")
        assertEquals("Apollo closed Hades. Windows didn't let PocketHub end Hades.", fixture.actions.forceClose(liveSettings, liveSettings.activeProfile(), "Hades"))
        fixture.app().killed = PcKillResult(null)
        assertEquals("Apollo closed Hades on your PC", fixture.actions.forceClose(liveSettings, liveSettings.activeProfile(), "Hades"))
    }

    @Test fun forceCloseNeedsPairing() = runTest {
        assertFailsWith<IllegalStateException> { Fixture(null).actions.forceClose(liveSettings, liveSettings.activeProfile(), "Hades") }
    }
}
