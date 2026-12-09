@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import android.graphics.BitmapFactory
import android.view.KeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.ExternalApps
import com.pockethub.launcher.platform.GameEntry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

@Composable
internal fun ServerGameLibrary(model: GbaViewModel, entries: List<GameEntry>, selected: String?, browsing: Boolean,
    select: (String) -> Unit, onSettings: () -> Unit, modifier: Modifier = Modifier,
    listState: LazyListState = rememberLazyListState(), onModalChanged: (Boolean) -> Unit = {}, focusRequest: Int = 0) {
    val state by model.state.collectAsStateWithLifecycle()
    val transfer by model.transfer.collectAsStateWithLifecycle()
    var actions by remember { mutableStateOf<String?>(null) }
    var remove by remember { mutableStateOf(false) }
    var details by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(entries) { if (entries.none { it.key == actions }) actions = null; if (entries.none { it.key == details }) details = null }
    val positions = remember(entries) { entries.withIndex().associate { it.value.key to it.index } }
    val current = selected?.let { positions[it] }?.let(entries::get) ?: entries.first()
    SideEffect { onModalChanged(actions != null || details != null || remove) }
    DisposableEffect(Unit) { onDispose { onModalChanged(false) } }
    LaunchedEffect(positions, selected, browsing, actions, details) {
        // Let the restored viewport measure before deciding a selection is offscreen.
        withFrameNanos { }
        if (browsing && actions == null && details == null) selected?.let(positions::get)?.let { index ->
            if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) listState.scrollToItem(index)
        }
    }
    fun activate(entry: GameEntry) {
        if (state.busy) return
        if (entry.local == null && entry.remote?.canDownload != true) actions = entry.key
        else if (model.core(entry.platformSlug).isBlank()) onSettings()
        else if (entry.local != null) model.play(entry.local)
        else if (state.folder == null || state.legacyFolder) onSettings()
        else model.download(entry, true)
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            LazyColumn(Modifier.weight(0.32f).fillMaxHeight().testTag("game-rail"), state = listState,
                verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(4.dp)) {
                items(entries, key = { it.key }) { entry ->
                    val tag = entry.local?.let { "${it.platformSlug}:${it.documentId}" } ?: entry.key
                    TileFocus(browsing && selected == entry.key && actions == null && details == null, { select(entry.key) },
                        Modifier.fillMaxWidth().height(86.dp).testTag(tag), restoreGeneration = focusRequest) { base, focused ->
                        Row(base.clip(RoundedCornerShape(16.dp)).background(Panel.copy(alpha = if (focused) 1f else 0.65f))
                            .focusRing(focused, RoundedCornerShape(16.dp), idle = Muted.copy(alpha = 0.12f))
                            .onPreviewKeyEvent { key ->
                                when (key.nativeKeyEvent.keyCode) {
                                    KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_MENU -> { if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) actions = entry.key; true }
                                    KeyEvent.KEYCODE_BUTTON_X -> { if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP && !state.busy) model.favorite(entry); true }
                                    else -> false
                                }
                            }.combinedClickable(onClick = { select(entry.key); activate(entry) }, onLongClick = { select(entry.key); actions = entry.key })
                            .padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            GameArtwork(entry, model, Modifier.width(44.dp).fillMaxHeight())
                            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                                Text(entry.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, lineHeight = 17.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (entry.favorite) Text("\u2605", color = Lime, fontSize = 11.sp, modifier = Modifier.semantics { contentDescription = "Favorite" })
                                    Text(if (entry.local != null) "On device" else "On server", color = if (entry.local != null) Second else Muted, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
            GameDetailsPanel(current, model,
                if (current.local == null && current.remote?.canDownload != true) "Details" else if (model.core(current.platformSlug).isBlank()) "Set emulator" else if (current.local != null) "Play" else "Download & play",
                state.busy, { activate(current) }, { actions = current.key }, Modifier.weight(0.68f).fillMaxHeight())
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
            HubButton("Game details", { details = entry.key; actions = null })
            HubButton(if (entry.favorite) "Unfavorite" else "Favorite", { model.favorite(entry) }, enabled = !state.busy)
            if (entry.local == null && entry.remote != null) HubButton("Download only", { actions = null; model.download(entry, false) },
                enabled = !state.busy && entry.remote.canDownload && state.folder != null && !state.legacyFolder)
            if (entry.owned) HubButton("Remove download", { remove = true }, enabled = !state.busy)
            HubButton("Emulation settings", { actions = null; onSettings() })
        }
    }, confirmButton = { DialogButton(onClick = { actions = null }) { Text("Close") } })
    entries.firstOrNull { it.key == details }?.let { FullGameDetails(it, model) { details = null } }
    if (entry != null && remove) {
        val cancelFocus = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { remove = false }, initialFocus = cancelFocus, focusConfirm = false,
            title = { Text("Remove downloaded ROM?") }, text = { Text("Close this game in RetroArch first. Remove PocketHub's local ROM copy? RetroArch saves and the server original are kept.") },
            confirmButton = { DialogButton(onClick = { model.remove(entry); remove = false; actions = null }) { Text("Remove ROM") } },
            dismissButton = { DialogButton(onClick = { remove = false }, modifier = Modifier.focusRequester(cancelFocus)) { Text("Keep game") } })
    }
}

@Composable
internal fun GameArtwork(entry: GameEntry, model: GbaViewModel, modifier: Modifier, screenshot: Boolean = false, scale: ContentScale = ContentScale.Fit) {
    // Only the online flag matters here; every cover watching the whole server state recomposed on each sync.
    val onlineFlow = remember(model) { model.server.map { it.online }.distinctUntilChanged() }
    val initiallyOnline = remember(model) { model.server.value.online }
    val online by onlineFlow.collectAsStateWithLifecycle(initiallyOnline)
    val path = if (screenshot) entry.remote?.screenshot else entry.remote?.cover
    var bitmap by remember(path, entry.key) { mutableStateOf<ImageBitmap?>(null) }
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(path, entry.key, online, lifecycle) {
        lifecycle.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.STARTED) {
            try {
                val remote = entry.remote ?: return@repeatOnLifecycle
                if (screenshot) kotlinx.coroutines.delay(80)
                val file = model.cover(remote, screenshot) ?: return@repeatOnLifecycle
                bitmap = model.artworkMemory.load(file, if (screenshot) 768 else 256)
                kotlinx.coroutines.awaitCancellation()
            } catch (e: Exception) { if (e is CancellationException) throw e }
            finally { bitmap = null }
        }
    }
    val image = bitmap
    if (image != null) FadeInImage(image, if (screenshot) "Game screenshot" else "Game cover", modifier.clip(RoundedCornerShape(12.dp)).background(Panel), scale)
    else Box(modifier.clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(listOf(Lime.copy(alpha = 0.18f), Panel))), contentAlignment = Alignment.Center) {
        if (!screenshot) ConsoleArtwork(entry.platformSlug, Modifier.fillMaxSize().padding(4.dp))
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
            }, confirmButton = { DialogButton(onClick = { model.connect(address, credential); editing = false }, enabled = credential.isNotBlank() && !state.busy) { Text("Connect & sync") } },
            dismissButton = { DialogButton(onClick = { editing = false }) { Text("Cancel") } })
    }
}


