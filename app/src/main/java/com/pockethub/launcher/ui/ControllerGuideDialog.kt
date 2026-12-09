package com.pockethub.launcher.ui

import android.view.KeyEvent
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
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
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(scroll).focusRequester(focus)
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
                Text("CONNECTED CONTROLLERS", color = Lime, fontSize = 11.sp)
                if (controllers.isEmpty()) Text("No Android game controller detected. Touch and keyboard navigation remain available.", color = Muted, fontSize = 13.sp)
                controllers.forEach { device ->
                    Text(device.name, fontSize = 15.sp)
                    Text("${if (android.os.Build.VERSION.SDK_INT < 29) "Controller" else if (device.external) "External" else "Built-in"} · ${if (device.analog) "Stick navigation available" else "Button navigation"}", color = Muted, fontSize = 12.sp)
                }
                Text("POCKETHUB BUTTONS", color = Lime, fontSize = 11.sp)
                Text("D-pad / left stick   Navigate; hold to scroll\nA / Enter   Select or open\nB / Back   Close or return; hide the keyboard first\nX   Pin an app / favorite a ROM\nSelect / Menu   Actions for the focused tile\nY   Quick menu\nStart   Settings\nL1 / R1   Home / Apps / Emulation; settings categories\nL2 / R2   App shelves / emulation consoles", fontSize = 13.sp, lineHeight = 24.sp)
                Text("In settings, left / right adjusts the focused volume, brightness or play-location row. A touch long press opens app actions.", color = Muted, fontSize = 13.sp)
                Text("These shortcuts apply inside PocketHub. RetroArch, Artemis and games use their own controls. Controller names update as devices connect or disconnect.", color = Muted, fontSize = 12.sp)
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("B  Back") } })
}
