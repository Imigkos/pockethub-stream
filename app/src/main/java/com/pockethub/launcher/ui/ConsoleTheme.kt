package com.pockethub.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.pockethub.launcher.data.ConsoleTheme
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/** What the empty backdrop draws behind the pages. Static: drawn once, redrawn only while a theme crossfades. */
internal enum class Backdrop { NONE, GLOW, GRID, SCANLINES, PIXELS, WAVES, SUN, BOKEH, STRIPES }

/**
 * accent marks focus and the primary action; secondary marks the current choice
 * (selected theme, filter, category, progress). glow tints the empty backdrop.
 * light themes get a light Material scheme; mono themes set every text style in monospace.
 */
internal data class ConsolePalette(val background: Color, val surface: Color, val accent: Color, val secondary: Color, val glow: Color,
    val foreground: Color = Color(0xFFF2F4F7), val muted: Color = Color(0xFFADB8CA), val warning: Color = Color(0xFFFFAA88),
    val backdrop: Backdrop = Backdrop.GLOW, val light: Boolean = false, val mono: Boolean = false)

private fun c(argb: Long) = Color(argb)

internal fun palette(theme: ConsoleTheme): ConsolePalette = when (theme) {
    ConsoleTheme.MIDNIGHT -> ConsolePalette(c(0xFF0A1118), c(0xFF18252E), c(0xFFD3F779), c(0xFF6FD8C4), c(0xFF247569))
    ConsoleTheme.GLACIER -> ConsolePalette(c(0xFF081326), c(0xFF152A44), c(0xFF88DFFF), c(0xFFC4B5FF), c(0xFF366CCF))
    ConsoleTheme.EMBER -> ConsolePalette(c(0xFF1B0E14), c(0xFF34202A), c(0xFFFFBB80), c(0xFFFF8BA0), c(0xFFB63F53))
    // True black for OLED: unlit pixels everywhere except content. Pearl focus, violet selection, no backdrop.
    ConsoleTheme.AMOLED -> ConsolePalette(Color.Black, c(0xFF141416), c(0xFFF3F1EC), c(0xFF9C8CFF), Color.Transparent,
        foreground = Color.White, muted = c(0xFF9B9BA6), warning = c(0xFFFF8A78), backdrop = Backdrop.NONE)
    ConsoleTheme.NEON -> ConsolePalette(c(0xFF0E0620), c(0xFF1F1038), c(0xFFFF4FB4), c(0xFF3CE8F0), c(0xFF8C2BD9),
        foreground = c(0xFFFBF2FF), muted = c(0xFFB9A6D6), warning = c(0xFFFFB86B), backdrop = Backdrop.GRID)
    ConsoleTheme.PHOSPHOR -> ConsolePalette(c(0xFF030B06), c(0xFF0C1E13), c(0xFF45FF8A), c(0xFFFFC53D), c(0xFF0F5A2A),
        foreground = c(0xFFD6FFE4), muted = c(0xFF7FB592), warning = c(0xFFFF8A65), backdrop = Backdrop.SCANLINES, mono = true)
    ConsoleTheme.DOT_MATRIX -> ConsolePalette(c(0xFFC9D3A3), c(0xFFB2BE85), c(0xFF1F3A12), c(0xFF8B2C5A), c(0xFF8E9F58),
        foreground = c(0xFF1C2610), muted = c(0xFF46552A), warning = c(0xFF9C2A12), backdrop = Backdrop.PIXELS, light = true, mono = true)
    ConsoleTheme.PAPER -> ConsolePalette(c(0xFFF4F1EA), c(0xFFFFFFFF), c(0xFF2F5BEA), c(0xFFC24414), c(0xFFB8C8FF),
        foreground = c(0xFF1A1C20), muted = c(0xFF5D6470), warning = c(0xFFB8321A), light = true)
    ConsoleTheme.SAKURA -> ConsolePalette(c(0xFF1C1018), c(0xFF30202A), c(0xFFFFB3D1), c(0xFF9FE6C9), c(0xFFC24E82),
        foreground = c(0xFFFFF1F6), muted = c(0xFFCDAFBE), backdrop = Backdrop.BOKEH)
    ConsoleTheme.MOSS -> ConsolePalette(c(0xFF0B130D), c(0xFF1A281D), c(0xFFEED67A), c(0xFF8ED47F), c(0xFF2E6A3A),
        foreground = c(0xFFEEF5E8), muted = c(0xFFA3B8A0))
    ConsoleTheme.ABYSS -> ConsolePalette(c(0xFF021420), c(0xFF0A2A3D), c(0xFF5CF2DF), c(0xFFFFCF6B), c(0xFF0F6EA8),
        foreground = c(0xFFE8F8FF), muted = c(0xFF93B6C7), backdrop = Backdrop.WAVES)
    ConsoleTheme.SUNSET -> ConsolePalette(c(0xFF1D0E26), c(0xFF32193F), c(0xFFFFC76B), c(0xFFFF6E95), c(0xFFC2456E),
        foreground = c(0xFFFFF3EC), muted = c(0xFFC9AFC4), backdrop = Backdrop.SUN)
    ConsoleTheme.CRIMSON -> ConsolePalette(c(0xFF0F0A0B), c(0xFF221718), c(0xFFFF4A5A), c(0xFFF2E3C6), c(0xFF8E1F2B),
        foreground = c(0xFFFAF3F0), muted = c(0xFFB9A9A8), warning = c(0xFFFFB067))
    ConsoleTheme.GRAPE -> ConsolePalette(c(0xFF150F26), c(0xFF261C42), c(0xFFD6C8FF), c(0xFFFFD36E), c(0xFF5B3FB8),
        foreground = c(0xFFF6F2FF), muted = c(0xFFB0A6CF), backdrop = Backdrop.BOKEH)
    ConsoleTheme.MOCHA -> ConsolePalette(c(0xFF17110D), c(0xFF2A201A), c(0xFFF2C894), c(0xFF9ED0B5), c(0xFF7A4A2A),
        foreground = c(0xFFF7EEE6), muted = c(0xFFBCA99A))
    ConsoleTheme.VOLT -> ConsolePalette(c(0xFF0C0C0E), c(0xFF1C1C21), c(0xFFF8E71C), c(0xFF2EE6FF), c(0xFF4A4A12),
        foreground = c(0xFFF5F5F0), muted = c(0xFFA7A7A0), warning = c(0xFFFF7A59), backdrop = Backdrop.STRIPES)
}

internal val ConsoleTheme.title: String get() = if (this == ConsoleTheme.AMOLED) "AMOLED"
    else name.split('_').joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.uppercase() } }

/** One line on the theme's character, shown beside the Theme row while you browse. */
internal val ConsoleTheme.tagline: String get() = when (this) {
    ConsoleTheme.MIDNIGHT -> "Deep teal night with a lime cursor."
    ConsoleTheme.GLACIER -> "Ice blue and lavender over navy."
    ConsoleTheme.EMBER -> "Warm coals: peach focus, rose highlights."
    ConsoleTheme.AMOLED -> "True black. Only content lights pixels."
    ConsoleTheme.NEON -> "Synthwave grid in hot pink and cyan."
    ConsoleTheme.PHOSPHOR -> "Green CRT terminal: scanlines and a monospace font."
    ConsoleTheme.DOT_MATRIX -> "Light olive LCD with a pixel grid and monospace text."
    ConsoleTheme.PAPER -> "Light: warm paper with ink blue focus."
    ConsoleTheme.SAKURA -> "Cherry blossom pink with mint highlights."
    ConsoleTheme.MOSS -> "Forest green with a golden cursor."
    ConsoleTheme.ABYSS -> "Deep sea waves, aqua focus, sunlit gold."
    ConsoleTheme.SUNSET -> "A striped retro sun on violet dusk."
    ConsoleTheme.CRIMSON -> "Competitive red on charcoal."
    ConsoleTheme.GRAPE -> "Purple handheld shell with lemon highlights."
    ConsoleTheme.MOCHA -> "Coffee browns with a latte cursor."
    ConsoleTheme.VOLT -> "Hazard yellow and electric blue over diagonal stripes."
}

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

private val SansTypography = Typography()
private val MonoTypography: Typography by lazy {
    fun TextStyle.mono() = copy(fontFamily = FontFamily.Monospace)
    with(SansTypography) {
        Typography(displayLarge = displayLarge.mono(), displayMedium = displayMedium.mono(), displaySmall = displaySmall.mono(),
            headlineLarge = headlineLarge.mono(), headlineMedium = headlineMedium.mono(), headlineSmall = headlineSmall.mono(),
            titleLarge = titleLarge.mono(), titleMedium = titleMedium.mono(), titleSmall = titleSmall.mono(),
            bodyLarge = bodyLarge.mono(), bodyMedium = bodyMedium.mono(), bodySmall = bodySmall.mono(),
            labelLarge = labelLarge.mono(), labelMedium = labelMedium.mono(), labelSmall = labelSmall.mono())
    }
}

@Composable
private fun fade(color: Color, spec: AnimationSpec<Color>): Color = animateColorAsState(color, spec, label = "palette").value

/**
 * Every Material colour role comes from the palette, so stock components (text fields, menus,
 * switches, sliders, progress bars, snackbars) match the theme instead of falling back to
 * Material's purple defaults.
 */
internal fun colorScheme(p: ConsolePalette): ColorScheme {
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

private fun Color.blend(other: Color, amount: Float): Color = other.copy(alpha = amount).compositeOver(this)

@Composable
internal fun ConsoleTheme(theme: ConsoleTheme, reducedMotion: Boolean, navigationSounds: Boolean = true, content: @Composable () -> Unit) {
    val target = palette(theme)
    // Crossfade the palette on theme change; static once settled, so idle cost is zero.
    val spec: AnimationSpec<Color> = if (reducedMotion) snap() else tween(280)
    val p = ConsolePalette(fade(target.background, spec), fade(target.surface, spec), fade(target.accent, spec), fade(target.secondary, spec),
        fade(target.glow, spec), fade(target.foreground, spec), fade(target.muted, spec), fade(target.warning, spec),
        target.backdrop, target.light, target.mono)
    val scheme = colorScheme(p)
    CompositionLocalProvider(LocalConsolePalette provides p, LocalReducedMotion provides reducedMotion) {
        NavigationSounds(navigationSounds) {
            MaterialTheme(colorScheme = scheme, typography = if (p.mono) MonoTypography else SansTypography, content = content)
        }
    }
}

/** The theme's backdrop when no background image is set. Every layer is faint: the pages sit on top. */
internal fun DrawScope.drawBackdrop(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    fun glow(alpha: Float = 0.16f) {
        drawCircle(p.glow.copy(alpha = alpha), w * 0.5f, Offset(w * 0.70f, h * 0.4f))
        drawCircle(p.accent.copy(alpha = 0.035f), w * 0.28f, Offset(w * 0.80f, h * 0.80f))
    }
    when (p.backdrop) {
        Backdrop.NONE -> Unit
        Backdrop.GLOW -> glow()
        Backdrop.GRID -> {
            // A synthwave floor: rails run to a vanishing point, rungs close up towards the horizon.
            val horizon = h * 0.56f
            drawRect(Brush.verticalGradient(listOf(Color.Transparent, p.glow.copy(alpha = 0.32f)), h * 0.15f, horizon), Offset(0f, h * 0.15f), Size(w, horizon - h * 0.15f))
            val line = p.accent.copy(alpha = 0.22f)
            val stroke = 1.dp.toPx()
            for (i in -14..14) drawLine(line, Offset(w / 2 + i * w * 0.012f, horizon), Offset(w / 2 + i * w * 0.14f, h), stroke)
            for (k in 1..12) { val t = k / 12f; val y = horizon + (h - horizon) * t * t; drawLine(line, Offset(0f, y), Offset(w, y), stroke) }
            drawLine(p.secondary.copy(alpha = 0.55f), Offset(0f, horizon), Offset(w, horizon), 1.5f * stroke)
        }
        Backdrop.SCANLINES -> {
            glow(0.14f)
            val gap = 3.dp.toPx()
            val line = p.accent.copy(alpha = 0.035f)
            var y = 0f
            while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), gap / 3); y += gap }
            // The tube's dark corners.
            drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), Offset(w / 2, h / 2), max(w, h) * 0.72f))
        }
        Backdrop.PIXELS -> {
            glow(0.22f)
            val gap = 4.dp.toPx()
            val line = p.foreground.copy(alpha = 0.04f)
            var x = 0f
            while (x < w) { drawLine(line, Offset(x, 0f), Offset(x, h), 1f); x += gap }
            var y = 0f
            while (y < h) { drawLine(line, Offset(0f, y), Offset(w, y), 1f); y += gap }
        }
        Backdrop.WAVES -> {
            glow(0.12f)
            for (i in 0..2) {
                val base = h * (0.52f + i * 0.13f)
                val amp = h * 0.035f * (1 + i * 0.4f)
                val path = Path().apply {
                    moveTo(0f, base)
                    for (s in 1..48) { val x = w * s / 48; lineTo(x, base + amp * sin(x / w * 2 * PI.toFloat() * (1.1f + i * 0.35f) + i * 1.7f)) }
                    lineTo(w, h); lineTo(0f, h); close()
                }
                drawPath(path, (if (i == 1) p.accent else p.glow).copy(alpha = if (i == 1) 0.05f else 0.12f))
            }
        }
        Backdrop.SUN -> {
            val r = h * 0.3f
            val centre = Offset(w * 0.62f, h * 0.6f)
            drawCircle(p.glow.copy(alpha = 0.2f), r * 1.7f, centre)
            drawCircle(Brush.verticalGradient(listOf(p.accent.copy(alpha = 0.4f), p.secondary.copy(alpha = 0.4f)), centre.y - r, centre.y + r), r, centre)
            for (k in 0..5) {
                val y = centre.y + r * (0.08f + k * 0.16f)
                drawRect(p.background, Offset(centre.x - r, y), Size(2 * r, (2f + k * 1.6f) * density))
            }
        }
        Backdrop.BOKEH -> {
            glow(0.12f)
            // Fixed positions so the scene never shifts: x, y, radius as fractions of the width.
            listOf(floatArrayOf(0.12f, 0.22f, 0.07f), floatArrayOf(0.3f, 0.75f, 0.11f), floatArrayOf(0.52f, 0.3f, 0.05f),
                floatArrayOf(0.68f, 0.62f, 0.09f), floatArrayOf(0.86f, 0.2f, 0.06f), floatArrayOf(0.92f, 0.82f, 0.12f),
                floatArrayOf(0.44f, 0.9f, 0.04f), floatArrayOf(0.06f, 0.6f, 0.05f)).forEachIndexed { i, (x, y, r) ->
                drawCircle((if (i % 3 == 0) p.secondary else p.accent).copy(alpha = 0.06f + (i % 3) * 0.02f), w * r, Offset(w * x, h * y))
            }
        }
        Backdrop.STRIPES -> {
            glow(0.12f)
            val gap = 56.dp.toPx()
            val line = p.accent.copy(alpha = 0.04f)
            var x = 0f
            while (x < w + h) { drawLine(line, Offset(x, 0f), Offset(x - h, h), 16.dp.toPx()); x += gap }
        }
    }
}
