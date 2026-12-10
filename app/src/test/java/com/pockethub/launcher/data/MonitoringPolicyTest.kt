@file:OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
package com.pockethub.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Test
import kotlin.test.*

class MonitoringPolicyTest {
    @Test fun changingAppearanceAndUpdatePreferencesDoesNotRestartPcMonitoring() = runTest {
        val source = MutableStateFlow(HubSettings(demo = false))
        val observed = mutableListOf<HubSettings>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { source.pcStatusSettings().collect { observed += it } }
        source.value = source.value.copy(theme = ConsoleTheme.EMBER, artworkDimPercent = 35, keepAwake = true, reducedMotion = true)
        source.value = source.value.copy(checkUpdatesOnStart = false, updateUrl = "http://100.96.25.125:8092")
        assertEquals(1, observed.size)
        source.value = source.value.copy(readinessUrl = "http://192.168.1.100:47989/serverinfo")
        source.value = source.value.copy(requestSeconds = 2)
        source.value = source.value.copy(deviceId = "apollo1")
        assertEquals(4, observed.size)
        assertEquals("apollo1", observed.last().deviceId)
    }
    @Test fun automaticUpdatesObserveOnlyTheirSourceAndOptInAndStayDisabledInDemo() = runTest {
        val source = MutableStateFlow(HubSettings(demo = false))
        val observed = mutableListOf<AutoUpdateInput>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { source.autoUpdateSettings().collect { observed += it } }
        source.value = source.value.copy(theme = ConsoleTheme.GLACIER, readinessUrl = "http://192.168.1.100:47989/serverinfo")
        assertEquals(1, observed.size)
        // PocketHub Stream updates from GitHub, so the hserver address no longer changes the source.
        source.value = source.value.copy(updateUrl = "http://100.96.25.125:8092")
        assertEquals(1, observed.size)
        source.value = source.value.copy(checkUpdatesOnStart = false)
        source.value = source.value.copy(demo = true)
        source.value = source.value.copy(checkUpdatesOnStart = true)
        assertEquals(2, observed.size)
        assertFalse(observed.last().enabled)
        source.value = source.value.copy(demo = false)
        assertTrue(observed.last().enabled)
        assertEquals(3, observed.size)
    }
    @Test fun acceptedChecksAreThrottledForThirtyMinutesButANewSourceChecksImmediately() {
        var now = 100L
        val gate = AutoUpdateGate({ now })
        val input = AutoUpdateInput("http://100.96.25.125:8092", true)
        assertTrue(gate.shouldCheck(input, true, false))
        assertFalse(gate.shouldCheck(input, true, false))
        now += 30 * 60_000
        assertTrue(gate.shouldCheck(input, true, false))
        assertTrue(gate.shouldCheck(input.copy(url = "http://192.168.1.104:8092"), true, false))
        assertFalse(gate.shouldCheck(input.copy(url = "http://192.168.1.104:8092"), true, false))
    }
    @Test fun skippedChecksDoNotConsumeTheNextForegroundCheck() {
        val gate = AutoUpdateGate({ 100L })
        val input = AutoUpdateInput("http://100.96.25.125:8092", true)
        assertFalse(gate.shouldCheck(input.copy(url = ""), true, false))
        assertFalse(gate.shouldCheck(input.copy(enabled = false), true, false))
        assertFalse(gate.shouldCheck(input, false, false))
        assertFalse(gate.shouldCheck(input, true, true))
        assertTrue(gate.shouldCheck(input, true, false))
    }
    @Test fun aCredentialReplacementOrClockResetCannotLeaveUpdatesPermanentlyThrottled() {
        var now = 100L
        val gate = AutoUpdateGate({ now })
        val input = AutoUpdateInput("http://100.96.25.125:8092", true)
        assertTrue(gate.shouldCheck(input, true, false))
        gate.invalidate()
        assertTrue(gate.shouldCheck(input, true, false))
        now = 0
        assertTrue(gate.shouldCheck(input, true, false))
    }
}
