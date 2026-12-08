package com.pockethub.launcher.platform

import org.junit.Test
import kotlin.test.*

class AppShelvesTest {
    private val apps = listOf(InstalledApp("a/.Main", "Alpha", null), InstalledApp("b/.Main", "Beta", null), InstalledApp("c/.Main", "Clock", null))
    @Test fun recentShelfKeepsLaunchOrderAndDropsRemovedOrDuplicateApps() {
        assertEquals(listOf(apps[2], apps[0]), shelfApps(apps, emptySet(), listOf("c/.Main", "removed/.Main", "a/.Main", "c/.Main"), AppShelf.RECENT))
    }
    @Test fun pinChangesDoNotDisturbRecentOrderOrTheFullLibrary() {
        val recent = listOf("c/.Main", "a/.Main")
        assertEquals(listOf(apps[1]), shelfApps(apps, setOf("b/.Main", "removed/.Main"), recent, AppShelf.PINNED))
        assertEquals(apps, shelfApps(apps, emptySet(), recent, AppShelf.ALL))
        assertTrue(shelfApps(apps, emptySet(), recent, AppShelf.PINNED).isEmpty())
    }
    @Test fun reopeningMovesOneAppToTheFrontAndHistoryStaysBounded() {
        val history = (0..20).fold(emptyList<String>()) { previous, index -> AppHistory.record(previous, "app$index/.Main") }
        assertEquals(12, history.size)
        val reopened = AppHistory.record(history, history.last())
        assertEquals(history.last(), reopened.first())
        assertEquals(12, reopened.distinct().size)
    }
    @Test fun malformedOrUnboundedHistoryDoesNotBreakTheLibrary() {
        assertEquals(emptyList(), AppHistory.decode("{broken"))
        assertEquals(emptyList(), AppHistory.decode("x".repeat(32_769)))
        assertEquals(listOf("a/.Main"), AppHistory.decode("[\"a/.Main\",\"a/.Main\",\"not-an-app\",\"bad\\n/.Main\"]"))
        assertFailsWith<IllegalArgumentException> { AppHistory.record(emptyList(), "") }
    }
}
