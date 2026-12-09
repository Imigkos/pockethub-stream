package com.pockethub.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class PcPower { CHECKING, ON, OFF, WAKING, UNKNOWN, DEMO, NOT_CONFIGURED }
data class PcStatus(val power: PcPower = PcPower.CHECKING, val streamReady: Boolean = false,
    val detail: String = "Checking Apollo")

/** Read-only foreground polling, independent of the wake/launch state machine. */
class PcStatusMonitor(private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(PcStatus())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var generation = 0L

    /** [keepLast] shows the previous reading until the first new one arrives; use it when the target is unchanged. */
    fun start(intervalMs: Long = 5_000, keepLast: Boolean = false, observe: suspend () -> PcStatus) {
        require(intervalMs >= 100)
        stop()
        val id = ++generation
        if (!keepLast) mutable.value = PcStatus()
        job = scope.launch {
            while (true) {
                val next = try { observe() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { PcStatus(PcPower.UNKNOWN, detail = "Status unavailable. Check your connection.") }
                currentCoroutineContext().ensureActive()
                if (id != generation) return@launch
                mutable.value = next
                delay(intervalMs)
            }
        }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
    }
}
