package com.pockethub.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeCatalogTest {
    @Test fun parsesThemesAndDropsMalformedIds() {
        val themes = ThemeCatalog.parse("""{"schema":1,"themes":[
            {"id":"NIGHT_CITY","name":"Night City","tagline":"Neon","game":"Cyberpunk 2077","version":3,"previewBytes":10,"backdropBytes":20},
            {"id":"../etc","name":"Bad"},{"id":"FUTURE_THEME"}]}""")
        assertEquals(listOf("NIGHT_CITY", "FUTURE_THEME"), themes.map { it.id })
        assertEquals(ConsoleTheme.NIGHT_CITY, themes[0].theme)
        assertEquals(3, themes[0].version)
        assertNull("A theme this app version has no look for", themes[1].theme)
        assertEquals("FUTURE_THEME", themes[1].name)
    }

    @Test fun downloadedOlderVersionMeansUpdate() {
        val entry = StoreTheme("SEASIDE_TOWN", "Seaside Town", "", "", 2, 1, 1)
        val state = ThemeStoreState(catalog = listOf(entry), installed = mapOf("SEASIDE_TOWN" to 1))
        assertTrue(state.isInstalled(ConsoleTheme.SEASIDE_TOWN))
        assertTrue(state.hasUpdate(ConsoleTheme.SEASIDE_TOWN))
        assertFalse(state.copy(installed = mapOf("SEASIDE_TOWN" to 2)).hasUpdate(ConsoleTheme.SEASIDE_TOWN))
        assertFalse(state.hasUpdate(ConsoleTheme.NIGHT_CITY))
    }

    @Test fun versionsRoundTrip() {
        val versions = mapOf("WOLF_SCHOOL" to 1, "NIGHT_CITY" to 4)
        assertEquals(versions, ThemeCatalog.parseVersions(ThemeCatalog.versionsJson(versions)))
        assertEquals(emptyMap<String, Int>(), ThemeCatalog.parseVersions("not json"))
    }

    private val games = setOf(ConsoleTheme.WOLF_SCHOOL, ConsoleTheme.SEASIDE_TOWN, ConsoleTheme.NIGHT_CITY)
    private val catalog = listOf(StoreTheme("WOLF_SCHOOL", "Wolf School", "", "", 1, 1, 1),
        StoreTheme("SEASIDE_TOWN", "Seaside Town", "", "", 1, 1, 1), StoreTheme("NIGHT_CITY", "Night City", "", "", 2, 1, 1))

    @Test fun choosingAThemeOnlyEverActsOnThatTheme() {
        val state = ThemeStoreState(catalog = catalog, installed = mapOf("WOLF_SCHOOL" to 1))
        for (theme in games - ConsoleTheme.WOLF_SCHOOL) {
            val choice = state.choose(theme, games)
            assertTrue("$theme: $choice", choice is ThemeChoice.Download && choice.entry.id == theme.name && choice.entry.theme == theme)
        }
        assertEquals(ThemeChoice.Apply(ConsoleTheme.WOLF_SCHOOL), state.choose(ConsoleTheme.WOLF_SCHOOL, games))
        assertEquals(ThemeChoice.Apply(ConsoleTheme.EMBER), state.choose(ConsoleTheme.EMBER, games))
        // Downloaded, but hserver has a newer picture: download again, still for that theme.
        val newer = state.copy(installed = mapOf("NIGHT_CITY" to 1)).choose(ConsoleTheme.NIGHT_CITY, games)
        assertTrue(newer is ThemeChoice.Download && newer.entry.id == "NIGHT_CITY")
    }

    @Test fun aGameThemeWithoutItsPictureNeverApplies() {
        val offline = ThemeStoreState(installed = mapOf("WOLF_SCHOOL" to 1))
        assertEquals(ThemeChoice.Unavailable, offline.choose(ConsoleTheme.SEASIDE_TOWN, games))
        assertEquals(ThemeChoice.Checking, offline.copy(loading = true).choose(ConsoleTheme.SEASIDE_TOWN, games))
        assertEquals(ThemeChoice.Busy, ThemeStoreState(catalog = catalog, downloading = "WOLF_SCHOOL").choose(ConsoleTheme.NIGHT_CITY, games))
        // Offline but downloaded: applies with its own picture.
        assertEquals(ThemeChoice.Apply(ConsoleTheme.WOLF_SCHOOL), offline.choose(ConsoleTheme.WOLF_SCHOOL, games))
    }

    @Test fun onlyPicturesTheStoreDownloadedCount() {
        // A picture picked by hand for Seaside Town (0.20-0.22) has no version: it is not Seaside Town's picture.
        assertEquals(mapOf("WOLF_SCHOOL" to 1), ThemeCatalog.downloaded(listOf("WOLF_SCHOOL", "SEASIDE_TOWN", "MIDNIGHT"), mapOf("WOLF_SCHOOL" to 1)))
    }
}
