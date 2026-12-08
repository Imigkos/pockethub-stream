@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.ExternalApps
import com.pockethub.launcher.platform.GameEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun ServerGameLibrary(model: GbaViewModel, entries: List<GameEntry>, selected: String?, browsing: Boolean,
    select: (String) -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier) {
    val state by model.state.collectAsStateWithLifecycle()
    val transfer by model.transfer.collectAsStateWithLifecycle()
    var actions by remember { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf(false) }
    val current = entries.firstOrNull { it.key == selected } ?: entries.first()
    fun activate(entry: GameEntry) {
        if (state.busy) return
        if (model.core(entry.platformSlug).isBlank()) onSettings()
        else if (entry.local != null) model.play(entry.local)
        else if (entry.remote?.canDownload != true) actions = entry.key
        else if (state.folder == null || state.legacyFolder) onSettings()
        else model.download(entry, true)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            LazyRow(Modifier.weight(0.54f).fillMaxHeight().testTag("game-rail"), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(4.dp)) {
                items(entries, key = { it.key }) { entry ->
                    val tag = entry.local?.let { "${it.platformSlug}:${it.documentId}" } ?: entry.key
                    TileFocus(browsing && selected == entry.key && actions == null, { select(entry.key) }, Modifier.width(148.dp).fillMaxHeight().testTag(tag)) { base, focused ->
                        Column(base.clip(RoundedCornerShape(18.dp)).background(Panel)
                            .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Muted.copy(alpha = 0.14f), RoundedCornerShape(18.dp))
                            .onPreviewKeyEvent { key ->
                                when (key.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_MENU -> { if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) actions = entry.key; true }
                                    KeyEvent.KEYCODE_BUTTON_X -> { if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP && !state.busy) model.favorite(entry); true }
                                    else -> false
                                }
                            }.combinedClickable(onClick = { select(entry.key); activate(entry) }, onLongClick = { select(entry.key); actions = entry.key }).padding(8.dp)) {
                            Box(Modifier.weight(1f).fillMaxWidth()) {
                                GameArtwork(entry, model, Modifier.fillMaxSize())
                                if (entry.favorite) Text("\u2605", color = Lime, fontSize = 18.sp, modifier = Modifier.align(Alignment.TopEnd).background(Panel, RoundedCornerShape(8.dp)).padding(4.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(entry.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.height(34.dp))
                            Text(if (entry.local != null) "On device" else "On server", color = Muted, fontSize = 10.sp, lineHeight = 13.sp)
                        }
                    }
                }
            }
            BoxWithConstraints(Modifier.weight(0.46f).fillMaxHeight().testTag("game-preview")) {
                val previewHeight = (maxHeight * 0.35f).coerceAtMost(138.dp)
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    if (current.remote?.screenshot?.isNotBlank() == true) GameArtwork(current, model,
                        Modifier.fillMaxWidth().height(previewHeight), screenshot = true)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Text(current.title, fontSize = 22.sp, lineHeight = 25.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        val subtitle = listOfNotNull(current.remote?.year?.takeIf { it.isNotBlank() }, current.remote?.genres?.takeIf { it.isNotBlank() }).joinToString("  /  ")
                        if (subtitle.isNotBlank()) Text(subtitle, color = Lime, fontSize = 11.sp)
                        current.remote?.summary?.takeIf { it.isNotBlank() }?.let { Text(it, color = Muted, fontSize = 12.sp, lineHeight = 17.sp) }
                        if (current.remote != null && !current.remote.canDownload && current.local == null)
                            Text("Browsing only: downloads need one supported ROM (or one-game GBA ZIP), a checksum and a size up to 512 MB.", color = Muted, fontSize = 11.sp)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HubButton(if (model.core(current.platformSlug).isBlank()) "Set emulator" else if (current.local != null) "Play" else if (current.remote?.canDownload == true) "Download & play" else "Details",
                            { activate(current) }, Modifier.weight(1f).testTag("game-primary"), enabled = !state.busy)
                        HubButton("More", { actions = current.key }, Modifier.testTag("game-actions"))
                    }
                }
            }
        }
        if (transfer.key.isNotBlank()) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("${transfer.phase} ${transfer.bytes * 100 / transfer.total.coerceAtLeast(1)}%", color = Lime, fontSize = 11.sp)
                LinearProgressIndicator(progress = { transfer.bytes.toFloat() / transfer.total.coerceAtLeast(1) }, modifier = Modifier.weight(1f), color = Lime)
                HubButton("Cancel", model::cancelDownload, enabled = transfer.phase == "Downloading")
            }
        }
    }
    val entry = entries.firstOrNull { it.key == actions }
    if (entry != null && !remove) ConsoleAlertDialog(onDismissRequest = { actions = null }, title = { Text(entry.title, maxLines = 2) }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            HubButton(if (entry.favorite) "Unfavorite" else "Favorite", { model.favorite(entry) }, enabled = !state.busy)
            if (entry.local == null && entry.remote != null) HubButton("Download only", { actions = null; model.download(entry, false) },
                enabled = !state.busy && entry.remote.canDownload && state.folder != null && !state.legacyFolder)
            if (entry.owned) HubButton("Remove download", { remove = true }, enabled = !state.busy)
            HubButton("Emulation settings", { actions = null; onSettings() })
        }
    }, confirmButton = { TextButton(onClick = { actions = null }) { Text("Close") } })
    if (entry != null && remove) {
        val cancelFocus = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { remove = false }, initialFocus = cancelFocus, focusConfirm = false,
            title = { Text("Remove downloaded ROM?") }, text = { Text("Close this game in RetroArch first. Remove PocketHub's local ROM copy? RetroArch saves and the server original are kept.") },
            confirmButton = { TextButton(onClick = { model.remove(entry); remove = false; actions = null }) { Text("Remove ROM") } },
            dismissButton = { TextButton(onClick = { remove = false }, modifier = Modifier.focusRequester(cancelFocus)) { Text("Keep game") } })
    }
}

@Composable
private fun GameArtwork(entry: GameEntry, model: GbaViewModel, modifier: Modifier, screenshot: Boolean = false) {
    val server by model.server.collectAsStateWithLifecycle()
    val path = if (screenshot) entry.remote?.screenshot else entry.remote?.cover
    var bitmap by remember(path, entry.key) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path, entry.key, server.online) {
        val remote = entry.remote ?: return@LaunchedEffect
        try {
            val file = model.cover(remote, screenshot) ?: return@LaunchedEffect
            bitmap = withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 16_000_000) null
                else {
                    val options = BitmapFactory.Options().apply { inSampleSize = 1; while (bounds.outWidth / inSampleSize > 768 || bounds.outHeight / inSampleSize > 768) inSampleSize *= 2 }
                    BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
                }
            }
        } catch (e: Exception) { if (e is CancellationException) throw e }
    }
    val image = bitmap
    if (image != null) Image(image, if (screenshot) "Game screenshot" else "Game cover", modifier.clip(RoundedCornerShape(12.dp)).background(Panel), contentScale = ContentScale.Fit)
    else Box(modifier.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Lime.copy(alpha = 0.18f), Panel))), contentAlignment = Alignment.Center) {
        Text(entry.platformSlug.uppercase(), color = Lime.copy(alpha = 0.7f), fontSize = 25.sp, fontWeight = FontWeight.Black)
    }
}

@Composable
internal fun RommSetup(model: GbaViewModel) {
    val server by model.server.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("SERVER LIBRARY", color = Lime, fontSize = 12.sp)
        Text("RomM supplies consoles, artwork and game details. Downloads run locally; saves stay in RetroArch.", color = Muted, fontSize = 13.sp)
        SettingsAction("RomM connection", server.address.ifBlank { "Not connected / pair or enter a read token" }, { editing = true })
        if (server.address.isNotBlank()) {
            Text(server.note, color = Muted, fontSize = 12.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubButton("Sync server", model::syncServer, enabled = !state.busy)
                HubButton("Open RomM", { runCatching { ExternalApps(context).openUrl(server.address) } })
                HubButton("Disconnect", model::disconnectServer, enabled = !state.busy)
            }
        }
        Text("${android.text.format.Formatter.formatShortFileSize(context, server.freeBytes)} free on device. Remove a PocketHub download from its game details; saves are separate.", color = Muted, fontSize = 12.sp)
    }
    if (editing) {
        var address by remember { mutableStateOf(server.address.ifBlank { "http://100.96.25.125:8093" }) }
        var credential by remember { mutableStateOf("") }
        val focus = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { editing = false }, focusConfirm = false, initialFocus = focus,
            title = { Text("Connect RomM") }, text = {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("In RomM, create a PocketHub client token with platforms.read and roms.read. Enter its pairing code or rmm_ token here. This is separate from the APK updater token.", color = Muted, fontSize = 12.sp)
                    OutlinedTextField(address, { address = it.take(300) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, label = { Text("RomM server URL") })
                    OutlinedTextField(credential, { credential = it.take(128) }, Modifier.fillMaxWidth(), singleLine = true, visualTransformation = PasswordVisualTransformation(), label = { Text("Pairing code or client API token") })
                }
            }, confirmButton = { TextButton(onClick = { model.connect(address, credential); editing = false }, enabled = credential.isNotBlank() && !state.busy) { Text("Connect & sync") } },
            dismissButton = { TextButton(onClick = { editing = false }) { Text("Cancel") } })
    }
}


