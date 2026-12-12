@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.launcher.data.ConnectionReport
import com.pockethub.launcher.data.DiagnosticLevel
import com.pockethub.launcher.data.DiagnosticRow
import com.pockethub.launcher.data.DiagnosticsState
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.IOException
import kotlin.test.*

class DiagnosticsControllerTest {
    private val report = ConnectionReport("Remote", listOf(DiagnosticRow("Stream", DiagnosticLevel.READY, "Apollo responded")))

    @Test fun offlineSaysSoWithoutCheckingAnything() = runTest {
        val controller = DiagnosticsController(backgroundScope)
        var checks = 0
        controller.run(online = false) { checks++; report }
        runCurrent()
        assertEquals(DiagnosticsState(message = Offline.CHECK), controller.state.value)
        assertEquals(0, checks)
    }

    @Test fun aFinishedCheckShowsItsReport() = runTest {
        val controller = DiagnosticsController(backgroundScope)
        val gate = CompletableDeferred<Unit>()
        controller.run(online = true) { gate.await(); report }
        assertTrue(controller.state.value.busy)
        controller.run(online = true) { error("a second check must not start") }
        gate.complete(Unit); runCurrent()
        assertEquals(DiagnosticsState(report = report), controller.state.value)
    }

    @Test fun aCheckThatCannotFinishSaysWhatToLookAt() = runTest {
        val controller = DiagnosticsController(backgroundScope)
        controller.run(online = true) { throw IOException("socket closed") }
        runCurrent()
        assertEquals(DiagnosticsState(message = "Connection check couldn't finish. Check the network and saved addresses."), controller.state.value)
    }

    @Test fun cancellingIgnoresALateAnswer() = runTest {
        val controller = DiagnosticsController(backgroundScope)
        val gate = CompletableDeferred<Unit>()
        controller.run(online = true) { gate.await(); report }
        runCurrent()
        controller.cancel()
        gate.complete(Unit); runCurrent()
        assertFalse(controller.state.value.busy)
        assertNull(controller.state.value.report)
    }
}
