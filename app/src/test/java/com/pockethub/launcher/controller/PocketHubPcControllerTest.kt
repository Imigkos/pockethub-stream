@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.launcher.data.PcAppPairing
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.PocketHubPcStatus
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.net.ConnectException
import kotlin.test.*

class PocketHubPcControllerTest {
    private val pairing = PcAppPairing("f".repeat(64), "GAMING-PC")
    private class Fixture(scope: TestScope, pairing: PcAppPairing? = null) {
        val notices = UserNotices()
        val credentials = FakeCredentials(pcApp = pairing)
        val access = PcAppAccess(credentials, notices)
        val links = FakeLinks()
        val route = ActiveRoute()
        var changes = 0
        val controller = PocketHubPcController(scope.backgroundScope, links, access, notices, route) { changes++ }
    }

    @Test fun pairingKeepsTheTokenAndNamesThePc() = runTest {
        val fixture = Fixture(this)
        fixture.controller.pair(liveSettings, "482 913", "Pocket Max"); runCurrent()
        assertEquals(listOf("pair 482913"), fixture.links.pcApps.getValue(PlayLocation.REMOTE).calls)
        assertEquals("GAMING-PC", fixture.access.pairedPc.value)
        assertEquals("f".repeat(64), fixture.access.token())
        assertEquals(1, fixture.changes)
        assertEquals("Paired with GAMING-PC", fixture.notices.toast.value?.text)
        assertFalse(fixture.controller.busy.value)
    }

    @Test fun anUnreachableRouteFallsThroughButAWrongCodeStopsAtOnce() = runTest {
        val fixture = Fixture(this)
        fixture.route.set(PlayLocation.HOME)
        fixture.links.pcApps[PlayLocation.HOME] = FakePcApp("home").apply { failure = ConnectException("Failed to connect") }
        fixture.controller.pair(liveSettings, "482913", "Pocket Max"); runCurrent()
        assertEquals(1, fixture.links.pcApps.getValue(PlayLocation.REMOTE).calls.size)
        assertEquals("GAMING-PC", fixture.access.pairedPc.value)

        val wrong = Fixture(this)
        wrong.route.set(PlayLocation.HOME)
        wrong.links.pcApps[PlayLocation.HOME] = FakePcApp("home").apply { failure = PocketHubPc.WrongCode() }
        wrong.controller.pair(liveSettings, "111111", "Pocket Max"); runCurrent()
        assertNull(wrong.links.pcApps[PlayLocation.REMOTE])
        assertNull(wrong.access.pairedPc.value)
        assertEquals(PocketHubPc.WrongCode().message, wrong.notices.message.value)

        val closed = Fixture(this)
        closed.links.pcApps[PlayLocation.REMOTE] = FakePcApp("remote").apply { failure = PocketHubPc.PairingClosed() }
        closed.controller.pair(liveSettings, "111111", "Pocket Max"); runCurrent()
        assertEquals(PocketHubPc.PairingClosed().message, closed.notices.message.value)
        assertNull(closed.links.pcApps[PlayLocation.HOME])
    }

    @Test fun aBadCodeSendsNothing() = runTest {
        val fixture = Fixture(this)
        fixture.controller.pair(liveSettings, "12 34", "Pocket Max"); runCurrent()
        assertTrue(fixture.links.pcApps.isEmpty())
        assertEquals("Enter the 6-digit code shown on your PC", fixture.notices.message.value)
    }

    @Test fun forgetUnpairsOnThePcThenHere() = runTest {
        val fixture = Fixture(this, pairing)
        assertTrue(fixture.access.paired())
        fixture.controller.forget(liveSettings); runCurrent()
        assertEquals(listOf("unpair ${pairing.token}"), fixture.links.pcApps.getValue(PlayLocation.REMOTE).calls)
        assertNull(fixture.credentials.pcApp); assertNull(fixture.access.pairedPc.value); assertEquals("", fixture.access.token())
        assertEquals("Forgot GAMING-PC. It no longer lists this handheld.", fixture.notices.toast.value?.text)
        assertEquals(1, fixture.changes)
    }

    @Test fun forgetStillForgetsHereWhenThePcIsAway() = runTest {
        val fixture = Fixture(this, pairing)
        PlayLocation.entries.forEach { fixture.links.pcApps[it] = FakePcApp(it.name).apply { failure = ConnectException("Failed to connect") } }
        fixture.controller.forget(liveSettings); runCurrent()
        assertEquals(2, fixture.links.pcApps.values.sumOf { it.calls.size })
        assertNull(fixture.credentials.pcApp)
        assertEquals("Forgot GAMING-PC here. It couldn't be reached, so remove this handheld in PocketHub PC too.", fixture.notices.toast.value?.text)
    }

    @Test fun testChecksThePairingNotJustThatThePcAnswers() = runTest {
        val fixture = Fixture(this, pairing)
        fixture.links.pcApps[PlayLocation.HOME] = FakePcApp("home").apply { failure = ConnectException("Failed to connect") }
        fixture.links.pcApps[PlayLocation.REMOTE] = FakePcApp("remote").apply { status = { PocketHubPcStatus.parse("""{"pcName":"GAMING-PC"}""") } }
        fixture.controller.test(liveSettings); runCurrent()
        assertEquals("Home: no answer · Remote: paired with GAMING-PC", fixture.notices.toast.value?.text)

        val unpaired = Fixture(this)
        unpaired.controller.test(liveSettings); runCurrent()
        assertEquals("Home: answers, not paired · Remote: answers, not paired", unpaired.notices.toast.value?.text)
        assertTrue(unpaired.links.pcApps.values.none { "status" in it.calls })
    }

    @Test fun testEndsAPairingThePcRemoved() = runTest {
        val fixture = Fixture(this, pairing)
        PlayLocation.entries.forEach { location ->
            fixture.links.pcApps[location] = FakePcApp(location.name).apply { status = { throw PocketHubPc.Unpaired() } }
        }
        fixture.controller.test(liveSettings); runCurrent()
        assertNull(fixture.access.pairedPc.value); assertNull(fixture.credentials.pcApp)
        assertEquals(PocketHubPc.Unpaired().message, fixture.notices.message.value)
        assertEquals(1, fixture.changes)
    }

    @Test fun revokeClearsThePairingOnce() = runTest {
        val revoked = Fixture(this, pairing)
        revoked.access.revoked()
        assertNull(revoked.credentials.pcApp)
        assertEquals(PocketHubPc.Unpaired().message, revoked.notices.message.value)
        revoked.notices.dismissMessage()
        revoked.access.revoked() // once only
        assertNull(revoked.notices.message.value)
    }

    @Test fun routesAreTheOneInUseThenTheOther() {
        val home = liveSettings.activeProfile(PlayLocation.HOME)
        assertEquals(listOf(PlayLocation.HOME, PlayLocation.REMOTE), PocketHubPcController.routes(home, liveSettings).map { it.location })
        val remoteOnly = liveSettings.copy(homeReadinessUrl = "")
        assertEquals(listOf(PlayLocation.REMOTE), PocketHubPcController.routes(remoteOnly.activeProfile(PlayLocation.HOME), remoteOnly).map { it.location })
    }
}
