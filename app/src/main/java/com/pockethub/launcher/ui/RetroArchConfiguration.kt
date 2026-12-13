package com.pockethub.launcher.ui

import android.os.Environment
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.RetroArchPaths

@Composable
internal fun RetroArchConfiguration(model: GbaViewModel) {
    val state by model.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf(false) }
    val packageName = state.emulatorPackage
    @Suppress("DEPRECATION")
    val defaultPath = packageName?.let { RetroArchPaths.configuration(Environment.getExternalStorageDirectory().absolutePath, it) }.orEmpty()
    val configured = model.configuration()
    SettingsAction("RetroArch configuration", "Use your saved video, controls and folder settings", { editing = true }, enabled = packageName != null,
        value = if (configured.isBlank()) "Automatic" else if (configured == defaultPath) "Saved config" else "Custom", icon = ConsoleIcons.Wrench)
    if (editing) {
        var mode by remember { mutableStateOf(if (configured.isBlank()) "Automatic" else if (configured == defaultPath) "Saved config" else "Custom") }
        var path by remember { mutableStateOf(configured.ifBlank { defaultPath }) }
        ConsoleAlertDialog(onDismissRequest = { editing = false }, title = { Text("RetroArch configuration") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Saved config uses this RetroArch installation's normal Android configuration. PocketHub does not change it. Save Current Configuration inside RetroArch after changing its video driver or directories.", style = Console.type.caption, color = Console.palette.muted)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf("Saved config", "Automatic", "Custom").forEach { label -> HubButton(label, { mode = label }, selected = mode == label) }
                }
                if (mode == "Custom") OutlinedTextField(path, { path = it.take(1024) }, Modifier.fillMaxWidth(), singleLine = true, label = { Text("Existing .cfg file path") })
                else Text(if (mode == "Saved config") defaultPath else "Let RetroArch choose its configuration.", style = Console.type.caption, color = Console.palette.muted)
            }
        }, confirmButton = { DialogButton(onClick = {
            model.chooseConfiguration(when (mode) { "Automatic" -> ""; "Custom" -> path.trim(); else -> null }); editing = false
        }, enabled = !state.busy && (mode != "Custom" || (path.isNotBlank() && RetroArchPaths.validConfiguration(path.trim())))) { Text("Save") } },
            dismissButton = { DialogButton(onClick = { editing = false }) { Text("Cancel") } })
    }
}
