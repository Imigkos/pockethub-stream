package com.pockethub.launcher.platform

import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.SystemCombo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemModelsTest {
    @Test fun screenTimeoutStepsAndSnapsOntoChoices() {
        assertEquals(120_000, ScreenTimeout.step(60_000, 1))
        assertEquals(30_000, ScreenTimeout.step(60_000, -1))
        assertEquals(15_000, ScreenTimeout.step(15_000, -1))
        assertEquals(1_800_000, ScreenTimeout.step(1_800_000, 1))
        // 45 s set elsewhere snaps to the nearest choice first.
        assertEquals(60_000, ScreenTimeout.step(50_000, 0))
        assertEquals("30 s", ScreenTimeout.label(30_000))
        assertEquals("2 min", ScreenTimeout.label(120_000))
        assertEquals("30 min", ScreenTimeout.label(1_800_000))
    }

    @Test fun relativeTimeReadsLikeAConsole() {
        val now = 10L * 24 * 3_600_000
        assertEquals("Just now", relativeTime(now - 20_000, now))
        assertEquals("5 min ago", relativeTime(now - 5 * 60_000, now))
        assertEquals("3 h ago", relativeTime(now - 3 * 3_600_000, now))
        assertEquals("Yesterday", relativeTime(now - 30 * 3_600_000, now))
        assertEquals("4 days ago", relativeTime(now - 4 * 24 * 3_600_000, now))
        assertEquals("Just now", relativeTime(now + 60_000, now))
    }

    @Test fun badgesCountOnlyDismissableNotifications() {
        val items = listOf(note("a", "chat", 3), note("b", "chat", 2), note("c", "music", 1, ongoing = true), note("d", "mail", 4))
        assertEquals(mapOf("chat" to 2, "mail" to 1), notificationBadges(items))
        val groups = groupNotifications(items)
        assertEquals(listOf("mail", "chat", "music"), groups.map { it.first })
        assertEquals(listOf("a", "b"), groups[1].second.map { it.key })
    }

    @Test fun recentAppsPreferUsageThenHistoryAndSkipPocketHub() {
        val launchable = listOf("chat/.Main", "mail/.Inbox", "retro/.Ra", "com.pockethub.stream/.Main")
        val usage = listOf("mail" to 50L, "chat" to 90L, "systemui" to 99L, "com.pockethub.stream" to 100L)
        val recents = mergeRecentApps(usage, listOf("retro/.Ra", "chat/.Main"), launchable, "com.pockethub.stream")
        assertEquals(listOf("chat/.Main", "mail/.Inbox", "retro/.Ra"), recents.map { it.component })
        assertEquals(90L, recents.first().lastUsed)
        assertEquals(null, recents.last().lastUsed)
        assertEquals(1, mergeRecentApps(usage, emptyList(), launchable, "com.pockethub.stream", limit = 1).size)
    }

    @Test fun comboFiresOnceWhenTheLastKeyJoinsAndNotForOtherKeys() {
        val combo = ComboDetector(SystemCombo.SELECT_START.keys)
        assertFalse(combo.down(109))
        assertFalse(combo.down(96)) // A is not part of it
        assertTrue(combo.down(108))
        assertTrue(combo.held)
        assertFalse(combo.down(108)) // key repeat
        combo.up(109)
        assertFalse(combo.held)
        assertTrue(combo.down(109))
        val off = ComboDetector(SystemCombo.OFF.keys)
        assertFalse(off.down(109)); assertFalse(off.held)
    }

    @Test fun systemPreferencesSurviveSavingAndOldSettingsGetDefaults() {
        val mine = HubSettings(systemCombo = SystemCombo.L3_R3, lockScreen = false, replaceRecents = false)
        assertEquals(mine, HubSettings.fromJson(mine.json()))
        val old = HubSettings.fromJson("{\"demo\":false}")
        assertEquals(SystemCombo.SELECT_START, old.systemCombo)
        assertTrue(old.lockScreen)
        assertTrue(old.replaceRecents)
    }

    @Test fun statusLabels() {
        assertEquals("Off", WifiStatus(enabled = false).label)
        assertEquals("Connected · ▮▮▮▯", WifiStatus(true, true, 3).label)
        assertEquals("On · 1 connected", BluetoothStatus(true, true, listOf(PairedDevice("Pad", "x", PairedKind.CONTROLLER, true))).label)
        assertEquals("80% · charging", BatteryDetail(80, true).label)
    }

    private fun note(key: String, pkg: String, at: Long, ongoing: Boolean = false) =
        PocketNotification(key, pkg, pkg, "Title $key", "", at, !ongoing, ongoing)
}
