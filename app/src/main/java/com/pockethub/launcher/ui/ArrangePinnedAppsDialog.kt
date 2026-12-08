package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.platform.InstalledApp

@Composable
internal fun ArrangePinnedAppsDialog(apps: List<InstalledApp>, move: (String, Int) -> Unit, reset: () -> Unit, dismiss: () -> Unit, initialComponent: String? = null) {
    val first = remember { FocusRequester() }
    val initial = apps.firstOrNull { it.component == initialComponent } ?: apps.firstOrNull()
    ConsoleAlertDialog(onDismissRequest = dismiss, initialFocus = first.takeIf { apps.isNotEmpty() }, focusConfirm = apps.isEmpty(),
        title = { Text("Arrange pinned apps") }, text = {
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Left / right moves the focused app. A moves it later. The home screen and Pinned shelf share this order.", color = Muted, fontSize = 12.sp)
                if (apps.isEmpty()) Text("Pin an app from Apps first.", color = Muted)
                apps.forEachIndexed { index, app -> key(app.component) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SettingsAction(app.label, "${index + 1} of ${apps.size}", { move(app.component, 1) },
                            Modifier.weight(1f).testTag("pin-order:${app.component}").then(if (app.component == initial?.component) Modifier.focusRequester(first) else Modifier),
                            onAdjust = { move(app.component, it) })
                        HubButton("↑", { move(app.component, -1) }, Modifier.semantics { contentDescription = "Move ${app.label} earlier" }, enabled = index > 0)
                        HubButton("↓", { move(app.component, 1) }, Modifier.semantics { contentDescription = "Move ${app.label} later" }, enabled = index < apps.lastIndex)
                    }
                } }
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = reset, enabled = apps.isNotEmpty()) { Text("A–Z") } })
}
