package com.pockethub.launcher.ui

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.pockethub.launcher.data.ConsoleTheme

/**
 * The app's theme root: the console look (palette, type voice, shapes, cursor) plus interface sounds.
 * The stream skin passes navigationSounds = false and plays its own.
 */
@Composable
internal fun ConsoleTheme(theme: ConsoleTheme, reducedMotion: Boolean, navigationSounds: Boolean = true, soundVolume: Int = 100, content: @Composable () -> Unit) {
    NavigationSounds(navigationSounds, look(theme).sounds, soundVolume / 100f) { ProvideConsoleLook(theme, reducedMotion, content) }
}

/** Every Material role mapped onto the palette, so stock components match the theme. */
internal fun consoleColorScheme(p: ConsolePalette): ColorScheme {
    val raised = p.surface.blend(p.foreground, 0.06f)
    val higher = p.surface.blend(p.foreground, 0.10f)
    val outline = p.muted.copy(alpha = 0.55f)
    val base = if (p.light) lightColorScheme() else darkColorScheme()
    return base.copy(
        primary = p.accent, onPrimary = p.background,
        primaryContainer = p.accent.copy(alpha = 0.22f).compositeOver(p.surface), onPrimaryContainer = p.foreground,
        inversePrimary = p.background,
        secondary = p.secondary, onSecondary = p.background,
        secondaryContainer = p.secondary.copy(alpha = 0.20f).compositeOver(p.surface), onSecondaryContainer = p.foreground,
        tertiary = p.secondary, onTertiary = p.background,
        tertiaryContainer = p.secondary.copy(alpha = 0.20f).compositeOver(p.surface), onTertiaryContainer = p.foreground,
        background = p.background, onBackground = p.foreground,
        surface = p.surface, onSurface = p.foreground,
        surfaceVariant = raised, onSurfaceVariant = p.muted,
        surfaceTint = Color.Transparent,
        inverseSurface = p.foreground, inverseOnSurface = p.background,
        error = p.warning, onError = p.background,
        errorContainer = p.warning.copy(alpha = 0.20f).compositeOver(p.surface), onErrorContainer = p.foreground,
        outline = outline, outlineVariant = p.muted.copy(alpha = 0.25f), scrim = Color.Black.copy(alpha = 0.6f),
        surfaceBright = higher, surfaceDim = p.background,
        surfaceContainerLowest = p.background, surfaceContainerLow = p.surface, surfaceContainer = p.surface,
        surfaceContainerHigh = raised, surfaceContainerHighest = higher)
}
