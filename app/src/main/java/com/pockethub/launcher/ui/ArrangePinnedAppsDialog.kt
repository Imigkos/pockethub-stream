package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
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
internal fun ArrangePinnedAppsDialog(apps: List<InstalledApp>, move: (String, Int) -> Unit, reset: () -> Unit, initialComponent: String? = null, dismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    val initial = apps.firstOrNull { it.component == initialComponent } ?: apps.firstOrNull()
    ConsoleAlertDialog(onDismissRequest = dismiss, initialFocus = first.takeIf { apps.isNotEmpty() }, focusConfirm = apps.isEmpty(),
        title = { Text("Arrange pinned apps") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Left / right moves the focused app. A moves it later. This is the order of the Pinned shelf.", style = Console.type.caption, color = Console.palette.muted)
                if (apps.isEmpty()) Text("Pin an app from Apps first.", color = Console.palette.muted)
                apps.forEachIndexed { index, app -> key(app.component) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        SettingsAction(app.label, "${index + 1} of ${apps.size}", { move(app.component, 1) },
                            Modifier.weight(1f).testTag("pin-order:${app.component}").then(if (app.component == initial?.component) Modifier.focusRequester(first) else Modifier),
                            onAdjust = { move(app.component, it) })
                        HubButton("", { move(app.component, -1) }, Modifier.semantics { contentDescription = "Move ${app.label} earlier" }, enabled = index > 0,
                            icon = ConsoleIcons.ChevronUp)
                        HubButton("", { move(app.component, 1) }, Modifier.semantics { contentDescription = "Move ${app.label} later" }, enabled = index < apps.lastIndex,
                            icon = ConsoleIcons.ChevronDown)
                    }
                } }
            }
        }, confirmButton = { DialogButton(onClick = dismiss) { Text("Close") } },
        dismissButton = { DialogButton(onClick = reset, enabled = apps.isNotEmpty()) { Text("A–Z") } })
}
