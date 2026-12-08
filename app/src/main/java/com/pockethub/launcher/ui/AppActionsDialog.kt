package com.pockethub.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockethub.launcher.platform.InstalledApp

@Composable
internal fun AppActionsDialog(app: InstalledApp, pinnedPosition: Int?, pinnedCount: Int, open: () -> Unit,
    togglePin: () -> Unit, move: (Int) -> Unit, arrange: () -> Unit, appInfo: () -> Unit, hide: () -> Unit, dismiss: () -> Unit) {
    val first = remember { FocusRequester() }
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = false, initialFocus = first, title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            app.icon?.let { Image(it, null, Modifier.size(42.dp).clip(RoundedCornerShape(12.dp))) }
            Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }, text = {
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsAction("Open app", "Launch this Android app", open, Modifier.focusRequester(first))
            SettingsAction(if (pinnedPosition == null) "Pin to home" else "Unpin from home", "Also updates the Pinned shelf", togglePin)
            if (pinnedPosition != null) SettingsAction("Pinned position", "Left / right to move; A opens arrangement", arrange,
                value = "${pinnedPosition + 1} of $pinnedCount", onAdjust = move)
            SettingsAction("Android app settings", "Storage, permissions and app details", appInfo)
            SettingsAction("Hide from PocketHub", "Keeps pins and history. Restore in Appearance settings.", hide)
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } })
}
