package com.pockethub.launcher.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * One console in the picker rail: its artwork standing on a lit stage, its name and how many games it holds.
 * The focused console is lit and full size; its neighbours sit back a little so the rail reads as a shelf.
 */
@Composable
internal fun ConsoleCard(slug: String, name: String, count: Int, restore: Boolean, generation: Int,
    focus: () -> Unit, open: () -> Unit, modifier: Modifier) {
    val p = Console.palette
    val type = Console.type
    val shape = Console.shapes.large
    TileFocus(restore, focus, modifier.testTag("console:$slug"), restoreGeneration = generation) { base, focused ->
        val rest by animateFloatAsState(if (focused) 1f else 0f, if (Console.reducedMotion) snap() else settle(), label = "console-card")
        Column(base.graphicsLayer { alpha = 0.62f + 0.38f * rest }.cursor(focused, shape).clip(shape)
            .background(p.surface.copy(alpha = 0.62f + 0.3f * rest)).border(1.dp, p.hairline, shape).sheen(focused)
            .clickable(role = Role.Button, onClick = open)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                // The stage: a pool of the theme's accent under the console and a floor line it stands on.
                val glow = p.accent.copy(alpha = 0.10f + 0.16f * rest)
                Canvas(Modifier.matchParentSize()) {
                    drawRect(Brush.radialGradient(listOf(glow, glow.copy(alpha = 0f)), Offset(size.width / 2, size.height * 0.78f), size.width * 0.62f))
                    val floor = size.height * 0.86f
                    drawLine(Brush.horizontalGradient(listOf(p.hairline.copy(alpha = 0f), p.foreground.copy(alpha = 0.18f), p.hairline.copy(alpha = 0f))),
                        Offset(size.width * 0.12f, floor), Offset(size.width * 0.88f, floor), 1.5.dp.toPx())
                }
                ConsoleArtwork(slug, Modifier.fillMaxSize().padding(horizontal = 26.dp, vertical = 20.dp))
            }
            Column(Modifier.fillMaxWidth().background(p.background.copy(alpha = 0.22f)).padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(name, style = type.title.copy(fontSize = 24.sp, lineHeight = 28.sp), color = p.foreground, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(if (slug == "recent" && count == 0) "Your next game starts here" else "$count ${if (count == 1) "game" else "games"}",
                        style = type.caption, color = p.muted, maxLines = 1, modifier = Modifier.weight(1f))
                    if (focused) {
                        ButtonGlyph("A", strong = true)
                        Text("Open", style = type.label.copy(fontSize = 13.sp), color = p.foreground)
                    }
                }
            }
        }
    }
}

/** Where you are in the console rail: the current console's dot stretches into a pill. L2 / R2 also switch consoles. */
@Composable
internal fun RailPosition(index: Int, count: Int) {
    val p = Console.palette
    val reduced = Console.reducedMotion
    Row(Modifier.padding(vertical = 4.dp).semantics(mergeDescendants = true) { contentDescription = "Console ${index + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(7.dp), verticalAlignment = Alignment.CenterVertically) {
        ButtonGlyph("L2")
        repeat(count) { n ->
            val width by animateDpAsState(if (n == index) 22.dp else 6.dp, if (reduced) snap<Dp>() else snappy<Dp>(), label = "rail-dot")
            Box(Modifier.size(width, 6.dp).clip(Console.shapes.pill).background(if (n == index) p.secondary else p.muted.copy(alpha = 0.35f)))
        }
        ButtonGlyph("R2")
    }
}

/**
 * One game in a console's list: cover, title, and whether it is on the handheld or only on the server.
 * [interaction] carries the caller's keys and clicks, so they sit inside the row's shape.
 */
@Composable
internal fun GameRow(title: String, onDevice: Boolean, favorite: Boolean, focused: Boolean, modifier: Modifier, interaction: Modifier,
    art: @Composable (Modifier) -> Unit) {
    val p = Console.palette
    val shape = Console.shapes.medium
    // Inverting themes fill the focused row, so every colour inside follows the content colour.
    val inverted = focused && Console.look.fillsFocus
    val text = actionContent(focused)
    Row(modifier.cursor(focused, shape, lift = false).clip(shape).background(actionFill(focused, if (focused) p.raised else p.surface.copy(alpha = 0.6f)))
        .then(interaction).padding(8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        art(Modifier.width(50.dp).fillMaxHeight().clip(Console.shapes.small))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(title, style = Console.type.label.copy(fontSize = 14.sp, lineHeight = 17.sp), color = text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                if (favorite) ConsoleIcon(ConsoleIcons.Star, if (inverted) text else p.accent, 13.dp, contentDescription = "Favorite")
                val tone = if (inverted) text else if (onDevice) p.secondary else p.muted
                ConsoleIcon(if (onDevice) ConsoleIcons.Handheld else ConsoleIcons.Server, tone, 13.dp)
                Text(if (onDevice) "On device" else "On server", style = Console.type.micro, color = tone, maxLines = 1)
            }
        }
    }
}

/**
 * The focused game, large: screenshot or cover, title, where it lives, a line of facts, the summary and its two actions.
 * [primary] names what A does here (Play, Download & play, Set emulator or Details).
 */
@Composable
internal fun GamePreview(title: String, onDevice: Boolean, facts: List<String>, summary: String?, primary: String, busy: Boolean,
    play: () -> Unit, more: () -> Unit, modifier: Modifier, art: @Composable (Modifier) -> Unit) {
    val p = Console.palette
    val type = Console.type
    BoxWithConstraints(modifier.panel(Console.shapes.large, p.surface.copy(alpha = 0.6f), p.hairline).padding(14.dp).testTag("game-preview")) {
        val descriptionLines = if (maxHeight > 320.dp) 2 else 1
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            art(Modifier.weight(1f).fillMaxWidth().clip(Console.shapes.medium))
            Text(title, style = type.title.copy(fontSize = 24.sp, lineHeight = 28.sp), color = p.foreground, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Tag(if (onDevice) "On device" else "On server", tone = if (onDevice) p.secondary else p.muted)
                if (facts.isNotEmpty()) Text(facts.joinToString("  ·  "), style = type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            summary?.takeIf { it.isNotBlank() }?.let {
                Text(it, style = type.body.copy(fontSize = 13.sp, lineHeight = 18.sp), color = p.muted, maxLines = descriptionLines, overflow = TextOverflow.Ellipsis)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HubButton(primary, play, Modifier.weight(1f).testTag("game-primary"), enabled = !busy, primary = true, icon = when (primary) {
                    "Play" -> ConsoleIcons.Play
                    "Download & play" -> ConsoleIcons.Download
                    "Set emulator" -> ConsoleIcons.Wrench
                    else -> ConsoleIcons.Info
                })
                HubButton("More", more, Modifier.testTag("game-actions"), icon = ConsoleIcons.Layers)
            }
        }
    }
}

/** A cover or screenshot still loading, or missing: the console's own artwork on a soft wash. */
@Composable
internal fun ArtworkFallback(slug: String, modifier: Modifier, showConsole: Boolean = true) {
    val p = Console.palette
    Box(modifier.background(Brush.linearGradient(listOf(p.accent.copy(alpha = 0.16f), p.surface))), contentAlignment = Alignment.Center) {
        if (showConsole) ConsoleArtwork(slug, Modifier.fillMaxSize().padding(4.dp))
    }
}
