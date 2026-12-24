package com.pockethub.launcher.controller

import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcAppEvent
import com.pockethub.launcher.data.PocketHubPc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch

/**
 * Listens to the paired PocketHub PC app's events while [watch]'s flow is true (PocketHub in front and the PC app
 * answering), so a game starting or stopping on the PC and a changed game list show at once instead of at the next
 * check. Reconnects with a growing pause after a dropped line, and at once when the PC is reached another way (home or
 * remote); the polling checks keep working either way.
 */
class PcEventsController(
    private val scope: CoroutineScope,
    private val links: PcLinks,
    private val access: PcAppAccess,
    private val route: ActiveRoute,
    private val settings: StateFlow<HubSettings>,
    /** Apollo started, paused, resumed or stopped a game. */
    private val onStream: (PcAppEvent.Stream) -> Unit,
    /** The PC's library is at this revision now (also sent on every connect). */
    private val onLibrary: (String?) -> Unit,
    private val retryMs: (failures: Int) -> Long = { failures -> minOf(MAX_RETRY_MS, 2_000L shl minOf(failures, 5)) },
) {
    /** True while a connection is open and has said hello. */
    @Volatile var connected: Boolean = false
        private set

    fun watch(listening: Flow<Boolean>): Job = scope.launch {
        // The address to listen on; null while there is nothing to listen for.
        combine(listening, route.location, settings) { on, _, config ->
            route.profile(config).takeIf { on && !config.demo && it.pcAppUrl().isNotBlank() }?.pcAppUrl()
        }.distinctUntilChanged().collectLatest { address ->
            var failures = 0
            while (address != null) {
                val token = access.token()
                if (token.isBlank()) return@collectLatest
                val link = links.pcApp(route.profile(settings.value))
                try {
                    link.events(token) { event ->
                        failures = 0
                        when (event) {
                            is PcAppEvent.Hello -> { connected = true; onLibrary(event.status.libraryRevision) }
                            is PcAppEvent.Stream -> onStream(event)
                            is PcAppEvent.Library -> onLibrary(event.revision)
                        }
                    }
                } catch (cancelled: CancellationException) { connected = false; throw cancelled }
                catch (_: PocketHubPc.Unpaired) { connected = false; access.revoked(); return@collectLatest }
                catch (_: Exception) { /* Dropped or refused: try again below. */ }
                connected = false
                delay(retryMs(failures++))
            }
        }
    }

    private companion object {
        const val MAX_RETRY_MS = 60_000L
    }
}
