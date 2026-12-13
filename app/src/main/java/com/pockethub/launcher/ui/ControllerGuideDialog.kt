package com.pockethub.launcher.ui

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.platform.ControllerDevices
import kotlinx.coroutines.launch

@Composable
internal fun ControllerGuideDialog(dismiss: () -> Unit) {
    val context = LocalContext.current
    val source = remember(context) { ControllerDevices(context) }
    val controllers by source.devices.collectAsStateWithLifecycle(emptyList())
    val focus = remember { FocusRequester() }
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 80.dp.toPx() }
    ConsoleAlertDialog(onDismissRequest = dismiss, initialFocus = focus, focusConfirm = false,
        title = { Text("Controls & controllers") }, text = {
            Column(Modifier.verticalScroll(scroll).focusRequester(focus)
                .testTag("controller-guide").onPreviewKeyEvent { key ->
                    when (key.nativeKeyEvent.keyCode) {
                        KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP -> {
                            if (key.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) scope.launch {
                                scroll.scrollTo((scroll.value + if (key.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_DOWN) step.toInt() else -step.toInt()).coerceIn(0, scroll.maxValue))
                            }; true
                        }
                        else -> false
                    }
                }.focusable(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val p = Console.palette
                SettingsHeading("Connected controllers")
                if (controllers.isEmpty()) SettingsNote("No Android game controller detected. Touch and keyboard navigation remain available.")
                controllers.forEach { device ->
                    Row(Modifier.padding(horizontal = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.size(36.dp).clip(Console.shapes.small).background(p.accent.copy(alpha = 0.12f)), contentAlignment = Alignment.Center) {
                            ConsoleIcon(ConsoleIcons.Gamepad, p.accent, 20.dp)
                        }
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(device.name, style = Console.type.label, color = p.foreground)
                            Text("${if (android.os.Build.VERSION.SDK_INT < 29) "Controller" else if (device.external) "External" else "Built-in"} · ${if (device.analog) "Stick navigation available" else "Button navigation"}",
                                style = Console.type.caption, color = p.muted)
                        }
                    }
                }
                ButtonMap(listOf("▲▼◀▶" to "Navigate; hold to scroll", "A" to "Select or open", "B" to "Games > consoles > Home; closes dialogs or the keyboard first",
                    "X" to "Pin an app / favorite a ROM", "Select" to "Actions for the focused tile", "Y" to "Quick menu", "Start" to "Settings", "Hold Select + Start" to "Quick panel, in any app with PocketHub controls",
                    "L1 R1" to "Settings categories", "L2 R2" to "App shelves / emulation consoles"), heading = "PocketHub buttons")
                SettingsNote("In settings, left / right adjusts the focused volume, brightness or play-location row. A touch long press opens app actions.")
                SettingsNote("These shortcuts apply inside PocketHub. RetroArch, the stream and games use their own controls. Controller names update as devices connect or disconnect.")
            }
        }, confirmButton = { DialogButton(onClick = dismiss) { BackLabel() } })
}
