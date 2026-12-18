package com.pockethub.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.data.StreamQuality

/**
 * The game page's bitrate slider: 5 to 150 Mbps in steps of 5. ◀▶ (or a drag) moves it, Done keeps the value,
 * B leaves it as it was. The Auto bitrate check below it locks the slider and keeps Auto (0); the slider then
 * rests at 20 Mbps, ready for when Auto is turned off.
 */
@Composable
internal fun BitrateSliderDialog(current: Int, onDone: (Int) -> Unit, onDismiss: () -> Unit) {
    val min = StreamQuality.SLIDER_MIN
    val max = StreamQuality.SLIDER_MAX
    val stepSize = StreamQuality.SLIDER_STEP
    fun snap(v: Int) = ((v + stepSize / 2) / stepSize * stepSize).coerceIn(min, max)
    var value by remember { mutableIntStateOf(if (current == 0) 20 else snap(current)) }
    var auto by remember { mutableStateOf(current == 0) }
    val focus = remember { FocusRequester() }
    val autoFocus = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val p = Console.palette
    ConsoleAlertDialog(onDismissRequest = onDismiss, focusConfirm = false, initialFocus = if (current == 0) autoFocus else focus, title = { Text("Bitrate") }, text = {
        Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (auto) "Auto" else "$value Mbps", style = Console.type.numeral.copy(fontSize = 34.sp, lineHeight = 38.sp), color = p.foreground)
            Canvas(Modifier.fillMaxWidth().height(36.dp).testTag("bitrate-slider")
                .semantics { stateDescription = if (auto) "Auto" else "$value Mbps" }
                .focusRequester(focus)
                .onPreviewKeyEvent { key ->
                    val by = when (key.key) { Key.DirectionLeft -> -stepSize; Key.DirectionRight -> stepSize; else -> 0 }
                    if (by == 0) false else { if (key.type == KeyEventType.KeyDown) value = (value + by).coerceIn(min, max); true }
                }
                .focusable(enabled = !auto, interactionSource = interaction)
                .pointerInput(auto) {
                    if (auto) return@pointerInput
                    fun at(x: Float) = snap(min + ((x / size.width).coerceIn(0f, 1f) * (max - min)).toInt())
                    detectTapGestures { value = at(it.x) }
                }
                .pointerInput(auto) {
                    if (auto) return@pointerInput
                    detectHorizontalDragGestures { change, _ -> value = snap(min + ((change.position.x / size.width).coerceIn(0f, 1f) * (max - min)).toInt()) }
                }) {
                val track = 6.dp.toPx()
                val y = size.height / 2
                val t = (value - min).toFloat() / (max - min)
                drawRoundRect(p.muted.copy(alpha = 0.3f), Offset(0f, y - track / 2), Size(size.width, track), CornerRadius(track / 2))
                val ink = if (auto) p.muted.copy(alpha = 0.5f) else p.accent
                drawRoundRect(ink, Offset(0f, y - track / 2), Size(size.width * t, track), CornerRadius(track / 2))
                val knob = if (focused) 12.dp.toPx() else 10.dp.toPx()
                if (focused) drawCircle(ink.copy(alpha = 0.25f), knob + 6.dp.toPx(), Offset(size.width * t, y))
                drawCircle(ink, knob, Offset(size.width * t, y))
            }
            Text(if (auto) "Auto picks one from resolution and frame rate" else "◀▶ changes it in steps of $stepSize",
                style = Console.type.caption, color = p.muted)
            ToggleSetting("Auto bitrate", "Locks the slider and lets PocketHub choose.", auto, Modifier.focusRequester(autoFocus).testTag("bitrate-auto"),
                icon = ConsoleIcons.Signal) { on -> auto = on }
        }
    }, confirmButton = { DialogButton(onClick = { onDone(if (auto) 0 else value) }) { Text("Done") } },
        dismissButton = { DialogButton(onClick = onDismiss) { Text("Cancel") } })
}
