package com.pockethub.core

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

enum class WakePhase { IDLE, CHECKING, WAKING, WAITING, READY, LAUNCHING, HANDED_OFF, TIMED_OUT, CANCELLED, ERROR }
data class WakeState(val phase: WakePhase = WakePhase.IDLE, val detail: String = "Choose something to play", val attempt: Long = 0) {
    val busy: Boolean get() = phase in setOf(WakePhase.CHECKING, WakePhase.WAKING, WakePhase.WAITING, WakePhase.LAUNCHING)
}
data class Probe(val ready: Boolean, val detail: String)
/** [handoffMs] holds LAUNCHING on screen before the handoff, so the launch screen can fade in first. */
data class WakeTiming(val timeoutMs: Long = 90_000, val pollMs: Long = 2_000, val handoffMs: Long = 0) {
    init { require(timeoutMs in 1_000..300_000); require(pollMs in 100..10_000); require(handoffMs in 0..2_000) }
}
interface WakeEnvironment {
    suspend fun probe(): Probe
    suspend fun wake()
}

/** Confined to the caller's UI dispatcher. Every external side effect belongs to one generation. */
class WakeCoordinator(private val scope: CoroutineScope) {
    private val mutable = MutableStateFlow(WakeState())
    val state: StateFlow<WakeState> = mutable.asStateFlow()
    private var generation = 0L
    private var job: Job? = null

    /**
     * [launch] runs once the PC is ready. It may suspend (built-in streaming pairs and looks up the game first)
     * and reports what it is doing through its argument, which updates the LAUNCHING detail.
     */
    fun start(environment: WakeEnvironment, timing: WakeTiming, launch: (suspend (progress: (String) -> Unit) -> String)?): Boolean {
        if (job?.isActive == true) return false
        val id = ++generation
        fun emit(phase: WakePhase, detail: String) {
            if (id == generation) mutable.value = WakeState(phase, detail, id)
        }
        emit(WakePhase.CHECKING, "Checking Apollo's streaming service…")
        job = scope.launch(start = CoroutineStart.LAZY) {
            try {
                var lastDetail = "No service response"
                val ready = withTimeoutOrNull(timing.timeoutMs) {
                    var result = environment.probe()
                    currentCoroutineContext().ensureActive()
                    if (!result.ready) {
                        emit(WakePhase.WAKING, "Sending one wake request…")
                        environment.wake()
                        currentCoroutineContext().ensureActive()
                        while (!result.ready) {
                            lastDetail = result.detail
                            emit(WakePhase.WAITING, "Waiting for Apollo · ${result.detail}")
                            delay(timing.pollMs)
                            result = environment.probe()
                            currentCoroutineContext().ensureActive()
                        }
                    }
                    true
                } ?: false
                currentCoroutineContext().ensureActive()
                if (id != generation) return@launch
                if (!ready) {
                    emit(WakePhase.TIMED_OUT, "Timed out · $lastDetail. Check Tailscale, PC power and Apollo.")
                    return@launch
                }
                emit(WakePhase.READY, "Ready · Apollo's streaming service responded")
                if (launch != null) {
                    currentCoroutineContext().ensureActive()
                    if (id != generation) return@launch
                    emit(WakePhase.LAUNCHING, "Opening your game…")
                    if (timing.handoffMs > 0) {
                        // Cancelling (B, or leaving PocketHub) during this beat still stops the launch.
                        delay(timing.handoffMs)
                        currentCoroutineContext().ensureActive()
                        if (id != generation) return@launch
                    }
                    // Handoff on the UI dispatcher. Never replay a StateFlow event.
                    val result = launch.invoke { detail -> emit(WakePhase.LAUNCHING, detail) }
                    currentCoroutineContext().ensureActive()
                    if (id != generation) return@launch
                    emit(WakePhase.HANDED_OFF, result)
                }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                emit(WakePhase.ERROR, error.message ?: "Wake & Play failed")
            }
        }.also { it.start() }
        return true
    }

    fun cancel() {
        if (job?.isActive != true) return
        val id = ++generation
        job?.cancel()
        job = null
        mutable.value = WakeState(WakePhase.CANCELLED, "Cancelled · a wake request already sent cannot be undone", id)
    }

    fun reset() {
        cancel()
        mutable.value = WakeState(attempt = generation)
    }

    fun returnedToHub() {
        // A handoff is an event, never a lasting claim about PC/stream status.
        if (state.value.phase in setOf(WakePhase.HANDED_OFF, WakePhase.READY)) reset()
    }
}

enum class DemoScenario { ALREADY_READY, WAKING, TIMEOUT }
/** No network client or Android launcher is reachable from this implementation. */
class DemoEnvironment(private val scenario: DemoScenario) : WakeEnvironment {
    private var probes = 0
    override suspend fun probe(): Probe {
        delay(150)
        probes++
        val ready = scenario == DemoScenario.ALREADY_READY || (scenario == DemoScenario.WAKING && probes >= 4)
        return Probe(ready, if (ready) "Simulated service response" else "Simulated PC starting")
    }
    override suspend fun wake() { delay(300) }
}
