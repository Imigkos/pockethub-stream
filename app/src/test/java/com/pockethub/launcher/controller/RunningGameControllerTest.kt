@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.core.PcAppReport
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.data.HubSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.net.SocketTimeoutException
import kotlin.test.*

class RunningGameControllerTest {
    private val hades = RunningApp(7, "0F8FAD5B-D9CB-469F-A165-70867728950E", "Hades")
    private val ready = PcStatus(PcPower.ON, streamReady = true, detail = "Apollo is ready to stream")

    private class Fixture(scope: TestScope, config: HubSettings = liveSettings, status: PcStatus) {
        val host = FakeHost()
        val notices = UserNotices()
        val status = MutableStateFlow(status)
        val settings = MutableStateFlow(config)
        val links = FakeLinks()
        val credentials = FakeCredentials(pcApp = com.pockethub.launcher.data.PcAppPairing("a".repeat(64), "GAMING-PC"))
        var now = 0L
        val controller = RunningGameController(scope.backgroundScope, host, notices, ActiveRoute(), settings, this.status,
            PcGameActions(links, PcAppAccess(credentials, notices)), clock = { now })
    }

    @Test fun forceCloseAsksForASecondPressThenEndsTheGame() = runTest {
        val fixture = Fixture(this, status = ready.copy(pcApp = PcAppReport("GAMING-PC", hades.appUuid, "Hades", false, gameResponding = false)))
        fixture.controller.refresh(); runCurrent()
        assertEquals(false, fixture.controller.state.value?.responding)
        val app = fixture.links.pcApp(liveSettings.activeProfile()) as FakePcApp

        fixture.controller.forceClose(); runCurrent()
        assertTrue(app.calls.none { it.startsWith("kill") })
        assertTrue(fixture.notices.toast.value!!.text.startsWith("Press Y again"))

        fixture.now += 5_000
        fixture.controller.forceClose(); runCurrent()
        assertTrue(app.calls.none { it.startsWith("kill") }, "a second press after the window only asks again")

        fixture.now += 1_000
        fixture.controller.forceClose(); runCurrent()
        assertEquals(1, app.calls.count { it.startsWith("kill") })
        assertNull(fixture.controller.state.value)
        assertEquals("Force closed Hades on your PC", fixture.notices.toast.value?.text)
    }

    @Test fun onlyAReadyPcIsAskedWhatItRuns() = runTest {
        val asleep = Fixture(this, status = PcStatus(PcPower.OFF, detail = "Off"))
        asleep.host.runningApp = hades
        asleep.controller.refresh(); runCurrent()
        assertNull(asleep.controller.state.value)
        assertEquals(0, asleep.host.runningChecks)

        val awake = Fixture(this, status = ready)
        awake.host.runningApp = hades
        awake.controller.refresh(); runCurrent()
        assertEquals(hades, awake.controller.state.value)

        val demo = Fixture(this, config = HubSettings(demo = true), status = ready)
        demo.controller.refresh(); runCurrent()
        assertEquals(0, demo.host.runningChecks)
    }

    @Test fun aFailedCheckKeepsTheLastAnswer() = runTest {
        val fixture = Fixture(this, status = ready)
        fixture.host.runningApp = hades
        fixture.controller.refresh(); runCurrent()
        fixture.host.failure = SocketTimeoutException("timeout")
        fixture.controller.refresh(); runCurrent()
        assertEquals(hades, fixture.controller.state.value)
        assertNull(fixture.notices.message.value)
    }

    @Test fun quitClosesTheGameAndSaysSo() = runTest {
        val fixture = Fixture(this, status = ready)
        fixture.host.runningApp = hades
        fixture.controller.refresh(); runCurrent()
        fixture.controller.quit(); fixture.controller.quit(); runCurrent()
        assertEquals(1, fixture.host.quits)
        assertNull(fixture.controller.state.value)
        assertEquals("Closed Hades on your PC", fixture.notices.toast.value?.text)
    }

    @Test fun aFailedQuitKeepsTheCardAndExplains() = runTest {
        val fixture = Fixture(this, status = ready)
        fixture.host.runningApp = hades
        fixture.controller.refresh(); runCurrent()
        fixture.host.failure = IllegalStateException("Your PC isn't paired yet")
        fixture.controller.quit(); fixture.controller.quit(); runCurrent()
        assertEquals(hades, fixture.controller.state.value)
        assertEquals("Your PC isn't paired yet", fixture.notices.message.value)
    }

    @Test fun clearForgetsTheGameAndApollosKeptAnswers() = runTest {
        val fixture = Fixture(this, status = ready)
        fixture.host.runningApp = hades
        fixture.controller.refresh(); runCurrent()
        fixture.controller.clear()
        assertNull(fixture.controller.state.value)
        assertEquals(1, fixture.host.warmDrops)
    }

    @Test fun whileWatchingItChecksEveryFifteenSecondsAndStopsWhenHidden() = runTest {
        val fixture = Fixture(this, status = ready)
        val watching = MutableStateFlow(true)
        var warmed = 0
        fixture.controller.watch(watching) { warmed++ }
        runCurrent()
        assertEquals(1, warmed)
        assertEquals(1, fixture.host.runningChecks)
        advanceTimeBy(15_001)
        assertEquals(2, fixture.host.runningChecks)
        watching.value = false; runCurrent()
        assertEquals(1, fixture.host.warmDrops)
        advanceTimeBy(60_000)
        assertEquals(2, fixture.host.runningChecks)
        watching.value = true; runCurrent()
        assertEquals(2, warmed)
    }

    @Test fun whenPairedThePcAppsReportNamesTheGameIncludingAPausedOne() = runTest {
        val report = PcAppReport("GAMING-PC", hades.appUuid, "Hades", streamActive = false)
        val fixture = Fixture(this, status = ready.copy(pcApp = report))
        fixture.host.runningApp = null // Apollo says nothing runs; the PC app knows better
        fixture.controller.refresh(); runCurrent()
        assertEquals(RunningApp(0, hades.appUuid, "Hades", paused = true), fixture.controller.state.value)
        assertEquals(1, fixture.host.runningChecks) // Apollo is still asked, to keep Play warm

        fixture.status.value = ready.copy(pcApp = report.copy(gameUuid = null, gameName = null))
        fixture.controller.refresh(); runCurrent()
        assertNull(fixture.controller.state.value)
    }

    @Test fun theReportIsShownAsSoonAsItArrivesAndAQuitGameStaysHidden() = runTest {
        val fixture = Fixture(this, status = ready)
        fixture.controller.watch(MutableStateFlow(true)) { }
        runCurrent()
        val report = PcAppReport("GAMING-PC", hades.appUuid, "Hades", streamActive = true)
        fixture.status.value = ready.copy(pcApp = report); runCurrent()
        assertEquals(RunningApp(0, hades.appUuid, "Hades"), fixture.controller.state.value)

        fixture.controller.quit(); fixture.controller.quit(); runCurrent()
        assertNull(fixture.controller.state.value)
        // The PC app still reports it for a moment.
        fixture.status.value = ready.copy(pcApp = report.copy(sleepAt = "2026-12-15T21:40:00+00:00")); runCurrent()
        assertNull(fixture.controller.state.value)
        // Another game starts.
        fixture.status.value = ready.copy(pcApp = report.copy(gameUuid = "C5E1", gameName = "Celeste")); runCurrent()
        assertEquals("Celeste", fixture.controller.state.value?.name)
    }

    @Test fun quitAsksForASecondPressOfTheSameButton() = runTest {
        val fixture = Fixture(this, status = ready)
        fixture.host.runningApp = hades
        fixture.controller.refresh(); runCurrent()
        fixture.controller.quit(); runCurrent()
        assertEquals(0, fixture.host.quits)
        assertTrue(fixture.notices.toast.value!!.text.startsWith("Press X again"))
        fixture.controller.forceClose(); runCurrent()
        assertTrue(fixture.notices.toast.value!!.text.startsWith("Press Y again"), "a different button starts over")
        fixture.now += 5_000
        fixture.controller.quit(); runCurrent()
        assertEquals(0, fixture.host.quits)
        fixture.controller.quit(); runCurrent()
        assertEquals(1, fixture.host.quits)
    }

    @Test fun onlyADifferentGameBlocksAStart() {
        assertTrue(hades.blocks("11111111-2222-3333-4444-555555555555", "Celeste"))
        assertTrue(hades.blocks(null, "Desktop"))
        assertFalse(hades.blocks(hades.appUuid!!.lowercase(), "Hades"))
        assertFalse(RunningApp(1, "desktop-uuid", "Desktop").blocks("other", "Hades"))
    }

    @Test fun replacingAGameWaitsForAYesAndACancelledLaunchClearsTheQuestion() = runTest {
        val questions = LaunchQuestions()
        var closed = false
        val yes = backgroundScope.launch { questions.confirmReplace("Hades", "Celeste"); closed = true }
        runCurrent()
        assertEquals(LaunchQuestions.Replace("Hades", "Celeste"), questions.replace.value); assertFalse(closed)
        questions.agreeToReplace(); runCurrent()
        assertTrue(closed && yes.isCompleted); assertNull(questions.replace.value)
        val no = backgroundScope.launch { questions.confirmReplace("Hades", "Celeste"); fail("not agreed") }
        runCurrent(); no.cancel(); runCurrent()
        assertNull(questions.replace.value)
    }
}
