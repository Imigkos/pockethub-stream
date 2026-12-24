package com.pockethub.launcher.controller

import com.pockethub.core.ArtEntry
import com.pockethub.core.DemoEnvironment
import com.pockethub.core.DemoScenario
import com.pockethub.core.Probe
import com.pockethub.core.WakeCoordinator
import com.pockethub.core.WakeEnvironment
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import com.pockethub.core.WakeTiming
import com.pockethub.core.catching
import com.pockethub.launcher.LaunchCard
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcGame
import com.pockethub.launcher.data.PcLibrary
import com.pockethub.launcher.platform.NetworkState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File

/** Opens the stream screen for [entry] once the PC is ready, and says what happened. The built-in stream is the real one. */
fun interface StreamOpener {
    suspend fun open(profile: HubSettings, config: HubSettings, entry: ArtEntry, card: LaunchCard?, progress: (String) -> Unit): String
}

/**
 * Wake & Play: checks Apollo, wakes the PC once if needed, waits for it, then opens the stream over the launch screen.
 * The route (home or remote) is picked once per attempt and kept for the whole attempt.
 */
class LaunchController(
    private val wake: WakeCoordinator,
    private val notices: UserNotices,
    private val links: PcLinks,
    private val route: ActiveRoute,
    private val settings: StateFlow<HubSettings>,
    private val game: StateFlow<ArtEntry?>,
    private val network: StateFlow<NetworkState>,
    private val opener: StreamOpener,
) {
    private val mutableLaunching = MutableStateFlow<LaunchCard?>(null)
    /** What the launch screen shows for the current attempt. */
    val launching: StateFlow<LaunchCard?> = mutableLaunching.asStateFlow()
    private data class Attempt(val play: Boolean, val target: ArtEntry?, val card: LaunchCard?)
    private var last = Attempt(true, null, null)
    private var handedOff: LaunchCard? = null

    /**
     * Wakes the PC and, when [play], streams [target] (the imported launcher's game when null) under [card].
     * Nothing starts while an attempt is running.
     */
    fun play(play: Boolean = true, target: ArtEntry? = null, card: LaunchCard? = null) {
        if (wake.state.value.busy) return
        val config = settings.value
        last = Attempt(play, target, card)
        mutableLaunching.value = if (play) card ?: LaunchCard(target?.title ?: game.value?.title ?: if (config.demo) "Demo game" else "your PC game") else null
        // A short beat on LAUNCHING lets the launch screen fade in before the stream opens over it.
        val handoff = if (config.reducedMotion) 0L else HANDOFF_MS
        if (config.demo) {
            val title = target?.title ?: game.value?.title ?: "your PC game"
            val demoLaunch: suspend ((String) -> Unit) -> String = { "Demo complete · would launch $title. No real request was sent." }
            wake.start(DemoEnvironment(config.scenario), WakeTiming(if (config.scenario == DemoScenario.TIMEOUT) 6_000 else 12_000, 1_000, handoff),
                if (play) demoLaunch else null)
            return
        }
        catching { startLive(config, play, target, handoff) }.onFailure { notices.fail(it, "Couldn't start") }
    }

    /** True while the launch screen covers PocketHub. */
    val covering: Boolean get() = covers(wake.state.value, mutableLaunching.value, settings.value.demo)

    /** Runs the last attempt again, with the settings as they are now. */
    fun retry() = play(last.play, last.target, last.card)

    /** The card of a stream that opened since the last call, once: Home greets you back from it. */
    fun takeHandoff(): LaunchCard? = handedOff.also { handedOff = null }

    private fun startLive(config: HubSettings, play: Boolean, target: ArtEntry?, handoff: Long) {
        config.validate()
        if (play) check(target != null || game.value != null) { NO_LAUNCHER }
        check(network.value.online) { Offline.ACTION }
        val hostUuid = game.value?.hostUuid
        val resolve = links.route(config, hostUuid)
        var streamProfile = config.activeProfile()
        val environment = object : WakeEnvironment {
            private var chosen: WakeEnvironment? = null
            override suspend fun probe(): Probe {
                val current = chosen ?: run {
                    val location = resolve()
                    route.set(location)
                    val active = config.activeProfile(location)
                    streamProfile = active
                    links.environment(active, hostUuid).also { chosen = it }
                }
                return current.probe()
            }
            override suspend fun wake() { checkNotNull(chosen) { "No connection route was selected" }.wake() }
        }
        val card = mutableLaunching.value
        val launch: suspend ((String) -> Unit) -> String = { progress ->
            opener.open(streamProfile, config, target ?: checkNotNull(game.value) { NO_LAUNCHER }, card, progress).also { handedOff = card }
        }
        wake.start(environment, WakeTiming(config.timeoutSeconds * 1_000L, config.pollSeconds * 1_000L, handoff), if (play) launch else null)
    }

    companion object {
        /** How long LAUNCHING stays on screen before the stream opens, so the launch screen can fade in first. */
        const val HANDOFF_MS = 450L
        private const val NO_LAUNCHER = "Import your .art launcher in Settings > Advanced first"

        /**
         * Whether the launch screen is up: from pressing Play, through waking the PC, until the stream has opened over it.
         * A plain wake has no [card] and keeps to the strip on Home, as does an attempt that failed or was cancelled.
         */
        fun covers(state: WakeState, card: LaunchCard?, demo: Boolean): Boolean =
            card != null && (state.busy || state.phase == WakePhase.READY || (state.phase == WakePhase.HANDED_OFF && !demo))

        /** What to stream for one game from Apollo's list, and the launch screen for it. */
        fun target(game: PcGame, host: ArtEntry?, demo: Boolean, image: (String?) -> File?): Pair<ArtEntry, LaunchCard> {
            // The stream finds the game on the PC by Apollo's app UUID, or by name for Desktop and apps without one.
            val entry = if (demo && host == null) ArtEntry(null, "Demo PC", null, null, game.name)
                else ArtEntry(host?.hostUuid, host?.hostName, if (game.desktop) null else game.apolloUuid, null, if (game.desktop) "Desktop" else game.name)
            return entry to LaunchCard(game.name, if (game.desktop) null else image(game.cover), game.desktop)
        }

        /** What to stream to resume the game the PC is running, named and pictured from the saved list when it is there. */
        fun resume(running: RunningApp, host: ArtEntry?, library: PcLibrary?, image: (String?) -> File?): Pair<ArtEntry, LaunchCard> {
            val desktop = running.name.equals("Desktop", ignoreCase = true)
            val known = library?.games.orEmpty().firstOrNull { running.appUuid != null && it.apolloUuid.equals(running.appUuid, ignoreCase = true) }
            val entry = ArtEntry(host?.hostUuid, host?.hostName, running.appUuid, null, running.name)
            return entry to LaunchCard(known?.name ?: running.name, if (desktop || known == null) null else image(known.cover), desktop)
        }
    }
}
