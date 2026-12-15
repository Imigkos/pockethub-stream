package com.pockethub.launcher.controller

import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.PcStatusMonitor
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.pcStatusSettings
import com.pockethub.launcher.data.statusInput
import com.pockethub.launcher.platform.NetworkState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Home's PC status line. Polls only while a screen that shows it is open, follows the route (home or remote) each
 * check finds, and sends nothing while the handheld is offline. Read-only: it never wakes the PC.
 */
class PcStatusController(
    private val scope: CoroutineScope,
    private val links: PcLinks,
    private val route: ActiveRoute,
    /** True while paired with the PocketHub PC app, whose status is cheap: steady checks then run every 15 s, not 30. */
    private val pcAppPaired: () -> Boolean = { false },
    private val wakeBusy: () -> Boolean,
) {
    private val monitor = PcStatusMonitor(scope)
    val state: StateFlow<PcStatus> = monitor.state
    private var lastInputs: Any? = null
    private var lastOnline: Boolean? = null

    /** What one status run depends on. */
    private data class Inputs(val config: HubSettings, val hostUuid: String?, val visible: Boolean, val network: NetworkState)

    /**
     * Restarts the checks whenever their inputs change. [visible] is false while PocketHub is in the background or no
     * screen shows the status; each [refresh] value re-checks at once (after a sign-in or a return to PocketHub).
     */
    fun watch(settings: Flow<HubSettings>, hostUuid: Flow<String?>, visible: Flow<Boolean>, refresh: Flow<Int>, network: Flow<NetworkState>): Job =
        scope.launch {
            combine(settings.pcStatusSettings(), hostUuid.distinctUntilChanged(), visible, refresh, network) { config, host, shown, _, net ->
                Inputs(config, host, shown, net)
            }.collect { restart(it) }
        }

    fun stop() = monitor.stop()

    private fun restart(inputs: Inputs) {
        val config = inputs.config
        // Returning to PocketHub re-checks without flashing "Checking"; new connection inputs or a network that came
        // or went clear the status first.
        val key = config.statusInput() to inputs.hostUuid
        val keep = key == lastInputs && inputs.network.online == lastOnline
        lastInputs = key
        lastOnline = inputs.network.online
        when {
            !inputs.visible -> monitor.stop()
            config.demo -> {
                route.set(null)
                monitor.start(keepLast = keep) { DEMO }
            }
            !inputs.network.online -> {
                route.set(null)
                monitor.start(keepLast = keep) { Offline.STATUS }
            }
            else -> {
                if (!keep) route.set(null)
                val resolve = links.route(config, inputs.hostUuid)
                val sources = PlayLocation.entries.associateWith { target -> links.status(config.activeProfile(target), inputs.hostUuid) }
                monitor.start(keepLast = keep, stableIntervalMs = if (pcAppPaired()) PAIRED_STABLE_MS else STABLE_MS) {
                    // A running wake keeps the route it chose; otherwise every check may switch home and remote.
                    val target = if (wakeBusy()) route.location.value ?: resolve() else resolve()
                    if (!wakeBusy() || route.location.value == null) route.set(target)
                    sources.getValue(route.location.value ?: target)()
                }
            }
        }
    }

    private companion object {
        val DEMO = PcStatus(PcPower.DEMO, detail = "Demo · no live PC checks")
        const val STABLE_MS = 30_000L
        const val PAIRED_STABLE_MS = 15_000L
    }
}
