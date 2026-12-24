@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.launcher.data.PcAppEvent
import com.pockethub.launcher.data.PcAppPairing
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.PocketHubPcStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class PcEventsControllerTest {
    private class Fixture(scope: TestScope, paired: Boolean = true) {
        val credentials = FakeCredentials(pcApp = PcAppPairing("a".repeat(64), "GAMING-PC").takeIf { paired })
        val access = PcAppAccess(credentials, UserNotices())
        val links = FakeLinks()
        val route = ActiveRoute().apply { set(PlayLocation.HOME) }
        val settings = MutableStateFlow(liveSettings)
        val streams = mutableListOf<PcAppEvent.Stream>()
        val revisions = mutableListOf<String?>()
        val listening = MutableStateFlow(false)
        val controller = PcEventsController(scope.backgroundScope, links, access, route, settings, { streams += it }, { revisions += it }, retryMs = { 1_000L * (it + 1) })
        fun app(location: PlayLocation) = links.pcApp(liveSettings.activeProfile(location)) as FakePcApp
        init { controller.watch(listening) }
    }

    private val hello = PcAppEvent.Hello(PocketHubPcStatus.parse("""{"pcName":"GAMING-PC","library":{"revision":"r1"}}"""))

    @Test fun passesOnWhatThePcSaysOnlyWhileListening() = runTest {
        val fixture = Fixture(this)
        val stream = PcAppEvent.Stream(true, "C5E1", "Hades")
        fixture.app(PlayLocation.HOME).events += listOf(hello, stream, PcAppEvent.Library("r2"))
        runCurrent()
        assertEquals(0, fixture.app(PlayLocation.HOME).listening)

        fixture.listening.value = true; runCurrent()
        assertTrue(fixture.controller.connected)
        assertEquals(listOf<String?>("r1", "r2"), fixture.revisions)
        assertEquals(listOf(stream), fixture.streams)

        fixture.listening.value = false; runCurrent()
        assertFalse(fixture.controller.connected)
        assertEquals(0, fixture.app(PlayLocation.HOME).listening)
    }

    @Test fun reconnectsAfterADroppedLineWithAGrowingPause() = runTest {
        val fixture = Fixture(this)
        val app = fixture.app(PlayLocation.HOME)
        app.failure = java.net.ConnectException("refused")
        fixture.listening.value = true; runCurrent()
        assertEquals(1, app.calls.size)
        advanceTimeBy(1_001); assertEquals(2, app.calls.size)
        advanceTimeBy(1_001); assertEquals(2, app.calls.size)
        app.failure = null; app.events += hello
        advanceTimeBy(1_001); assertEquals(3, app.calls.size)
        assertTrue(fixture.controller.connected)
    }

    @Test fun followsThePcToTheOtherRoute() = runTest {
        val fixture = Fixture(this)
        PlayLocation.entries.forEach { fixture.app(it).events += hello }
        fixture.listening.value = true; runCurrent()
        assertEquals(1, fixture.app(PlayLocation.HOME).listening)

        // Out of the door: the line at home would sit in silence until it times out.
        fixture.route.set(PlayLocation.REMOTE); runCurrent()
        assertEquals(0, fixture.app(PlayLocation.HOME).listening)
        assertEquals(1, fixture.app(PlayLocation.REMOTE).listening)

        // A setting that has nothing to do with the PC's address leaves the line alone.
        fixture.settings.value = liveSettings.copy(reducedMotion = !liveSettings.reducedMotion); runCurrent()
        assertEquals(1, fixture.app(PlayLocation.REMOTE).calls.count { it == "events" })
    }

    @Test fun aRemovedHandheldStopsListening() = runTest {
        val fixture = Fixture(this)
        fixture.app(PlayLocation.HOME).failure = PocketHubPc.Unpaired()
        fixture.listening.value = true; runCurrent()
        advanceTimeBy(60_000)
        assertEquals(1, fixture.app(PlayLocation.HOME).calls.size)
        assertNull(fixture.credentials.pcApp)
    }
}
