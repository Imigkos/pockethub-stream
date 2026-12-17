package com.pockethub.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import kotlin.math.PI
import kotlin.math.sin

/*
 * The cursor. Whatever has focus is the brightest thing on screen: each theme marks it in its own
 * way (a glowing ring, closing brackets, a running rainbow, inverse video, a block frame or an ink
 * outline), and the focused element lifts above its neighbours. Only the focused element draws
 * anything, so a page full of tiles costs nothing while it sits still.
 */

/**
 * Marks this element as the cursor target when [focused]. Put it before clip and background so the
 * halo can draw outside the element's bounds. [shape] should match the element's own shape.
 */
internal fun Modifier.cursor(focused: Boolean, shape: Shape? = null, pressed: Boolean = false, lift: Boolean = true, gap: Dp = 3.dp): Modifier =
    composed {
        val look = LocalConsoleLook.current
        val reduced = LocalReducedMotion.current
        val outlineShape = shape ?: LocalConsoleShapes.current.medium
        val progress by animateFloatAsState(if (focused) 1f else 0f, if (reduced) snap() else snappy(), label = "cursor")
        val press by animateFloatAsState(if (pressed) 1f else 0f, if (reduced) snap() else tween(90), label = "press")
        val spin = remember { Animatable(0f) }
        if (look.focus == FocusStyle.PRISM) LaunchedEffect(focused, reduced) {
            if (focused && !reduced) { spin.snapTo(0f); spin.animateTo(1f, tween(1100, easing = Emphasized)) }
        }
        // The glitch runs once as focus lands, then the frame holds still.
        if (look.focus == FocusStyle.GLITCH) LaunchedEffect(focused, reduced) {
            if (focused && !reduced) { spin.snapTo(0f); spin.animateTo(1f, tween(420, easing = LinearEasing)) } else spin.snapTo(1f)
        }
        // The inscription writes itself once as focus lands, then glows still.
        if (look.focus == FocusStyle.INSCRIPTION) LaunchedEffect(focused, reduced) {
            if (focused && !reduced) { spin.snapTo(0f); spin.animateTo(1f, tween(900, easing = LinearEasing)) } else spin.snapTo(1f)
        }
        // Only the focused element loops (the pointer's bob, the soul's rising motes), so a still page costs nothing but that one element.
        val bob = if (look.focus == FocusStyle.POINTER && focused && !reduced)
            rememberInfiniteTransition(label = "pointer").animateFloat(0f, 1f, infiniteRepeatable(tween(520), RepeatMode.Reverse), label = "bob").value
        else if (look.focus == FocusStyle.SOUL && focused && !reduced)
            rememberInfiniteTransition(label = "soul").animateFloat(0f, 1f, infiniteRepeatable(tween(2600, easing = LinearEasing)), label = "motes").value
        else 0f
        val grow = if (!lift) 0f else when (look.focus) {
            FocusStyle.GLOW, FocusStyle.PRISM -> 0.04f
            FocusStyle.INK -> 0.03f
            FocusStyle.BRACKETS -> 0.02f
            FocusStyle.INVERT, FocusStyle.BLOCK -> 0f
            FocusStyle.POINTER -> 0.03f
            FocusStyle.GLITCH -> 0.015f
            FocusStyle.INSCRIPTION, FocusStyle.SOUL -> 0.03f
        }
        val rise = if (!lift) 0.dp else when (look.focus) {
            FocusStyle.BLOCK -> 2.dp
            FocusStyle.INK -> 3.dp
            else -> 0.dp
        }
        zIndex(if (focused) 1f else 0f)
            .graphicsLayer {
                val t = progress
                // Big targets (Home's bays) grow by a few dp at most, so they stay inside the page.
                val longest = maxOf(size.width, size.height)
                val g = if (longest > 0f) minOf(grow, 12.dp.toPx() / longest) else grow
                val dip = if (longest > 0f) minOf(0.03f, 14.dp.toPx() / longest) else 0.03f
                val s = (1f + g * t) * (1f - dip * press)
                scaleX = s
                scaleY = s
                translationY = -rise.toPx() * t
                if (look.focus == FocusStyle.INK && lift) {
                    this.shape = outlineShape
                    shadowElevation = 10.dp.toPx() * t.coerceIn(0f, 1f)
                    clip = false
                }
            }
            .drawWithCache {
                val inset = gap.toPx()
                val ring = outlineShape.createOutline(Size(size.width + 2 * inset, size.height + 2 * inset), layoutDirection, this)
                onDrawBehind {
                    val t = progress.coerceIn(0f, 1f)
                    if (t > 0.01f) drawCursor(look, ring, outlineShape, t, spin.value, gap.toPx(), bob)
                }
            }
    }

private fun DrawScope.around(inset: Float, block: DrawScope.() -> Unit) = translate(-inset, -inset, block)

/** The hues the prism cursor runs through, soft enough to sit beside text. */
private val PrismHues = listOf(0xFF8EF6FF, 0xFF8EA8FF, 0xFFC68EFF, 0xFFFF8AD8, 0xFFFFB38A, 0xFFF6F08E, 0xFF8EFFB4, 0xFF8EF6FF).map(::Color)

/** The prism's colour at [x] turns around the ring, wrapping. */
private fun prismHue(x: Float): Color {
    val n = PrismHues.size - 1
    val pos = ((x % 1f) + 1f) % 1f * n
    val i = pos.toInt().coerceAtMost(n - 1)
    return lerp(PrismHues[i], PrismHues[i + 1], pos - i)
}

private fun DrawScope.drawCursor(look: ConsoleLook, ring: Outline, shape: Shape, t: Float, spin: Float, gap: Float, bob: Float) {
    val p = look.palette
    when (look.focus) {
        FocusStyle.GLOW -> around(gap) {
            // A bloom faked with widening, fading strokes: cheap, and identical on every renderer.
            drawOutline(ring, p.accent.copy(alpha = 0.03f * t), style = Stroke(26.dp.toPx()))
            drawOutline(ring, p.accent.copy(alpha = 0.06f * t), style = Stroke(16.dp.toPx()))
            drawOutline(ring, p.accent.copy(alpha = 0.14f * t), style = Stroke(8.dp.toPx()))
            drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(2.5f.dp.toPx()))
        }
        FocusStyle.PRISM -> around(gap) {
            val centre = Offset(size.width / 2 + gap, size.height / 2 + gap)
            // Sampled finely so the colours can turn smoothly without rotating the shape itself.
            val stops = Array(25) { k -> (k / 24f) to prismHue(k / 24f - spin) }
            val brush = Brush.sweepGradient(*stops, center = centre)
            drawOutline(ring, brush, alpha = 0.05f * t, style = Stroke(20.dp.toPx()))
            drawOutline(ring, brush, alpha = 0.16f * t, style = Stroke(8.dp.toPx()))
            drawOutline(ring, brush, alpha = t, style = Stroke(3.dp.toPx()))
        }
        FocusStyle.BRACKETS -> {
            // Crop marks that close in on the target as it lands.
            val g = 11.dp.toPx() + (gap - 11.dp.toPx()) * t
            val arm = (minOf(size.width, size.height) * 0.22f).coerceIn(10.dp.toPx(), 24.dp.toPx())
            val stroke = Stroke(3.dp.toPx(), cap = StrokeCap.Square)
            val l = -g
            val top = -g
            val r = size.width + g
            val b = size.height + g
            val marks = Path().apply {
                moveTo(l, top + arm); lineTo(l, top); lineTo(l + arm, top)
                moveTo(r - arm, top); lineTo(r, top); lineTo(r, top + arm)
                moveTo(r, b - arm); lineTo(r, b); lineTo(r - arm, b)
                moveTo(l + arm, b); lineTo(l, b); lineTo(l, b - arm)
            }
            around(gap) { drawOutline(ring, p.accent.copy(alpha = 0.32f * t), style = Stroke(1.dp.toPx())) }
            drawPath(marks, p.accent.copy(alpha = 0.10f * t), style = Stroke(9.dp.toPx(), cap = StrokeCap.Square))
            drawPath(marks, p.accent.copy(alpha = t), style = stroke)
        }
        FocusStyle.INVERT -> around(gap) {
            drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(2.dp.toPx()))
        }
        FocusStyle.BLOCK -> {
            val off = 4.dp.toPx() * t
            around(gap) {
                translate(off, off) { drawOutline(ring, p.accent.copy(alpha = 0.30f * t)) }
                drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(3.dp.toPx()))
            }
        }
        FocusStyle.INK -> around(gap) {
            drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(2.dp.toPx()))
        }
        FocusStyle.POINTER -> {
            around(gap) {
                drawOutline(ring, p.accent.copy(alpha = 0.16f * t), style = Stroke(9.dp.toPx()))
                drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(3.dp.toPx()))
            }
            // The menu arrow, pointing in from the left and bobbing toward its target.
            val tipX = -gap - 4.dp.toPx() - bob * 4.dp.toPx() - (1f - t) * 10.dp.toPx()
            val cy = size.height / 2
            val half = 7.dp.toPx()
            val depth = 11.dp.toPx()
            val arrow = Path().apply { moveTo(tipX, cy); lineTo(tipX - depth, cy - half); lineTo(tipX - depth, cy + half); close() }
            translate(1.5f.dp.toPx(), 1.5f.dp.toPx()) { drawPath(arrow, p.foreground.copy(alpha = 0.25f * t)) }
            drawPath(arrow, p.accent.copy(alpha = t))
        }
        FocusStyle.GLITCH -> {
            // While the glitch runs the ghosts jump between fixed offsets; afterwards they sit a pixel or two out, like misregistered print.
            val running = spin < 1f
            val k = (spin * 7f).toInt()
            val jump = if (running) listOf(5f, -3f, 6f, -5f, 2f, -4f, 3f)[k % 7] else 1.5f
            val px = 1.dp.toPx()
            around(gap) {
                translate(-jump * px, 0.6f * jump * px) { drawOutline(ring, p.secondary.copy(alpha = 0.55f * t), style = Stroke(2.dp.toPx())) }
                translate(jump * px, -0.4f * jump * px) { drawOutline(ring, p.warning.copy(alpha = 0.45f * t), style = Stroke(2.dp.toPx())) }
                drawOutline(ring, p.accent.copy(alpha = 0.10f * t), style = Stroke(10.dp.toPx()))
                if (!running || k % 2 == 0) drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(2.5f.dp.toPx()))
            }
            // A scan bar down the left edge, the HUD's mark for the active row.
            val bar = 4.dp.toPx()
            drawRect(p.accent.copy(alpha = t), Offset(-gap - bar - 3.dp.toPx(), size.height * 0.18f), Size(bar, size.height * 0.64f))
        }
        FocusStyle.INSCRIPTION -> {
            around(gap) {
                // Heated gold: an ember bloom outside, a broad dim gold band, a bright hairline on its outer edge.
                drawOutline(ring, p.secondary.copy(alpha = 0.05f * t), style = Stroke(24.dp.toPx()))
                drawOutline(ring, p.accent.copy(alpha = 0.12f * t), style = Stroke(12.dp.toPx()))
                drawOutline(ring, p.accent.copy(alpha = 0.38f * t), style = Stroke(6.dp.toPx()))
                drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(1.5f.dp.toPx()))
            }
            // The inscription runs along the band's top and bottom, written left to right as focus lands.
            val ink = lerp(p.accent, Color.White, 0.55f).copy(alpha = t)
            drawInscription(-gap, gap, spin, ink)
            drawInscription(size.height + gap, gap, spin, ink, seed = 11)
        }
        FocusStyle.SOUL -> {
            around(gap) {
                drawOutline(ring, p.secondary.copy(alpha = 0.04f * t), style = Stroke(28.dp.toPx()))
                drawOutline(ring, p.secondary.copy(alpha = 0.09f * t), style = Stroke(16.dp.toPx()))
                drawOutline(ring, p.secondary.copy(alpha = 0.22f * t), style = Stroke(7.dp.toPx()))
                drawOutline(ring, p.accent.copy(alpha = t), style = Stroke(1.5f.dp.toPx()))
            }
            // Curling hooks at either side, pointing in like the ornaments of an old kingdom's menus.
            val cy = size.height / 2
            val reach = (1f - t) * 8.dp.toPx()
            val hook = soulHook(-gap - 4.dp.toPx() - reach, cy, 1.dp.toPx())
            drawPath(hook, p.accent.copy(alpha = t))
            scale(-1f, 1f, Offset(size.width / 2, cy)) { drawPath(hook, p.accent.copy(alpha = t)) }
            // Motes of soul drift up around the frame, each fading in and out on its own phase.
            val px = 1.dp.toPx()
            for (i in 0 until 7) {
                val phase = (bob + i / 7f) % 1f
                val x = size.width * (0.08f + 0.84f * ((i * 0.618f) % 1f))
                val y = size.height + gap - phase * (size.height + 2 * gap + 18 * px)
                val a = sin(phase * PI.toFloat()) * t
                drawCircle(p.secondary.copy(alpha = 0.25f * a), 4f * px, Offset(x, y))
                drawCircle(p.accent.copy(alpha = 0.9f * a), 1.6f * px, Offset(x, y))
            }
        }
    }
}

/**
 * A line of flowing, script-like strokes centred on [y]: bows, stems and dots, the same for every element.
 * [reveal] from 0 to 1 writes it from left to right.
 */
private fun DrawScope.drawInscription(y: Float, gap: Float, reveal: Float, ink: Color, seed: Int = 3) {
    val px = 1.dp.toPx()
    val left = size.width * 0.14f
    val right = size.width * 0.86f
    val step = 6.5f * px
    val count = ((right - left) / step).toInt()
    if (count < 3) return
    val shown = (count * reveal).toInt().coerceAtMost(count)
    val h = 2.2f * px
    val path = Path()
    for (j in 0 until shown) {
        val x = left + j * step
        val k = (j * 7 + seed) % 11
        // A bow: the round stroke most letters are built on.
        path.moveTo(x, y + h * 0.6f)
        path.cubicTo(x + step * 0.1f, y - h * 1.3f, x + step * 0.75f, y - h * 1.3f, x + step * 0.8f, y + h * 0.2f)
        // Some letters carry a stem, rising or descending past the line.
        if (k % 3 == 0) { path.moveTo(x + step * 0.1f, y - h * 1.5f); path.lineTo(x + step * 0.05f, y + h * 1.1f) }
        if (k % 4 == 1) { path.moveTo(x + step * 0.7f, y - h * 0.2f); path.cubicTo(x + step * 0.8f, y + h * 1.2f, x + step * 0.95f, y + h * 1.5f, x + step * 1.05f, y + h * 0.9f) }
    }
    drawPath(path, ink, style = Stroke(1.1f * px, cap = StrokeCap.Round))
    for (j in 0 until shown) if ((j * 7 + seed) % 5 == 2) drawCircle(ink, 0.8f * px, Offset(left + j * step + step * 0.45f, y - h * 2f))
}

/** A horn-like hook whose tip sits at ([tipX], [cy]), curling up and back to the left. */
private fun soulHook(tipX: Float, cy: Float, px: Float): Path = Path().apply {
    moveTo(tipX, cy)
    cubicTo(tipX - 5 * px, cy - 1 * px, tipX - 12 * px, cy - 5 * px, tipX - 13 * px, cy - 13 * px)
    cubicTo(tipX - 15 * px, cy - 7 * px, tipX - 10 * px, cy + 2 * px, tipX, cy)
    close()
    moveTo(tipX, cy)
    cubicTo(tipX - 4 * px, cy + 1.5f * px, tipX - 8 * px, cy + 4 * px, tipX - 9 * px, cy + 8 * px)
    cubicTo(tipX - 10.5f * px, cy + 4 * px, tipX - 7 * px, cy + 0.5f * px, tipX, cy)
    close()
}

/**
 * The fill for something you act on. Under an inverse-video cursor the focused item fills with the
 * accent; elsewhere it takes a faint wash of the accent over [base].
 */
@Composable
internal fun actionFill(focused: Boolean, base: Color = Console.palette.raised): Color {
    val look = Console.look
    val p = look.palette
    val target = when {
        !focused -> base
        look.focus == FocusStyle.INVERT -> p.accent
        look.focus == FocusStyle.INK -> if (p.light) p.surface else base.blend(p.foreground, 0.06f)
        p.light -> base.blend(p.accent, 0.10f)
        else -> base.blend(p.accent, 0.14f)
    }
    return animateColorAsState(target, if (Console.reducedMotion) snap() else tween(140), label = "fill").value
}

/** Text and icon colour that stays legible on [actionFill]. */
@Composable
internal fun actionContent(focused: Boolean, base: Color = Console.palette.foreground): Color {
    val look = Console.look
    val target = if (focused && look.focus == FocusStyle.INVERT) look.palette.background else base
    return animateColorAsState(target, if (Console.reducedMotion) snap() else tween(140), label = "content").value
}

/** Whether the theme marks focus by filling, so secondary text must follow the content colour too. */
internal val ConsoleLook.fillsFocus: Boolean get() = focus == FocusStyle.INVERT

/**
 * A band of light that crosses the element once when it gains focus, like light catching a cartridge
 * label. Apply after clip. Pixel and terminal themes skip it: their screens have no gloss.
 */
internal fun Modifier.sheen(focused: Boolean): Modifier = composed {
    val look = LocalConsoleLook.current
    val reduced = LocalReducedMotion.current
    val enabled = !reduced && look.voice != TypeVoice.TERMINAL && look.voice != TypeVoice.LCD
    val sweep = remember { Animatable(1f) }
    LaunchedEffect(focused, enabled) {
        if (focused && enabled) { sweep.snapTo(0f); sweep.animateTo(1f, tween(760, delayMillis = 90, easing = LinearEasing)) } else sweep.snapTo(1f)
    }
    drawWithContent {
        drawContent()
        val v = sweep.value
        if (v in 0.001f..0.999f) {
            val span = size.width + size.height
            val x = -size.height + span * v
            drawRect(Brush.linearGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.22f), Color.Transparent),
                start = Offset(x, 0f), end = Offset(x + size.height * 0.6f, size.height)))
        }
    }
}
