package com.pockethub.launcher.controller

import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.Probe
import com.pockethub.core.WakeEnvironment
import com.pockethub.launcher.data.ApolloApp
import com.pockethub.launcher.data.Credentials
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcAppEvent
import com.pockethub.launcher.data.PcAppPairing
import com.pockethub.launcher.data.PcKillResult
import com.pockethub.launcher.data.PocketHubPcLink
import com.pockethub.launcher.data.PocketHubPcStatus
import com.pockethub.launcher.data.PlayLocation
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.awaitCancellation

/** A live (not demo) setup with both play locations saved. */
val liveSettings = HubSettings(demo = false, readinessUrl = "http://100.83.184.83:47989/serverinfo", upsnapUrl = "http://100.96.25.125:8091",
    homeReadinessUrl = "http://192.168.1.100:47989/serverinfo", homeUpsnapUrl = "http://192.168.1.104:8091", deviceId = "apollo1")

class FakeCredentials(private val upsnap: Map<String, String> = emptyMap(), private val bridge: String = "", private val update: String = "",
    var pcApp: PcAppPairing? = null) : Credentials {
    override fun upSnapToken(baseUrl: String): String = upsnap[baseUrl].orEmpty()
    override fun bridgeToken(): String = bridge
    override fun updateToken(): String = update
    override fun pocketHubPc(): PcAppPairing? = pcApp
    override fun savePocketHubPc(pairing: PcAppPairing?) { pcApp = pairing }
}

/** The PocketHub PC app on one route. [failure] fails every call; [pairing] answers a pair request. */
class FakePcApp(val url: String) : PocketHubPcLink {
    var failure: Exception? = null
    var pairing = PcAppPairing("f".repeat(64), "GAMING-PC")
    val calls = mutableListOf<String>()
    override suspend fun health(): Boolean { calls += "health"; failure?.let { throw it }; return true }
    override suspend fun pair(code: String, deviceName: String): PcAppPairing { calls += "pair $code"; failure?.let { throw it }; return pairing }
    /** Answers to status, one per call; the last one repeats. Empty: [status] answers instead. */
    val statuses = ArrayDeque<Result<PocketHubPcStatus>>()
    /** Answers a status request when [statuses] is empty; null throws. */
    var status: (() -> PocketHubPcStatus)? = null
    var alreadyRunning = false
    var killed = PcKillResult("Hades")
    var launchFailure: Exception? = null
    var killFailure: Exception? = null
    val launches = mutableListOf<com.pockethub.launcher.data.PcLaunchRequest>()
    override suspend fun status(token: String): PocketHubPcStatus {
        calls += "status"
        failure?.let { throw it }
        if (statuses.isNotEmpty()) return (if (statuses.size > 1) statuses.removeFirst() else statuses.first()).getOrThrow()
        return status?.invoke() ?: throw UnsupportedOperationException()
    }
    override suspend fun sleep(token: String) { calls += "sleep $token"; failure?.let { throw it } }
    override suspend fun launch(token: String, request: com.pockethub.launcher.data.PcLaunchRequest): Boolean {
        calls += "launch ${request.uuid}"; launches += request; (failure ?: launchFailure)?.let { throw it }; return alreadyRunning
    }
    /** What each events connection sends before it stays open; [eventsEnd] drops the line instead. */
    val events = mutableListOf<PcAppEvent>()
    var eventsEnd: Exception? = null
    var listening = 0
    override suspend fun events(token: String, onEvent: suspend (PcAppEvent) -> Unit) {
        calls += "events"; failure?.let { throw it }
        listening++
        try { events.forEach { onEvent(it) }; eventsEnd?.let { throw it }; awaitCancellation() } finally { listening-- }
    }
    override suspend fun kill(token: String): PcKillResult { calls += "kill $token"; (failure ?: killFailure)?.let { throw it }; return killed }
    var sleepWasComing = true
    override suspend fun cancelSleep(token: String): Boolean { calls += "cancel-sleep $token"; failure?.let { throw it }; return sleepWasComing }
    override suspend fun unpair(token: String) { calls += "unpair $token"; failure?.let { throw it } }
}

/** Apollo on one route: answers [ready], and becomes ready once woken when [wakes] is true. */
class FakeEnvironment(var ready: Boolean = false, private val wakes: Boolean = true) : WakeEnvironment {
    var probes = 0
    var wakeRequests = 0
    override suspend fun probe(): Probe { probes++; return Probe(ready, if (ready) "Apollo answered" else "No answer") }
    override suspend fun wake() { wakeRequests++; if (wakes) ready = true }
}

/** The network as the controllers see it, without a PC: a chosen route, an Apollo per route and a status per route. */
class FakeLinks(var location: PlayLocation = PlayLocation.REMOTE) : PcLinks {
    var routeChecks = 0
    var routeFailure: Exception? = null
    val environments = mutableMapOf<PlayLocation, FakeEnvironment>()
    val statuses = mutableMapOf<PlayLocation, PcStatus>()
    val statusReads = mutableListOf<PlayLocation>()
    val activeProfiles = mutableListOf<HubSettings>()

    override fun route(config: HubSettings, hostUuid: String?): suspend () -> PlayLocation = {
        routeChecks++
        routeFailure?.let { throw it }
        location
    }
    override fun environment(active: HubSettings, hostUuid: String?): WakeEnvironment {
        activeProfiles += active
        return environments.getOrPut(active.location) { FakeEnvironment() }
    }
    /** The PC app by route; each answers until given a failure. */
    val pcApps = mutableMapOf<PlayLocation, FakePcApp>()
    override fun pcApp(active: HubSettings): PocketHubPcLink = pcApps.getOrPut(active.location) { FakePcApp(active.pcAppUrl()) }
    override fun status(active: HubSettings, hostUuid: String?): suspend () -> PcStatus = {
        statusReads += active.location
        statuses[active.location] ?: PcStatus(PcPower.OFF, detail = "Off or asleep · reported by UpSnap")
    }
}

/** Apollo's answers to a paired client. [gate], when set, holds every call until it completes. */
class FakeHost : PcHost {
    var runningApp: RunningApp? = null
    var apps: List<ApolloApp>? = emptyList()
    var failure: Exception? = null
    var gate: CompletableDeferred<Unit>? = null
    var runningChecks = 0
    var libraryReads = 0
    var quits = 0
    var warmDrops = 0
    val artFetched = mutableListOf<String>()

    override suspend fun running(profile: HubSettings): RunningApp? {
        runningChecks++
        gate?.await()
        failure?.let { throw it }
        return runningApp
    }
    override suspend fun quitRunning(profile: HubSettings): Boolean {
        gate?.await()
        failure?.let { throw it }
        quits++
        runningApp = null
        return true
    }
    override suspend fun library(profile: HubSettings, wantArt: (uuid: String?, name: String) -> Boolean): List<ApolloApp>? {
        libraryReads++
        gate?.await()
        failure?.let { throw it }
        return apps?.map { app ->
            if (wantArt(app.uuid, app.name)) { artFetched += app.name; app.copy(art = "art:${app.name}".toByteArray()) } else app.copy(art = null)
        }
    }
    override fun dropWarm() { warmDrops++ }
}
