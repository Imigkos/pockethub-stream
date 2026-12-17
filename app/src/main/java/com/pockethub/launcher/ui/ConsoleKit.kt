@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import com.pockethub.launcher.platform.BatteryStatus
import com.pockethub.launcher.platform.InstalledApp
import kotlinx.coroutines.delay

/*
 * The console's building blocks. Everything here reads the current look (palette, type, shapes,
 * cursor) from ProvideConsoleLook, so a screen built from these parts changes character with the
 * theme without knowing which theme is on.
 */

/** A card surface with a hairline edge. */
internal fun Modifier.panel(shape: Shape, fill: Color, edge: Color): Modifier = clip(shape).background(fill).border(1.dp, edge, shape)

/** A small control: settings tabs, filters and other one-word choices. */
@Composable
internal fun ConsoleControl(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    selected: Boolean? = null, enabled: Boolean = true, tab: Boolean = false, icon: ImageVector? = null) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    FocusSound(focused)
    val shape = Console.shapes.small
    val chosen = selected == true
    val fill = actionFill(focused, if (chosen && !tab) p.secondary.copy(alpha = 0.16f) else Color.Transparent)
    val content = actionContent(focused, when {
        !enabled -> p.muted.copy(alpha = 0.45f)
        chosen -> p.secondary
        else -> p.foreground
    })
    Box(modifier.height(40.dp).semantics { selected?.let { this.selected = it } }
        .cursor(focused, shape, pressed, lift = false, gap = 2.dp)
        .clip(shape).background(fill)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = if (tab) Role.Tab else Role.Button, onClick = onClick)
        .padding(horizontal = if (label.isEmpty()) 10.dp else 12.dp), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
            if (icon != null) ConsoleIcon(icon, content, 17.dp)
            if (label.isNotEmpty()) Text(label, style = Console.type.label.copy(fontSize = 14.sp), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (tab) {
            // The selected tab's underline grows out from its centre as L1 / R1 move it.
            val underline by animateFloatAsState(if (chosen) 1f else 0f, if (Console.reducedMotion) snap() else snappy(), label = "tab-underline")
            val line = p.secondary
            if (underline > 0.01f) Canvas(Modifier.matchParentSize()) {
                val width = (size.width - 16.dp.toPx()) * underline.coerceIn(0f, 1f)
                drawRoundRect(line, Offset((size.width - width) / 2, size.height - 3.dp.toPx()), Size(width, 3.dp.toPx()), CornerRadius(1.5f.dp.toPx()))
            }
        }
    }
}

/** A button. [primary] fills it with the accent: the one thing a page most wants you to do. */
@Composable
internal fun HubButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, selected: Boolean? = null,
    icon: ImageVector? = null, primary: Boolean = false) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    FocusSound(focused)
    val shape = Console.shapes.small
    val chosen = selected == true
    val solid = chosen || primary
    val base = when {
        primary -> p.accent
        chosen -> p.secondary
        else -> p.raised
    }
    val fill = if (solid) base else actionFill(focused, base)
    val content = when {
        !enabled -> p.muted.copy(alpha = 0.5f)
        solid -> p.onAccent
        else -> actionContent(focused)
    }
    Row(modifier.heightIn(min = 48.dp).semantics { selected?.let { this.selected = it } }
        .cursor(focused, shape, pressed, lift = false)
        .clip(shape).background(if (enabled) fill else p.raised.copy(alpha = 0.5f))
        // A hairline keeps quiet buttons visible on light themes, where raised and background are close.
        .then(if (!solid && !focused) Modifier.border(1.dp, p.hairline, shape) else Modifier)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) ConsoleIcon(icon, content, 18.dp)
        if (label.isNotEmpty()) Text(label, style = Console.type.label.copy(fontSize = 14.sp), color = content, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** A dialog's button: quiet until focused, then lit, so the cursor is never lost in a dialog. */
@Composable
internal fun DialogButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val look = Console.look
    val p = look.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    FocusSound(focused)
    val shape = Console.shapes.small
    val fill = actionFill(focused, Color.Transparent)
    val ink by animateColorAsState(when {
        !enabled -> p.muted.copy(alpha = 0.45f)
        focused && look.focus == FocusStyle.INVERT -> p.background
        focused -> if (p.light) p.foreground else p.accent
        else -> p.foreground
    }, if (Console.reducedMotion) snap() else tween(140), label = "dialog-button")
    Row(modifier.heightIn(min = 44.dp).widthIn(min = 72.dp)
        .cursor(focused, shape, pressed, lift = false, gap = 2.dp)
        .clip(shape).background(fill)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally), verticalAlignment = Alignment.CenterVertically) {
        CompositionLocalProvider(LocalContentColor provides ink) { ProvideTextStyle(Console.type.label) { content() } }
    }
}

/**
 * A settings row. Inside Settings ([LocalSettingsPane]) it is one line and its description moves to
 * the pane beside the list; elsewhere it shows the description under the label. Rows with [onAdjust]
 * change their value with left and right, rows with [level] draw a meter, and rows with [toggle] draw
 * a switch (the value still reads "On" or "Off" for accessibility).
 */
@Composable
internal fun SettingsAction(label: String, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    value: String? = null, selected: Boolean = false, onAdjust: ((Int) -> Unit)? = null, enabled: Boolean = true, level: Int? = null,
    toggle: Boolean? = null, icon: ImageVector? = null, extra: (@Composable () -> Unit)? = null) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val adjust = onAdjust.takeIf { enabled }
    val pane = LocalSettingsPane.current
    LaunchedEffect(pane, focused, label, detail, value, adjust != null) {
        if (focused) pane?.focused(SettingsInfo(label, detail, value, adjust != null))
    }
    FocusSound(focused)
    val shape = Console.shapes.small
    val lit = focused || selected
    val fill = actionFill(focused, if (selected) p.secondary.copy(alpha = 0.12f).compositeOver(p.surface.copy(alpha = 0.6f)) else p.surface.copy(alpha = 0.6f))
    val ink = actionContent(focused, if (enabled) p.foreground else p.muted.copy(alpha = 0.6f))
    val quiet = actionContent(focused, p.muted)
    val valueInk = actionContent(focused, if (lit) (if (p.light) p.foreground else p.accent) else p.muted)
    Column(modifier.then(if (pane != null) Modifier.focusRequester(pane.requester(label)) else Modifier)
        .fillMaxWidth().heightIn(min = if (pane != null) 52.dp else 60.dp)
        .semantics { value?.let { stateDescription = it } }
        .onPreviewKeyEvent { key ->
            val left = key.key == Key.DirectionLeft
            val right = key.key == Key.DirectionRight
            if (adjust != null && (left || right)) {
                if (key.type == KeyEventType.KeyDown) adjust(if (right) 1 else -1)
                true
            } else false
        }
        .cursor(focused, shape, pressed, lift = false, gap = 2.dp)
        .clip(shape).background(fill)
        .clickable(interactionSource = interaction, indication = null, enabled = enabled, role = Role.Button, onClick = onClick)
        .padding(start = if (icon != null) 14.dp else 18.dp, end = 14.dp, top = if (pane != null) 8.dp else 11.dp, bottom = if (pane != null) 8.dp else 11.dp),
        verticalArrangement = Arrangement.Center) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        if (icon != null) {
            ConsoleIcon(icon, if (lit) valueInk else quiet, 20.dp)
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, style = Console.type.label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (pane == null && detail.isNotEmpty()) Text(detail, style = Console.type.caption, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (level != null) LevelMeter(level, lit, Modifier.padding(top = 5.dp))
        }
        Spacer(Modifier.width(14.dp))
        // Touch targets for levels; the controller uses left / right on the row, so these never take focus.
        if (level != null && adjust != null) StepButton(ConsoleIcons.Minus, ink) { adjust(-1) }
        when {
            toggle != null -> Switch(toggle, focused)
            else -> {
                // Adjustable values show ‹ › while focused, the console cue for "left / right changes this".
                val cue = adjust != null && level == null && value != null && focused
                if (cue) ConsoleIcon(ConsoleIcons.ChevronLeft, valueInk, 16.dp, Modifier.padding(end = 4.dp))
                if (value != null) Text(value, Modifier.widthIn(max = if (pane != null) 220.dp else 150.dp), style = Console.type.caption.copy(fontSize = 13.5.sp),
                    color = valueInk, maxLines = 1, overflow = TextOverflow.Ellipsis)
                else ConsoleIcon(ConsoleIcons.ChevronRight, valueInk, 20.dp)
                if (cue) ConsoleIcon(ConsoleIcons.ChevronRight, valueInk, 16.dp, Modifier.padding(start = 4.dp))
            }
        }
        if (level != null && adjust != null) StepButton(ConsoleIcons.Plus, ink) { adjust(1) }
    }
        // Extra content (the theme swatches) runs the full width under the row, lined up with the label.
        if (extra != null) Box(Modifier.fillMaxWidth().padding(start = if (icon != null) 32.dp else 0.dp, top = 2.dp)) { extra() }
    }
}

/** An on / off switch drawn to the theme's corners: the knob slides, the track lights. */
@Composable
internal fun Switch(on: Boolean, focused: Boolean, modifier: Modifier = Modifier) {
    val look = Console.look
    val p = look.palette
    val t by animateFloatAsState(if (on) 1f else 0f, if (Console.reducedMotion) snap() else snappy(), label = "switch")
    val inverted = focused && look.focus == FocusStyle.INVERT
    val track = if (inverted) p.background.copy(alpha = 0.35f) else lerp(p.foreground.copy(alpha = 0.16f), p.secondary, t)
    val knob = if (inverted) p.background else lerp(p.foreground.copy(alpha = 0.85f), p.onAccent, t)
    val shape = Console.shapes.pill
    Box(modifier.size(46.dp, 26.dp).clip(shape).background(track).padding(3.dp)) {
        Box(Modifier.offset(x = 20.dp * t).size(20.dp).clip(shape).background(knob))
    }
}

/** A level as a row of segments, like a handheld's volume display. */
@Composable
internal fun LevelMeter(percent: Int, lit: Boolean, modifier: Modifier = Modifier, segments: Int = 20) {
    val p = Console.palette
    val fraction by animateFloatAsState(percent.coerceIn(0, 100) / 100f, if (Console.reducedMotion) snap() else snappy(), label = "level")
    val on = if (lit) p.accent else p.secondary
    val off = p.foreground.copy(alpha = 0.12f)
    val pixel = Console.look.corners == CornerStyle.PIXEL || Console.look.corners == CornerStyle.SQUARE
    Canvas(modifier.fillMaxWidth().height(7.dp)) {
        val gap = 2.dp.toPx()
        val w = (size.width - gap * (segments - 1)) / segments
        val r = if (pixel) CornerRadius.Zero else CornerRadius(size.height / 2)
        val filled = fraction * segments
        for (i in 0 until segments) {
            val x = i * (w + gap)
            drawRoundRect(off, Offset(x, 0f), Size(w, size.height), r)
            val part = (filled - i).coerceIn(0f, 1f)
            if (part > 0f) drawRoundRect(on, Offset(x, 0f), Size(w * part, size.height), r)
        }
    }
}

@Composable
private fun StepButton(icon: ImageVector, tint: Color, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).focusProperties { canFocus = false }.clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { ConsoleIcon(icon, tint, 18.dp) }
}

/** Focus wash that eases in quickly instead of snapping; instant with reduced motion. */
@Composable
internal fun focusFill(on: Boolean): Color = actionFill(on, Console.palette.surface.copy(alpha = 0.8f))

/**
 * An inner outline that eases between the idle hairline and the accent. For elements that clip
 * before they can draw a halo; everything else uses [cursor].
 */
@Composable
internal fun Modifier.focusRing(focused: Boolean, shape: Shape, width: Dp = 2.dp, idle: Color = Muted.copy(alpha = 0.15f)): Modifier {
    val t by animateFloatAsState(if (focused) 1f else 0f, if (Console.reducedMotion) snap() else tween(140), label = "focus-ring")
    val idleWidth = if (idle.alpha == 0f) 0.dp else 1.dp
    return this.border(idleWidth + (width - idleWidth) * t, lerp(idle, Lime, t), shape)
}

/**
 * Focus plumbing for a tile: takes focus back when [restore] is set (on return, resume or a new
 * window), reports focus, and dips the tile for a beat when A presses it.
 */
@Composable
internal fun TileFocus(restore: Boolean, onFocus: () -> Unit, modifier: Modifier = Modifier, restoreGeneration: Int = 0,
    content: @Composable (Modifier, Boolean) -> Unit) {
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current
    val refocus = rememberRefocusSignal(restore)
    LaunchedEffect(restore, refocus, restoreGeneration) {
        if (restore) {
            inputMode.requestInputMode(InputMode.Keyboard)
            withFrameNanos { }
            runCatching { requester.requestFocus() }
        }
    }
    FocusSound(focused)
    val reduced = Console.reducedMotion
    var pressed by remember { mutableStateOf(false) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) { if (pressed) { delay(220); pressed = false } }
    val dip by animateFloatAsState(if (pressed && !reduced) 0.97f else 1f, snappy(), label = "press")
    content(modifier.focusRequester(requester)
        .onFocusChanged { focused = it.isFocused; if (!it.isFocused) { pressed = false; held = false }; if (it.isFocused) onFocus() }
        .onPreviewKeyEvent { key ->
            if (key.key == Key.DirectionCenter || key.key == Key.Enter) {
                // Only the first down of a press dips the tile; held keys repeat downs.
                if (key.type == KeyEventType.KeyDown) { if (!held) pressed = true; held = true } else if (key.type == KeyEventType.KeyUp) held = false
            }
            false
        }
        .graphicsLayer { scaleX = dip; scaleY = dip }, focused)
}

/** Handles the shortcut buttons a tile offers: X and Select / Menu, acting when the button is released. */
internal fun Modifier.tileShortcuts(onX: (() -> Unit)? = null, onSelect: (() -> Unit)? = null, onY: (() -> Unit)? = null): Modifier = onPreviewKeyEvent { key ->
    val action = when (key.key) {
        Key.ButtonX -> onX
        Key.ButtonY -> onY
        Key.ButtonSelect, Key.Menu -> onSelect
        else -> null
    }
    if (action != null) { if (key.type == KeyEventType.KeyUp) action(); true } else false
}

/** An app in the library grid: its icon on a lit plate, its name below. */
@Composable
internal fun AppTile(app: InstalledApp, pinned: Boolean, selected: Boolean, onFocus: () -> Unit, open: () -> Unit, pin: () -> Unit, actions: (() -> Unit)? = null) {
    val p = Console.palette
    val shape = Console.shapes.medium
    TileFocus(selected, onFocus, Modifier.fillMaxWidth().height(164.dp).testTag("app:${app.component}")) { base, focused ->
        val fill = actionFill(focused, p.surface.copy(alpha = 0.72f))
        val ink = actionContent(focused)
        Box(base.cursor(focused, shape).clip(shape).background(fill).sheen(focused)
            .tileShortcuts(onX = pin, onSelect = actions)
            .combinedClickable(onClick = open, onLongClick = actions ?: pin).padding(horizontal = 12.dp, vertical = 12.dp)) {
            if (pinned) ConsoleIcon(ConsoleIcons.Star, if (focused && Console.look.fillsFocus) ink else p.secondary, 14.dp, Modifier.align(Alignment.TopEnd),
                contentDescription = "Pinned")
            // Unread notifications, from PocketHub's notification access.
            val unread = LocalAppBadges.current[com.pockethub.launcher.platform.packageOf(app.component)] ?: 0
            if (unread > 0) Box(Modifier.align(Alignment.TopStart).heightIn(min = 20.dp).widthIn(min = 20.dp).clip(Console.shapes.pill)
                .background(p.accent).padding(horizontal = 6.dp), contentAlignment = Alignment.Center) {
                Text(if (unread > 9) "9+" else unread.toString(), style = Console.type.micro, color = p.onAccent, maxLines = 1)
            }
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                AppIcon(app, 60.dp, focused)
                Spacer(Modifier.height(12.dp))
                Text(app.label, style = Console.type.caption, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center)
            }
        }
    }
}

/** An app's icon, or its initial on a tinted plate when the icon could not be loaded. */
@Composable
internal fun AppIcon(app: InstalledApp, size: Dp, lit: Boolean = false, modifier: Modifier = Modifier) {
    val p = Console.palette
    val icon = app.icon
    if (icon != null) Image(icon, contentDescription = null, modifier = modifier.size(size).clip(Console.shapes.small))
    else Box(modifier.size(size).clip(Console.shapes.small).background(if (lit) p.accent.copy(alpha = 0.22f) else p.foreground.copy(alpha = 0.1f)),
        contentAlignment = Alignment.Center) {
        Text(app.label.take(1).uppercase(), style = Console.type.title.copy(fontSize = (size.value * 0.42f).sp), color = p.foreground)
    }
}

/** The wake journey in four steps, shown as a track under the strip's words. */
private val WakeSteps = listOf("Check", "Wake", "Boot", "Play")

private fun wakeStep(phase: WakePhase): Int = when (phase) {
    WakePhase.CHECKING -> 0
    WakePhase.WAKING -> 1
    WakePhase.WAITING -> 2
    WakePhase.READY, WakePhase.LAUNCHING -> 3
    WakePhase.HANDED_OFF -> 4
    else -> -1
}

internal fun wakeLabel(phase: WakePhase, demo: Boolean): String = when (phase) {
    WakePhase.IDLE -> if (demo) "Demo mode" else "Ready to play"
    WakePhase.CHECKING -> "Looking for your PC"
    WakePhase.WAKING -> "Waking your PC"
    WakePhase.WAITING -> "Waiting for your PC to start"
    WakePhase.READY -> "Your PC is ready"
    WakePhase.LAUNCHING -> "Starting the game"
    WakePhase.HANDED_OFF -> if (demo) "Demo complete" else "Streaming"
    WakePhase.TIMED_OUT -> "Your PC didn't answer in time"
    WakePhase.CANCELLED -> "Cancelled"
    WakePhase.ERROR -> "Couldn't start"
}

/** Progress of a wake: a floating capsule with the step track, the elapsed time and Cancel or Retry. */
@Composable
internal fun WakeStrip(state: WakeState, demo: Boolean, onCancel: () -> Unit, onRetry: () -> Unit) {
    val p = Console.palette
    val failed = state.phase in listOf(WakePhase.ERROR, WakePhase.TIMED_OUT)
    val step = wakeStep(state.phase)
    // Seconds since this attempt began, so a slow boot visibly moves.
    val started = remember(state.attempt) { System.currentTimeMillis() }
    var seconds by remember(state.attempt) { mutableLongStateOf(0L) }
    LaunchedEffect(state.attempt, state.busy) {
        while (state.busy) { seconds = (System.currentTimeMillis() - started) / 1_000; delay(1_000) }
    }
    val tone = if (failed) p.warning else p.accent
    val shape = Console.shapes.large
    Row(Modifier.fillMaxWidth().panel(shape, p.surface.copy(alpha = 0.92f), tone.copy(alpha = if (state.busy) 0.38f else 0.2f))
        .padding(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
        StatusDot(tone, pulsing = state.busy, size = 10.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(wakeLabel(state.phase, demo), style = Console.type.label, color = p.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(state.detail, style = Console.type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (state.busy && seconds >= 2) Text("$seconds s", style = Console.type.numeral, color = p.muted, modifier = Modifier.padding(start = 12.dp))
            }
            if (step >= 0) WakeTrack(step, state.busy)
        }
        if (state.busy) HubButton("Cancel", onCancel)
        else if (state.phase in listOf(WakePhase.TIMED_OUT, WakePhase.CANCELLED, WakePhase.ERROR)) HubButton("Retry", onRetry, icon = ConsoleIcons.Refresh)
    }
}

@Composable
private fun WakeTrack(step: Int, busy: Boolean) {
    val p = Console.palette
    val reduced = Console.reducedMotion
    val breath = if (busy && !reduced) rememberInfiniteTransition(label = "wake-step")
        .animateFloat(1f, 0.35f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "wake-step-alpha").value
        else 1f
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        WakeSteps.forEachIndexed { index, name ->
            val done = index < step
            val current = index == step
            val fill by animateColorAsState(when {
                done -> p.accent
                current -> p.accent.copy(alpha = breath)
                else -> p.foreground.copy(alpha = 0.14f)
            }, label = "wake-step-color")
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(name, style = Console.type.micro, color = if (done || current) p.accent else p.muted)
                Box(Modifier.weight(1f).height(4.dp).clip(Console.shapes.pill).background(fill))
            }
        }
    }
}

/** Artwork that fades in once decoded instead of popping over its placeholder. */
@Composable
internal fun FadeInImage(image: ImageBitmap, description: String?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val reduced = Console.reducedMotion
    val alpha = remember(image) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(image) { alpha.animateTo(1f, tween(240)) }
    Image(image, description, modifier.graphicsLayer { this.alpha = alpha.value }, contentScale = scale, filterQuality = FilterQuality.High)
}

/** A status light. While something is in progress it breathes, with a soft halo; the animation stops with it. */
@Composable
internal fun StatusDot(color: Color, pulsing: Boolean = false, size: Dp = 7.dp) {
    val reduced = Console.reducedMotion
    val breath = if (pulsing && !reduced) rememberInfiniteTransition(label = "status").animateFloat(1f, 0.3f,
        infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "status-alpha").value else 1f
    Canvas(Modifier.size(size * 2)) {
        val r = size.toPx() / 2
        drawCircle(color.copy(alpha = 0.22f * breath), r * 1.9f)
        drawCircle(color.copy(alpha = if (pulsing) 0.35f + 0.65f * breath else 1f), r)
    }
}

/** The battery as the status bar draws it: a cell that fills, a bolt while charging. */
@Composable
internal fun BatteryGlyph(battery: BatteryStatus, modifier: Modifier = Modifier) {
    val p = Console.palette
    val low = (battery.percent ?: 100) <= 20
    val color = if (battery.charging) p.secondary else if (low) p.warning else p.foreground
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(26.dp, 13.dp)) {
                val body = Size(size.width - 3.dp.toPx(), size.height)
                drawRoundRect(color, size = body, cornerRadius = CornerRadius(3.dp.toPx()), style = Stroke(1.4f.dp.toPx()))
                drawRoundRect(color, Offset(size.width - 2.dp.toPx(), size.height * 0.3f), Size(2.dp.toPx(), size.height * 0.4f), CornerRadius(1.dp.toPx()))
                battery.percent?.let {
                    val inset = 2.5f.dp.toPx()
                    drawRoundRect(color.copy(alpha = if (battery.charging) 0.55f else 1f), Offset(inset, inset),
                        Size((body.width - 2 * inset) * it / 100f, size.height - 2 * inset), CornerRadius(1.5f.dp.toPx()))
                }
            }
            if (battery.charging) ConsoleIcon(ConsoleIcons.Bolt, p.background, 11.dp, Modifier.offset(x = (-1.5).dp))
        }
        Text(battery.percent?.let { "$it%" } ?: "--%", style = Console.type.numeral, color = color)
    }
}

/** A message for an empty shelf or page: what is missing and what to do about it. */
@Composable
internal fun EmptyState(icon: ImageVector, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    val p = Console.palette
    Column(modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(64.dp).clip(Console.shapes.medium).background(p.accent.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
            ConsoleIcon(icon, p.accent, 30.dp)
        }
        Text(title, style = Console.type.heading, color = p.foreground)
        Text(body, style = Console.type.body, color = p.muted, textAlign = TextAlign.Center, modifier = Modifier.widthIn(max = 420.dp))
        if (action != null) Box(Modifier.padding(top = 6.dp)) { action() }
    }
}

/**
 * A strip under a page's header for a server that can't be reached: what is shown instead, and Retry.
 * Retry is a normal focusable button, so the controller reaches it with up from the grid.
 */
@Composable
internal fun OfflineBanner(message: String, retry: () -> Unit, modifier: Modifier = Modifier, retrying: Boolean = false) {
    val p = Console.palette
    Row(modifier.fillMaxWidth().clip(Console.shapes.small).background(p.warning.copy(alpha = 0.12f)).padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ConsoleIcon(ConsoleIcons.Signal, p.warning, 18.dp)
        Text(message, style = Console.type.caption, color = p.foreground, maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f))
        ConsoleControl(if (retrying) "Retrying…" else "Retry", retry, Modifier.testTag("offline-retry"), enabled = !retrying, icon = ConsoleIcons.Refresh)
    }
}

/** A small count or tag beside a title. */
@Composable
internal fun Tag(text: String, modifier: Modifier = Modifier, tone: Color = Console.palette.secondary, solid: Boolean = false) {
    val p = Console.palette
    Box(modifier.clip(Console.shapes.xs).background(if (solid) tone else tone.copy(alpha = 0.16f)).padding(horizontal = 7.dp, vertical = 2.dp)) {
        Text(text, style = Console.type.micro, color = if (solid) p.onAccent else tone, maxLines = 1)
    }
}

/** A page's identity: icon, title and a quiet line of context. */
@Composable
internal fun PageTitle(icon: ImageVector, title: String, modifier: Modifier = Modifier, detail: String? = null) {
    val p = Console.palette
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(34.dp).clip(Console.shapes.small).background(p.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
            ConsoleIcon(icon, p.accent, 20.dp)
        }
        Column {
            Text(title, style = Console.type.heading, color = p.foreground, maxLines = 1)
            if (detail != null) Text(detail, style = Console.type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** A cover-shaped stand-in while artwork loads or when there is none: the title on the theme's colours. */
@Composable
internal fun CoverPlaceholder(title: String, modifier: Modifier = Modifier, icon: ImageVector = ConsoleIcons.Gamepad) {
    val p = Console.palette
    Box(modifier.fillMaxSize().background(Brush.linearGradient(listOf(p.surface.blend(p.glow, 0.35f), p.surface.blend(p.accent, 0.08f)))),
        contentAlignment = Alignment.Center) {
        Column(Modifier.padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleIcon(icon, p.foreground.copy(alpha = 0.5f), 28.dp)
            Text(title, style = Console.type.caption, color = p.foreground.copy(alpha = 0.8f), maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
    }
}
