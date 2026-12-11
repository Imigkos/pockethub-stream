@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.pockethub.core

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.*

class WakeCoordinatorTest {
    @Test fun returningFromTheStreamClearsHandoffWithoutRelaunching() = runTest {
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(Environment(), WakeTiming()) { launches++; "Opened the stream" }
        advanceUntilIdle()
        flow.returnedToHub()
        assertEquals(WakePhase.IDLE, flow.state.value.phase)
        flow.returnedToHub(); advanceUntilIdle(); assertEquals(1, launches)
    }
    @Test fun foregroundRefreshDoesNotReplaceWakeProgressOrErrors() = runTest {
        val flow = WakeCoordinator(this)
        flow.start(Environment(4), WakeTiming(3_000, 1_000), null)
        runCurrent(); flow.returnedToHub(); assertEquals(WakePhase.WAITING, flow.state.value.phase)
        advanceUntilIdle(); flow.returnedToHub(); assertEquals(WakePhase.TIMED_OUT, flow.state.value.phase)
    }
    @Test fun handoffBeatShowsLaunchingThenLaunchesOnce() = runTest {
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(Environment(), WakeTiming(handoffMs = 450)) { launches++; "handoff" }
        runCurrent()
        assertEquals(WakePhase.LAUNCHING, flow.state.value.phase); assertEquals(0, launches)
        advanceTimeBy(451); runCurrent()
        assertEquals(WakePhase.HANDED_OFF, flow.state.value.phase); assertEquals(1, launches)
    }
    @Test fun cancellingDuringHandoffBeatNeverLaunches() = runTest {
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(Environment(), WakeTiming(handoffMs = 450)) { launches++; "handoff" }
        runCurrent(); flow.cancel(); advanceUntilIdle()
        assertEquals(WakePhase.CANCELLED, flow.state.value.phase); assertEquals(0, launches)
    }
    private class Environment(private val readyAfter: Int = 1, private val probeDelay: Long = 0, private val wakeDelay: Long = 0) : WakeEnvironment {
        var probes = 0; var wakes = 0
        override suspend fun probe(): Probe { delay(probeDelay); return Probe(++probes >= readyAfter, "test response") }
        override suspend fun wake() { wakes++; delay(wakeDelay) }
    }
    @Test fun alreadyReadyDoesNotWakeAndLaunchesOnce() = runTest {
        val env = Environment()
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(env, WakeTiming()) { launches++; "handoff" }
        advanceUntilIdle()
        assertEquals(0, env.wakes); assertEquals(1, launches)
        assertEquals(WakePhase.HANDED_OFF, flow.state.value.phase)
        // Additional collectors/recomposition never execute the launch again.
        val collector = backgroundScope.launch { flow.state.collect { } }
        runCurrent(); collector.cancel(); assertEquals(1, launches)
    }
    @Test fun wakesOnceAndPollsUntilReady() = runTest {
        val env = Environment(4)
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(env, WakeTiming(10_000, 1_000)) { launches++; "handoff" }
        runCurrent(); assertEquals(WakePhase.WAITING, flow.state.value.phase)
        advanceUntilIdle()
        assertEquals(1, env.wakes); assertEquals(4, env.probes); assertEquals(1, launches)
    }
    @Test fun timeoutDoesNotLaunch() = runTest {
        val env = Environment(Int.MAX_VALUE)
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(env, WakeTiming(3_000, 1_000)) { launches++; "handoff" }
        advanceUntilIdle()
        assertEquals(WakePhase.TIMED_OUT, flow.state.value.phase)
        assertEquals(1, env.wakes); assertEquals(0, launches)
    }
    @Test fun cancelWhileCheckingNeverWakesOrLaunches() = runTest {
        val env = Environment(probeDelay = 5_000)
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(env, WakeTiming()) { launches++; "handoff" }
        runCurrent(); flow.cancel(); advanceUntilIdle()
        assertEquals(0, env.wakes); assertEquals(0, launches); assertEquals(WakePhase.CANCELLED, flow.state.value.phase)
    }
    @Test fun cancelDuringWakeStopsPollingAndLaunch() = runTest {
        val env = Environment(2, wakeDelay = 5_000)
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(env, WakeTiming()) { launches++; "handoff" }
        runCurrent(); assertEquals(WakePhase.WAKING, flow.state.value.phase)
        flow.cancel(); advanceUntilIdle()
        assertEquals(1, env.wakes); assertEquals(1, env.probes); assertEquals(0, launches)
    }
    @Test fun cancelWhilePollingNeverLaunches() = runTest {
        val env = Environment(3)
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(env, WakeTiming(10_000, 1_000)) { launches++; "handoff" }
        advanceTimeBy(1_500); flow.cancel(); advanceUntilIdle()
        assertEquals(0, launches); assertEquals(WakePhase.CANCELLED, flow.state.value.phase)
    }
    @Test fun repeatedActivationWhileBusyIsIgnored() = runTest {
        val env = Environment(4)
        val flow = WakeCoordinator(this)
        var launches = 0
        assertTrue(flow.start(env, WakeTiming()) { launches++; "handoff" })
        repeat(20) { assertFalse(flow.start(env, WakeTiming()) { launches++; "duplicate" }) }
        advanceUntilIdle(); assertEquals(1, launches); assertEquals(1, env.wakes)
    }
    @Test fun staleResultAfterCancelCannotLaunchOrOverwriteRetry() = runTest {
        val stale = object : WakeEnvironment {
            override suspend fun probe(): Probe = withContext(NonCancellable) { delay(5_000); Probe(true, "stale") }
            override suspend fun wake() { error("must not wake") }
        }
        val flow = WakeCoordinator(this)
        var oldLaunches = 0; var newLaunches = 0
        flow.start(stale, WakeTiming()) { oldLaunches++; "old" }
        runCurrent(); flow.cancel()
        flow.start(Environment(), WakeTiming()) { newLaunches++; "new" }
        advanceUntilIdle()
        assertEquals(0, oldLaunches); assertEquals(1, newLaunches); assertEquals("new", flow.state.value.detail)
    }
    @Test fun wakeOnlyNeverCallsGameLauncher() = runTest {
        val flow = WakeCoordinator(this)
        flow.start(Environment(2), WakeTiming(), null)
        advanceUntilIdle(); assertEquals(WakePhase.READY, flow.state.value.phase); assertFalse(flow.state.value.busy)
    }
    @Test fun launchFailureIsVisibleAndIsNotRetriedAutomatically() = runTest {
        val flow = WakeCoordinator(this)
        var launches = 0
        flow.start(Environment(), WakeTiming()) { launches++; error("Stream failed") }
        advanceUntilIdle()
        assertEquals(1, launches); assertEquals(WakePhase.ERROR, flow.state.value.phase); assertEquals("Stream failed", flow.state.value.detail)
    }
    @Test fun everyDemoScenarioUsesFakeDependencies() = runTest {
        for (scenario in DemoScenario.entries) {
            val flow = WakeCoordinator(this)
            var fakeLaunches = 0
            flow.start(DemoEnvironment(scenario), WakeTiming(6_000, 1_000)) { fakeLaunches++; "fake" }
            advanceUntilIdle()
            assertEquals(if (scenario == DemoScenario.TIMEOUT) 0 else 1, fakeLaunches)
            assertEquals(if (scenario == DemoScenario.TIMEOUT) WakePhase.TIMED_OUT else WakePhase.HANDED_OFF, flow.state.value.phase)
        }
    }
}
