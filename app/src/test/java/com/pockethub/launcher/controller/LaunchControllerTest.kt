@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.core.ArtEntry
import com.pockethub.core.DemoScenario
import com.pockethub.core.WakeCoordinator
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import com.pockethub.launcher.LaunchCard
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcGame
import com.pockethub.launcher.data.PcLibrary
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.platform.NetworkState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.*

class LaunchControllerTest {
    private val host = "0F8FAD5B-D9CB-469F-A165-70867728950E"
    private val imported = ArtEntry(host, "Gaming PC", null, null, "Desktop")
    private val hadesUuid = "11111111-2222-3333-4444-555555555555"
    private val hades = PcGame(hadesUuid, "Hades", hadesUuid, "c0ffee")
    private val image: (String?) -> File? = { hash -> hash?.let { File("/covers/$it") } }

    private class Fixture(scope: TestScope, config: HubSettings = liveSettings, game: ArtEntry? = null) {
        val wake = WakeCoordinator(scope.backgroundScope)
        val notices = UserNotices()
        val links = FakeLinks()
        val route = ActiveRoute()
        val settings = MutableStateFlow(config)
        val network = MutableStateFlow(NetworkState())
        val opened = mutableListOf<Pair<HubSettings, ArtEntry>>()
        val controller = LaunchController(wake, notices, links, route, settings, MutableStateFlow(game), network) { profile, _, entry, card, progress ->
            progress("Connecting to Gaming PC…")
            opened += profile to entry
            "Streaming ${card?.title}"
        }
    }

    @Test fun theLaunchScreenStaysUpFromPlayUntilTheStreamIsOpen() {
        val card = LaunchCard("Hades")
        val up = WakePhase.entries.filter { LaunchController.covers(WakeState(it), card, demo = false) }
        assertEquals(listOf(WakePhase.CHECKING, WakePhase.WAKING, WakePhase.WAITING, WakePhase.READY, WakePhase.LAUNCHING, WakePhase.HANDED_OFF), up)
        assertFalse(LaunchController.covers(WakeState(WakePhase.HANDED_OFF), card, demo = true), "a demo has no stream to hand over to")
        assertFalse(LaunchController.covers(WakeState(WakePhase.WAKING), null, demo = false), "a plain wake keeps to Home's strip")
    }

    @Test fun aGameFromApollosListStreamsByItsUuidAndDesktopByName() {
        val (entry, card) = LaunchController.target(hades, imported, demo = false, image)
        assertEquals(ArtEntry(host, "Gaming PC", hadesUuid, null, "Hades"), entry)
        assertEquals(LaunchCard("Hades", File("/covers/c0ffee")), card)
        val (desktop, desktopCard) = LaunchController.target(PcGame("desktop", "Desktop", null, null, desktop = true), imported, demo = false, image)
        assertEquals(ArtEntry(host, "Gaming PC", null, null, "Desktop"), desktop)
        assertEquals(LaunchCard("Desktop", null, desktop = true), desktopCard)
        assertEquals(ArtEntry(null, "Demo PC", null, null, "Hades"), LaunchController.target(hades, null, demo = true, image).first)
    }

    @Test fun resumingUsesTheSavedNameAndCoverWhenTheGameIsKnown() {
        val library = PcLibrary(listOf(hades))
        val (entry, card) = LaunchController.resume(RunningApp(9, hadesUuid.lowercase(), "hades.exe"), imported, library, image)
        assertEquals(ArtEntry(host, "Gaming PC", hadesUuid.lowercase(), null, "hades.exe"), entry)
        assertEquals(LaunchCard("Hades", File("/covers/c0ffee")), card)
        assertEquals(LaunchCard("Celeste"), LaunchController.resume(RunningApp(3, null, "Celeste"), imported, library, image).second)
        assertEquals(LaunchCard("Desktop", null, desktop = true), LaunchController.resume(RunningApp(1, null, "Desktop"), imported, null, image).second)
    }

    @Test fun anAwakePcStreamsOnTheRouteFoundAtTheStart() = runTest {
        val fixture = Fixture(this, game = imported)
        fixture.links.location = PlayLocation.HOME
        fixture.links.environments[PlayLocation.HOME] = FakeEnvironment(ready = true)
        val (entry, card) = LaunchController.target(hades, imported, demo = false, image)
        fixture.controller.play(true, entry, card)
        assertEquals(card, fixture.controller.launching.value)
        runCurrent()
        assertEquals(WakePhase.LAUNCHING, fixture.wake.state.value.phase, "the launch screen fades in before the stream opens")
        advanceTimeBy(LaunchController.HANDOFF_MS + 1)
        assertEquals(WakePhase.HANDED_OFF, fixture.wake.state.value.phase)
        assertEquals("Streaming Hades", fixture.wake.state.value.detail)
        val (profile, opened) = fixture.opened.single()
        assertEquals(entry, opened)
        assertEquals(liveSettings.homeReadinessUrl, profile.readinessUrl)
        assertEquals(PlayLocation.HOME, fixture.route.location.value)
        assertEquals(0, fixture.links.environments.getValue(PlayLocation.HOME).wakeRequests)
        assertEquals(card, fixture.controller.takeHandoff())
        assertNull(fixture.controller.takeHandoff(), "Home greets you back once")
    }

    @Test fun aSleepingPcIsWokenOnceThenStreamed() = runTest {
        val fixture = Fixture(this, config = liveSettings.copy(reducedMotion = true), game = imported)
        fixture.controller.play()
        runCurrent()
        advanceTimeBy(10_000)
        assertEquals(WakePhase.HANDED_OFF, fixture.wake.state.value.phase)
        assertEquals(1, fixture.links.environments.getValue(PlayLocation.REMOTE).wakeRequests)
        assertEquals(1, fixture.links.routeChecks, "the route is picked once per attempt")
        assertEquals(imported, fixture.opened.single().second)
    }

    @Test fun wakeOnlyNeverOpensAStream() = runTest {
        val fixture = Fixture(this, game = imported)
        fixture.controller.play(play = false)
        assertNull(fixture.controller.launching.value)
        runCurrent(); advanceTimeBy(10_000)
        assertEquals(WakePhase.READY, fixture.wake.state.value.phase)
        assertTrue(fixture.opened.isEmpty())
    }

    @Test fun offlineOrWithoutALauncherNothingStartsAndTheReasonIsShown() = runTest {
        val offline = Fixture(this, game = imported)
        offline.network.value = NetworkState(online = false)
        offline.controller.play(); runCurrent()
        assertEquals(Offline.ACTION, offline.notices.message.value)
        assertEquals(WakePhase.IDLE, offline.wake.state.value.phase)
        assertEquals(0, offline.links.routeChecks)

        val noLauncher = Fixture(this)
        noLauncher.controller.play(); runCurrent()
        assertEquals("Import your .art launcher in Settings > Advanced first", noLauncher.notices.message.value)
        assertEquals(WakePhase.IDLE, noLauncher.wake.state.value.phase)

        val invalid = Fixture(this, config = liveSettings.copy(pollSeconds = 99), game = imported)
        invalid.controller.play(); runCurrent()
        assertEquals("Poll interval must be 1–10 seconds", invalid.notices.message.value)
    }

    @Test fun demoRunsWithoutTouchingTheNetwork() = runTest {
        val fixture = Fixture(this, config = HubSettings(demo = true, scenario = DemoScenario.ALREADY_READY))
        fixture.controller.play(true, LaunchController.target(hades, null, demo = true, image).first)
        runCurrent(); advanceTimeBy(5_000)
        assertEquals(WakePhase.HANDED_OFF, fixture.wake.state.value.phase)
        assertEquals("Demo complete · would launch Hades. No real request was sent.", fixture.wake.state.value.detail)
        assertEquals(0, fixture.links.routeChecks)
        assertTrue(fixture.opened.isEmpty())
    }

    @Test fun retryRunsTheLastAttemptAgainAndBusyIgnoresNewOnes() = runTest {
        val fixture = Fixture(this, config = liveSettings.copy(reducedMotion = true), game = imported)
        fixture.links.environments[PlayLocation.REMOTE] = FakeEnvironment(ready = false, wakes = false)
        val (entry, card) = LaunchController.target(hades, imported, demo = false, image)
        fixture.controller.play(true, entry, card)
        runCurrent()
        fixture.controller.play(true, imported, LaunchCard("Desktop", desktop = true))
        assertEquals(card, fixture.controller.launching.value, "a second Play while waking is ignored")
        advanceTimeBy(liveSettings.timeoutSeconds * 1_000L + 1)
        assertEquals(WakePhase.TIMED_OUT, fixture.wake.state.value.phase)
        fixture.links.environments.getValue(PlayLocation.REMOTE).ready = true
        fixture.controller.retry()
        runCurrent()
        assertEquals(WakePhase.HANDED_OFF, fixture.wake.state.value.phase)
        assertEquals(entry, fixture.opened.single().second)
    }
}
