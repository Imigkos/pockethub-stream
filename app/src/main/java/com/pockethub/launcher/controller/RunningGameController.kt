package com.pockethub.launcher.controller

import com.pockethub.core.PcStatus
import com.pockethub.core.catching
import com.pockethub.launcher.data.ApolloApp
import com.pockethub.launcher.data.HubSettings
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

/** A game Apollo is running on the PC right now. */
data class RunningApp(val appId: Int, val appUuid: String?, val name: String)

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

/** Home's "Running on your PC" card: what Apollo is running, with Resume and Quit. */
class RunningGameController(
    private val scope: CoroutineScope,
    private val host: PcHost,
    private val notices: UserNotices,
    private val route: ActiveRoute,
    private val settings: StateFlow<HubSettings>,
    private val status: StateFlow<PcStatus>,
) {
    private val mutable = MutableStateFlow<RunningApp?>(null)
    val state: StateFlow<RunningApp?> = mutable.asStateFlow()
    private var job: Job? = null

    /** Asks the paired PC what it is running. Quiet: a failed check keeps the last answer. */
    fun refresh() {
        val config = settings.value
        if (!status.value.streamReady) { mutable.value = null; return }
        if (config.demo || job?.isActive == true) return
        val profile = route.profile(config)
        job = scope.launch { catching { host.running(profile) }.onSuccess { mutable.value = it } }
    }

    /** Closes the game running on the PC. */
    fun quit() {
        val running = mutable.value ?: return
        val profile = route.profile(settings.value)
        scope.launch {
            catching { host.quitRunning(profile) }
                .onSuccess { mutable.value = null; notices.inform("Closed ${running.name} on your PC") }
                .onFailure { notices.fail(it, "Couldn't close ${running.name} on your PC") }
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
    }
}
