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
import androidx.compose.ui.unit.dp
import com.pockethub.launcher.platform.InstalledApp

@Composable
internal fun HiddenAppsDialog(apps: List<InstalledApp>, hidden: Set<String>, restore: (String) -> Unit, restoreAll: () -> Unit, dismiss: () -> Unit) {
    val installed = apps.filter { it.component in hidden }
    val first = remember(installed.firstOrNull()?.component) { FocusRequester() }
    ConsoleAlertDialog(onDismissRequest = dismiss, initialFocus = first.takeIf { installed.isNotEmpty() }, focusConfirm = installed.isEmpty(),
        title = { Text("Hidden apps") }, text = {
            Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Hidden apps stay installed. Restoring them brings back their pins and recent history.", color = Muted)
                if (hidden.isEmpty()) Text("No hidden apps", color = Lime)
                installed.forEachIndexed { index, app -> key(app.component) {
                    SettingsAction(app.label, "Show in PocketHub again", { restore(app.component) },
                        if (index == 0) Modifier.focusRequester(first) else Modifier, value = "Restore")
                } }
                val absent = hidden.size - installed.size
                if (absent > 0) Text("$absent unavailable entries will stay hidden if reinstalled. Restore all clears them too.", color = Muted)
            }
        }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = restoreAll, enabled = hidden.isNotEmpty()) { Text("Restore all") } })
}
