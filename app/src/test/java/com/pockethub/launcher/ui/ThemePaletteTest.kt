package com.pockethub.launcher.ui

import androidx.compose.ui.graphics.Color
import com.pockethub.launcher.data.ConsoleTheme
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemePaletteTest {
    private fun Color.lum(): Double {
        fun channel(c: Float) = if (c <= 0.03928f) c / 12.92 else ((c + 0.055) / 1.055).pow(2.4)
        return 0.2126 * channel(red) + 0.7152 * channel(green) + 0.0722 * channel(blue)
    }
    private fun contrast(a: Color, b: Color) = (max(a.lum(), b.lum()) + 0.05) / (min(a.lum(), b.lum()) + 0.05)

    @Test fun everyThemeKeepsTextAndFocusReadable() {
        ConsoleTheme.entries.forEach { theme ->
            val p = palette(theme)
            fun check(what: String, color: Color, minimum: Double) = listOf(p.background, p.surface).forEach { under ->
                val ratio = contrast(color, under)
                assertTrue("${theme.title}: $what contrast $ratio < $minimum", ratio >= minimum)
            }
            check("text", p.foreground, 7.0)
            check("focus", p.accent, 4.5)
            check("selection", p.secondary, 3.0)
            check("muted text", p.muted, 4.0)
            check("warning", p.warning, 3.0)
            assertEquals("${theme.title}: light flag", p.background.lum() > 0.4, p.light)
        }
    }

    @Test fun themesHaveDistinctNamesAndLooks() {
        val themes = ConsoleTheme.entries
        assertEquals(themes.size, themes.map { it.title }.toSet().size)
        assertEquals(themes.size, themes.map { palette(it).run { listOf(background, accent, secondary) } }.toSet().size)
        assertEquals("Dot Matrix", ConsoleTheme.DOT_MATRIX.title)
        assertEquals("AMOLED", ConsoleTheme.AMOLED.title)
        assertTrue(themes.all { it.tagline.isNotBlank() })
    }
}
