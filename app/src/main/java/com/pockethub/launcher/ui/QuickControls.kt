package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.ConnectionMode
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.platform.ExternalApps

@Composable
internal fun TailscaleDialog(model: HubViewModel, demo: Boolean, dismiss: () -> Unit) {
    val focus = remember { FocusRequester() }
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = false, initialFocus = focus, title = { Text("Tailscale") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(if (demo) "Connection controls are disabled in demo mode." else "Remote play needs Tailscale connected. Open Tailscale to confirm its status.", color = Muted)
            HubButton("Open Tailscale", { dismiss(); model.action { model.external.openPackage(ExternalApps.TAILSCALE_PACKAGE) } }, Modifier.focusRequester(focus))
            HubButton("Connect", { dismiss(); model.tailscale(true) }, enabled = !demo)
            HubButton("Disconnect", { dismiss(); model.tailscale(false) }, enabled = !demo)
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("B  Back") } })
}

@Composable
internal fun QuickControls(model: HubViewModel, config: HubSettings, dismiss: () -> Unit, tailscale: () -> Unit, settings: () -> Unit) {
    val device by model.device.collectAsStateWithLifecycle()
    val wake by model.wake.state.collectAsStateWithLifecycle()
    var adjusting by remember { mutableStateOf<String?>(null) }
    var controllerGuide by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { model.refreshDevice() }
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = false, initialFocus = focus, title = { Text("Quick menu") }, text = {
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsAction("Media volume", "Left / right to adjust", { adjusting = "Volume" }, Modifier.focusRequester(focus), value = "${device.volume * 100 / device.maxVolume}%", onAdjust = model::adjustVolume)
            SettingsAction("Brightness", if (device.canChangeBrightness) "Left / right to adjust" else "Allow brightness control in Android", {
                if (!device.canChangeBrightness) { dismiss(); model.action { model.deviceControls.brightnessPermission() } } else adjusting = "Brightness"
            }, value = if (device.canChangeBrightness) "${device.brightness}%" else "Allow", onAdjust = if (device.canChangeBrightness) model::adjustBrightness else null)
            SettingsAction("Play location", "Automatic, Home or Remote", {
                model.preferences { it.copy(connectionMode = ConnectionMode.entries[(it.connectionMode.ordinal + 1) % 3]) }
            }, value = config.connectionMode.name, enabled = !wake.busy,
                onAdjust = { delta -> model.preferences { it.copy(connectionMode = ConnectionMode.entries[(it.connectionMode.ordinal + delta + 3) % 3]) } })
            SettingsAction("Wake PC", "Wake without opening a stream", { dismiss(); model.play(false) }, enabled = !wake.busy)
            SettingsAction("Tailscale", "Connection controls", tailscale)
            SettingsAction("Controller guide", "Connected controllers and button reference", { controllerGuide = true })
            SettingsAction("Open Artemis", "Streaming client", { dismiss(); model.action { model.external.openPackage(ExternalApps.ARTEMIS_PACKAGE) } })
            SettingsAction("Settings", "All console and device options", settings)
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("B  Back") } })
    if (controllerGuide) ControllerGuideDialog { controllerGuide = false }
    adjusting?.let { title ->
        ConsoleAlertDialog(onDismissRequest = { adjusting = null }, title = { Text(title) }, text = {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                HubButton("−", { if (title == "Volume") model.adjustVolume(-1) else model.adjustBrightness(-1) })
                Text(if (title == "Volume") "${device.volume * 100 / device.maxVolume}%" else "${device.brightness}%", fontSize = 26.sp)
                HubButton("+", { if (title == "Volume") model.adjustVolume(1) else model.adjustBrightness(1) })
            }
        }, confirmButton = { TextButton(onClick = { adjusting = null }) { Text("Done") } })
    }
}
