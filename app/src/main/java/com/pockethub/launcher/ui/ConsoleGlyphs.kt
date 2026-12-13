package com.pockethub.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/*
 * Controller glyphs, drawn the way the buttons look on the handheld: face buttons are discs, the
 * shoulders are bumpers and triggers, Start and Select are small pills and the D-pad is a cross with
 * the arm you press lit. A is the confirm button, so a strong A is filled with the accent.
 */

private enum class GlyphKind { FACE, BUMPER_LEFT, BUMPER_RIGHT, TRIGGER, PILL, DPAD }

private fun glyphKind(token: String): GlyphKind = when {
    token in listOf("A", "B", "X", "Y") -> GlyphKind.FACE
    token == "L1" -> GlyphKind.BUMPER_LEFT
    token == "R1" -> GlyphKind.BUMPER_RIGHT
    token == "L2" || token == "R2" -> GlyphKind.TRIGGER
    token.isNotEmpty() && token.all { it in "◀▶▲▼" } -> GlyphKind.DPAD
    else -> GlyphKind.PILL
}

/** One controller button, or several separated by spaces ("L1 R1"). */
@Composable
internal fun ButtonGlyph(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    val tokens = text.split(' ').filter { it.isNotBlank() }
    if (tokens.size > 1) Row(modifier, horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
        tokens.forEach { SingleGlyph(it, Modifier, strong) }
    } else SingleGlyph(tokens.firstOrNull().orEmpty(), modifier, strong)
}

@Composable
private fun SingleGlyph(token: String, modifier: Modifier, strong: Boolean) {
    val p = Console.palette
    val kind = glyphKind(token)
    val ink = if (strong) p.accent else p.foreground
    if (kind == GlyphKind.DPAD) {
        DPadGlyph(token, ink, modifier)
        return
    }
    val shape: Shape = when (kind) {
        GlyphKind.FACE -> CircleShape
        GlyphKind.BUMPER_LEFT -> RoundedCornerShape(topStart = 10.dp, topEnd = 4.dp, bottomEnd = 4.dp, bottomStart = 4.dp)
        GlyphKind.BUMPER_RIGHT -> RoundedCornerShape(topStart = 4.dp, topEnd = 10.dp, bottomEnd = 4.dp, bottomStart = 4.dp)
        GlyphKind.TRIGGER -> RoundedCornerShape(topStart = 11.dp, topEnd = 11.dp, bottomEnd = 4.dp, bottomStart = 4.dp)
        else -> RoundedCornerShape(50)
    }
    // A strong A is the confirm button: filled. Everything else is an outlined key.
    val filled = strong && kind == GlyphKind.FACE
    val size = when (kind) {
        GlyphKind.FACE -> Modifier.size(22.dp)
        GlyphKind.TRIGGER -> Modifier.heightIn(min = 22.dp).widthIn(min = 26.dp)
        GlyphKind.BUMPER_LEFT, GlyphKind.BUMPER_RIGHT -> Modifier.heightIn(min = 20.dp).widthIn(min = 30.dp)
        else -> Modifier.heightIn(min = 20.dp).widthIn(min = 22.dp)
    }
    Box(modifier.then(size).clip(shape)
        .background(if (filled) p.accent else if (strong) p.accent.copy(alpha = 0.16f) else p.foreground.copy(alpha = 0.08f))
        .border(1.dp, if (filled) p.accent else if (strong) p.accent.copy(alpha = 0.7f) else p.foreground.copy(alpha = 0.28f), shape)
        .padding(horizontal = if (kind == GlyphKind.PILL) 7.dp else 0.dp), contentAlignment = Alignment.Center) {
        Text(token, style = Console.type.micro, color = if (filled) p.onAccent else ink, maxLines = 1, textAlign = TextAlign.Center)
    }
}

/** A D-pad cross with the arms in [arms] lit (◀ ▶ ▲ ▼). */
@Composable
private fun DPadGlyph(arms: String, ink: Color, modifier: Modifier, size: Dp = 22.dp) {
    val p = Console.palette
    val dim = p.foreground.copy(alpha = 0.22f)
    Canvas(modifier.size(size)) {
        val s = this.size.width
        val arm = s * 0.34f
        val thick = s * 0.32f
        val c = s / 2
        val r = CornerRadius(s * 0.06f)
        fun bar(x: Float, y: Float, w: Float, h: Float, on: Boolean) = drawRoundRect(if (on) ink else dim, Offset(x, y), Size(w, h), r)
        bar(c - thick / 2, c - thick / 2, thick, thick, false)
        bar(0f, c - thick / 2, arm, thick, '◀' in arms)
        bar(s - arm, c - thick / 2, arm, thick, '▶' in arms)
        bar(c - thick / 2, 0f, thick, arm, '▲' in arms)
        bar(c - thick / 2, s - arm, thick, arm, '▼' in arms)
    }
}

internal data class ButtonHint(val button: String, val action: String, val onClick: (() -> Unit)? = null)

/** The console's bottom legend. Hints with an action are also touch buttons; none take controller focus. */
@Composable
internal fun HintBar(left: List<ButtonHint>, right: List<ButtonHint>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        left.forEach { HintItem(it) }
        Spacer(Modifier.weight(1f))
        right.forEach { HintItem(it) }
    }
}

@Composable
private fun HintItem(hint: ButtonHint) {
    val touch = hint.onClick?.let { action ->
        Modifier.clip(Console.shapes.small).focusProperties { canFocus = false }.clickable(role = Role.Button, onClick = action)
    } ?: Modifier
    Row(touch.heightIn(min = 36.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        ButtonGlyph(hint.button, strong = hint.button == "A")
        Text(hint.action, style = Console.type.caption, color = Console.palette.muted, maxLines = 1)
    }
}

/** Button hints on a quiet capsule, read out as one sentence. Used by the idle hints over the pages. */
@Composable
internal fun HintCapsule(hints: List<Pair<String, String>>, modifier: Modifier = Modifier) {
    val p = Console.palette
    Row(modifier.clip(Console.shapes.pill).background(p.background.copy(alpha = 0.78f))
        .border(1.dp, p.hairline, Console.shapes.pill)
        .padding(horizontal = 16.dp).height(38.dp)
        .clearAndSetSemantics { contentDescription = hints.joinToString(", ") { (button, action) -> "$button $action" } },
        horizontalArrangement = Arrangement.spacedBy(18.dp), verticalAlignment = Alignment.CenterVertically) {
        hints.forEach { (button, action) ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
                ButtonGlyph(button, strong = button == "A")
                Text(action, style = Console.type.caption, color = p.muted, maxLines = 1)
            }
        }
    }
}

/** A thin divider in the theme's hairline colour. */
@Composable
internal fun Hairline(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(1.dp).background(Console.palette.hairline))
}
