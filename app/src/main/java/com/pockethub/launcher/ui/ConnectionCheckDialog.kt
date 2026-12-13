package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.clip
import com.pockethub.launcher.data.DiagnosticLevel
import com.pockethub.launcher.data.DiagnosticsState

@Composable
internal fun ConnectionCheckDialog(state: DiagnosticsState, runAgain: () -> Unit, dismiss: () -> Unit) {
    ConsoleAlertDialog(onDismissRequest = dismiss, title = { Text("Connection check") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val p = Console.palette
            if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(Console.shapes.pill), color = p.accent, trackColor = p.raised)
                Text("Reading service status…", style = Console.type.caption, color = p.muted)
            }
            state.report?.let { report ->
                Text("${report.location} route · read-only checks", style = Console.type.caption, color = p.muted)
                report.rows.forEach { row ->
                    val tone = when (row.level) { DiagnosticLevel.READY -> p.accent; DiagnosticLevel.UNAVAILABLE, DiagnosticLevel.ATTENTION -> p.warning; DiagnosticLevel.INFO -> p.muted }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.padding(top = 6.dp)) { StatusDot(tone, size = 9.dp) }
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(row.title + if (row.elapsedMs > 0) " · ${row.elapsedMs} ms" else "", style = Console.type.label, color = p.foreground)
                            Text(row.detail, style = Console.type.caption, color = p.muted)
                        }
                    }
                }
            }
            if (state.message.isNotBlank()) Text(state.message, style = Console.type.caption, color = p.muted)
            SettingsNote("These checks don't wake the PC, open a stream or change Tailscale.", Modifier.padding(top = 4.dp))
        }
    }, confirmButton = { DialogButton(onClick = dismiss) { Text("Close") } },
        dismissButton = { DialogButton(onClick = runAgain, enabled = !state.busy) { Text("Run again") } })
}
