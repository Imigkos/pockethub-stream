package com.pockethub.launcher.controller

import com.pockethub.core.catching
import com.pockethub.launcher.data.ConnectionReport
import com.pockethub.launcher.data.DiagnosticsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Settings' read-only connection check. One run at a time; a cancelled or superseded run never overwrites the state
 * of a newer one.
 */
class DiagnosticsController(private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(DiagnosticsState())
    val state: StateFlow<DiagnosticsState> = mutable.asStateFlow()
    private var job: Job? = null
    private var generation = 0L

    /** Runs [check] unless one is already running. Offline, it says so at once instead of waiting for timeouts. */
    fun run(online: Boolean, check: suspend () -> ConnectionReport) {
        if (job?.isActive == true) return
        val id = ++generation
        if (!online) { mutable.value = DiagnosticsState(message = Offline.CHECK); return }
        mutable.value = mutable.value.copy(busy = true, message = "")
        job = scope.launch {
            val result = catching { check() }
            if (id != generation) return@launch
            mutable.value = result.fold({ DiagnosticsState(report = it) }, { DiagnosticsState(message = FAILED) })
        }
    }

    fun cancel() {
        generation++
        job?.cancel()
        mutable.value = mutable.value.copy(busy = false)
    }

    private companion object {
        const val FAILED = "Connection check couldn't finish. Check the network and saved addresses."
    }
}
