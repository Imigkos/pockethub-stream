@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.ExternalApps
import com.pockethub.launcher.platform.GameEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
internal fun RommSetup(model: GbaViewModel) {
    val server by model.server.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var editing by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("SERVER LIBRARY", color = Lime, fontSize = 12.sp)
        Text("Connect RomM on hserver for covers, descriptions and verified GBA downloads. ROMs run locally after download. Saves remain in RetroArch.", color = Muted, fontSize = 13.sp)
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

@Composable
internal fun ServerGameLibrary(model: GbaViewModel, selected: String?, select: (String?) -> Unit, modifier: Modifier = Modifier) {
    val server by model.server.collectAsStateWithLifecycle()
    val state by model.state.collectAsStateWithLifecycle()
    val transfer by model.transfer.collectAsStateWithLifecycle()
    var filter by rememberSaveable { mutableStateOf("All") }
    var details by rememberSaveable { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val entries = server.entries.filter { when (filter) { "On device" -> it.local != null; "Server" -> it.remote != null; "Favorites" -> it.favorite; else -> true } }
    LaunchedEffect(entries, selected) { if (entries.isNotEmpty() && (selected == null || entries.none { it.key == selected || it.local?.documentId == selected })) select(entries.first().local?.documentId ?: entries.first().key) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            listOf("All", "On device", "Server", "Favorites").forEach { label -> HubButton(label, { filter = label }, selected = filter == label) }
            Spacer(Modifier.weight(1f))
            if (server.address.isNotBlank()) HubButton("Sync", model::syncServer, enabled = !state.busy)
        }
        if (transfer.key.isNotBlank()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("${transfer.phase} / ${transfer.bytes * 100 / transfer.total.coerceAtLeast(1)}%", color = Lime, fontSize = 12.sp, modifier = Modifier.weight(1f))
                HubButton("Cancel download", model::cancelDownload, enabled = transfer.phase == "Downloading")
            }
            LinearProgressIndicator(progress = { transfer.bytes.toFloat() / transfer.total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth(), color = Lime)
        }
        if (entries.isEmpty()) Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { Text("No games in this view", color = Muted) }
        else LazyVerticalGrid(columns = GridCells.Adaptive(175.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(6.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(entries, key = { it.key }) { entry ->
                val local = entry.local
                val tag = local?.let { "gba:${it.documentId}" } ?: entry.key
                TileFocus(selected == entry.key || (local != null && selected == local.documentId), { select(local?.documentId ?: entry.key) }, Modifier.height(160.dp).testTag(tag)) { base, focused ->
                    Row(base.clip(RoundedCornerShape(18.dp)).background(Panel)
                        .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Muted.copy(alpha = 0.25f), RoundedCornerShape(18.dp))
                        .onPreviewKeyEvent { key ->
                            when (key.nativeKeyEvent.keyCode) {
                                KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_MENU -> { if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) details = entry.key; true }
                                KeyEvent.KEYCODE_BUTTON_X -> { if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP && !state.busy) model.favorite(entry); true }
                                else -> false
                            }
                        }.combinedClickable(onClick = { if (local != null) { if (!state.busy) model.play(local) } else details = entry.key }, onLongClick = { details = entry.key }).padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (entry.remote?.cover?.isNotBlank() == true) GameCover(entry, model, Modifier.width(64.dp).fillMaxHeight())
                        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                            Text(if (entry.favorite) "GBA / FAVORITE" else "GBA", color = Lime, fontSize = 12.sp)
                            Text(entry.title, fontSize = 15.sp, maxLines = 3, lineHeight = 18.sp, overflow = TextOverflow.Ellipsis)
                            Text(if (transfer.key == entry.key) "Downloading" else if (local != null) "On device" else "On server", color = Muted, fontSize = 11.sp)
                        }
                    }
                }
            }
        }
        Text("A  Play / Download     Select or hold  Details     X  Favorite", color = Muted, fontSize = 10.sp)
    }
    val entry = server.entries.firstOrNull { it.key == details }
    if (entry != null && !remove) ConsoleAlertDialog(onDismissRequest = { details = null }, title = { Text(entry.title, maxLines = 2, overflow = TextOverflow.Ellipsis) }, text = {
        Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            state.error?.let { Text(it, color = Coral, fontSize = 12.sp) }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                GameCover(entry, model, Modifier.size(82.dp, 115.dp))
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Game Boy Advance / ${if (entry.local != null) "On device" else "On server"}", color = Lime, fontSize = 12.sp)
                    Text(android.text.format.Formatter.formatShortFileSize(context, entry.remote?.size ?: entry.local?.size ?: 0), color = Muted, fontSize = 12.sp)
                    if (entry.remote?.genres?.isNotBlank() == true) Text(entry.remote.genres, color = Muted, fontSize = 12.sp)
                    Text("${android.text.format.Formatter.formatShortFileSize(context, server.freeBytes)} free", color = Muted, fontSize = 11.sp)
                }
            }
            Text(entry.remote?.summary?.ifBlank { "No description yet. Match the game and scan metadata in RomM." } ?: "Local GBA ROM. Connect RomM for game metadata and artwork.", color = Muted, fontSize = 13.sp)
            if (entry.remote != null && !entry.remote.canDownload) Text("Run a RomM scan with hash calculation to enable verified downloads.", color = Coral, fontSize = 12.sp)
            if (transfer.key == entry.key) Text("${transfer.phase}: ${transfer.bytes * 100 / transfer.total.coerceAtLeast(1)}%", color = Lime, fontSize = 13.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                HubButton(if (entry.favorite) "Unfavorite" else "Favorite", { model.favorite(entry) }, enabled = !state.busy)
                HubButton("Emulator settings", model::openEmulator, enabled = !state.busy && state.emulatorPackage != null)
            }
            if (entry.owned) HubButton("Remove download", { remove = true }, enabled = !state.busy)
            if (entry.local == null && entry.remote != null) HubButton("Download only", { model.download(entry, false) },
                enabled = !state.busy && entry.remote.canDownload && state.folder != null && !state.legacyFolder)
            if (entry.local == null && (state.folder == null || state.legacyFolder)) Text("Choose your main ROM folder in Library setup before downloading.", color = Coral, fontSize = 12.sp)
            if (transfer.key == entry.key) HubButton("Cancel download", model::cancelDownload, enabled = transfer.phase == "Downloading")
        }
    }, confirmButton = {
        TextButton(onClick = { if (entry.local != null) model.play(entry.local) else model.download(entry, true) },
            enabled = !state.busy && (entry.local != null || (entry.remote?.canDownload == true && state.folder != null && !state.legacyFolder))) { Text(if (entry.local != null) "Play" else "Download & play") }
    }, dismissButton = { TextButton(onClick = { details = null }) { Text("Close") } })
    if (entry != null && remove) {
        val cancelFocus = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { remove = false }, initialFocus = cancelFocus, focusConfirm = false,
            title = { Text("Remove downloaded ROM?") }, text = { Text("Close this game in RetroArch first. Remove only PocketHub's local ROM copy? RetroArch saves, artwork and the server original are kept.") },
            confirmButton = { TextButton(onClick = { model.remove(entry); remove = false }) { Text("Remove ROM") } },
            dismissButton = { TextButton(onClick = { remove = false }, modifier = Modifier.focusRequester(cancelFocus)) { Text("Keep game") } })
    }
}

@Composable
private fun GameCover(entry: GameEntry, model: GbaViewModel, modifier: Modifier) {
    var bitmap by remember(entry.remote?.cover, entry.remote?.key) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(entry.remote?.cover, entry.remote?.key) {
        val remote = entry.remote ?: return@LaunchedEffect
        try {
            val file = model.cover(remote) ?: return@LaunchedEffect
            bitmap = withContext(Dispatchers.IO) {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeFile(file.path, bounds)
                if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 16_000_000) null
                else {
                    val options = BitmapFactory.Options().apply { inSampleSize = 1; while (bounds.outWidth / inSampleSize > 512 || bounds.outHeight / inSampleSize > 512) inSampleSize *= 2 }
                    BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
                }
            }
        } catch (e: Exception) { if (e is CancellationException) throw e }
    }
    val image = bitmap
    if (image != null) Image(image, null, modifier.clip(RoundedCornerShape(10.dp)), contentScale = ContentScale.Fit)
    else Box(modifier.background(Panel, RoundedCornerShape(10.dp)), contentAlignment = Alignment.Center) { Text("GBA", color = Lime, fontSize = 17.sp) }
}
