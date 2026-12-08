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
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.GameEntry
import kotlinx.coroutines.launch

@Composable
internal fun GameDetailsPanel(entry: GameEntry, model: GbaViewModel, primary: String, busy: Boolean, play: () -> Unit, more: () -> Unit, modifier: Modifier) {
    val facts = gameFacts(entry)
    BoxWithConstraints(modifier.clip(RoundedCornerShape(22.dp)).background(Panel.copy(alpha = 0.72f)).padding(12.dp).testTag("game-preview")) {
        val heroHeight = (maxHeight * 0.46f).coerceIn(88.dp, 180.dp)
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(9.dp)) {
            if (entry.remote?.screenshot?.isNotBlank() == true) Box(Modifier.fillMaxWidth().height(heroHeight).clip(RoundedCornerShape(14.dp))) {
                GameArtwork(entry, model, Modifier.fillMaxSize(), screenshot = true, scale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.85f)), startY = 12f)))
                Text(entry.title, color = Color.White, fontSize = 20.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.align(Alignment.BottomStart).padding(10.dp))
            } else Text(entry.title, fontSize = 22.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis)
            if (facts.isNotBlank()) Text(facts, color = Lime, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                entry.remote?.summary?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, fontSize = 13.sp, lineHeight = 18.sp) }
                if (entry.remote != null && !entry.remote.canDownload && entry.local == null)
                    Text("Browsing only: download needs a supported single-file ROM or GBA ZIP, checksum and size up to 512 MB.", color = Muted, fontSize = 11.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubButton(primary, play, Modifier.weight(1f).testTag("game-primary"), enabled = !busy)
                HubButton("More", more, Modifier.testTag("game-actions"))
            }
        }
    }
}

@Composable
private fun gameFacts(entry: GameEntry): String {
    val context = LocalContext.current
    val size = (entry.local?.size ?: entry.remote?.size ?: 0).takeIf { it > 0 }?.let { android.text.format.Formatter.formatShortFileSize(context, it) }
    return listOfNotNull(entry.platformSlug.uppercase(), entry.remote?.year?.takeIf { it.isNotBlank() }, entry.remote?.genres?.takeIf { it.isNotBlank() }, size).joinToString("  /  ")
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
            Text(gameFacts(entry), color = Lime, fontSize = 12.sp)
            if (entry.remote?.screenshot?.isNotBlank() == true) GameArtwork(entry, model, Modifier.fillMaxWidth().aspectRatio(1.5f), screenshot = true)
            entry.remote?.summary?.takeIf { it.isNotBlank() }?.let { Text(it, color = Cream, fontSize = 14.sp, lineHeight = 20.sp) }
        }
    }, confirmButton = { TextButton(onClick = dismiss) { Text("Close") } })
}
