package com.pockethub.launcher.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.sin

/*
 * Backdrops: the scenery behind the pages when no background image is set. Every layer is faint and
 * still, so the pages read first and an idle screen costs nothing. Positions are fixed fractions of
 * the screen so a scene never shifts between visits.
 */

/** The theme's backdrop when no background image is set. */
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
        Backdrop.PRISM -> prism(p)
        Backdrop.BLUEPRINT -> blueprint(p)
        Backdrop.SPEAKER -> speaker(p)
        Backdrop.AURORA -> aurora(p)
        Backdrop.SMOKE -> smoke(p)
        Backdrop.SEASIDE -> seaside(p)
        Backdrop.NIGHT_CITY -> nightCity(p)
        Backdrop.ONE_RING -> oneRing(p)
        Backdrop.HALLOWNEST -> hallownest(p)
    }
}

/** Light split by a prism: a spectral wash across the screen and a few refracted rays. */
private fun DrawScope.prism(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    drawCircle(p.glow.copy(alpha = 0.14f), w * 0.42f, Offset(w * 0.78f, h * 0.18f))
    val spectrum = listOf(0xFFFF6B8A, 0xFFFFB36B, 0xFFF6F08E, 0xFF8EFFB4, 0xFF8EF6FF, 0xFF8EA8FF, 0xFFC68EFF).map { Color(it).copy(alpha = 0.075f) }
    drawRect(Brush.linearGradient(listOf(Color.Transparent) + spectrum + Color.Transparent, start = Offset(w * 0.30f, 0f), end = Offset(w * 0.98f, h)))
    // Rays fanning out from a point above the screen's top edge.
    val source = Offset(w * 0.56f, -h * 0.25f)
    val stroke = 1.dp.toPx()
    for (i in 0..6) {
        val end = Offset(w * (0.55f + i * 0.075f), h)
        drawLine(spectrum[i].copy(alpha = 0.10f), source, end, stroke)
    }
}

/** A technical drawing: a fine grid with heavier major lines, a circle with its construction lines, a dimension rule. */
private fun DrawScope.blueprint(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    val minor = 12.dp.toPx()
    val fine = p.foreground.copy(alpha = 0.035f)
    val major = p.foreground.copy(alpha = 0.075f)
    var x = 0f
    var i = 0
    while (x < w) { drawLine(if (i % 5 == 0) major else fine, Offset(x, 0f), Offset(x, h), 1f); x += minor; i++ }
    var y = 0f
    i = 0
    while (y < h) { drawLine(if (i % 5 == 0) major else fine, Offset(0f, y), Offset(w, y), 1f); y += minor; i++ }
    val line = p.foreground.copy(alpha = 0.12f)
    val stroke = Stroke(1.dp.toPx())
    val centre = Offset(w * 0.80f, h * 0.64f)
    val r = h * 0.24f
    drawCircle(line, r, centre, style = stroke)
    drawCircle(line, r * 0.62f, centre, style = stroke)
    drawLine(line, Offset(centre.x - r * 1.25f, centre.y), Offset(centre.x + r * 1.25f, centre.y), 1.dp.toPx())
    drawLine(line, Offset(centre.x, centre.y - r * 1.25f), Offset(centre.x, centre.y + r * 1.25f), 1.dp.toPx())
    // A dimension rule under the circle, with end ticks.
    val ruleY = centre.y + r * 1.42f
    val tick = 6.dp.toPx()
    drawLine(line, Offset(centre.x - r, ruleY), Offset(centre.x + r, ruleY), 1.dp.toPx())
    drawLine(line, Offset(centre.x - r, ruleY - tick), Offset(centre.x - r, ruleY + tick), 1.dp.toPx())
    drawLine(line, Offset(centre.x + r, ruleY - tick), Offset(centre.x + r, ruleY + tick), 1.dp.toPx())
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.28f)), Offset(w / 2, h / 2), max(w, h) * 0.75f))
}

/** Handheld plastic: a moulded grille of speaker holes and a recessed band, lit from above. */
private fun DrawScope.speaker(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.22f), Color.Transparent, Color.Black.copy(alpha = 0.05f))))
    val hole = 3.2f.dp.toPx()
    val pitch = 13.dp.toPx()
    val origin = Offset(w * 0.80f, h * 0.60f)
    val shadow = p.foreground.copy(alpha = 0.16f)
    val rim = Color.White.copy(alpha = 0.55f)
    for (row in 0 until 8) for (col in 0 until 8) {
        // A disc of holes: skip the corners of the 8x8 block.
        val dx = col - 3.5f
        val dy = row - 3.5f
        if (dx * dx + dy * dy > 15f) continue
        val c = Offset(origin.x + dx * pitch + (row % 2) * pitch / 2, origin.y + dy * pitch * 0.9f)
        drawCircle(rim, hole, c + Offset(0f, 1.dp.toPx()))
        drawCircle(shadow, hole, c)
    }
    // A recessed band across the top, like the seam above a cartridge slot.
    val bandY = h * 0.11f
    drawRoundRect(Color.Black.copy(alpha = 0.035f), Offset(w * 0.04f, bandY), Size(w * 0.92f, 2.dp.toPx()), CornerRadius(1.dp.toPx()))
    drawRoundRect(Color.White.copy(alpha = 0.5f), Offset(w * 0.04f, bandY + 2.dp.toPx()), Size(w * 0.92f, 1.dp.toPx()), CornerRadius(1.dp.toPx()))
}

/** Northern lights over a polar night: two curtains of light and a scatter of fixed stars. */
private fun DrawScope.aurora(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    // Fixed stars from a small deterministic sequence, so the sky is the same every visit.
    var seed = 0x2545F491L
    fun next(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) and 0xFFFF).toFloat() / 0xFFFF }
    repeat(46) {
        val x = next() * w
        val y = next() * h * 0.62f
        drawCircle(p.foreground.copy(alpha = 0.18f + next() * 0.32f), (0.6f + next() * 0.9f) * density, Offset(x, y))
    }
    fun curtain(colour: Color, base: Float, amp: Float, depth: Float, phase: Float, freq: Float, strength: Float) {
        val top = Path()
        val steps = 64
        top.moveTo(0f, base)
        for (s in 0..steps) {
            val x = w * s / steps
            val y = base + amp * sin(x / w * 2 * PI.toFloat() * freq + phase) + amp * 0.35f * sin(x / w * 2 * PI.toFloat() * freq * 2.7f + phase * 1.9f)
            top.lineTo(x, y)
        }
        for (s in steps downTo 0) {
            val x = w * s / steps
            val y = base + depth + amp * sin(x / w * 2 * PI.toFloat() * freq + phase) * 0.6f
            top.lineTo(x, y)
        }
        top.close()
        drawPath(top, Brush.verticalGradient(listOf(colour.copy(alpha = 0f), colour.copy(alpha = strength), colour.copy(alpha = strength * 0.25f)),
            base - amp - depth * 0.2f, base + depth + amp))
    }
    curtain(p.secondary, h * 0.30f, h * 0.06f, h * 0.30f, 0.6f, 1.15f, 0.16f)
    curtain(p.accent, h * 0.22f, h * 0.05f, h * 0.22f, 2.4f, 0.8f, 0.10f)
    drawCircle(p.glow.copy(alpha = 0.10f), w * 0.45f, Offset(w * 0.5f, h * 1.05f))
}

/** Dark smoke drifting from the left, a red ember glow inside it, and falling ash: stands in until a theme's artwork is set. */
private fun DrawScope.smoke(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    // A cold light behind the smoke, and the ember's glow low on the left.
    drawCircle(Brush.radialGradient(listOf(p.secondary.copy(alpha = 0.10f), Color.Transparent), Offset(w * 0.36f, h * 0.30f), w * 0.42f),
        w * 0.42f, Offset(w * 0.36f, h * 0.30f))
    drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.55f), p.glow.copy(alpha = 0.12f), Color.Transparent), Offset(w * 0.16f, h * 0.36f), w * 0.30f),
        w * 0.30f, Offset(w * 0.16f, h * 0.36f))
    drawCircle(Brush.radialGradient(listOf(p.accent.copy(alpha = 0.22f), Color.Transparent), Offset(w * 0.20f, h * 0.34f), w * 0.05f),
        w * 0.05f, Offset(w * 0.20f, h * 0.34f))
    // Wisps: soft bands that curl up and to the right, each fading out along its length.
    for (i in 0..4) {
        val base = h * (0.18f + i * 0.17f)
        val amp = h * (0.05f + i * 0.01f)
        val thick = h * (0.05f + (i % 2) * 0.03f)
        val path = Path().apply {
            val steps = 40
            moveTo(-w * 0.05f, base)
            for (s in 0..steps) {
                val x = w * (s / steps.toFloat()) * 0.85f
                lineTo(x, base - x / w * h * 0.16f + amp * sin(x / w * 2 * PI.toFloat() * (1.3f + i * 0.2f) + i * 1.3f))
            }
            for (s in steps downTo 0) {
                val x = w * (s / steps.toFloat()) * 0.85f
                lineTo(x, base + thick - x / w * h * 0.12f + amp * 0.7f * sin(x / w * 2 * PI.toFloat() * (1.3f + i * 0.2f) + i * 1.3f + 0.6f))
            }
            close()
        }
        drawPath(path, Brush.horizontalGradient(listOf(p.foreground.copy(alpha = 0.07f - i * 0.008f), p.foreground.copy(alpha = 0.025f), Color.Transparent), 0f, w * 0.85f))
    }
    // Ash: small fixed flecks from a deterministic sequence, a few lit by the ember.
    var seed = 0x5DEECE66DL
    fun next(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) and 0xFFFF).toFloat() / 0xFFFF }
    repeat(38) { k ->
        val x = w * (0.25f + next() * 0.75f)
        val y = next() * h
        val r = (0.8f + next() * 1.8f) * density
        val lit = k % 9 == 0
        drawRect((if (lit) p.accent else p.foreground).copy(alpha = if (lit) 0.35f else 0.10f + next() * 0.12f), Offset(x, y), Size(r * 1.6f, r))
    }
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.5f)), Offset(w * 0.45f, h * 0.45f), max(w, h) * 0.75f))
}

/** A harbour on a summer day: a high sky, round clouds, the sea with glints of sun, and gulls far off. Stands in until the artwork is downloaded. */
private fun DrawScope.seaside(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    drawRect(Brush.verticalGradient(listOf(p.glow.copy(alpha = 0.55f), p.glow.copy(alpha = 0.18f), Color.Transparent), 0f, h * 0.62f))
    drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0f)), Offset(w * 0.86f, h * 0.10f), w * 0.16f),
        w * 0.16f, Offset(w * 0.86f, h * 0.10f))
    // Clouds: clusters of white discs on a flat base, like a cartoon summer sky.
    fun cloud(cx: Float, cy: Float, r: Float, alpha: Float) {
        val white = Color.White.copy(alpha = alpha)
        listOf(-1.5f to 0.25f, -0.7f to -0.25f, 0.2f to -0.45f, 1.1f to -0.15f, 1.8f to 0.25f).forEach { (dx, dy) ->
            drawCircle(white, r * (1f - kotlin.math.abs(dy) * 0.3f), Offset(cx + dx * r, cy + dy * r))
        }
        drawRoundRect(white, Offset(cx - 2.2f * r, cy + 0.1f * r), Size(4.6f * r, 0.9f * r), CornerRadius(0.45f * r))
    }
    cloud(w * 0.70f, h * 0.24f, h * 0.06f, 0.85f)
    cloud(w * 0.36f, h * 0.14f, h * 0.035f, 0.7f)
    cloud(w * 0.93f, h * 0.38f, h * 0.045f, 0.75f)
    // Gulls: shallow Vs.
    val gull = p.foreground.copy(alpha = 0.28f)
    listOf(Triple(0.55f, 0.20f, 1f), Triple(0.60f, 0.16f, 0.7f), Triple(0.47f, 0.27f, 0.8f)).forEach { (x, y, k) ->
        val c = Offset(w * x, h * y)
        val span = 9.dp.toPx() * k
        val path = Path().apply { moveTo(c.x - span, c.y - span * 0.35f); quadraticBezierTo(c.x - span * 0.4f, c.y - span * 0.5f, c.x, c.y)
            quadraticBezierTo(c.x + span * 0.4f, c.y - span * 0.5f, c.x + span, c.y - span * 0.35f) }
        drawPath(path, gull, style = Stroke(1.6f.dp.toPx()))
    }
    // The sea: a deep band with lighter swells and short sun glints.
    val horizon = h * 0.66f
    drawRect(Brush.verticalGradient(listOf(p.secondary.copy(alpha = 0.30f), p.secondary.copy(alpha = 0.55f)), horizon, h), Offset(0f, horizon), Size(w, h - horizon))
    for (i in 0..5) {
        val y = horizon + (h - horizon) * (0.12f + i * 0.16f)
        val amp = 2.dp.toPx() + i * 0.6f.dp.toPx()
        val path = Path().apply {
            moveTo(0f, y)
            var x = 0f
            val step = w / 48
            while (x <= w) { lineTo(x, y + amp * sin(x / w * 2 * PI.toFloat() * (9f - i) + i)); x += step }
        }
        drawPath(path, Color.White.copy(alpha = 0.22f - i * 0.02f), style = Stroke(1.5f.dp.toPx()))
    }
    var seed = 0x1F2E3D4CL
    fun next(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) and 0xFFFF).toFloat() / 0xFFFF }
    repeat(28) {
        val x = w * (0.45f + next() * 0.55f)
        val y = horizon + (h - horizon) * next() * 0.7f
        drawRoundRect(Color.White.copy(alpha = 0.35f + next() * 0.35f), Offset(x, y), Size((6f + next() * 14f) * density, 1.6f * density), CornerRadius(density))
    }
}

/** A megacity at night: tower silhouettes with lit windows, haze in the acid yellow of the signs, and rain. Stands in until the artwork is downloaded. */
private fun DrawScope.nightCity(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.55f), Color.Transparent), Offset(w * 0.5f, h * 0.55f), w * 0.55f), w * 0.55f, Offset(w * 0.5f, h * 0.55f))
    drawCircle(Brush.radialGradient(listOf(p.secondary.copy(alpha = 0.10f), Color.Transparent), Offset(w * 0.12f, h * 0.2f), w * 0.3f), w * 0.3f, Offset(w * 0.12f, h * 0.2f))
    var seed = 0x2077L
    fun next(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) and 0xFFFF).toFloat() / 0xFFFF }
    // Two rows of towers: far ones paler, near ones darker and taller at the sides.
    for (row in 0..1) {
        var x = -w * 0.02f
        val tone = if (row == 0) p.surface.copy(alpha = 0.55f) else p.background.copy(alpha = 0.92f)
        while (x < w) {
            val width = w * (0.035f + next() * 0.05f)
            val edge = kotlin.math.abs(x / w - 0.5f) * 2f
            val height = h * (if (row == 0) 0.30f + next() * 0.25f else 0.18f + next() * 0.22f + edge * 0.25f)
            val top = h - height
            drawRect(tone, Offset(x, top), Size(width, height))
            // Lit windows: a few, in the sign colours.
            val cols = (width / (5.dp.toPx())).toInt().coerceAtLeast(1)
            val rows = (height / (7.dp.toPx())).toInt()
            for (r in 0 until rows) for (c in 0 until cols) if (next() < (if (row == 0) 0.06f else 0.035f)) {
                val lit = if (next() < 0.7f) p.accent else p.secondary
                drawRect(lit.copy(alpha = 0.25f + next() * 0.35f), Offset(x + c * 5.dp.toPx() + 1.dp.toPx(), top + r * 7.dp.toPx() + 2.dp.toPx()), Size(2.dp.toPx(), 2.5f.dp.toPx()))
            }
            x += width + w * 0.004f
        }
    }
    // Rain: thin slanted streaks over everything.
    repeat(90) {
        val x = next() * w
        val y = next() * h
        val len = (10f + next() * 22f) * density
        drawLine(p.secondary.copy(alpha = 0.05f + next() * 0.09f), Offset(x, y), Offset(x - len * 0.18f, y + len), 1f * density)
    }
    // A few horizontal glitch bars, like a damaged feed.
    repeat(4) {
        val y = next() * h
        drawRect(p.accent.copy(alpha = 0.05f), Offset(next() * w * 0.5f, y), Size(w * (0.2f + next() * 0.4f), 2.dp.toPx()))
    }
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), Offset(w * 0.5f, h * 0.5f), max(w, h) * 0.75f))
}

/** Rock cracked by heat: charcoal, ember-lit fissures, drifting sparks and smoke, and a faint gold ring. */
private fun DrawScope.oneRing(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    var seed = 0x0A1EL
    fun next(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) and 0xFFFF).toFloat() / 0xFFFF }
    drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.45f), Color.Transparent), Offset(w * 0.62f, h * 0.36f), w * 0.5f), w * 0.5f, Offset(w * 0.62f, h * 0.36f))
    // Fissures: short random walks that branch, a wide ember glow under a thin molten core.
    val px = 1.dp.toPx()
    repeat(11) { n ->
        var x = next() * w
        var y = next() * h
        var angle = next() * 2f * PI.toFloat()
        val path = Path().apply { moveTo(x, y) }
        val steps = 6 + (next() * 9).toInt()
        repeat(steps) {
            angle += (next() - 0.5f) * 1.4f
            val len = (10f + next() * 26f) * px
            x += kotlin.math.cos(angle) * len
            y += sin(angle) * len
            path.lineTo(x, y)
            if (next() < 0.25f) {
                val bx = x + kotlin.math.cos(angle + 1.2f) * len * 0.8f
                val by = y + sin(angle + 1.2f) * len * 0.8f
                path.lineTo(bx, by); path.moveTo(x, y)
            }
        }
        val strong = n % 3 == 0
        drawPath(path, p.secondary.copy(alpha = if (strong) 0.16f else 0.08f), style = Stroke(7f * px))
        drawPath(path, lerp(p.secondary, p.accent, 0.4f).copy(alpha = if (strong) 0.55f else 0.3f), style = Stroke(1.3f * px))
    }
    // The Ring, barely there: a gold band seen at an angle, warmest on its near rim.
    val centre = Offset(w * 0.64f, h * 0.36f)
    val rx = w * 0.15f
    val ry = h * 0.15f
    drawOval(p.accent.copy(alpha = 0.05f), Offset(centre.x - rx, centre.y - ry), Size(2 * rx, 2 * ry), style = Stroke(26f * px))
    drawOval(p.accent.copy(alpha = 0.16f), Offset(centre.x - rx, centre.y - ry), Size(2 * rx, 2 * ry), style = Stroke(9f * px))
    drawOval(lerp(p.accent, Color.White, 0.3f).copy(alpha = 0.22f), Offset(centre.x - rx, centre.y - ry + 4 * px), Size(2 * rx, 2 * ry), style = Stroke(1.5f * px))
    // Smoke low on the left, sparks rising everywhere.
    repeat(9) { drawCircle(p.muted.copy(alpha = 0.025f + next() * 0.02f), w * (0.05f + next() * 0.07f), Offset(next() * w * 0.4f, h * (0.45f + next() * 0.5f))) }
    repeat(60) {
        val x = next() * w
        val y = next() * h
        val len = (2f + next() * 9f) * px
        drawLine(lerp(p.secondary, p.accent, next()).copy(alpha = 0.2f + next() * 0.45f), Offset(x, y), Offset(x + len * 0.35f, y - len), 1.4f * px)
    }
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f)), Offset(w * 0.55f, h * 0.45f), max(w, h) * 0.72f))
}

/** A blue cavern forest: a shaft of pale light, dark trunks at the sides, glowing motes and undergrowth below. */
private fun DrawScope.hallownest(p: ConsolePalette) {
    val w = size.width
    val h = size.height
    var seed = 0x4B4EL
    fun next(): Float { seed = (seed * 6364136223846793005L + 1442695040888963407L); return ((seed ushr 33) and 0xFFFF).toFloat() / 0xFFFF }
    drawRect(Brush.verticalGradient(listOf(p.glow.copy(alpha = 0.55f), p.glow.copy(alpha = 0.18f), Color.Transparent), 0f, h))
    // The light from above, falling into the middle of the clearing.
    val shaft = Path().apply { moveTo(w * 0.42f, 0f); lineTo(w * 0.6f, 0f); lineTo(w * 0.72f, h); lineTo(w * 0.34f, h); close() }
    drawPath(shaft, Brush.verticalGradient(listOf(p.secondary.copy(alpha = 0.16f), p.secondary.copy(alpha = 0.02f)), 0f, h))
    drawCircle(Brush.radialGradient(listOf(p.secondary.copy(alpha = 0.18f), Color.Transparent), Offset(w * 0.52f, h * 0.45f), w * 0.3f), w * 0.3f, Offset(w * 0.52f, h * 0.45f))
    // Trunks: far ones pale and thin, near ones dark at the edges, leaning a little.
    val px = 1.dp.toPx()
    listOf(floatArrayOf(0.04f, 0.07f, 0.9f), floatArrayOf(0.17f, 0.035f, 0.35f), floatArrayOf(0.30f, 0.02f, 0.2f),
        floatArrayOf(0.74f, 0.025f, 0.25f), floatArrayOf(0.86f, 0.05f, 0.6f), floatArrayOf(0.97f, 0.08f, 0.95f)).forEach { (x, tw, dark) ->
        val lean = (next() - 0.5f) * w * 0.05f
        val trunk = Path().apply {
            moveTo(w * x - w * tw / 2 + lean, 0f); lineTo(w * x + w * tw / 2 + lean, 0f)
            lineTo(w * x + w * tw * 0.7f, h); lineTo(w * x - w * tw * 0.7f, h); close()
        }
        drawPath(trunk, lerp(p.surface, p.background, dark).copy(alpha = 0.55f + dark * 0.4f))
    }
    // Undergrowth: overlapping dark mounds along the bottom, with a pale rim where the light catches.
    repeat(16) {
        val x = next() * w
        val r = w * (0.04f + next() * 0.06f)
        val c = Offset(x, h + r * 0.35f - next() * h * 0.06f)
        drawCircle(p.secondary.copy(alpha = 0.10f), r + 2 * px, c)
        drawCircle(p.background.copy(alpha = 0.92f), r, c)
    }
    // Motes of light: a soft halo and a bright core.
    repeat(38) {
        val c = Offset(next() * w, next() * h * 0.92f)
        val big = next() < 0.2f
        drawCircle(p.secondary.copy(alpha = if (big) 0.12f else 0.07f), (if (big) 9f else 4f) * px, c)
        drawCircle(p.accent.copy(alpha = 0.35f + next() * 0.45f), (if (big) 2.2f else 1.2f) * px, c)
    }
    drawRect(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.55f)), Offset(w * 0.5f, h * 0.45f), max(w, h) * 0.75f))
}
