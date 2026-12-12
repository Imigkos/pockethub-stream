@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.data.HubSettings
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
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
        val controller = RunningGameController(scope.backgroundScope, host, notices, ActiveRoute(), settings, this.status)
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
        fixture.controller.quit(); runCurrent()
        assertEquals(1, fixture.host.quits)
        assertNull(fixture.controller.state.value)
        assertEquals("Closed Hades on your PC", fixture.notices.toast.value?.text)
    }

    @Test fun aFailedQuitKeepsTheCardAndExplains() = runTest {
        val fixture = Fixture(this, status = ready)
        fixture.host.runningApp = hades
        fixture.controller.refresh(); runCurrent()
        fixture.host.failure = IllegalStateException("Your PC isn't paired yet")
        fixture.controller.quit(); runCurrent()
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
}
