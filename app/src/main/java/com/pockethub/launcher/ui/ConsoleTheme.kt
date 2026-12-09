package com.pockethub.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.pockethub.launcher.data.ConsoleTheme

/**
 * accent marks focus and the primary action; secondary marks the current choice
 * (selected theme, filter, category, progress). glow only tints the empty backdrop.
 */
internal data class ConsolePalette(val background: Color, val surface: Color, val accent: Color, val secondary: Color, val glow: Color,
    val foreground: Color = Color(0xFFF2F4F7), val muted: Color = Color(0xFFADB8CA), val warning: Color = Color(0xFFFFAA88))
internal fun palette(theme: ConsoleTheme): ConsolePalette = when (theme) {
    ConsoleTheme.MIDNIGHT -> ConsolePalette(Color(0xFF0A1118), Color(0xFF18252E), Color(0xFFD3F779), Color(0xFF6FD8C4), Color(0xFF247569))
    ConsoleTheme.GLACIER -> ConsolePalette(Color(0xFF081326), Color(0xFF152A44), Color(0xFF88DFFF), Color(0xFFC4B5FF), Color(0xFF366CCF))
    ConsoleTheme.EMBER -> ConsolePalette(Color(0xFF1B0E14), Color(0xFF34202A), Color(0xFFFFBB80), Color(0xFFFF8BA0), Color(0xFFB63F53))
    // True black for OLED: unlit pixels everywhere except content. Pearl focus, violet selection, no backdrop glow.
    ConsoleTheme.AMOLED -> ConsolePalette(Color.Black, Color(0xFF141416), Color(0xFFF3F1EC), Color(0xFF9C8CFF), Color.Transparent,
        foreground = Color.White, muted = Color(0xFF9B9BA6), warning = Color(0xFFFF8A78))
}
internal val ConsoleTheme.title: String get() = if (this == ConsoleTheme.AMOLED) "AMOLED" else name.lowercase().replaceFirstChar { it.uppercase() }

internal val LocalConsolePalette = staticCompositionLocalOf { palette(ConsoleTheme.MIDNIGHT) }
internal val LocalReducedMotion = staticCompositionLocalOf { false }
internal val Ink: Color @Composable get() = LocalConsolePalette.current.background
internal val Panel: Color @Composable get() = LocalConsolePalette.current.surface
internal val Lime: Color @Composable get() = LocalConsolePalette.current.accent
internal val Second: Color @Composable get() = LocalConsolePalette.current.secondary
internal val Muted: Color @Composable get() = LocalConsolePalette.current.muted
internal val Cream: Color @Composable get() = LocalConsolePalette.current.foreground
internal val Coral: Color @Composable get() = LocalConsolePalette.current.warning

/** Snappy focus spring shared by tiles: settles in ~150 ms with a slight overshoot. */
internal fun <T> snappy() = spring<T>(dampingRatio = 0.62f, stiffness = Spring.StiffnessMediumLow * 2.5f)

@Composable
private fun fade(color: Color, spec: AnimationSpec<Color>): Color = animateColorAsState(color, spec, label = "palette").value

@Composable
internal fun ConsoleTheme(theme: ConsoleTheme, reducedMotion: Boolean, navigationSounds: Boolean = true, content: @Composable () -> Unit) {
    val target = palette(theme)
    // Crossfade the palette on theme change; static once settled, so idle cost is zero.
    val spec: AnimationSpec<Color> = if (reducedMotion) snap() else tween(280)
    val p = ConsolePalette(fade(target.background, spec), fade(target.surface, spec), fade(target.accent, spec), fade(target.secondary, spec),
        fade(target.glow, spec), fade(target.foreground, spec), fade(target.muted, spec), fade(target.warning, spec))
    CompositionLocalProvider(LocalConsolePalette provides p, LocalReducedMotion provides reducedMotion) {
        NavigationSounds(navigationSounds) {
            MaterialTheme(colorScheme = darkColorScheme(primary = p.accent, onPrimary = p.background, surface = p.surface,
                background = p.background, onSurface = p.foreground, secondary = p.secondary, onSecondary = p.background), content = content)
        }
    }
}
