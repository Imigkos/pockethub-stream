package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.platform.DeviceState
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
    }, confirmButton = { DialogButton(onClick = dismiss) { Text("B  Back") } })
}

@Composable
internal fun QuickControls(model: HubViewModel, config: HubSettings, dismiss: () -> Unit, tailscale: () -> Unit, settings: () -> Unit) {
    val device by model.device.collectAsStateWithLifecycle()
    val wake by model.wake.state.collectAsStateWithLifecycle()
    var controllerGuide by remember { mutableStateOf(false) }
    var power by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { model.refreshDevice() }
    // A side panel: everything fits on screen, and Home stays visible beside it.
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = false, initialFocus = focus, sheet = true, title = { Text("Quick menu") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            VolumeSetting(model, device, Modifier.focusRequester(focus))
            BrightnessSetting(model, device) { dismiss() }
            SettingsAction("Play location", "Automatic, Home or Remote", { model.cycleConnectionMode(1) }, value = config.connectionMode.label,
                enabled = !wake.busy, onAdjust = model::cycleConnectionMode)
            SettingsAction("Wake PC", "Only wakes the PC, no stream", { dismiss(); model.wakePc() }, enabled = !wake.busy)
            SettingsAction("Sleep", "Put the PC to sleep", { power = true }, enabled = !wake.busy)
            SettingsAction("Tailscale", "Connection controls", tailscale)
            SettingsAction("Controller guide", "Connected controllers and button reference", { controllerGuide = true })
            SettingsAction("Settings", "All console and device options", settings)
        }
    }, confirmButton = { DialogButton(onClick = dismiss) { Text("B  Back") } })
    if (controllerGuide) ControllerGuideDialog { controllerGuide = false }
    if (power) PcPowerDialog({ power = false }) { power = false; dismiss(); model.pcSleep() }
}

/** Asks once before putting the PC to sleep. Cancel holds focus, so a stray A does nothing. */
@Composable
internal fun PcPowerDialog(dismiss: () -> Unit, run: () -> Unit) {
    val cancel = remember { FocusRequester() }
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = false, initialFocus = cancel,
        title = { Text("Put your PC to sleep?") },
        text = { Text("Sent through UpSnap. A game running on the PC is paused, and Wake brings it back.", color = Muted) },
        dismissButton = { DialogButton(onClick = dismiss, modifier = Modifier.focusRequester(cancel)) { Text("Cancel") } },
        confirmButton = { DialogButton(onClick = run) { Text("Sleep") } })
}

/** Volume with an inline level: left / right or the touch buttons change it, no extra dialog. */
@Composable
internal fun VolumeSetting(model: HubViewModel, device: DeviceState, modifier: Modifier = Modifier) {
    val percent = device.volume * 100 / device.maxVolume
    SettingsAction("Media volume", "Left / right to adjust", {}, modifier, value = "$percent%", onAdjust = model::adjustVolume, level = percent)
}

/** Brightness needs Android's write-settings permission once; until then the row asks for it. */
@Composable
internal fun BrightnessSetting(model: HubViewModel, device: DeviceState, beforePermission: () -> Unit = {}) {
    if (device.canChangeBrightness) SettingsAction("Brightness", "Left / right to adjust", {}, value = "${device.brightness}%",
        onAdjust = model::adjustBrightness, level = device.brightness)
    else SettingsAction("Brightness", "Allow brightness control once in Android", {
        beforePermission(); model.action { model.deviceControls.brightnessPermission() }
    }, value = "Allow")
}
