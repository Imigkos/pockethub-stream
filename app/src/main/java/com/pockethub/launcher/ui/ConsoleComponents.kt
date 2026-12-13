@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pockethub.launcher.platform.BatteryStatus
import com.pockethub.launcher.platform.UiSound
import kotlinx.coroutines.delay

/*
 * The Android side of the console kit: dialogs (their own windows), the clock and battery (system
 * broadcasts) and focus restoration (lifecycle and window focus). Everything visual comes from the
 * shared kit in ConsoleKit.kt.
 */

@Composable
internal fun ConsoleAlertDialog(onDismissRequest: () -> Unit, confirmButton: @Composable () -> Unit,
    modifier: Modifier = Modifier, focusConfirm: Boolean = true, initialFocus: FocusRequester? = null, dismissButton: (@Composable () -> Unit)? = null,
    title: (@Composable () -> Unit)? = null, text: (@Composable () -> Unit)? = null, sheet: Boolean = false) {
    // A sheet is a full-height panel on the right edge that slides in; otherwise a centred dialog.
    Dialog(onDismissRequest = onDismissRequest, properties = DialogProperties(usePlatformDefaultWidth = !sheet)) {
        // Rows in a dialog keep their full two-line layout even when the dialog opens from Settings.
        CompositionLocalProvider(LocalSettingsPane provides null) {
        val p = Console.palette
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
        val reduced = Console.reducedMotion
        val slide = remember { Animatable(if (reduced) 0f else 1f) }
        LaunchedEffect(Unit) { slide.animateTo(0f, tween(if (sheet) 220 else 190, easing = Emphasized)) }
        // Sheets slide in from the right edge; centred dialogs rise and settle from 94 %.
        val frame = if (!sheet) modifier.fillMaxWidth().heightIn(max = maxHeight).graphicsLayer {
                val t = slide.value
                alpha = 1f - t; scaleX = 1f - 0.06f * t; scaleY = scaleX; translationY = t * 12.dp.toPx()
            }
            else modifier.width(400.dp).fillMaxHeight().padding(12.dp).graphicsLayer { translationX = slide.value * size.width; alpha = 1f - slide.value * 0.4f }
        Box(if (sheet) Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { onDismissRequest() } } else Modifier,
            contentAlignment = Alignment.CenterEnd) {
        Column(frame.pointerInput(Unit) { detectTapGestures { } }.onPreviewKeyEvent { key ->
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
        }.panel(Console.shapes.large, p.surface, p.foreground.copy(alpha = if (p.light) 0.16f else 0.10f))
            .padding(horizontal = 26.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            CompositionLocalProvider(LocalContentColor provides p.foreground) {
                title?.let { heading ->
                    val style = Console.type.title
                    ProvideTextStyle(style.copy(fontSize = style.fontSize * 0.8f, lineHeight = style.lineHeight * 0.8f)) { heading() }
                }
                if (text != null) Box(Modifier.weight(1f, fill = false)) { ProvideTextStyle(Console.type.body) { text() } }
                Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    dismissButton?.invoke(); Spacer(Modifier.width(8.dp)); Box(Modifier.focusRequester(confirmFocus)) { confirmButton() }
                }
            }
        }
        }
        }
    }
}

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
                shape = Console.shapes.small, textStyle = Console.type.body,
                visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                supportingText = if (hint == null) null else ({ Text(hint, style = Console.type.caption) })) },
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
    Text(format.format(java.util.Date(now)), modifier, style = Console.type.numeral, color = Console.palette.foreground, maxLines = 1)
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
    BatteryGlyph(battery)
}

/**
 * Counts the moments a tile marked to restore focus should take it again: the app resuming, or its
 * window regaining focus after a dialog or another app.
 */
@Composable
internal fun rememberRefocusSignal(restore: Boolean): Int {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val view = LocalView.current
    var generation by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycle, restore, view) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME && restore) generation++ }
        val windowObserver = view.viewTreeObserver
        val windowListener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { if (it && restore) generation++ }
        lifecycle.addObserver(observer)
        if (restore) windowObserver.addOnWindowFocusChangeListener(windowListener)
        onDispose {
            lifecycle.removeObserver(observer)
            if (restore && windowObserver.isAlive) windowObserver.removeOnWindowFocusChangeListener(windowListener)
        }
    }
    return generation
}
