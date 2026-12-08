package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.data.DiagnosticLevel
import com.pockethub.launcher.data.DiagnosticsState

@Composable
internal fun ConnectionCheckDialog(state: DiagnosticsState, runAgain: () -> Unit, dismiss: () -> Unit) {
    ConsoleAlertDialog(onDismissRequest = dismiss, title = { Text("Connection check") }, text = {
        Column(Modifier.heightIn(max = 300.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (state.busy) { LinearProgressIndicator(Modifier.fillMaxWidth(), color = Lime); Text("Reading service status…", color = Muted) }
            state.report?.let { report ->
                Text("${report.location} route · read-only checks", color = Muted, fontSize = 12.sp)
                report.rows.forEach { row ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(row.title + if (row.elapsedMs > 0) " · ${row.elapsedMs} ms" else "", fontSize = 15.sp,
                            color = when (row.level) { DiagnosticLevel.READY -> Lime; DiagnosticLevel.UNAVAILABLE, DiagnosticLevel.ATTENTION -> Coral; DiagnosticLevel.INFO -> Cream })
                        Text(row.detail, color = Muted, fontSize = 12.sp)
                    }
                }
            }
            if (state.message.isNotBlank()) Text(state.message, color = Muted)
            Text("These checks don't wake the PC, open a stream or change Tailscale.", color = Muted, fontSize = 11.sp)
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } },
        dismissButton = { TextButton(onClick = runAgain, enabled = !state.busy) { Text("Run again") } })
}
