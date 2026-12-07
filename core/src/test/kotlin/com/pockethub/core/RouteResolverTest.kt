@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.pockethub.core

import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.*

class RouteResolverTest {
    @Test fun explicitModesNeverRunDetection() = runTest {
        for (mode in listOf(ConnectionMode.HOME, ConnectionMode.REMOTE)) {
            val result = RouteResolver.resolve(mode, true, true) { error("Manual mode must not detect or switch") }
            assertEquals(if (mode == ConnectionMode.HOME) ResolvedLocation.HOME else ResolvedLocation.REMOTE, result)
        }
    }
    @Test fun autoUsesConfirmedHomeAndFallsBackToRemote() = runTest {
        assertEquals(ResolvedLocation.HOME, RouteResolver.resolve(ConnectionMode.AUTO, true, true) { true })
        assertEquals(ResolvedLocation.REMOTE, RouteResolver.resolve(ConnectionMode.AUTO, true, true) { false })
    }
    @Test fun unavailableHomeHasABoundedDetectionTime() = runTest {
        assertEquals(ResolvedLocation.REMOTE, RouteResolver.resolve(ConnectionMode.AUTO, true, true) { delay(10_000); true })
    }
    @Test fun aSingleConfiguredProfileDoesNotSelectABlankAddress() = runTest {
        assertEquals(ResolvedLocation.HOME, RouteResolver.resolve(ConnectionMode.AUTO, true, false) { error("not needed") })
        assertEquals(ResolvedLocation.REMOTE, RouteResolver.resolve(ConnectionMode.AUTO, false, true) { error("not needed") })
    }
    @Test fun leavingDuringDetectionCancelsTheResult() = runTest {
        var selected: ResolvedLocation? = null
        val job = launch { selected = RouteResolver.resolve(ConnectionMode.AUTO, true, true) { delay(1_000); true } }
        runCurrent(); job.cancel(); assertNull(selected)
    }
}
