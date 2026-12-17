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
}
