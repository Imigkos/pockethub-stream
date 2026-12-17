package com.pockethub.launcher.ui

import androidx.compose.material3.Typography
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * Type voices. Every theme writes with one of its voices; screens ask for a role (display, title,
 * label...) and never for a family or a size, so a theme can change how the whole console reads.
 * The scale is tuned for a 7" 1080p screen held at arm's length: nothing a player must read is
 * smaller than 11sp, and body text sits at 14sp.
 */

@Immutable
internal data class ConsoleType(
    /** The one big name on a page: the focused game, a hero action. */
    val display: TextStyle,
    /** Page and dialog titles. */
    val title: TextStyle,
    /** Card and section headings. */
    val heading: TextStyle,
    /** Buttons, rows, chips: anything you act on. */
    val label: TextStyle,
    /** Running text and descriptions. */
    val body: TextStyle,
    /** Supporting lines under a label. */
    val caption: TextStyle,
    /** Counters, tags and hints. Never smaller than 11sp. */
    val micro: TextStyle,
    /** Clock, battery and counts: figures that change without making text jump. */
    val numeral: TextStyle,
    /** The same voice for stock Material components. */
    val material: Typography,
)

// Tracking is always in em: styles are interpolated as Home's bays open, and sp cannot mix with em.
private fun style(family: FontFamily, weight: FontWeight, size: Float, line: Float, tracking: TextUnit = 0.em, features: String? = null) =
    TextStyle(fontFamily = family, fontWeight = weight, fontSize = size.sp, lineHeight = line.sp, letterSpacing = tracking,
        fontFeatureSettings = features)

private fun typography(type: ConsoleTypeCore): Typography = Typography(
    displayLarge = type.display, displayMedium = type.display, displaySmall = type.title,
    headlineLarge = type.title, headlineMedium = type.title, headlineSmall = type.heading,
    titleLarge = type.heading, titleMedium = type.label, titleSmall = type.label,
    bodyLarge = type.body, bodyMedium = type.body, bodySmall = type.caption,
    labelLarge = type.label, labelMedium = type.caption, labelSmall = type.micro,
)

private class ConsoleTypeCore(val display: TextStyle, val title: TextStyle, val heading: TextStyle, val label: TextStyle, val body: TextStyle,
    val caption: TextStyle, val micro: TextStyle, val numeral: TextStyle) {
    fun build() = ConsoleType(display, title, heading, label, body, caption, micro, numeral, typography(this))
}

internal fun consoleType(voice: TypeVoice): ConsoleType {
    val sans = ConsoleFonts.barlow
    val narrow = ConsoleFonts.barlowCondensed
    val mono = FontFamily.Monospace
    return when (voice) {
        TypeVoice.SIGNAGE -> ConsoleTypeCore(
            display = style(narrow, FontWeight.SemiBold, 46f, 50f, (-0.01).em),
            title = style(narrow, FontWeight.SemiBold, 30f, 34f),
            heading = style(sans, FontWeight.SemiBold, 20f, 25f),
            label = style(sans, FontWeight.SemiBold, 15f, 20f),
            body = style(sans, FontWeight.Normal, 14f, 20f),
            caption = style(sans, FontWeight.Medium, 12.5f, 17f),
            micro = style(sans, FontWeight.SemiBold, 11f, 14f, 0.02.em),
            numeral = style(narrow, FontWeight.SemiBold, 15f, 18f, features = "tnum"),
        ).build()
        // Bold condensed with open tracking, the voice of scoreboards and arcade marquees.
        TypeVoice.ARCADE -> ConsoleTypeCore(
            display = style(narrow, FontWeight.Bold, 48f, 50f, 0.02.em),
            title = style(narrow, FontWeight.Bold, 31f, 34f, 0.03.em),
            heading = style(narrow, FontWeight.SemiBold, 22f, 26f, 0.02.em),
            label = style(sans, FontWeight.SemiBold, 15f, 20f, 0.01.em),
            body = style(sans, FontWeight.Normal, 14f, 20f),
            caption = style(sans, FontWeight.Medium, 12.5f, 17f, 0.01.em),
            micro = style(sans, FontWeight.Bold, 11f, 14f, 0.06.em),
            numeral = style(narrow, FontWeight.Bold, 15f, 18f, 0.02.em, "tnum"),
        ).build()
        TypeVoice.SOFT -> ConsoleTypeCore(
            display = style(ConsoleFonts.nunito, FontWeight.ExtraBold, 42f, 48f, (-0.01).em),
            title = style(ConsoleFonts.nunito, FontWeight.ExtraBold, 28f, 34f),
            heading = style(ConsoleFonts.nunito, FontWeight.Bold, 20f, 26f),
            label = style(ConsoleFonts.nunito, FontWeight.Bold, 15f, 20f),
            body = style(ConsoleFonts.nunito, FontWeight.Normal, 14f, 20f),
            caption = style(ConsoleFonts.nunito, FontWeight.SemiBold, 12.5f, 17f),
            micro = style(ConsoleFonts.nunito, FontWeight.Bold, 11f, 14f, 0.02.em),
            numeral = style(ConsoleFonts.nunito, FontWeight.ExtraBold, 15f, 18f, features = "tnum"),
        ).build()
        // VT323 is a bitmap face drawn small, so its sizes run about a third larger than the others.
        TypeVoice.TERMINAL -> ConsoleTypeCore(
            display = style(ConsoleFonts.vt323, FontWeight.Normal, 60f, 56f),
            title = style(ConsoleFonts.vt323, FontWeight.Normal, 40f, 40f),
            heading = style(ConsoleFonts.vt323, FontWeight.Normal, 28f, 28f),
            label = style(mono, FontWeight.Bold, 14f, 20f),
            body = style(mono, FontWeight.Normal, 13.5f, 20f),
            caption = style(mono, FontWeight.Normal, 12f, 17f),
            micro = style(mono, FontWeight.Bold, 11f, 14f),
            numeral = style(ConsoleFonts.vt323, FontWeight.Normal, 21f, 20f),
        ).build()
        TypeVoice.LCD -> ConsoleTypeCore(
            display = style(ConsoleFonts.pixelify, FontWeight.SemiBold, 40f, 46f),
            title = style(ConsoleFonts.pixelify, FontWeight.SemiBold, 27f, 32f),
            heading = style(ConsoleFonts.pixelify, FontWeight.Normal, 20f, 25f),
            label = style(mono, FontWeight.Bold, 14f, 20f),
            body = style(mono, FontWeight.Normal, 13.5f, 20f),
            caption = style(mono, FontWeight.Normal, 12f, 17f),
            micro = style(mono, FontWeight.Bold, 11f, 14f),
            numeral = style(ConsoleFonts.pixelify, FontWeight.SemiBold, 15f, 18f),
        ).build()
        // Cinzel is all capitals and wide, so its sizes run a little smaller and its tracking opens up.
        TypeVoice.CHRONICLE -> ConsoleTypeCore(
            display = style(ConsoleFonts.cinzel, FontWeight.Bold, 40f, 48f, 0.02.em),
            title = style(ConsoleFonts.cinzel, FontWeight.Bold, 26f, 32f, 0.03.em),
            heading = style(ConsoleFonts.cinzel, FontWeight.Medium, 19f, 25f, 0.02.em),
            label = style(sans, FontWeight.SemiBold, 15f, 20f, 0.01.em),
            body = style(sans, FontWeight.Normal, 14f, 20f),
            caption = style(sans, FontWeight.Medium, 12.5f, 17f, 0.01.em),
            micro = style(sans, FontWeight.Bold, 11f, 14f, 0.08.em),
            numeral = style(narrow, FontWeight.SemiBold, 15f, 18f, features = "tnum"),
        ).build()
        // Fredoka for everything with a voice (titles, labels, numbers), Nunito for reading.
        TypeVoice.ADVENTURE -> ConsoleTypeCore(
            display = style(ConsoleFonts.fredoka, FontWeight.Bold, 44f, 50f),
            title = style(ConsoleFonts.fredoka, FontWeight.Bold, 29f, 34f, 0.01.em),
            heading = style(ConsoleFonts.fredoka, FontWeight.SemiBold, 21f, 26f, 0.01.em),
            label = style(ConsoleFonts.fredoka, FontWeight.Medium, 15.5f, 20f, 0.01.em),
            body = style(ConsoleFonts.nunito, FontWeight.SemiBold, 14f, 20f),
            caption = style(ConsoleFonts.nunito, FontWeight.Bold, 12.5f, 17f),
            micro = style(ConsoleFonts.fredoka, FontWeight.SemiBold, 11.5f, 14f, 0.04.em),
            numeral = style(ConsoleFonts.fredoka, FontWeight.SemiBold, 15.5f, 18f, features = "tnum"),
        ).build()
        // Rajdhani is narrow and light-bodied, so it runs a size up, semi-bold at least, with open tracking on small text.
        TypeVoice.NETRUNNER -> ConsoleTypeCore(
            display = style(ConsoleFonts.rajdhani, FontWeight.Bold, 50f, 52f, 0.03.em),
            title = style(ConsoleFonts.rajdhani, FontWeight.Bold, 32f, 34f, 0.06.em),
            heading = style(ConsoleFonts.rajdhani, FontWeight.Bold, 22f, 26f, 0.04.em),
            label = style(ConsoleFonts.rajdhani, FontWeight.Bold, 16.5f, 20f, 0.03.em),
            body = style(ConsoleFonts.rajdhani, FontWeight.SemiBold, 15.5f, 20f, 0.01.em),
            caption = style(ConsoleFonts.rajdhani, FontWeight.SemiBold, 13.5f, 17f, 0.02.em),
            micro = style(ConsoleFonts.rajdhani, FontWeight.Bold, 12f, 14f, 0.12.em),
            numeral = style(ConsoleFonts.rajdhani, FontWeight.Bold, 16.5f, 18f, 0.04.em, "tnum"),
        ).build()
        // Uncial Antiqua is wide and has one weight, so it carries only the big lines; EB Garamond reads everything else.
        TypeVoice.ELVISH -> ConsoleTypeCore(
            display = style(ConsoleFonts.uncial, FontWeight.Normal, 40f, 48f, 0.01.em),
            title = style(ConsoleFonts.uncial, FontWeight.Normal, 26f, 32f, 0.01.em),
            heading = style(ConsoleFonts.uncial, FontWeight.Normal, 19f, 25f),
            label = style(ConsoleFonts.ebGaramond, FontWeight.SemiBold, 16.5f, 20f, 0.01.em),
            body = style(ConsoleFonts.ebGaramond, FontWeight.Medium, 15.5f, 20f),
            caption = style(ConsoleFonts.ebGaramond, FontWeight.Medium, 13.5f, 17f, 0.01.em),
            micro = style(ConsoleFonts.ebGaramond, FontWeight.SemiBold, 12f, 14f, 0.08.em),
            numeral = style(ConsoleFonts.ebGaramond, FontWeight.SemiBold, 16.5f, 18f, features = "lnum"),
        ).build()
        // Cormorant has a small x-height and hairline strokes, so it runs larger and never below semi-bold.
        TypeVoice.HALLOWED -> ConsoleTypeCore(
            display = style(ConsoleFonts.cormorantSc, FontWeight.Bold, 48f, 52f, 0.06.em),
            title = style(ConsoleFonts.cormorantSc, FontWeight.Bold, 31f, 34f, 0.08.em),
            heading = style(ConsoleFonts.cormorantSc, FontWeight.SemiBold, 23f, 26f, 0.06.em),
            label = style(ConsoleFonts.cormorantSc, FontWeight.Bold, 17.5f, 20f, 0.04.em),
            body = style(ConsoleFonts.cormorant, FontWeight.SemiBold, 16.5f, 20f, 0.01.em),
            caption = style(ConsoleFonts.cormorant, FontWeight.Bold, 14f, 17f, 0.01.em),
            micro = style(ConsoleFonts.cormorantSc, FontWeight.Bold, 12.5f, 14f, 0.12.em),
            numeral = style(ConsoleFonts.cormorant, FontWeight.Bold, 17.5f, 18f, features = "lnum"),
        ).build()
    }
}

internal val LocalConsoleType = staticCompositionLocalOf { consoleType(TypeVoice.SIGNAGE) }
