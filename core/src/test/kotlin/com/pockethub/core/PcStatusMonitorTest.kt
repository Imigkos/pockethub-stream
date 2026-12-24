@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.pockethub.core

import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlin.test.*

class PcStatusMonitorTest {
    @Test fun livePowerChangesWithoutLaunchingOrWaking() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        var online = true
        var calls = 0
        monitor.start(1_000) { calls++; PcStatus(if (online) PcPower.ON else PcPower.OFF) }
        runCurrent(); assertEquals(PcPower.ON, monitor.state.value.power)
        online = false
        advanceTimeBy(1_000); runCurrent()
        assertEquals(PcPower.OFF, monitor.state.value.power)
        monitor.stop()
        advanceTimeBy(5_000); runCurrent(); assertEquals(2, calls)
    }
    @Test fun resumeClearsStaleStatusAndChecksImmediately() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        monitor.start { PcStatus(PcPower.ON) }; runCurrent(); monitor.stop()
        monitor.start { delay(100); PcStatus(PcPower.OFF) }
        assertEquals(PcPower.CHECKING, monitor.state.value.power)
        advanceTimeBy(100); runCurrent(); assertEquals(PcPower.OFF, monitor.state.value.power)
    }
    @Test fun sameTargetResumeKeepsLastReadingUntilTheNextOne() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        monitor.start { PcStatus(PcPower.ON) }; runCurrent(); monitor.stop()
        monitor.start(keepLast = true) { delay(100); PcStatus(PcPower.OFF) }
        assertEquals(PcPower.ON, monitor.state.value.power)
        advanceTimeBy(100); runCurrent(); assertEquals(PcPower.OFF, monitor.state.value.power)
    }
    @Test fun stableReadingsSlowDownAndAChangeSpeedsUpAgain() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        var power = PcPower.ON
        var calls = 0
        monitor.start(1_000, stableIntervalMs = 10_000, settleAfter = 2) { calls++; PcStatus(power) }
        runCurrent()                                   // 1st reading (changed from Checking)
        advanceTimeBy(1_000); runCurrent()             // 2nd, unchanged once
        advanceTimeBy(1_000); runCurrent()             // 3rd, unchanged twice: now slow
        assertEquals(3, calls)
        advanceTimeBy(5_000); runCurrent(); assertEquals(3, calls)
        power = PcPower.OFF
        advanceTimeBy(5_000); runCurrent(); assertEquals(4, calls)
        assertEquals(PcPower.OFF, monitor.state.value.power)
        advanceTimeBy(1_000); runCurrent(); assertEquals(5, calls) // changed reading restores the fast rate
    }
    @Test fun failedNetworkIsUnknownAndRecoversOnNextPoll() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        var fail = true
        monitor.start(1_000) { if (fail) error("network gone"); PcStatus(PcPower.ON, true) }
        runCurrent(); assertEquals(PcPower.UNKNOWN, monitor.state.value.power)
        fail = false; advanceTimeBy(1_000); runCurrent(); assertTrue(monitor.state.value.streamReady)
    }
    @Test fun switchingProfileRejectsLateOldResponse() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        monitor.start { withContext(NonCancellable) { delay(2_000); PcStatus(PcPower.OFF) } }
        runCurrent()
        monitor.start { PcStatus(PcPower.ON, true) }; runCurrent()
        advanceTimeBy(2_000); runCurrent(); assertEquals(PcPower.ON, monitor.state.value.power)
    }
    @Test fun oneMissedCheckDoesNotTakePlayAway() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        var ready = true
        monitor.start(1_000, confirmDrop = 3) { PcStatus(if (ready) PcPower.ON else PcPower.UNKNOWN, ready) }
        runCurrent(); assertTrue(monitor.state.value.streamReady)
        ready = false
        advanceTimeBy(1_000); runCurrent(); assertTrue(monitor.state.value.streamReady)   // 1st miss held
        ready = true
        advanceTimeBy(1_000); runCurrent(); assertTrue(monitor.state.value.streamReady)   // back: counter resets
        ready = false
        advanceTimeBy(1_000); runCurrent(); assertTrue(monitor.state.value.streamReady)
        advanceTimeBy(1_000); runCurrent(); assertTrue(monitor.state.value.streamReady)
        advanceTimeBy(1_000); runCurrent(); assertFalse(monitor.state.value.streamReady) // 3rd miss in a row
    }

    @Test fun aPcThatSaysItGoesToSleepIsBelievedAtOnce() = runTest {
        val monitor = PcStatusMonitor(backgroundScope)
        var sleeping = false
        monitor.start(1_000, confirmDrop = 3) { PcStatus(PcPower.ON, !sleeping, certain = sleeping) }
        runCurrent(); assertTrue(monitor.state.value.streamReady)
        sleeping = true
        advanceTimeBy(1_000); runCurrent(); assertFalse(monitor.state.value.streamReady)
    }
}
