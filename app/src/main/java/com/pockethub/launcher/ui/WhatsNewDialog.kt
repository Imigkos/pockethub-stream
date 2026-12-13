package com.pockethub.launcher.ui

import android.view.KeyEvent
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.pockethub.launcher.data.ReleaseNotes
import kotlinx.coroutines.launch

/** "What's new" after an update: the release notes the update carried. D-pad up and down scroll; A or B closes. */
@Composable
internal fun WhatsNewDialog(notes: ReleaseNotes, dismiss: () -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 64.dp.toPx() }
    ConsoleAlertDialog(onDismissRequest = dismiss, modifier = Modifier.onPreviewKeyEvent { key ->
        val code = key.nativeKeyEvent.keyCode
        if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP) {
            if (key.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) scope.launch { scroll.scrollBy(if (code == KeyEvent.KEYCODE_DPAD_DOWN) step else -step) }
            true
        } else false
    }, title = { Text("What's new in ${notes.versionName}") }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).testTag("whats-new")) {
            Text(remember(notes.notes) { notes.notes.trim() }, style = Console.type.body, color = Console.palette.foreground)
        }
    }, confirmButton = { DialogButton(onClick = dismiss) { Text("Got it") } })
}
