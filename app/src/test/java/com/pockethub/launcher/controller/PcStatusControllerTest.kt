@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.platform.NetworkState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class PcStatusControllerTest {
    private val ready = PcStatus(PcPower.ON, streamReady = true, detail = "Apollo is ready to stream")

    private class Fixture(scope: TestScope, config: HubSettings = liveSettings) {
        var wakeBusy = false
        val links = FakeLinks()
        val route = ActiveRoute()
        val settings = MutableStateFlow(config)
        val visible = MutableStateFlow(true)
        val refresh = MutableStateFlow(0)
        val network = MutableStateFlow(NetworkState())
        val controller = PcStatusController(scope.backgroundScope, links, route) { wakeBusy }
        init { controller.watch(settings, MutableStateFlow(null), visible, refresh, network) }
    }

    @Test fun theStatusComesFromTheRouteEachCheckFinds() = runTest {
        val fixture = Fixture(this)
        fixture.links.location = PlayLocation.HOME
        fixture.links.statuses[PlayLocation.HOME] = ready
        runCurrent()
        assertEquals(ready, fixture.controller.state.value)
        assertEquals(PlayLocation.HOME, fixture.route.location.value)
        // The handheld leaves home: the next check finds the remote route and reads the PC there.
        fixture.links.location = PlayLocation.REMOTE
        advanceTimeBy(5_001)
        assertEquals(PlayLocation.REMOTE, fixture.route.location.value)
        assertEquals(listOf(PlayLocation.HOME, PlayLocation.REMOTE), fixture.links.statusReads)
    }

    @Test fun aRunningWakeKeepsTheRouteItChose() = runTest {
        val fixture = Fixture(this)
        fixture.links.location = PlayLocation.HOME
        runCurrent()
        fixture.wakeBusy = true
        fixture.links.location = PlayLocation.REMOTE
        advanceTimeBy(5_001)
        assertEquals(PlayLocation.HOME, fixture.route.location.value)
        assertEquals(PlayLocation.HOME, fixture.links.statusReads.last())
    }

    @Test fun offlineShowsNoNetworkWithoutSendingAnythingAndRechecksOnceBack() = runTest {
        val fixture = Fixture(this)
        fixture.network.value = NetworkState(online = false)
        runCurrent()
        assertEquals(Offline.STATUS, fixture.controller.state.value)
        assertNull(fixture.route.location.value)
        advanceTimeBy(60_000)
        assertEquals(0, fixture.links.routeChecks)
        assertTrue(fixture.links.statusReads.isEmpty())
        fixture.links.statuses[PlayLocation.REMOTE] = ready
        fixture.network.value = NetworkState(online = true, changes = 1)
        runCurrent()
        assertEquals(ready, fixture.controller.state.value)
    }

    @Test fun aNewNetworkRechecksAtOnceWithoutFlashingChecking() = runTest {
        val fixture = Fixture(this)
        fixture.links.statuses[PlayLocation.REMOTE] = ready
        runCurrent()
        assertEquals(1, fixture.links.statusReads.size)
        fixture.network.value = NetworkState(online = true, changes = 1)
        assertEquals(ready, fixture.controller.state.value)
        runCurrent()
        assertEquals(2, fixture.links.statusReads.size)
    }

    @Test fun demoNeverContactsAnything() = runTest {
        val fixture = Fixture(this, HubSettings(demo = true))
        runCurrent()
        assertEquals(PcPower.DEMO, fixture.controller.state.value.power)
        advanceTimeBy(60_000)
        assertEquals(0, fixture.links.routeChecks)
    }

    @Test fun checksStopWhileNoScreenShowsTheStatus() = runTest {
        val fixture = Fixture(this)
        runCurrent()
        fixture.visible.value = false
        runCurrent()
        val reads = fixture.links.statusReads.size
        advanceTimeBy(120_000)
        assertEquals(reads, fixture.links.statusReads.size)
        fixture.visible.value = true
        runCurrent()
        assertEquals(reads + 1, fixture.links.statusReads.size)
    }

    @Test fun newConnectionSettingsClearTheOldStatusFirst() = runTest {
        val fixture = Fixture(this)
        fixture.links.statuses[PlayLocation.REMOTE] = ready
        runCurrent()
        fixture.settings.value = liveSettings.copy(readinessUrl = "http://100.83.184.84:47989/serverinfo")
        // Settings flow through a distinct map; the old reading must not stand for the new PC.
        runCurrent()
        assertEquals(2, fixture.links.statusReads.size)
        fixture.settings.value = fixture.settings.value.copy(theme = com.pockethub.launcher.data.ConsoleTheme.entries.last())
        runCurrent()
        assertEquals(2, fixture.links.statusReads.size, "appearance changes don't restart PC checks")
    }
}
