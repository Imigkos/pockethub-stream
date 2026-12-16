@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.core.ArtEntry
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcAppPairing
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.UpSnapApi
import com.pockethub.launcher.platform.NetworkState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.net.ConnectException
import kotlin.test.*

class PcPowerControllerTest {
    private val remoteUpSnap = liveSettings.upsnapUrl
    private val homeUpSnap = liveSettings.homeUpsnapUrl

    private class Fixture(scope: TestScope, config: HubSettings = liveSettings, tokens: Map<String, String> = emptyMap(), val busy: Boolean = false,
        pairing: PcAppPairing? = null) {
        val notices = UserNotices()
        val credentials = FakeCredentials(tokens, pcApp = pairing)
        val access = PcAppAccess(credentials, notices)
        val links = FakeLinks()
        val route = ActiveRoute()
        val settings = MutableStateFlow(config)
        val network = MutableStateFlow(NetworkState())
        val sleeps = mutableListOf<Triple<String, String, String>>()
        val failures = mutableMapOf<String, Exception>()
        var asleep = 0
        val controller = PcPowerController(scope.backgroundScope, notices, credentials, links, route, settings,
            MutableStateFlow<ArtEntry?>(null), network, wakeBusy = { busy }, pcApp = access,
            sleeper = { url, token, device -> sleeps += Triple(url, token, device); failures[url]?.let { throw it } })
    }

    @Test fun sleepTriesTheActiveRoutesUpSnapFirstThenTheOthersOnce() {
        val home = liveSettings.activeProfile(PlayLocation.HOME)
        assertEquals(listOf(homeUpSnap, remoteUpSnap), PcPowerController.sleepRoutes(home, liveSettings))
        assertEquals(listOf(remoteUpSnap, homeUpSnap), PcPowerController.sleepRoutes(liveSettings.activeProfile(PlayLocation.REMOTE), liveSettings))
        val sameTwice = liveSettings.copy(homeUpsnapUrl = "$remoteUpSnap/")
        assertEquals(listOf(remoteUpSnap), PcPowerController.sleepRoutes(sameTwice.activeProfile(PlayLocation.REMOTE), sameTwice))
        val remoteOnly = liveSettings.copy(homeUpsnapUrl = "")
        assertEquals(listOf(remoteUpSnap), PcPowerController.sleepRoutes(remoteOnly.activeProfile(PlayLocation.HOME), remoteOnly))
    }

    @Test fun aRouteWithoutASignInIsSkippedAndAnUnreachableOneFallsThrough() = runTest {
        val fixture = Fixture(this, tokens = mapOf(homeUpSnap to "home-token", remoteUpSnap to "remote-token"))
        fixture.failures[homeUpSnap] = ConnectException("Failed to connect")
        fixture.controller.sleepThrough(listOf("http://192.168.1.50:8091", homeUpSnap, remoteUpSnap), "apollo1")
        assertEquals(listOf(Triple(homeUpSnap, "home-token", "apollo1"), Triple(remoteUpSnap, "remote-token", "apollo1")), fixture.sleeps)
    }

    @Test fun aRefusalFromSleepOnLanStopsAtOnce() = runTest {
        val fixture = Fixture(this, tokens = mapOf(homeUpSnap to "home-token", remoteUpSnap to "remote-token"))
        fixture.failures[homeUpSnap] = UpSnapApi.Refused("Sleep-On-LAN on your PC didn't answer UpSnap")
        assertFailsWith<UpSnapApi.Refused> { fixture.controller.sleepThrough(listOf(homeUpSnap, remoteUpSnap), "apollo1") }
        assertEquals(1, fixture.sleeps.size)
    }

    @Test fun withoutAnySignInSleepAsksForOneAndWhenEveryRouteFailsTheLastReasonIsShown() = runTest {
        val fixture = Fixture(this, tokens = mapOf(remoteUpSnap to "remote-token"))
        assertEquals("Sign in to UpSnap in Settings first", assertFailsWith<IllegalStateException> { fixture.controller.sleepThrough(listOf(homeUpSnap), "apollo1") }.message)
        fixture.failures[remoteUpSnap] = IOException("UpSnap sign-in expired. Sign in again in Settings.")
        assertEquals("UpSnap sign-in expired. Sign in again in Settings.", assertFailsWith<IOException> { fixture.controller.sleepThrough(listOf(homeUpSnap, remoteUpSnap), "apollo1") }.message)
    }

    @Test fun sleepUsesTheRouteInUseAndClearsWhatRanOnThePc() = runTest {
        val fixture = Fixture(this, tokens = mapOf(homeUpSnap to "home-token", remoteUpSnap to "remote-token"))
        fixture.route.set(PlayLocation.HOME)
        fixture.controller.sleep { fixture.asleep++ }
        runCurrent()
        assertEquals(homeUpSnap, fixture.sleeps.single().first)
        assertEquals(1, fixture.asleep)
        assertEquals("Putting your PC to sleep", fixture.notices.toast.value?.text)
        assertNull(fixture.notices.message.value)
    }

    @Test fun aFailedSleepSaysWhyAndKeepsTheRunningGame() = runTest {
        val fixture = Fixture(this, tokens = mapOf(remoteUpSnap to "remote-token"))
        fixture.failures[remoteUpSnap] = ConnectException("Failed to connect to /100.96.25.125:8091")
        fixture.controller.sleep { fixture.asleep++ }
        runCurrent()
        assertEquals(0, fixture.asleep)
        assertEquals("Couldn't put your PC to sleep: the server didn't answer. Check Wi-Fi or Tailscale, and that the server is running.", fixture.notices.message.value)
    }

    @Test fun demoAndOfflineSendNothing() = runTest {
        val demo = Fixture(this, config = HubSettings(demo = true), tokens = mapOf(remoteUpSnap to "t"))
        demo.controller.sleep { demo.asleep++ }; demo.controller.wake(); runCurrent()
        assertEquals("Demo · would wake your PC. Nothing was sent.", demo.notices.toast.value?.text)
        assertTrue(demo.sleeps.isEmpty()); assertEquals(0, demo.links.routeChecks)

        val offline = Fixture(this, tokens = mapOf(remoteUpSnap to "t"))
        offline.network.value = NetworkState(online = false)
        offline.controller.sleep { offline.asleep++ }; runCurrent()
        assertEquals(Offline.ACTION, offline.notices.message.value)
        offline.notices.dismissMessage()
        offline.controller.wake(); runCurrent()
        assertEquals(Offline.ACTION, offline.notices.message.value)
        assertTrue(offline.sleeps.isEmpty()); assertEquals(0, offline.links.routeChecks)
    }

    @Test fun wakeSendsOneRequestOnTheRouteItFinds() = runTest {
        val fixture = Fixture(this)
        fixture.links.location = PlayLocation.HOME
        fixture.controller.wake(); runCurrent()
        assertEquals(PlayLocation.HOME, fixture.route.location.value)
        assertEquals(liveSettings.homeReadinessUrl, fixture.links.activeProfiles.single().readinessUrl)
        assertEquals(1, fixture.links.environments.getValue(PlayLocation.HOME).wakeRequests)
        assertEquals("Wake sent to your PC", fixture.notices.toast.value?.text)
    }

    @Test fun wakeDuringWakeAndPlayIsIgnoredAndBadSettingsAreExplained() = runTest {
        val busy = Fixture(this, busy = true)
        busy.controller.wake(); runCurrent()
        assertEquals(0, busy.links.routeChecks)

        val invalid = Fixture(this, config = liveSettings.copy(timeoutSeconds = 1))
        invalid.controller.wake(); runCurrent()
        assertEquals("Timeout must be 5–300 seconds", invalid.notices.message.value)
        assertEquals(0, invalid.links.routeChecks)

        val unreachable = Fixture(this)
        unreachable.links.routeFailure = java.net.UnknownHostException("hserver")
        unreachable.controller.wake(); runCurrent()
        assertEquals("Couldn't wake your PC: the server's address couldn't be found. Check Wi-Fi or Tailscale.", unreachable.notices.message.value)
    }

    private val paired = PcAppPairing("f".repeat(64), "GAMING-PC")

    @Test fun pairedSleepGoesThroughThePcAppOnTheRouteInUseFirst() = runTest {
        val fixture = Fixture(this, tokens = mapOf(remoteUpSnap to "remote-token"), pairing = paired)
        fixture.route.set(PlayLocation.HOME)
        fixture.controller.sleep { fixture.asleep++ }; runCurrent()
        assertEquals(listOf("sleep ${paired.token}"), fixture.links.pcApps.getValue(PlayLocation.HOME).calls)
        assertNull(fixture.links.pcApps[PlayLocation.REMOTE])
        assertTrue(fixture.sleeps.isEmpty())
        assertEquals(1, fixture.asleep)
        assertEquals("Putting your PC to sleep", fixture.notices.toast.value?.text)
    }

    @Test fun anUnreachablePcAppTriesTheOtherRouteThenUpSnap() = runTest {
        val fixture = Fixture(this, tokens = mapOf(remoteUpSnap to "remote-token"), pairing = paired)
        fixture.route.set(PlayLocation.HOME)
        for (target in PlayLocation.entries) fixture.links.pcApps[target] = FakePcApp(target.name).apply { failure = ConnectException("Failed to connect") }
        fixture.controller.sleep { fixture.asleep++ }; runCurrent()
        assertEquals(1, fixture.links.pcApps.getValue(PlayLocation.HOME).calls.size)
        assertEquals(1, fixture.links.pcApps.getValue(PlayLocation.REMOTE).calls.size)
        assertEquals(remoteUpSnap, fixture.sleeps.single().first)
        assertEquals(1, fixture.asleep)
    }

    @Test fun aPcThatForgotThisHandheldUnpairsItAndFallsBackToUpSnap() = runTest {
        val fixture = Fixture(this, tokens = mapOf(remoteUpSnap to "remote-token"), pairing = paired)
        fixture.links.pcApps[PlayLocation.REMOTE] = FakePcApp("remote").apply { failure = PocketHubPc.Unpaired() }
        fixture.controller.sleep { fixture.asleep++ }; runCurrent()
        assertNull(fixture.credentials.pcApp)
        assertNull(fixture.access.pairedPc.value)
        assertNull(fixture.links.pcApps[PlayLocation.HOME]) // same token: the other route isn't asked
        assertEquals(remoteUpSnap, fixture.sleeps.single().first)
        assertEquals(PocketHubPc.Unpaired().message, fixture.notices.message.value)
    }

    @Test fun withoutUpSnapThePcAppsOwnFailureIsShown() = runTest {
        val fixture = Fixture(this, pairing = paired)
        for (target in PlayLocation.entries) fixture.links.pcApps[target] = FakePcApp(target.name).apply { failure = ConnectException("Failed to connect") }
        fixture.controller.sleep { fixture.asleep++ }; runCurrent()
        assertEquals(0, fixture.asleep)
        assertEquals("Couldn't put your PC to sleep: the server didn't answer. Check Wi-Fi or Tailscale, and that the server is running.", fixture.notices.message.value)
    }

    @Test fun stayAwakeAsksThePcAppOnTheActiveRouteThenRefreshes() = runTest {
        val fixture = Fixture(this, pairing = paired)
        fixture.route.set(PlayLocation.HOME)
        var refreshed = 0
        fixture.controller.stayAwake { refreshed++ }; runCurrent()
        assertEquals(listOf("cancel-sleep ${paired.token}"), fixture.links.pcApps.getValue(PlayLocation.HOME).calls)
        assertNull(fixture.links.pcApps[PlayLocation.REMOTE])
        assertEquals(1, refreshed)
        assertEquals("Your PC will stay awake until after your next stream", fixture.notices.toast.value?.text)
    }

    @Test fun stayAwakeTriesTheOtherRouteWhenTheFirstIsUnreachable() = runTest {
        val fixture = Fixture(this, pairing = paired)
        fixture.route.set(PlayLocation.HOME)
        fixture.links.pcApps[PlayLocation.HOME] = FakePcApp("home").apply { failure = ConnectException("Failed to connect") }
        fixture.links.pcApps[PlayLocation.REMOTE] = FakePcApp("remote").apply { sleepWasComing = false }
        var refreshed = 0
        fixture.controller.stayAwake { refreshed++ }; runCurrent()
        assertEquals(1, fixture.links.pcApps.getValue(PlayLocation.REMOTE).calls.size)
        assertEquals(1, refreshed)
        assertEquals("Your PC wasn't about to sleep", fixture.notices.toast.value?.text)
    }

    @Test fun stayAwakeNeedsThePcAppAndNeverFallsBackToUpSnap() = runTest {
        val fixture = Fixture(this, tokens = mapOf(remoteUpSnap to "remote-token"))
        var refreshed = 0
        fixture.controller.stayAwake { refreshed++ }; runCurrent()
        assertEquals(0, refreshed)
        assertTrue(fixture.sleeps.isEmpty())
        assertTrue(fixture.links.pcApps.isEmpty())
        assertEquals("Pair with PocketHub PC in Settings > Advanced first", fixture.notices.message.value)
    }

    @Test fun anOldPcAppSaysToUpdateIt() = runTest {
        val fixture = Fixture(this, pairing = paired)
        for (target in PlayLocation.entries) fixture.links.pcApps[target] = FakePcApp(target.name).apply { failure = PocketHubPc.TooOld() }
        fixture.controller.stayAwake { }; runCurrent()
        assertEquals(1, fixture.links.pcApps.values.sumOf { it.calls.size })
        assertTrue(fixture.notices.message.value.orEmpty().contains("Update PocketHub PC"))
    }
}
