package com.pockethub.launcher.ui

import android.view.KeyEvent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.data.PlayLog
import com.pockethub.launcher.platform.GameEntry
import kotlinx.coroutines.launch

@Composable
internal fun GameDetailsPanel(entry: GameEntry, model: GbaViewModel, primary: String, busy: Boolean, play: () -> Unit, more: () -> Unit, modifier: Modifier) {
    GamePreview(entry.title, entry.local != null, gameFacts(entry, model), entry.remote?.summary, primary, busy, play, more, modifier) { art ->
        GameArtwork(entry, model, art, screenshot = entry.remote?.screenshot?.isNotBlank() == true, scale = ContentScale.Fit)
    }
}

/** Console, year, genres and size, as far as they are known, then when and how long it was played from here. */
@Composable
private fun gameFacts(entry: GameEntry, model: GbaViewModel): List<String> {
    val context = LocalContext.current
    val plays by model.playRecords.collectAsStateWithLifecycle()
    val record = entry.local?.let { plays[PlayLog.romKey(it.platformSlug, it.documentId)] }
    val size = (entry.local?.size ?: entry.remote?.size ?: 0).takeIf { it > 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) }
    val played = record?.lastPlayed?.takeIf { it > 0 }?.let { "Played ${java.text.DateFormat.getDateInstance(java.text.DateFormat.MEDIUM).format(java.util.Date(it))}" }
    return listOfNotNull(entry.platformSlug.uppercase(), entry.remote?.year?.takeIf { it.isNotBlank() }, entry.remote?.genres?.takeIf { it.isNotBlank() }, size,
        played, record?.playtime?.let(PlayLog::formatPlaytime)?.let { "$it played" })
}

@Composable
internal fun FullGameDetails(entry: GameEntry, model: GbaViewModel, dismiss: () -> Unit) {
    val scroll = rememberScrollState()
    val scope = rememberCoroutineScope()
    val step = with(LocalDensity.current) { 64.dp.toPx() }
    ConsoleAlertDialog(onDismissRequest = dismiss, modifier = Modifier.onPreviewKeyEvent { key ->
        val code = key.nativeKeyEvent.keyCode
        if (code == KeyEvent.KEYCODE_DPAD_DOWN || code == KeyEvent.KEYCODE_DPAD_UP) {
            if (key.nativeKeyEvent.action == KeyEvent.ACTION_DOWN) scope.launch { scroll.scrollBy(if (code == KeyEvent.KEYCODE_DPAD_DOWN) step else -step) }
            true
        } else false
    }, title = { Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(scroll).testTag("full-game-details"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            val p = Console.palette
            Text(gameFacts(entry, model).joinToString("  ·  "), style = Console.type.caption, color = p.secondary)
            if (entry.remote?.screenshot?.isNotBlank() == true) GameArtwork(entry, model, Modifier.fillMaxWidth().aspectRatio(1.5f), screenshot = true)
            entry.remote?.summary?.takeIf { it.isNotBlank() }?.let { Text(it, style = Console.type.body, color = p.foreground) }
            if (entry.remote != null && !entry.remote.canDownload && entry.local == null) Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ConsoleIcon(ConsoleIcons.Info, p.muted, 16.dp)
                Text("Browsing only: downloads need a supported ROM or disc format and a checksum for every file. Scan with hashes in RomM to add missing ones.", style = Console.type.caption, color = p.muted)
            }
        }
    }, confirmButton = { DialogButton(onClick = dismiss) { Text("Close") } })
}
