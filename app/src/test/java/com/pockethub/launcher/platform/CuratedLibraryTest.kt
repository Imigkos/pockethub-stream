package com.pockethub.launcher.platform

import org.junit.Test
import kotlin.test.*

class CuratedLibraryTest {
    private val apps = listOf(InstalledApp("coffee.app/.Main", "Café", null), InstalledApp("clock.app/.Main", "Clock", null), InstalledApp("greek.app/.Main", "Μουσική", null))
    @Test fun hidingAnAppRemovesItFromEveryShelfWithoutErasingItsPinOrHistory() {
        val pins = apps.map { it.component }.toSet()
        val order = apps.reversed().map { it.component }
        val visible = curatedApps(apps, setOf(apps[0].component))
        AppShelf.entries.forEach { shelf -> assertFalse(shelfApps(visible, pins, order, shelf, order).any { it == apps[0] }) }
        assertEquals(apps.reversed(), orderedPinnedApps(curatedApps(apps, emptySet()), pins, order))
        assertEquals(apps.reversed(), shelfApps(apps, pins, order, AppShelf.RECENT))
    }
    @Test fun searchNormalizesCaseAccentsAndWhitespaceAndMatchesThePackage() {
        assertEquals(listOf(apps[0]), searchApps(apps, "  CAFE   coffee.app "))
        assertEquals(listOf(apps[2]), searchApps(apps, "ΜΟΥΣΙΚΗ"))
        assertEquals(emptyList(), searchApps(apps, "Main"))
        assertEquals(emptyList(), searchApps(apps, "cafe clock"))
    }
    @Test fun arrangingVisiblePinsKeepsHiddenPinsInTheirStoredPositions() {
        val pins = apps.map { it.component }.toSet()
        val order = apps.map { it.component }
        val visible = curatedApps(apps, setOf(apps[1].component)).map { it.component }
        val moved = PinnedOrder.move(pins, order, visible, apps[0].component, 1)
        assertEquals(listOf(apps[2].component, apps[1].component, apps[0].component), moved)
        assertEquals(listOf(apps[2], apps[0]), orderedPinnedApps(curatedApps(apps, setOf(apps[1].component)), pins, moved))
        assertEquals(apps.reversed(), orderedPinnedApps(apps, pins, moved))
        // Legacy installations have pins but no explicit order yet.
        assertEquals(order, PinnedOrder.moveVisible(pins, emptyList(), order, setOf(apps[0].component), apps[1].component, -1))
    }
    @Test fun searchPreservesShelfOrderAndCannotResurrectFilteredApps() {
        assertEquals(apps.reversed(), searchApps(apps.reversed(), " "))
        assertEquals(emptyList(), searchApps(curatedApps(apps, setOf(apps[0].component)), "cafe"))
        assertEquals(listOf(apps[1], apps[0]), searchApps(listOf(apps[1], apps[0]), "app"))
    }
    @Test fun shelfPreferencesRestoreSafelyAndWrapInBothDirections() {
        assertEquals(AppShelf.ALL, AppShelf.restore("future"))
        assertEquals(AppShelf.PINNED, AppShelf.restore("PINNED"))
        assertEquals(AppShelf.RECENT, AppShelf.ALL.step(-1))
        assertEquals(AppShelf.ALL, AppShelf.RECENT.step(1))
        assertEquals(AppShelf.PINNED, AppShelf.ALL.step(100))
    }
    @Test fun analogTriggersFireOnceAndUseHysteresisUntilReleased() {
        val input = ShelfTriggers()
        assertEquals(0, input.update(0f, .6f))
        assertEquals(1, input.update(0f, .7f))
        assertEquals(0, input.update(0f, .9f))
        assertEquals(0, input.update(0f, .4f))
        assertEquals(0, input.update(0f, .7f))
        assertEquals(0, input.update(0f, .2f))
        assertEquals(1, input.update(0f, .7f))
    }
    @Test fun driversReportingBothButtonAndAxisCannotSkipTwoShelves() {
        val input = ShelfTriggers()
        assertEquals(1, input.button(1, true))
        assertEquals(0, input.update(0f, 1f))
        assertEquals(0, input.button(1, false))
        assertEquals(0, input.update(0f, 0f))
        assertEquals(1, input.update(0f, 1f))
        assertEquals(0, input.button(1, true))
        assertEquals(0, input.update(0f, 0f))
        assertEquals(0, input.button(1, false))
        assertEquals(1, input.button(1, true))
    }
    @Test fun simultaneousTriggersAndNonFiniteAxesDoNotNavigate() {
        val input = ShelfTriggers()
        assertEquals(0, input.update(.9f, .9f))
        assertEquals(0, input.update(0f, .9f))
        assertEquals(0, input.update(Float.NaN, Float.POSITIVE_INFINITY))
        assertEquals(-1, input.update(.9f, 0f))
    }
}
