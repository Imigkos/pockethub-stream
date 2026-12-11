@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.lerp
import kotlinx.coroutines.delay
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import com.pockethub.launcher.platform.BatteryStatus
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.UiSound
import android.view.KeyEvent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun ConsoleAlertDialog(onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier, focusConfirm: Boolean = true, initialFocus: FocusRequester? = null, dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null, sheet: Boolean = false) {
    // A sheet is a full-height panel on the right edge that slides in; otherwise a centred dialog.
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = !sheet)) {
        // Rows in a dialog keep their full two-line layout even when the dialog opens from Settings.
        CompositionLocalProvider(LocalSettingsPane provides null) {
        val view = LocalView.current
        val sound = rememberUiSounds()
        val confirmFocus = remember { FocusRequester() }
        val inputMode = LocalInputModeManager.current
        var windowFocused by remember(view) { mutableStateOf(view.hasWindowFocus()) }
        DisposableEffect(view) {
            val observer = view.viewTreeObserver
            val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { windowFocused = it }
            observer.addOnWindowFocusChangeListener(listener)
            windowFocused = view.hasWindowFocus()
            onDispose { if (observer.isAlive) observer.removeOnWindowFocusChangeListener(listener) }
        }
        LaunchedEffect(windowFocused, initialFocus, focusConfirm) {
            if (!windowFocused) return@LaunchedEffect
            // A touch-opened Dialog receives its own window after composition.
            // Enter keyboard mode only once that window can accept focus.
            view.requestFocusFromTouch()
            inputMode.requestInputMode(InputMode.Keyboard)
            withFrameNanos { }
            if (initialFocus != null) initialFocus.requestFocus() else if (focusConfirm) confirmFocus.requestFocus()
        }
        val maxHeight = (LocalConfiguration.current.screenHeightDp - 48).coerceAtLeast(160).dp
        val reduced = LocalReducedMotion.current
        val slide = remember { Animatable(if (reduced) 0f else 1f) }
        LaunchedEffect(Unit) { slide.animateTo(0f, tween(if (sheet) 200 else 170, easing = FastOutSlowInEasing)) }
        // Sheets slide in from the right edge; centred dialogs rise and settle from 94 %.
        val frame = if (!sheet) modifier.fillMaxWidth().heightIn(max = maxHeight).graphicsLayer {
                val t = slide.value
                alpha = 1f - t; scaleX = 1f - 0.06f * t; scaleY = scaleX; translationY = t * 10.dp.toPx()
            }
            else modifier.width(380.dp).fillMaxHeight().padding(12.dp).graphicsLayer { translationX = slide.value * size.width; alpha = 1f - slide.value * 0.4f }
        Box(if (sheet) Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismissRequest() } } else Modifier,
            contentAlignment = Alignment.CenterEnd) {
        Surface(frame.pointerInput(Unit) { detectTapGestures { } }.onPreviewKeyEvent { key ->
            val event = key.nativeKeyEvent
            when (event.keyCode) {
                KeyEvent.KEYCODE_BUTTON_A -> {
                    if (event.repeatCount == 0 && event.action == KeyEvent.ACTION_DOWN) sound(UiSound.SELECT)
                    if (event.repeatCount == 0) view.dispatchKeyEvent(KeyEvent(event.downTime, event.eventTime, event.action,
                        KeyEvent.KEYCODE_DPAD_CENTER, 0, event.metaState, event.deviceId, event.scanCode, event.flags, event.source))
                    true
                }
                KeyEvent.KEYCODE_BUTTON_B -> {
                    if (event.action == KeyEvent.ACTION_UP) {
                        if (ViewCompat.getRootWindowInsets(view)?.isVisible(WindowInsetsCompat.Type.ime()) == true)
                            ViewCompat.getWindowInsetsController(view)?.hide(WindowInsetsCompat.Type.ime())
                        else { sound(UiSound.BACK); onDismissRequest() }
                    }; true
                }
                else -> false
            }
        }, shape = RoundedCornerShape(24.dp), color = Panel, contentColor = Cream,
            border = BorderStroke(1.dp, Cream.copy(alpha = 0.08f))) {
            Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                title?.let { ProvideTextStyle(MaterialTheme.typography.headlineSmall) { it() } }
                if (text != null) Box(Modifier.weight(1f, fill = false)) { text() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    dismissButton?.invoke(); Spacer(Modifier.width(8.dp)); Box(Modifier.focusRequester(confirmFocus)) { confirmButton() }
                }
            }
        }
        }
        }
    }
}

@Composable
internal fun ConsoleControl(label: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    selected: Boolean? = null, enabled: Boolean = true, tab: Boolean = false) {
    val accent = Second
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FocusSound(focused)
    Box(modifier.height(40.dp).semantics { selected?.let { this.selected = it } }
        .clip(RoundedCornerShape(9.dp))
        .background(if (selected == true && !tab) Second.copy(alpha = 0.16f) else Color.Transparent)
        .focusRing(focused, RoundedCornerShape(9.dp), idle = Color.Transparent)
        .clickable(interactionSource = interaction, indication = LocalIndication.current,
            enabled = enabled, role = if (tab) Role.Tab else Role.Button, onClick = onClick)
        .padding(horizontal = 10.dp), contentAlignment = Alignment.Center) {
        Text(label, color = if (!enabled) Muted.copy(alpha = 0.45f) else if (selected == true) Second else Cream,
            fontSize = 13.sp, fontWeight = if (selected == true) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (tab) {
            // The selected tab's underline grows out from its centre as L1 / R1 move it.
            val underline by animateFloatAsState(if (selected == true) 1f else 0f,
                if (LocalReducedMotion.current) snap<Float>() else snappy<Float>(), label = "tab-underline")
            if (underline > 0.01f) Canvas(Modifier.matchParentSize()) {
                val width = size.width * underline.coerceIn(0f, 1f)
                drawRect(accent, topLeft = Offset((size.width - width) / 2, size.height - 2.dp.toPx()), size = Size(width, 2.dp.toPx()))
            }
        }
    }
}

@Composable
internal fun HubButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, selected: Boolean? = null) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FocusSound(focused)
    // Material pads a button out to a 48 dp touch target outside its shape, and the ring drew around that padding,
    // so it sat larger than the button. The button is 48 dp tall itself, so the ring now hugs it.
    CompositionLocalProvider(LocalMinimumInteractiveComponentSize provides 0.dp) {
        Button(onClick = onClick, enabled = enabled, interactionSource = interaction,
            modifier = modifier.heightIn(min = 48.dp).semantics { selected?.let { this.selected = it } }.focusRing(focused, RoundedCornerShape(14.dp), idle = Color.Transparent),
            shape = RoundedCornerShape(14.dp), border = if (selected == true) BorderStroke(1.dp, Second.copy(alpha = 0.6f)) else null,
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            colors = ButtonDefaults.buttonColors(containerColor = if (selected == true) Second else Panel, contentColor = if (selected == true) Ink else Cream)) {
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1)
        }
    }
}

/** A dialog's text button with the console focus ring and tick, so the cursor is never lost in a dialog. */
@Composable
internal fun DialogButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FocusSound(focused)
    val shape = RoundedCornerShape(12.dp)
    TextButton(onClick, modifier.focusRing(focused, shape, idle = Color.Transparent), enabled = enabled, shape = shape,
        colors = ButtonDefaults.textButtonColors(containerColor = if (focused) Lime.copy(alpha = 0.14f) else Color.Transparent,
            contentColor = if (focused) Lime else Cream, disabledContentColor = Muted.copy(alpha = 0.45f)),
        interactionSource = interaction, content = content)
}

@Composable
internal fun SettingsAction(label: String, detail: String, onClick: () -> Unit, modifier: Modifier = Modifier,
    value: String? = null, selected: Boolean = false, onAdjust: ((Int) -> Unit)? = null, enabled: Boolean = true, level: Int? = null,
    extra: (@Composable () -> Unit)? = null) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val adjust = onAdjust.takeIf { enabled }
    // Inside Settings the row is one line and its description moves to the pane beside the list.
    val pane = LocalSettingsPane.current
    LaunchedEffect(pane, focused, label, detail, value, adjust != null) {
        if (focused) pane?.focused(SettingsInfo(label, detail, value, adjust != null))
    }
    FocusSound(focused)
    Button(onClick = onClick, enabled = enabled, interactionSource = interaction,
        modifier = modifier.then(if (pane != null) Modifier.focusRequester(pane.requester(label)) else Modifier)
            .fillMaxWidth().heightIn(min = if (pane != null) 50.dp else 58.dp).semantics { value?.let { stateDescription = it } }
            .focusRing(focused, RoundedCornerShape(16.dp), idle = Color.Transparent)
            .onPreviewKeyEvent { key ->
                val code = key.nativeKeyEvent.keyCode
                if (adjust != null && (code == KeyEvent.KEYCODE_DPAD_LEFT || code == KeyEvent.KEYCODE_DPAD_RIGHT)) {
                    if (key.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) adjust(if (code == KeyEvent.KEYCODE_DPAD_RIGHT) 1 else -1)
                    true
                } else false
            }, shape = RoundedCornerShape(16.dp),
        contentPadding = if (pane != null) PaddingValues(horizontal = 18.dp, vertical = 9.dp) else PaddingValues(horizontal = 18.dp, vertical = 12.dp),
        colors = ButtonDefaults.buttonColors(containerColor = focusFill(focused || selected), contentColor = Cream)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(label, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (pane == null && detail.isNotEmpty()) Text(detail, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (level != null) LevelBar(level, focused)
            extra?.invoke()
        }
        Spacer(Modifier.width(14.dp))
        // Touch targets for levels; the controller uses left / right on the row, so these never take focus.
        if (level != null && adjust != null) StepButton("−") { adjust(-1) }
        // Adjustable values show ‹ › while focused, the console cue for "left / right changes this".
        val cue = adjust != null && level == null && value != null && focused
        val tint = if (focused || selected) Lime else Muted
        if (cue) Text("‹", color = tint, fontSize = 18.sp, modifier = Modifier.padding(end = 6.dp))
        Text(value ?: "›", modifier = Modifier.widthIn(max = if (pane != null) 200.dp else 140.dp), maxLines = 1, overflow = TextOverflow.Ellipsis,
            color = tint, fontSize = if (value == null) 24.sp else 13.sp, fontWeight = FontWeight.Medium)
        if (cue) Text("›", color = tint, fontSize = 18.sp, modifier = Modifier.padding(start = 6.dp))
        if (level != null && adjust != null) StepButton("+") { adjust(1) }
    }
}

@Composable
private fun LevelBar(percent: Int, focused: Boolean) {
    val fraction by animateFloatAsState(percent.coerceIn(0, 100) / 100f,
        if (LocalReducedMotion.current) snap<Float>() else snappy<Float>(), label = "level")
    Box(Modifier.padding(top = 4.dp).fillMaxWidth().height(4.dp).clip(CircleShape).background(Muted.copy(alpha = 0.2f))) {
        Box(Modifier.fillMaxWidth(fraction).fillMaxHeight().background(if (focused) Lime else Second))
    }
}

@Composable
private fun StepButton(symbol: String, onClick: () -> Unit) {
    Box(Modifier.size(36.dp).clip(CircleShape).focusProperties { canFocus = false }.clickable(onClick = onClick),
        contentAlignment = Alignment.Center) { Text(symbol, fontSize = 20.sp, color = Cream) }
}

/** Focus wash that eases in quickly instead of snapping; instant with reduced motion. */
@Composable
internal fun focusFill(on: Boolean): Color = animateColorAsState(if (on) Lime.copy(alpha = 0.14f) else Panel.copy(alpha = 0.8f),
    if (LocalReducedMotion.current) snap<Color>() else tween<Color>(120), label = "focus-fill").value

@Composable
internal fun TextSetting(label: String, value: String, change: (String) -> Unit, modifier: Modifier = Modifier,
    hint: String? = null, secret: Boolean = false) {
    var editing by remember { mutableStateOf(false) }
    // Compact rows (inside Settings) show the value itself; the hint moves to the description pane.
    if (LocalSettingsPane.current != null) SettingsAction(label, listOfNotNull(hint, "Press A to edit.").joinToString(" "), { editing = true }, modifier,
        value = if (secret) (if (value.isBlank()) "Not set" else "Saved") else value.ifBlank { "Not set" })
    else SettingsAction(label, if (secret) hint ?: "Press A to edit" else value.ifBlank { hint ?: "Press A to edit" }, { editing = true }, modifier,
        value = if (secret) (if (value.isBlank()) "Not set" else "Saved") else "Edit")
    if (editing) {
        var text by remember { mutableStateOf(value) }
        val focus = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { editing = false }, focusConfirm = false, initialFocus = focus, title = { Text(label) },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                supportingText = if (hint == null) null else ({ Text(hint) })) },
            confirmButton = { DialogButton(onClick = { change(text); editing = false }) { Text("Save") } },
            dismissButton = { DialogButton(onClick = { editing = false }) { Text("Cancel") } })
    }
}

/** The time, in the system's 12 / 24 hour style. Wakes once a minute, on the minute. */
@Composable
internal fun ConsoleClock(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            delay(60_000 - now % 60_000 + 20)
        }
    }
    val format = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    Text(format.format(java.util.Date(now)), modifier, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Cream, maxLines = 1)
}

@Composable
internal fun BatteryIndicator() {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var battery by remember { mutableStateOf(BatteryStatus()) }
    DisposableEffect(context, lifecycle) {
        var registered = false
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) { battery = BatteryStatus.from(intent) }
        }
        fun register() {
            if (registered) return
            val sticky = ContextCompat.registerReceiver(context, receiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
            battery = BatteryStatus.from(sticky)
            registered = true
        }
        fun unregister() { if (registered) { context.unregisterReceiver(receiver); registered = false } }
        val observer = LifecycleEventObserver { _, event ->
            when (event) { Lifecycle.Event.ON_START -> register(); Lifecycle.Event.ON_STOP -> unregister(); else -> Unit }
        }
        lifecycle.addObserver(observer)
        if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) register()
        onDispose { lifecycle.removeObserver(observer); unregister() }
    }
    val color = if (battery.charging) Second else if ((battery.percent ?: 100) <= 20) Coral else Cream
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Canvas(Modifier.size(24.dp, 12.dp)) {
            drawRoundRect(color, size = Size(size.width - 3.dp.toPx(), size.height), cornerRadius = androidx.compose.ui.geometry.CornerRadius(2.dp.toPx()), style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            drawRect(color, Offset(size.width - 2.dp.toPx(), size.height * 0.3f), Size(2.dp.toPx(), size.height * 0.4f))
            battery.percent?.let { drawRect(color, Offset(2.dp.toPx(), 2.dp.toPx()), Size((size.width - 7.dp.toPx()) * it / 100f, size.height - 4.dp.toPx())) }
        }
        Text(battery.percent?.let { "$it%${if (battery.charging) " +" else ""}" } ?: "--%", fontSize = 12.sp, color = color)
    }
}

@Composable
internal fun TileFocus(restore: Boolean, onFocus: () -> Unit, modifier: Modifier = Modifier, restoreGeneration: Int = 0, content: @Composable (Modifier, Boolean) -> Unit) {
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    val inputMode = LocalInputModeManager.current
    var resumeGeneration by remember { mutableIntStateOf(0) }
    LaunchedEffect(restore, resumeGeneration, restoreGeneration) { if (restore) {
        inputMode.requestInputMode(InputMode.Keyboard)
        withFrameNanos { }
        runCatching { requester.requestFocus() }
    } }
    DisposableEffect(lifecycle, restore, view) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME && restore) resumeGeneration++ }
        val windowObserver = view.viewTreeObserver
        val windowListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { if (it && restore) resumeGeneration++ }
        lifecycle.addObserver(observer)
        if (restore) windowObserver.addOnWindowFocusChangeListener(windowListener)
        onDispose {
            lifecycle.removeObserver(observer)
            if (restore && windowObserver.isAlive) windowObserver.removeOnWindowFocusChangeListener(windowListener)
        }
    }
    FocusSound(focused)
    val reducedMotion = LocalReducedMotion.current
    // A press dips the tile for a beat before it springs back: the console's "pressed" feel.
    var pressed by remember { mutableStateOf(false) }
    LaunchedEffect(pressed) { if (pressed) { delay(220); pressed = false } }
    val scale by animateFloatAsState(when {
        reducedMotion -> 1f
        pressed -> 0.97f
        focused -> 1.035f
        else -> 1f
    }, snappy(), label = "focus")
    content(modifier.focusRequester(requester).onFocusChanged { focused = it.isFocused; if (!it.isFocused) pressed = false; if (it.isFocused) onFocus() }
        .onPreviewKeyEvent { key ->
            val code = key.nativeKeyEvent.keyCode
            if (code == KeyEvent.KEYCODE_DPAD_CENTER || code == KeyEvent.KEYCODE_ENTER)
                pressed = key.nativeKeyEvent.action == KeyEvent.ACTION_DOWN && key.nativeKeyEvent.repeatCount == 0
            false
        }
        .graphicsLayer { scaleX = scale; scaleY = scale }, focused)
}

@Composable
internal fun AppTile(app: InstalledApp, pinned: Boolean, selected: Boolean, onFocus: () -> Unit, open: () -> Unit, pin: () -> Unit, actions: (() -> Unit)? = null) {
    // Grid cells decide the width, so tiles fill them evenly instead of hugging the left edge.
    TileFocus(selected, onFocus, Modifier.fillMaxWidth().height(164.dp).testTag("app:${app.component}")) { base, focused ->
        Column(base.clip(RoundedCornerShape(20.dp)).background(Panel)
            .focusRing(focused, RoundedCornerShape(20.dp), 3.dp, Muted.copy(alpha = 0.18f))
            .onPreviewKeyEvent { key ->
                if (key.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BUTTON_X) {
                    if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) pin()
                    true
                } else if (actions != null && key.nativeKeyEvent.keyCode in listOf(KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_MENU)) {
                    if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) actions()
                    true
                } else false
            }.combinedClickable(onClick = open, onLongClick = actions ?: pin).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.TopEnd) { if (pinned) Text("★", color = Second, fontSize = 12.sp) }
            val iconSize = 58.dp
            if (app.icon != null) Image(app.icon, contentDescription = null, modifier = Modifier.size(iconSize).clip(RoundedCornerShape(14.dp)))
            else Box(Modifier.size(iconSize).background(Muted.copy(alpha = 0.22f), CircleShape), contentAlignment = Alignment.Center) { Text(app.label.take(1), fontSize = 25.sp) }
            Spacer(Modifier.height(12.dp))
            Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, lineHeight = 16.sp)
        }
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

@Composable
internal fun WakeStrip(state: WakeState, demo: Boolean, onCancel: () -> Unit, onRetry: () -> Unit) {
    val label = when (state.phase) {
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
    val failed = state.phase in listOf(WakePhase.ERROR, WakePhase.TIMED_OUT)
    val step = wakeStep(state.phase)
    // Seconds since this attempt began, so a slow boot visibly moves.
    val started = remember(state.attempt) { System.currentTimeMillis() }
    var seconds by remember(state.attempt) { mutableLongStateOf(0L) }
    LaunchedEffect(state.attempt, state.busy) {
        while (state.busy) { seconds = (System.currentTimeMillis() - started) / 1_000; delay(1_000) }
    }
    val accent = if (failed) Coral else Lime
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(Panel.copy(alpha = 0.78f))
        .border(1.dp, accent.copy(alpha = if (state.busy) 0.35f else 0.18f), RoundedCornerShape(18.dp))
        .padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            StatusDot(accent, pulsing = state.busy, size = 9.dp)
            Column(Modifier.weight(1f)) {
                Text(label, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(state.detail, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            if (state.busy && seconds >= 2) Text("${seconds} s", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            if (state.busy) HubButton("Cancel", onCancel)
            else if (state.phase in listOf(WakePhase.TIMED_OUT, WakePhase.CANCELLED, WakePhase.ERROR)) HubButton("Retry", onRetry)
        }
        if (step >= 0) WakeTrack(step, state.busy)
    }
}

@Composable
private fun WakeTrack(step: Int, busy: Boolean) {
    val reduced = LocalReducedMotion.current
    val breath = if (busy && !reduced) rememberInfiniteTransition(label = "wake-step")
        .animateFloat(1f, 0.35f, infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "wake-step-alpha").value
        else 1f
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WakeSteps.forEachIndexed { index, name ->
            val done = index < step
            val current = index == step
            val fill by animateColorAsState(when {
                done -> Lime
                current -> Lime.copy(alpha = breath)
                else -> Muted.copy(alpha = 0.22f)
            }, label = "wake-step-color")
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(2.dp)).background(fill))
                Text(name.uppercase(), color = if (done || current) Lime else Muted, fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold, letterSpacing = 1.4.sp)
            }
        }
    }
}

/**
 * Focus outline that eases between the idle hairline and the accent ring instead of snapping.
 * Static once settled; instant with reduced motion.
 */
@Composable
internal fun Modifier.focusRing(focused: Boolean, shape: Shape, width: Dp = 2.dp, idle: Color = Muted.copy(alpha = 0.15f)): Modifier {
    val t by animateFloatAsState(if (focused) 1f else 0f, if (LocalReducedMotion.current) snap<Float>() else tween<Float>(140), label = "focus-ring")
    val idleWidth = if (idle.alpha == 0f) 0.dp else 1.dp
    return this.border(lerp(idleWidth, width, t), lerp(idle, Lime, t), shape)
}

/** Artwork that fades in once decoded instead of popping over its placeholder. */
@Composable
internal fun FadeInImage(image: ImageBitmap, description: String?, modifier: Modifier = Modifier, scale: ContentScale = ContentScale.Crop) {
    val reduced = LocalReducedMotion.current
    val alpha = remember(image) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(image) { alpha.animateTo(1f, tween(240)) }
    Image(image, description, modifier.graphicsLayer { this.alpha = alpha.value }, contentScale = scale)
}

/** A status light. While something is in progress it breathes; the animation stops with it. */
@Composable
internal fun StatusDot(color: Color, pulsing: Boolean = false, size: Dp = 7.dp) {
    val reduced = LocalReducedMotion.current
    if (pulsing && !reduced) {
        val breath by rememberInfiniteTransition(label = "status").animateFloat(1f, 0.3f,
            infiniteRepeatable(tween(700, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "status-alpha")
        Box(Modifier.size(size).graphicsLayer { alpha = breath }.background(color, CircleShape))
    } else Box(Modifier.size(size).background(color, CircleShape))
}
