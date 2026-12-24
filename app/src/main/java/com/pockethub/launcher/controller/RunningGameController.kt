package com.pockethub.launcher.controller

import com.pockethub.core.PcAppReport
import com.pockethub.core.PcStatus
import com.pockethub.core.catching
import com.pockethub.launcher.data.ApolloApp
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcAppEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * A game Apollo is running on the PC right now. [paused]: it runs but nobody is streaming it (PocketHub PC knows).
 * [responding] is false while Windows shows the game as "Not responding" (PocketHub PC knows that too).
 */
data class RunningApp(val appId: Int, val appUuid: String?, val name: String, val paused: Boolean = false, val responding: Boolean = true)

/** True when streaming the app [uuid] or [name] would close this game. A plain Desktop session holds no game to lose. */
fun RunningApp.blocks(uuid: String?, name: String): Boolean {
    if (this.name.equals("Desktop", ignoreCase = true)) return false
    return if (!appUuid.isNullOrBlank() && !uuid.isNullOrBlank()) !appUuid.equals(uuid, ignoreCase = true) else !this.name.equals(name, ignoreCase = true)
}

private fun RunningApp.sameGame(other: RunningApp) =
    if (appUuid != null && other.appUuid != null) appUuid.equals(other.appUuid, ignoreCase = true) else name == other.name

/** The game the PocketHub PC app reports, active or paused; null when none. Its Apollo app id isn't known (0). */
fun PcAppReport.running(): RunningApp? =
    if (gameUuid == null && gameName == null) null
    else RunningApp(0, gameUuid, gameName ?: "A game", paused = !streamActive, responding = gameResponding != false)

/**
 * The paired PC as the built-in stream client sees it. [com.pockethub.launcher.stream.BuiltInStream] is the real one.
 * None of these start pairing: Apollo only answers them for a client it already knows.
 */
interface PcHost {
    /** What the PC is running, or null when nothing is or the PC isn't paired yet. */
    suspend fun running(profile: HubSettings): RunningApp?
    /** Closes whatever the PC is running. */
    suspend fun quitRunning(profile: HubSettings): Boolean
    /** Apollo's app list, with box art for the apps [wantArt] picks by UUID and name; null when not paired yet. */
    suspend fun library(profile: HubSettings, wantArt: (uuid: String?, name: String) -> Boolean): List<ApolloApp>?
    /** Forgets Apollo's answers kept for an instant start. */
    fun dropWarm()
}

/**
 * Home's "Running on your PC" card, with Resume and Quit. When paired with the PocketHub PC app, the game comes from
 * its status (which also knows a paused game); otherwise from asking Apollo. Apollo is still asked either way, since
 * that keeps an instant Play warm.
 */
class RunningGameController(
    private val scope: CoroutineScope,
    private val host: PcHost,
    private val notices: UserNotices,
    private val route: ActiveRoute,
    private val settings: StateFlow<HubSettings>,
    private val status: StateFlow<PcStatus>,
    private val actions: PcGameActions? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val mutable = MutableStateFlow<RunningApp?>(null)
    val state: StateFlow<RunningApp?> = mutable.asStateFlow()
    private var job: Job? = null
    /** The game just closed from here; the PC app may report it for a few more seconds. */
    private var closed: RunningApp? = null

    /** Asks the paired PC what it is running. Quiet: a failed check keeps the last answer. */
    fun refresh() {
        val config = settings.value
        val now = status.value
        if (!now.streamReady) { mutable.value = null; return }
        if (config.demo) return
        now.pcApp?.let { fromPcApp(it) }
        if (job?.isActive == true) return
        val profile = route.profile(config)
        job = scope.launch { catching { host.running(profile) }.onSuccess { if (status.value.pcApp == null) mutable.value = it } }
    }

    private fun fromPcApp(report: PcAppReport) {
        val game = report.running()
        if (game == null || closed?.let { !it.sameGame(game) } == true) closed = null
        mutable.value = game.takeIf { closed == null }
    }

    /** The PocketHub PC app pushed a stream change: show it now rather than at the next status check. */
    fun pushed(event: PcAppEvent.Stream) {
        val now = status.value
        if (!now.streamReady || settings.value.demo) return
        fromPcApp(PcAppReport(now.pcApp?.pcName ?: "Your PC", event.gameUuid, event.gameName, event.active, now.pcApp?.sleepAt))
    }

    /** Closes the game running on the PC. The first press only asks for a second one, since unsaved progress is lost. */
    fun quit() {
        val running = mutable.value ?: return
        if (!confirmed(Closing.QUIT, running, "Press X again to close ${running.name} on your PC. Unsaved progress is lost.")) return
        val profile = route.profile(settings.value)
        scope.launch {
            catching { host.quitRunning(profile) }
                .onSuccess { mutable.value = null; closed = running.copy(appId = 0, paused = false); notices.inform("Closed ${running.name} on your PC") }
                .onFailure { notices.fail(it, "Couldn't close ${running.name} on your PC") }
        }
    }

    private enum class Closing { QUIT, FORCE }
    /** What was first pressed, for which game and when; the same press again within [CONFIRM_MS] goes ahead. */
    private var armed: Triple<Closing, RunningApp, Long>? = null

    private fun confirmed(what: Closing, running: RunningApp, ask: String): Boolean {
        val now = clock()
        val second = armed?.let { (kind, game, at) -> kind == what && game.sameGame(running) && now - at <= CONFIRM_MS } == true
        armed = if (second) null else Triple(what, running, now)
        if (!second) notices.inform(ask)
        return second
    }

    /**
     * Force closes a frozen game through PocketHub PC: it ends the game's process and closes it in Apollo. The first
     * press only asks for a second one, since unsaved progress is lost.
     */
    fun forceClose() {
        val running = mutable.value ?: return
        val actions = actions ?: return
        if (!confirmed(Closing.FORCE, running, "Press Y again to force close ${running.name}. Unsaved progress is lost.")) return
        val config = settings.value
        val profile = route.profile(config)
        notices.inform("Force closing ${running.name}…")
        scope.launch {
            catching { actions.forceClose(config, profile, running.name) }
                .onSuccess { mutable.value = null; closed = running.copy(appId = 0, paused = false); notices.inform(it) }
                .onFailure { notices.fail(it, "Couldn't force close ${running.name}") }
        }
    }

    /** The PC went to sleep: nothing runs there any more, and Apollo's kept answers are stale. */
    fun clear() {
        mutable.value = null
        host.dropWarm()
    }

    /**
     * While [watching] (Home can see a ready PC), checks what the PC runs every 15 s. [onWatching] runs each time
     * watching starts, to warm what an instant start needs; Apollo's kept answers are dropped when it stops.
     */
    fun watch(watching: Flow<Boolean>, onWatching: () -> Unit): Job = scope.launch {
        // The PC app's report arrives with every status check: show its game at once, not at the next 15 s check.
        launch { status.collect { now -> if (now.streamReady && !settings.value.demo) now.pcApp?.let { fromPcApp(it) } } }
        watching.distinctUntilChanged().collectLatest { active ->
            if (!status.value.streamReady) mutable.value = null
            if (!active) host.dropWarm() else onWatching()
            while (active) {
                refresh()
                delay(POLL_MS)
            }
        }
    }

    private companion object {
        const val POLL_MS = 15_000L
        const val CONFIRM_MS = 4_000L
    }
}
