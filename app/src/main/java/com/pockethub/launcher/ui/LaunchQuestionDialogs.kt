package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.HubViewModel

/** What a launch asks before it goes on, over the launch screen. B and the No buttons cancel the launch. */
@Composable
internal fun LaunchQuestionDialogs(model: HubViewModel) {
    val replace by model.replaceQuestion.collectAsStateWithLifecycle()
    val pairing by model.pairingQuestion.collectAsStateWithLifecycle()
    replace?.let { ask ->
        val keep = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = model.wake::cancel, modifier = Modifier.testTag("replace-game"), initialFocus = keep, focusConfirm = false,
            title = { Text("Close ${ask.running}?") },
            text = { Text("${ask.running} is still running on your PC. Starting ${ask.next} closes it, and progress you haven't saved is lost.") },
            confirmButton = { DialogButton(onClick = model::agreeToReplace) { Text("Close it and play") } },
            dismissButton = { DialogButton(onClick = model.wake::cancel, modifier = Modifier.focusRequester(keep)) { Text("Keep it running") } })
    }
    pairing?.let { ask ->
        ConsoleAlertDialog(onDismissRequest = model.wake::cancel, modifier = Modifier.testTag("pair-pc"),
            title = { Text("Pair with your PC") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("PIN ${ask.pin}", style = Console.type.title)
                    Text("Enter it on Apollo's PIN page, on your PC or in this handheld's browser. The browser may warn about the PC's own certificate; continue anyway. The PIN is copied when you open the page. Then come back here.")
                }
            },
            confirmButton = { DialogButton(onClick = model::openPairingPage) { Text("Open Apollo's page") } },
            dismissButton = { DialogButton(onClick = model.wake::cancel) { Text("Cancel") } })
    }
}
