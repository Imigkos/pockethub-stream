package com.pockethub.launcher.platform

import org.junit.Test
import kotlin.test.*

class AppShelvesTest {
    private val apps = listOf(InstalledApp("a/.Main", "Alpha", null), InstalledApp("b/.Main", "Beta", null), InstalledApp("c/.Main", "Clock", null))
    @Test fun letterJumpMovesBetweenInitialGroupsAndStopsAtTheEnds() {
        val library = listOf("2048", "Alpha", "Atlas", "Beta", "Clock", "clips").mapIndexed { i, label -> InstalledApp("p$i/.Main", label, null) }
        assertEquals(1, letterJump(library, "p0/.Main", 1))      // # -> A
        assertEquals(3, letterJump(library, "p1/.Main", 1))      // A -> B, skipping Atlas
        assertEquals(4, letterJump(library, "p3/.Main", 1))      // B -> C, case-insensitive group
        assertNull(letterJump(library, "p5/.Main", 1))           // already in the last group
        assertEquals(3, letterJump(library, "p5/.Main", -1))     // c -> start of B
        assertEquals(1, letterJump(library, "p3/.Main", -1))     // B -> start of A
        assertNull(letterJump(library, "p0/.Main", -1))
        assertNull(letterJump(emptyList(), null, 1))
    }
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
    @Test fun customPinOrderKeepsExistingPinsAndIgnoresMissingApps() {
        val pins = setOf("a/.Main", "b/.Main", "c/.Main", "removed/.Main")
        assertEquals(listOf(apps[2], apps[0], apps[1]), orderedPinnedApps(apps, pins, listOf("removed/.Main", "c/.Main", "a/.Main", "c/.Main")))
        assertEquals(apps, orderedPinnedApps(apps, pins, emptyList()))
    }
    @Test fun movingPinsSkipsHiddenEntriesWithoutLosingTheirSavedPosition() {
        val pins = setOf("a/.Main", "b/.Main", "removed/.Main")
        val order = listOf("a/.Main", "removed/.Main", "b/.Main")
        val moved = PinnedOrder.move(pins, order, listOf("a/.Main", "b/.Main"), "a/.Main", 1)
        assertEquals(listOf("b/.Main", "removed/.Main", "a/.Main"), moved)
        assertEquals(order, PinnedOrder.move(pins, moved, listOf("a/.Main", "b/.Main"), "a/.Main", -1))
    }
    @Test fun movingAtTheBoundaryOrMovingAnUnknownPinCannotChangeMembership() {
        val pins = setOf("a/.Main", "b/.Main")
        val order = listOf("a/.Main", "b/.Main")
        assertEquals(order, PinnedOrder.move(pins, order, order, "a/.Main", -1))
        assertEquals(order, PinnedOrder.move(pins, order, order, "b/.Main", 1))
        assertEquals(order, PinnedOrder.move(pins, order, order, "unknown/.Main", 1))
        assertTrue(PinnedOrder.move(emptySet(), emptyList(), emptyList(), "a/.Main", 1).isEmpty())
    }
    @Test fun damagedPinOrderFallsBackWithoutErasingThePinSet() {
        val pins = setOf("c/.Main", "a/.Main")
        assertEquals(listOf(apps[0], apps[2]), orderedPinnedApps(apps, pins, PinnedOrder.decode("{broken")))
        assertEquals(listOf("a/.Main"), PinnedOrder.decode("[\"a/.Main\",\"a/.Main\",\"not-an-app\"]"))
    }
    @Test fun namesAreCleanedAndClearingOneGoesBackToAndroidsName() {
        assertEquals("Retro Arch", AppNames.clean("  Retro\n   Arch "))
        assertEquals(AppNames.MAX_LENGTH, AppNames.clean("x".repeat(80)).length)
        val named = AppNames.rename(emptyMap(), "a/.Main", " Al ", "Alpha")
        assertEquals(mapOf("a/.Main" to "Al"), named)
        assertEquals(named, AppNames.decode(AppNames.encode(named)))
        assertEquals(emptyMap(), AppNames.rename(named, "a/.Main", "", "Alpha"))
        assertEquals(emptyMap(), AppNames.rename(named, "a/.Main", "Alpha", "Alpha"))
        assertEquals(emptyMap(), AppNames.decode("{\"not a component\":\"x\"}"))
        assertEquals(emptyMap(), AppNames.decode("not json"))
    }
    @Test fun givenNamesSortTheLibraryAndSearchStillFindsAndroidsName() {
        val shown = customizedApps(apps, mapOf("c/.Main" to "Alarm"), emptyMap())
        assertEquals(listOf("Alarm", "Alpha", "Beta"), shown.map { it.label })
        assertEquals("Clock", shown.first().systemLabel)
        assertEquals(listOf("c/.Main"), searchApps(shown, "clock").map { it.component })
        assertSame(apps, customizedApps(apps, emptyMap(), emptyMap()))
    }
}
