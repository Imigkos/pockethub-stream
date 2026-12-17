package com.pockethub.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import com.pockethub.launcher.data.ConsoleTheme

/*
 * The theme engine. A theme is more than colours: each one picks a palette, a type voice, a corner
 * language, a cursor style and a backdrop, so switching themes changes how the whole console feels.
 * Everything here is plain Compose, shared with the desktop preview harness; Android-only pieces
 * (fonts from resources, the Material colour scheme, sounds) live in ConsoleThemeAndroid.kt.
 */

/** What the empty backdrop draws behind the pages. Static: drawn once, redrawn only while a theme crossfades. */
internal enum class Backdrop { NONE, GLOW, GRID, SCANLINES, PIXELS, WAVES, SUN, BOKEH, STRIPES, PRISM, BLUEPRINT, SPEAKER, AURORA, SMOKE, SEASIDE, NIGHT_CITY, ONE_RING, HALLOWNEST }

/**
 * accent marks focus and the primary action; secondary marks the current choice
 * (selected theme, filter, category, progress). glow tints the empty backdrop.
 * light themes get a light Material scheme; mono themes set interface text in monospace.
 */
internal data class ConsolePalette(val background: Color, val surface: Color, val accent: Color, val secondary: Color, val glow: Color,
    val foreground: Color = Color(0xFFF2F4F7), val muted: Color = Color(0xFFADB8CA), val warning: Color = Color(0xFFFFAA88),
    val backdrop: Backdrop = Backdrop.GLOW, val light: Boolean = false, val mono: Boolean = false) {
    /** A raised surface: rows, chips and buttons that sit on a panel. */
    val raised: Color get() = foreground.copy(alpha = if (light) 0.06f else 0.07f).compositeOver(surface)
    /** Hairlines that separate without drawing attention. */
    val hairline: Color get() = foreground.copy(alpha = if (light) 0.14f else 0.09f)
    /** Text and icons placed on a filled accent or secondary. */
    val onAccent: Color get() = background
}

/** How a theme writes: the families and treatments for display and interface text. */
internal enum class TypeVoice {
    /** Barlow with Barlow Condensed titles: road-sign clarity, the default. */
    SIGNAGE,
    /** Condensed bold titles with open tracking, for the competitive themes. */
    ARCADE,
    /** Nunito: rounded and friendly. */
    SOFT,
    /** VT323 titles over monospace, a green-screen terminal. */
    TERMINAL,
    /** Pixelify Sans titles over monospace, a handheld LCD. */
    LCD,
    /** Cinzel's carved capitals for titles over Barlow, an old-world chronicle. */
    CHRONICLE,
    /** Fredoka's bubbly rounded letters over Nunito: a sunny adventure handbook. */
    ADVENTURE,
    /** Rajdhani's squared, narrow technical face everywhere: a netrunner's HUD. */
    NETRUNNER,
    /** Uncial Antiqua's half-uncials for titles over EB Garamond: a page from an elvish chronicle. */
    ELVISH,
    /** Cormorant's thin, sharp small capitals over Cormorant Garamond: an old kingdom's inscriptions. */
    HALLOWED
}

/** The corner language of panels, tiles and buttons. */
internal enum class CornerStyle { ROUNDED, PILLOWED, CUT, SQUARE, PIXEL,
    /** Big soft corners with one tucked in, like a speech bubble or a dialogue box. */
    BUBBLE,
    /** Square corners with one hard chamfer at the bottom right, like a HUD panel. */
    CHAMFER,
    /** Tall round shoulders over square feet, like an elvish doorway. */
    ARCH,
    /** Two opposite corners swept wide and two kept sharp, like a shell or a leaf. */
    SHELL }

/** How the cursor shows where you are. */
internal enum class FocusStyle {
    /** A ring of light with a soft bloom, like the handheld's lit sticks. */
    GLOW,
    /** Corner brackets that close in on the target, a reticle. */
    BRACKETS,
    /** A ring that runs through every hue and spins once when it lands. */
    PRISM,
    /** Inverse video: the focused item fills with the accent, like a terminal cursor. */
    INVERT,
    /** A hard pixel frame with a block shadow. */
    BLOCK,
    /** A crisp ink outline with a lifted shadow, no glow. */
    INK,
    /** A thick rounded outline with a bobbing arrow at its left, like a menu cursor in a handheld adventure. */
    POINTER,
    /** A hard frame that glitches in with offset cyan and red ghosts, then settles with a scan bar at its side. */
    GLITCH,
    /** A warm gold band whose inscription writes itself along the edges as focus lands, glowing like heated gold. */
    INSCRIPTION,
    /** A pale soul-light with curling hooks at either side and motes of light drifting up around it. */
    SOUL
}

/** The interface sounds a theme plays. */
internal enum class SoundSet {
    /** Soft ticks and chimes. */
    STANDARD,
    /** Steel rings, a blade and a bell. */
    STEEL,
    /** Toy-like chimes and bubble pops. */
    SEASIDE,
    /** Digital clicks, glitches and synth chirps. */
    NIGHT_CITY,
    /** Struck gold, a harp of the elves and a dark horn. */
    RING,
    /** Soft glassy chimes that echo as in a cavern. */
    HALLOWNEST
}

internal data class ConsoleLook(val theme: ConsoleTheme, val palette: ConsolePalette, val voice: TypeVoice, val corners: CornerStyle, val focus: FocusStyle,
    val sounds: SoundSet = SoundSet.STANDARD) {
    /** Whether artwork may tint the page behind it. AMOLED keeps unlit pixels unlit. */
    val ambientArt: Boolean get() = palette.backdrop != Backdrop.NONE
    /** Themes built around a picture: the theme store on hserver keeps it, and the drawn backdrop stands in until it is downloaded. */
    val wantsArtwork: Boolean get() = theme in StoreThemes
}

/** Themes whose artwork comes from the theme store (Settings > Appearance > Choose theme), never from the app itself. */
internal val StoreThemes = setOf(ConsoleTheme.WOLF_SCHOOL, ConsoleTheme.SEASIDE_TOWN, ConsoleTheme.NIGHT_CITY,
    ConsoleTheme.ONE_RING, ConsoleTheme.HALLOWNEST)

private fun c(argb: Long) = Color(argb)

internal fun look(theme: ConsoleTheme): ConsoleLook = when (theme) {
    ConsoleTheme.MIDNIGHT -> ConsoleLook(theme, ConsolePalette(c(0xFF0A1118), c(0xFF18252E), c(0xFFD3F779), c(0xFF6FD8C4), c(0xFF247569)),
        TypeVoice.SIGNAGE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    ConsoleTheme.GLACIER -> ConsoleLook(theme, ConsolePalette(c(0xFF081326), c(0xFF152A44), c(0xFF88DFFF), c(0xFFC4B5FF), c(0xFF366CCF)),
        TypeVoice.SIGNAGE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    ConsoleTheme.EMBER -> ConsoleLook(theme, ConsolePalette(c(0xFF1B0E14), c(0xFF34202A), c(0xFFFFBB80), c(0xFFFF8BA0), c(0xFFB63F53)),
        TypeVoice.SIGNAGE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    // True black for OLED: unlit pixels everywhere except content. Pearl focus, violet selection, no backdrop.
    ConsoleTheme.AMOLED -> ConsoleLook(theme, ConsolePalette(Color.Black, c(0xFF141416), c(0xFFF3F1EC), c(0xFF9C8CFF), Color.Transparent,
        foreground = Color.White, muted = c(0xFF9B9BA6), warning = c(0xFFFF8A78), backdrop = Backdrop.NONE),
        TypeVoice.SIGNAGE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    ConsoleTheme.NEON -> ConsoleLook(theme, ConsolePalette(c(0xFF0E0620), c(0xFF1F1038), c(0xFFFF4FB4), c(0xFF3CE8F0), c(0xFF8C2BD9),
        foreground = c(0xFFFBF2FF), muted = c(0xFFB9A6D6), warning = c(0xFFFFB86B), backdrop = Backdrop.GRID),
        TypeVoice.ARCADE, CornerStyle.CUT, FocusStyle.GLOW)
    ConsoleTheme.PHOSPHOR -> ConsoleLook(theme, ConsolePalette(c(0xFF030B06), c(0xFF0C1E13), c(0xFF45FF8A), c(0xFFFFC53D), c(0xFF0F5A2A),
        foreground = c(0xFFD6FFE4), muted = c(0xFF7FB592), warning = c(0xFFFF8A65), backdrop = Backdrop.SCANLINES, mono = true),
        TypeVoice.TERMINAL, CornerStyle.SQUARE, FocusStyle.INVERT)
    ConsoleTheme.DOT_MATRIX -> ConsoleLook(theme, ConsolePalette(c(0xFFC9D3A3), c(0xFFB2BE85), c(0xFF1F3A12), c(0xFF8B2C5A), c(0xFF8E9F58),
        foreground = c(0xFF1C2610), muted = c(0xFF46552A), warning = c(0xFF9C2A12), backdrop = Backdrop.PIXELS, light = true, mono = true),
        TypeVoice.LCD, CornerStyle.PIXEL, FocusStyle.BLOCK)
    ConsoleTheme.PAPER -> ConsoleLook(theme, ConsolePalette(c(0xFFF4F1EA), c(0xFFFFFFFF), c(0xFF2F5BEA), c(0xFFC24414), c(0xFFB8C8FF),
        foreground = c(0xFF1A1C20), muted = c(0xFF5D6470), warning = c(0xFFB8321A), light = true),
        TypeVoice.SIGNAGE, CornerStyle.SQUARE, FocusStyle.INK)
    ConsoleTheme.SAKURA -> ConsoleLook(theme, ConsolePalette(c(0xFF1C1018), c(0xFF30202A), c(0xFFFFB3D1), c(0xFF9FE6C9), c(0xFFC24E82),
        foreground = c(0xFFFFF1F6), muted = c(0xFFCDAFBE), backdrop = Backdrop.BOKEH),
        TypeVoice.SOFT, CornerStyle.PILLOWED, FocusStyle.GLOW)
    ConsoleTheme.MOSS -> ConsoleLook(theme, ConsolePalette(c(0xFF0B130D), c(0xFF1A281D), c(0xFFEED67A), c(0xFF8ED47F), c(0xFF2E6A3A),
        foreground = c(0xFFEEF5E8), muted = c(0xFFA3B8A0)),
        TypeVoice.SIGNAGE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    ConsoleTheme.ABYSS -> ConsoleLook(theme, ConsolePalette(c(0xFF021420), c(0xFF0A2A3D), c(0xFF5CF2DF), c(0xFFFFCF6B), c(0xFF0F6EA8),
        foreground = c(0xFFE8F8FF), muted = c(0xFF93B6C7), backdrop = Backdrop.WAVES),
        TypeVoice.SIGNAGE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    ConsoleTheme.SUNSET -> ConsoleLook(theme, ConsolePalette(c(0xFF1D0E26), c(0xFF32193F), c(0xFFFFC76B), c(0xFFFF6E95), c(0xFFC2456E),
        foreground = c(0xFFFFF3EC), muted = c(0xFFC9AFC4), backdrop = Backdrop.SUN),
        TypeVoice.ARCADE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    ConsoleTheme.CRIMSON -> ConsoleLook(theme, ConsolePalette(c(0xFF0F0A0B), c(0xFF221718), c(0xFFFF4A5A), c(0xFFF2E3C6), c(0xFF8E1F2B),
        foreground = c(0xFFFAF3F0), muted = c(0xFFB9A9A8), warning = c(0xFFFFB067), backdrop = Backdrop.STRIPES),
        TypeVoice.ARCADE, CornerStyle.CUT, FocusStyle.BRACKETS)
    ConsoleTheme.GRAPE -> ConsoleLook(theme, ConsolePalette(c(0xFF150F26), c(0xFF261C42), c(0xFFD6C8FF), c(0xFFFFD36E), c(0xFF5B3FB8),
        foreground = c(0xFFF6F2FF), muted = c(0xFFB0A6CF), backdrop = Backdrop.BOKEH),
        TypeVoice.SOFT, CornerStyle.PILLOWED, FocusStyle.GLOW)
    ConsoleTheme.MOCHA -> ConsoleLook(theme, ConsolePalette(c(0xFF17110D), c(0xFF2A201A), c(0xFFF2C894), c(0xFF9ED0B5), c(0xFF7A4A2A),
        foreground = c(0xFFF7EEE6), muted = c(0xFFBCA99A)),
        TypeVoice.SOFT, CornerStyle.PILLOWED, FocusStyle.INK)
    ConsoleTheme.VOLT -> ConsoleLook(theme, ConsolePalette(c(0xFF0C0C0E), c(0xFF1C1C21), c(0xFFF8E71C), c(0xFF2EE6FF), c(0xFF4A4A12),
        foreground = c(0xFFF5F5F0), muted = c(0xFFA7A7A0), warning = c(0xFFFF7A59), backdrop = Backdrop.STRIPES),
        TypeVoice.ARCADE, CornerStyle.CUT, FocusStyle.BRACKETS)
    // The handheld's lit sticks as a theme: graphite, a cyan cursor that runs through every hue, magenta selection.
    ConsoleTheme.PRISM -> ConsoleLook(theme, ConsolePalette(c(0xFF0B0B12), c(0xFF181824), c(0xFF8EF6FF), c(0xFFFF8AD8), c(0xFF6B4BFF),
        foreground = c(0xFFF5F5FB), muted = c(0xFFA9A9C0), warning = c(0xFFFFB46B), backdrop = Backdrop.PRISM),
        TypeVoice.ARCADE, CornerStyle.CUT, FocusStyle.PRISM)
    // A technical drawing: blueprint blue, chalk lines, a highlighter cursor that frames targets like crop marks.
    ConsoleTheme.BLUEPRINT -> ConsoleLook(theme, ConsolePalette(c(0xFF0F3460), c(0xFF184479), c(0xFFFFE27A), c(0xFF9FE7FF), c(0xFF2D6FB8),
        foreground = c(0xFFF4F8FF), muted = c(0xFFB4C8E6), warning = c(0xFFFFAA8A), backdrop = Backdrop.BLUEPRINT),
        TypeVoice.SIGNAGE, CornerStyle.SQUARE, FocusStyle.BRACKETS)
    // Light: warm grey handheld plastic with a speaker grille, deep purple focus and red selection.
    ConsoleTheme.CARTRIDGE -> ConsoleLook(theme, ConsolePalette(c(0xFFD8D5CE), c(0xFFECEAE5), c(0xFF4B2A86), c(0xFFB3263F), c(0xFFA9A49A),
        foreground = c(0xFF1D1B21), muted = c(0xFF55515C), warning = c(0xFF9C3B00), backdrop = Backdrop.SPEAKER, light = true),
        TypeVoice.SOFT, CornerStyle.PILLOWED, FocusStyle.INK)
    // Northern lights over a polar night: violet focus, mint selection.
    ConsoleTheme.AURORA -> ConsoleLook(theme, ConsolePalette(c(0xFF060C16), c(0xFF111D2C), c(0xFFC3A8FF), c(0xFF74F0BE), c(0xFF1E7D6B),
        foreground = c(0xFFEEF5FF), muted = c(0xFFA2B4CA), warning = c(0xFFFFB37A), backdrop = Backdrop.AURORA),
        TypeVoice.SIGNAGE, CornerStyle.ROUNDED, FocusStyle.GLOW)
    // Made for dark fantasy artwork: charcoal and steel, a blood red cursor that glows like a lit eye, blade-cut corners.
    ConsoleTheme.WOLF_SCHOOL -> ConsoleLook(theme, ConsolePalette(c(0xFF0A0B0D), c(0xFF1A1C20), c(0xFFFF4D4D), c(0xFFC7CDD6), c(0xFF5E0F14),
        foreground = c(0xFFF0F1F3), muted = c(0xFFA4A9B1), warning = c(0xFFFFB067), backdrop = Backdrop.SMOKE),
        TypeVoice.CHRONICLE, CornerStyle.CUT, FocusStyle.GLOW, SoundSet.STEEL)
    // A sunny harbour town: sky and sea, a life-ring red cursor that points like a handheld adventure's menu, bubbly letters.
    ConsoleTheme.SEASIDE_TOWN -> ConsoleLook(theme, ConsolePalette(c(0xFFEAF5FC), c(0xFFFFFFFF), c(0xFFC62F2F), c(0xFF0B6E80), c(0xFF8FD0F0),
        foreground = c(0xFF102A43), muted = c(0xFF3F5A73), warning = c(0xFFA8400E), backdrop = Backdrop.SEASIDE, light = true),
        TypeVoice.ADVENTURE, CornerStyle.BUBBLE, FocusStyle.POINTER, SoundSet.SEASIDE)
    // A megacity at night: acid yellow on black, cyan data, chamfered HUD panels and a cursor that glitches in.
    ConsoleTheme.NIGHT_CITY -> ConsoleLook(theme, ConsolePalette(c(0xFF090B0C), c(0xFF14181A), c(0xFFFCEE0A), c(0xFF00E5F0), c(0xFF4A4710),
        foreground = c(0xFFF3F6F2), muted = c(0xFF9AA7A6), warning = c(0xFFFF4F5E), backdrop = Backdrop.NIGHT_CITY),
        TypeVoice.NETRUNNER, CornerStyle.CHAMFER, FocusStyle.GLITCH, SoundSet.NIGHT_CITY)
    // The Ring on cracked rock: gold on charcoal, ember light in the cracks, an inscription that glows as focus lands.
    ConsoleTheme.ONE_RING -> ConsoleLook(theme, ConsolePalette(c(0xFF0E0C0B), c(0xFF1C1815), c(0xFFF0B84E), c(0xFFFF7B2E), c(0xFF5C2A0C),
        foreground = c(0xFFF5EAD6), muted = c(0xFFB9A98E), warning = c(0xFFFF5A3C), backdrop = Backdrop.ONE_RING),
        TypeVoice.ELVISH, CornerStyle.ARCH, FocusStyle.INSCRIPTION, SoundSet.RING)
    // A forgotten kingdom underground: inky blues, a white mask of a cursor glowing with soul, chimes that echo.
    ConsoleTheme.HALLOWNEST -> ConsoleLook(theme, ConsolePalette(c(0xFF060A17), c(0xFF0F1830), c(0xFFF2F6FF), c(0xFF8EC2FF), c(0xFF1F4592),
        foreground = c(0xFFE8EEFA), muted = c(0xFF93A2C2), warning = c(0xFFFF9B5C), backdrop = Backdrop.HALLOWNEST),
        TypeVoice.HALLOWED, CornerStyle.SHELL, FocusStyle.SOUL, SoundSet.HALLOWNEST)
}

internal fun palette(theme: ConsoleTheme): ConsolePalette = look(theme).palette

internal val ConsoleTheme.title: String get() = if (this == ConsoleTheme.AMOLED) "AMOLED"
    else if (this == ConsoleTheme.ONE_RING) "The One Ring"
    else name.split('_').joinToString(" ") { word -> word.lowercase().replaceFirstChar { it.uppercase() } }

/** One line on the theme's character, shown beside the Theme row while you browse. */
internal val ConsoleTheme.tagline: String get() = when (this) {
    ConsoleTheme.MIDNIGHT -> "Deep teal night with a lime cursor that glows."
    ConsoleTheme.GLACIER -> "Ice blue and lavender over navy."
    ConsoleTheme.EMBER -> "Warm coals: peach focus, rose highlights."
    ConsoleTheme.AMOLED -> "True black. Only content lights pixels."
    ConsoleTheme.NEON -> "Synthwave grid, hot pink tubes and cut corners."
    ConsoleTheme.PHOSPHOR -> "Green-screen terminal: scanlines and an inverse-video cursor."
    ConsoleTheme.DOT_MATRIX -> "Light olive LCD with pixel corners and a block cursor."
    ConsoleTheme.PAPER -> "Light: warm paper, square corners and an ink outline."
    ConsoleTheme.SAKURA -> "Cherry blossom pink, soft corners, rounded letters."
    ConsoleTheme.MOSS -> "Forest green with a golden cursor."
    ConsoleTheme.ABYSS -> "Deep sea waves, aqua focus, sunlit gold."
    ConsoleTheme.SUNSET -> "A striped retro sun on violet dusk."
    ConsoleTheme.CRIMSON -> "Competitive red on charcoal, with a targeting cursor."
    ConsoleTheme.GRAPE -> "Purple handheld shell with lemon highlights."
    ConsoleTheme.MOCHA -> "Coffee browns, rounded letters and a latte outline."
    ConsoleTheme.VOLT -> "Hazard yellow and electric blue over diagonal stripes."
    ConsoleTheme.PRISM -> "Graphite with a cursor that runs through every colour."
    ConsoleTheme.BLUEPRINT -> "A technical drawing: chalk lines and crop-mark focus."
    ConsoleTheme.CARTRIDGE -> "Light: grey handheld plastic with a speaker grille."
    ConsoleTheme.AURORA -> "Northern lights over a polar night."
    ConsoleTheme.WOLF_SCHOOL -> "Steel and blood red in the smoke, with carved letters and ringing steel."
    ConsoleTheme.SEASIDE_TOWN -> "A sunny harbour town: bubbly letters, a pointing cursor and chimes."
    ConsoleTheme.NIGHT_CITY -> "Acid yellow on black: HUD panels, a glitching cursor and synth clicks."
    ConsoleTheme.ONE_RING -> "Gold on ember-cracked rock: elvish letters, a glowing inscription and a harp."
    ConsoleTheme.HALLOWNEST -> "Inky blue depths: thin carved letters, a soul-lit cursor and echoing chimes."
}

internal val LocalConsoleLook = staticCompositionLocalOf { look(ConsoleTheme.MIDNIGHT) }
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

/** A calmer spring for layout that moves, such as Home's bays opening. */
internal fun <T> settle() = spring<T>(dampingRatio = 0.86f, stiffness = Spring.StiffnessMediumLow)

/** Material's emphasized deceleration: fast out of the gate, gentle landing. */
internal val Emphasized = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)

@Composable
private fun fade(color: Color, spec: AnimationSpec<Color>): Color = animateColorAsState(color, spec, label = "palette").value

/**
 * Provides the theme's look to everything below: the palette (crossfading on change), type voice, shapes
 * and cursor style, and a Material theme mapped onto the palette so stock components match.
 */
@Composable
internal fun ProvideConsoleLook(theme: ConsoleTheme, reducedMotion: Boolean, content: @Composable () -> Unit) {
    val target = look(theme)
    // Crossfade the palette on theme change; static once settled, so idle cost is zero.
    val spec: AnimationSpec<Color> = if (reducedMotion) snap() else tween(280)
    val t = target.palette
    val p = ConsolePalette(fade(t.background, spec), fade(t.surface, spec), fade(t.accent, spec), fade(t.secondary, spec),
        fade(t.glow, spec), fade(t.foreground, spec), fade(t.muted, spec), fade(t.warning, spec), t.backdrop, t.light, t.mono)
    val current = target.copy(palette = p)
    val type = remember(target.voice) { consoleType(target.voice) }
    val shapes = remember(target.corners) { consoleShapes(target.corners) }
    CompositionLocalProvider(LocalConsoleLook provides current, LocalConsolePalette provides p, LocalReducedMotion provides reducedMotion,
        LocalConsoleType provides type, LocalConsoleShapes provides shapes) {
        MaterialTheme(colorScheme = consoleColorScheme(p), typography = type.material, content = content)
    }
}

/** Shorthand for the current look's pieces. */
internal object Console {
    val look: ConsoleLook @Composable get() = LocalConsoleLook.current
    val palette: ConsolePalette @Composable get() = LocalConsolePalette.current
    val type: ConsoleType @Composable get() = LocalConsoleType.current
    val shapes: ConsoleShapes @Composable get() = LocalConsoleShapes.current
    val reducedMotion: Boolean @Composable get() = LocalReducedMotion.current
}

/** Blends [other] over this colour by [amount]. */
internal fun Color.blend(other: Color, amount: Float): Color = other.copy(alpha = amount.coerceIn(0f, 1f)).compositeOver(this)

@Immutable
internal data class Tone(val color: Color, val pulsing: Boolean = false)
