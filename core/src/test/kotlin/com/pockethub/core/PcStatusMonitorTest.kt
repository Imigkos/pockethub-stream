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
}
