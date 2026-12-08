package com.pockethub.launcher.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.pockethub.launcher.data.ConsoleTheme

internal data class ConsolePalette(val background: Color, val surface: Color, val accent: Color, val glow: Color,
    val foreground: Color = Color(0xFFF2F4F7), val muted: Color = Color(0xFFADB8CA), val warning: Color = Color(0xFFFFAA88))
internal fun palette(theme: ConsoleTheme): ConsolePalette = when (theme) {
    ConsoleTheme.MIDNIGHT -> ConsolePalette(Color(0xFF0A1118), Color(0xFF18252E), Color(0xFFD3F779), Color(0xFF247569))
    ConsoleTheme.GLACIER -> ConsolePalette(Color(0xFF081326), Color(0xFF152A44), Color(0xFF88DFFF), Color(0xFF366CCF))
    ConsoleTheme.EMBER -> ConsolePalette(Color(0xFF1B0E14), Color(0xFF34202A), Color(0xFFFFBB80), Color(0xFFB63F53))
}
internal val LocalConsolePalette = staticCompositionLocalOf { palette(ConsoleTheme.MIDNIGHT) }
internal val LocalReducedMotion = staticCompositionLocalOf { false }
internal val Ink: Color @Composable get() = LocalConsolePalette.current.background
internal val Panel: Color @Composable get() = LocalConsolePalette.current.surface
internal val Lime: Color @Composable get() = LocalConsolePalette.current.accent
internal val Muted: Color @Composable get() = LocalConsolePalette.current.muted
internal val Cream: Color @Composable get() = LocalConsolePalette.current.foreground
internal val Coral: Color @Composable get() = LocalConsolePalette.current.warning

@Composable
internal fun ConsoleTheme(theme: ConsoleTheme, reducedMotion: Boolean, navigationSounds: Boolean = true, content: @Composable () -> Unit) {
    val p = palette(theme)
    CompositionLocalProvider(LocalConsolePalette provides p, LocalReducedMotion provides reducedMotion) {
        NavigationSounds(navigationSounds) {
            MaterialTheme(colorScheme = darkColorScheme(primary = p.accent, onPrimary = p.background, surface = p.surface,
                background = p.background, onSurface = p.foreground, secondary = p.glow, onSecondary = p.foreground), content = content)
        }
    }
}
