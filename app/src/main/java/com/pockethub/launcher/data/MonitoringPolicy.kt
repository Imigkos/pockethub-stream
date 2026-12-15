package com.pockethub.launcher.data

import com.pockethub.core.ConnectionMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

internal data class StatusInput(val demo: Boolean, val remotePc: String, val homePc: String, val remoteUpSnap: String,
    val homeUpSnap: String, val device: String, val timeout: Int, val location: PlayLocation, val mode: ConnectionMode,
    val pcAppPort: Int = PocketHubPc.DEFAULT_PORT)

internal fun HubSettings.statusInput() = StatusInput(demo, readinessUrl, homeReadinessUrl, upsnapUrl, homeUpsnapUrl, deviceId,
    requestSeconds, location, connectionMode, pcAppPort)
internal fun Flow<HubSettings>.pcStatusSettings(): Flow<HubSettings> = distinctUntilChangedBy { it.statusInput() }

internal data class AutoUpdateInput(val url: String, val enabled: Boolean)
internal fun Flow<HubSettings>.autoUpdateSettings(): Flow<AutoUpdateInput> =
    map { AutoUpdateInput(com.pockethub.launcher.platform.ReleaseFeed.RELEASES_API, it.checkUpdatesOnStart && !it.demo) }.distinctUntilChanged()

/** Monotonic, per-source throttle. Only an accepted automatic check consumes it. */
internal class AutoUpdateGate(private val now: () -> Long, private val intervalMs: Long = 30 * 60_000L) {
    private var lastUrl: String? = null
    private var lastTime: Long? = null
    fun shouldCheck(input: AutoUpdateInput, foreground: Boolean, busy: Boolean): Boolean {
        if (!input.enabled || !foreground || busy || input.url.isBlank()) return false
        val time = now()
        val previous = lastTime
        if (input.url == lastUrl && previous != null && time - previous in 0 until intervalMs) return false
        lastUrl = input.url; lastTime = time
        return true
    }
}
