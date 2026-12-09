package com.pockethub.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics

/** Small offline vector illustrations; no extra bitmap cache or network requests. */
@Composable
internal fun ConsoleArtwork(slug: String, modifier: Modifier = Modifier) {
    val accent = Lime
    Canvas(modifier.semantics { contentDescription = "Console illustration: $slug" }) {
        val factor = minOf(size.width / 320f, size.height / 220f)
        withTransform({
            translate((size.width - 320 * factor) / 2, (size.height - 220 * factor) / 2)
            scale(factor, factor, Offset.Zero)
        }) { hardware(slug, accent) }
    }
}

private fun DrawScope.hardware(slug: String, accent: Color) {
    val shell = Color(0xFFB4BDC8)
    val light = Color(0xFFDCE2E9)
    val dark = Color(0xFF313D4D)
    val screen = Color(0xFF10292C)
    fun panel(x: Float, y: Float, w: Float, h: Float, color: Color, r: Float = 12f) =
        drawRoundRect(color, Offset(x, y), Size(w, h), CornerRadius(r))
    fun dot(x: Float, y: Float, r: Float, color: Color) = drawCircle(color, r, Offset(x, y))
    fun cross(x: Float, y: Float) {
        panel(x - 5, y - 16, 10f, 32f, dark, 2f)
        panel(x - 16, y - 5, 32f, 10f, dark, 2f)
    }
    fun pad(x: Float, y: Float, w: Float = 126f) {
        panel(x, y, w, 46f, shell, 20f)
        cross(x + 25, y + 23)
        dot(x + w - 24, y + 16, 5f, accent); dot(x + w - 36, y + 30, 5f, dark)
    }
    drawOval(Color.Black.copy(alpha = 0.22f), Offset(35f, 190f), Size(250f, 18f))
    when (slug) {
        "recent" -> {
            drawCircle(shell, 68f, Offset(160f, 103f), style = Stroke(12f))
            drawArc(accent, 190f, 130f, false, Offset(92f, 35f), Size(136f, 136f), style = Stroke(12f))
            drawLine(light, Offset(160f, 103f), Offset(160f, 62f), 9f)
            drawLine(light, Offset(160f, 103f), Offset(194f, 123f), 9f)
            panel(202f, 146f, 53f, 36f, dark)
            drawPath(Path().apply { moveTo(222f, 154f); lineTo(237f, 164f); lineTo(222f, 174f); close() }, accent)
        }
        "gba", "psp", "vita", "gamegear", "switch" -> {
            val handheld = if (slug == "gba") Color(0xFF6A66A0) else dark
            panel(19f, 48f, 282f, 132f, handheld, 34f)
            panel(73f, 61f, 174f, 105f, dark, 10f)
            panel(83f, 70f, 154f, 84f, screen, 5f)
            panel(90f, 77f, 140f, 68f, accent.copy(alpha = 0.12f), 4f)
            cross(46f, 111f)
            dot(274f, 96f, 9f, accent); dot(260f, 120f, 9f, shell)
            panel(112f, 158f, 20f, 4f, shell, 2f); panel(145f, 158f, 20f, 4f, shell, 2f)
            if (slug == "switch") {
                panel(20f, 49f, 43f, 130f, Color(0xFF5C9BA6), 20f)
                panel(257f, 49f, 43f, 130f, Color(0xFFB77678), 20f)
                dot(42f, 90f, 11f, dark); dot(278f, 132f, 11f, dark)
            }
        }
        "gb", "gbc", "nds", "3ds" -> {
            val folding = slug == "nds" || slug == "3ds"
            panel(88f, 13f, 144f, 192f, if (slug == "gbc") Color(0xFF697EA5) else shell, 18f)
            panel(103f, 28f, 114f, 91f, dark, 10f)
            panel(113f, 38f, 94f, 69f, if (folding) screen else Color(0xFF83977B), 4f)
            if (folding) {
                panel(94f, 119f, 132f, 5f, dark, 2f)
                panel(122f, 132f, 76f, 48f, screen, 3f)
                cross(108f, 155f); dot(213f, 148f, 5f, accent)
            } else {
                cross(120f, 153f); dot(201f, 144f, 9f, accent); dot(180f, 159f, 9f, dark)
                panel(137f, 185f, 18f, 5f, dark, 2f); panel(163f, 185f, 18f, 5f, dark, 2f)
            }
        }
        "ps2", "wii", "ps3", "ps4", "ps5", "xbox-series-x" -> {
            panel(105f, 15f, 110f, 160f, dark, 6f)
            panel(112f, 15f, 12f, 160f, shell, 3f)
            for (n in 0..7) panel(132f, 33f + n * 12f, 67f, 3f, shell.copy(alpha = 0.25f), 1f)
            panel(131f, 143f, 61f, 3f, accent, 1f)
            dot(201f, 157f, 3f, accent)
            pad(96f, 167f)
        }
        "dreamcast", "saturn", "ps", "psx", "ps1", "gamecube", "gc", "xbox" -> {
            panel(58f, 38f, 204f, 122f, if (slug == "gamecube" || slug == "gc") Color(0xFF706B99) else shell, 19f)
            panel(69f, 46f, 182f, 96f, light, 15f)
            dot(160f, 91f, 41f, dark.copy(alpha = 0.16f))
            drawCircle(dark.copy(alpha = 0.45f), 39f, Offset(160f, 91f), style = Stroke(2f))
            if (slug == "dreamcast") drawArc(Color(0xFFE59B73), 10f, 630f, false, Offset(143f, 75f), Size(33f, 33f), style = Stroke(5f))
            else dot(160f, 91f, 8f, accent)
            dot(84f, 127f, 7f, dark); dot(237f, 127f, 5f, accent)
            panel(82f, 147f, 55f, 6f, dark, 3f); panel(183f, 147f, 55f, 6f, dark, 3f)
            pad(98f, 166f)
        }
        "nes", "snes", "sfam", "n64", "genesis", "megadrive", "sms", "pce", "a26" -> {
            panel(41f, 51f, 238f, 106f, if (slug == "genesis") dark else shell, 15f)
            panel(57f, 60f, 206f, 66f, dark.copy(alpha = 0.5f), 9f)
            panel(91f, 52f, 138f, 11f, dark, 3f)
            panel(108f, 27f, 104f, 37f, shell, 5f)
            panel(118f, 32f, 84f, 16f, accent.copy(alpha = 0.6f), 2f)
            panel(65f, 138f, 34f, 8f, dark, 3f)
            dot(253f, 142f, 4f, accent)
            pad(97f, 166f)
        }
        else -> {
            panel(74f, 32f, 172f, 117f, dark, 18f)
            panel(87f, 44f, 146f, 91f, screen, 8f)
            drawPath(Path().apply { moveTo(144f, 66f); lineTo(183f, 90f); lineTo(144f, 113f); close() }, accent)
            pad(98f, 165f)
        }
    }
}
