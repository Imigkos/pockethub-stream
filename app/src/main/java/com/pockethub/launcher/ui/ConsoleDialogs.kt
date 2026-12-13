package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/**
 * A dialog's card: title, body and the button row with confirm on the right. ConsoleAlertDialog puts it in its own
 * window and handles A and B; this is only what you see.
 */
@Composable
internal fun DialogCard(modifier: Modifier, confirmButton: @Composable () -> Unit, dismissButton: (@Composable () -> Unit)?,
    title: (@Composable () -> Unit)?, text: (@Composable () -> Unit)?, confirmFocus: FocusRequester = remember { FocusRequester() }) {
    val p = Console.palette
    Column(modifier.panel(Console.shapes.large, p.surface, p.foreground.copy(alpha = if (p.light) 0.16f else 0.10f))
        .padding(horizontal = 26.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        CompositionLocalProvider(LocalContentColor provides p.foreground) {
            title?.let { heading ->
                val style = Console.type.title
                ProvideTextStyle(style.copy(fontSize = style.fontSize * 0.8f, lineHeight = style.lineHeight * 0.8f)) { heading() }
            }
            if (text != null) Box(Modifier.weight(1f, fill = false)) { ProvideTextStyle(Console.type.body) { text() } }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                dismissButton?.invoke(); Spacer(Modifier.width(8.dp)); Box(Modifier.focusRequester(confirmFocus)) { confirmButton() }
            }
        }
    }
}

@Composable
internal fun TextSetting(label: String, value: String, change: (String) -> Unit, modifier: Modifier = Modifier,
    hint: String? = null, secret: Boolean = false, icon: ImageVector? = null) {
    var editing by remember { mutableStateOf(false) }
    // Compact rows (inside Settings) show the value itself; the hint moves to the description pane.
    if (LocalSettingsPane.current != null) SettingsAction(label, listOfNotNull(hint, "Press A to edit.").joinToString(" "), { editing = true }, modifier,
        value = if (secret) (if (value.isBlank()) "Not set" else "Saved") else value.ifBlank { "Not set" }, icon = icon)
    else SettingsAction(label, if (secret) hint ?: "Press A to edit" else value.ifBlank { hint ?: "Press A to edit" }, { editing = true }, modifier,
        value = if (secret) (if (value.isBlank()) "Not set" else "Saved") else "Edit", icon = icon)
    if (editing) {
        var text by remember { mutableStateOf(value) }
        val focus = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { editing = false }, focusConfirm = false, initialFocus = focus, title = { Text(label) },
            text = { OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                shape = Console.shapes.small, textStyle = Console.type.body,
                visualTransformation = if (secret) androidx.compose.ui.text.input.PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
                supportingText = if (hint == null) null else ({ Text(hint, style = Console.type.caption) })) },
            confirmButton = { DialogButton(onClick = { change(text); editing = false }) { Text("Save") } },
            dismissButton = { DialogButton(onClick = { editing = false }) { Text("Cancel") } })
    }
}

