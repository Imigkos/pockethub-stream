package com.pockethub.launcher.data

import kotlin.test.*

class SettingsBackupTest {
    @Test fun roundTripsEverythingItCarries() {
        val backup = SettingsBackup(HubSettings(demo = false, theme = ConsoleTheme.AURORA, streamFps = 90), setOf("a/b", "c/d"), "[\"c/d\",\"a/b\"]",
            setOf("x/y"), "[\"a/b\"]", "PINNED", "{}", "{\"schema\":1,\"games\":{}}")
        assertEquals(backup, SettingsBackup.decode(backup.encode()))
    }

    @Test fun refusesOtherFilesAndNewerSchemas() {
        assertFailsWith<IllegalArgumentException> { SettingsBackup.decode("{}") }
        assertFailsWith<IllegalArgumentException> { SettingsBackup.decode("hello") }
        val newer = SettingsBackup(HubSettings()).encode().replace("\"schema\": 1", "\"schema\": 2")
        assertFailsWith<IllegalArgumentException> { SettingsBackup.decode(newer) }
    }

    @Test fun resetKeepsAddressesAndDropsLookAndStream() {
        val mine = HubSettings(demo = false, readinessUrl = "http://100.96.25.125:47989", theme = ConsoleTheme.SAKURA, keepAwake = true, streamFps = 90,
            remoteBitrateMbps = 20)
        val reset = mine.withDefaultPreferences()
        assertEquals(mine.readinessUrl, reset.readinessUrl)
        assertFalse(reset.demo)
        assertEquals(HubSettings().theme, reset.theme)
        assertEquals(HubSettings().streamFps, reset.streamFps)
        assertEquals(HubSettings().remoteBitrateMbps, reset.remoteBitrateMbps)
        assertFalse(reset.keepAwake)
    }
}
