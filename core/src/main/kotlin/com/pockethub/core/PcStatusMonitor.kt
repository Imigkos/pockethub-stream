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
    val detail: String = "Checking Apollo", val pcApp: PcAppReport? = null,
    /** True when the PC itself said it can't stream (it is going to sleep), which isn't a missed check to wait out. */
    val certain: Boolean = false)

/**
 * What the paired PocketHub PC app reported at the last check: the game Apollo is streaming (kept while paused, when
 * nobody watches but the game still runs) and when the PC will put itself to sleep. Null when the app isn't paired or
 * didn't answer.
 */
data class PcAppReport(val pcName: String, val gameUuid: String? = null, val gameName: String? = null, val streamActive: Boolean = false,
    val sleepAt: String? = null,
    /** False while Windows shows the game as "Not responding"; null when the PC app doesn't know its process. */
    val gameResponding: Boolean? = null)

/** Read-only foreground polling, independent of the wake/launch state machine. */
class PcStatusMonitor(private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(PcStatus())
    val state = mutable.asStateFlow()
    private var job: Job? = null
    private var generation = 0L

    /**
     * Polls every [intervalMs]; after [settleAfter] identical readings it slows to [stableIntervalMs]
     * and returns to the fast rate as soon as a reading changes. [keepLast] shows the previous reading
     * until the first new one arrives; use it when the target is unchanged.
     * Once Apollo answers, one missed check does not take Play away: the PC must miss [confirmDrop]
     * checks in a row (re-checked at the fast rate) before the status says it is no longer ready, unless the PC said
     * so itself ([PcStatus.certain]).
     */
    fun start(intervalMs: Long = 5_000, keepLast: Boolean = false, stableIntervalMs: Long = 30_000, settleAfter: Int = 3,
        confirmDrop: Int = 3, observe: suspend () -> PcStatus) {
        require(intervalMs >= 100 && stableIntervalMs >= intervalMs && confirmDrop >= 1)
        stop()
        val id = ++generation
        if (!keepLast) mutable.value = PcStatus()
        job = scope.launch {
            var unchanged = 0
            var misses = 0
            while (true) {
                val next = try { observe() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { PcStatus(PcPower.UNKNOWN, detail = "Status unavailable. Check your connection.") }
                currentCoroutineContext().ensureActive()
                if (id != generation) return@launch
                val current = mutable.value
                if (current.streamReady && !next.streamReady && !next.certain && next.power != PcPower.NOT_CONFIGURED && ++misses < confirmDrop) {
                    delay(intervalMs)
                    continue
                }
                misses = 0
                unchanged = if (next == mutable.value) unchanged + 1 else 0
                mutable.value = next
                delay(if (unchanged >= settleAfter) stableIntervalMs else intervalMs)
            }
        }
    }

    fun stop() {
        generation++
        job?.cancel()
        job = null
    }
}
