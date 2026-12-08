@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.ExternalApps

@Composable
internal fun GbaLibraryPane(modifier: Modifier = Modifier, model: GbaViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    var setup by rememberSaveable { mutableStateOf(false) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var linkError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val entryFocus = remember { FocusRequester() }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) model.chooseFolder(uri)
    }
    LaunchedEffect(model) {
        model.refresh()
        withFrameNanos { }
        runCatching { entryFocus.requestFocus() }
    }
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) model.refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.games, state.busy) {
        if (!state.busy && state.games.none { it.documentId == selected }) selected = state.games.firstOrNull()?.documentId
    }
    BackHandler(enabled = setup) { setup = false }
    fun chooseFolder() {
        val initial = android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:ROMs/GBA")
        runCatching { folderPicker.launch(initial) }.onFailure { linkError = "Android could not open the folder picker." }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text("Game Boy Advance", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(if (setup) "One-time emulator setup" else "${state.games.size} ${if (state.games.size == 1) "game" else "games"} / local play", color = Muted, fontSize = 11.sp)
            }
            if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), color = Lime, strokeWidth = 2.dp)
            HubButton(if (setup) "Library" else "GBA setup", { setup = !setup }, Modifier.focusRequester(entryFocus).testTag("gba-setup"))
            HubButton("Refresh", model::refresh, enabled = !state.busy)
        }
        val error = state.error ?: linkError
        if (error != null) Text(error, color = Coral, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("gba-error"))
        if (setup) {
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(6.dp)) {
                item {
                    Text("1  Install RetroArch", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Use the official Android 64-bit stable download. Open RetroArch once and allow it to read your game files.", color = Muted, fontSize = 13.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        HubButton("Get RetroArch", {
                            runCatching { ExternalApps(context).openUrl("https://www.retroarch.com/?page=platforms") }
                                .onFailure { linkError = "No browser is available. Visit retroarch.com on your phone." }
                        })
                        HubButton("Open RetroArch", model::openEmulator, enabled = state.emulatorPackage != null && !state.busy)
                    }
                    Text(if (state.emulators.isEmpty()) "RetroArch not detected. Install it, then return here." else "RetroArch detected. Core installation must be checked inside RetroArch.", color = Muted, fontSize = 12.sp)
                }
                if (state.emulators.size > 1) item {
                    Text("Choose your RetroArch installation", fontSize = 14.sp)
                    state.emulators.forEach { emulator ->
                        HubButton(emulator.packageName, { model.chooseEmulator(emulator.packageName) }, selected = emulator.packageName == state.emulatorPackage)
                    }
                }
                item {
                    Text("2  Download the mGBA core", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("In RetroArch: Main Menu > Online Updater > Core Downloader > Nintendo - Game Boy Advance (mGBA). Keep the default core directory.", color = Muted, fontSize = 13.sp)
                    state.emulators.firstOrNull { it.packageName == state.emulatorPackage }?.let {
                        Text("Expected core: ${it.corePath}", color = Muted, fontSize = 11.sp)
                    }
                }
                item {
                    Text("3  Choose your GBA folder", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Create ROMs/GBA in internal storage. Put extracted .gba files directly inside it, then select that folder here. ZIP files, subfolders and SD cards are not supported yet.", color = Muted, fontSize = 13.sp)
                    HubButton("Choose GBA folder", ::chooseFolder, enabled = !state.busy)
                    Text(state.folder?.let { "Selected: Internal storage/$it" } ?: "No folder selected", color = Muted, fontSize = 12.sp)
                }
                item {
                    Text("4  Test play and saving", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Open one game directly in RetroArch first. Then return to this library and choose its tile. Use RetroArch's menu to Close Content and Quit RetroArch when finished. On POCO you can use touchscreen controls; configure your gamepad inside RetroArch when connected.", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("Saves stay in RetroArch. PocketHub does not upload, restore or delete them. Cloud saves and server downloads are planned for later.", color = Muted, fontSize = 12.sp)
                    HubButton("Back to GBA library", { setup = false })
                }
            }
        } else if (state.games.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (state.busy) "Reading your GBA folder..." else "Add your GBA library", fontSize = 25.sp)
                Text("Local games. RetroArch + mGBA. Ready for offline play after setup.", color = Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubButton("Choose GBA folder", ::chooseFolder, enabled = !state.busy)
                    HubButton("Setup steps", { setup = true })
                }
                if (state.folder != null) Text("No non-empty .gba files found directly in Internal storage/${state.folder}.", color = Muted, fontSize = 12.sp)
            }
        } else {
            LazyVerticalGrid(columns = GridCells.Adaptive(175.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
                contentPadding = PaddingValues(6.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
                items(state.games, key = { it.documentId }) { game ->
                    TileFocus(selected == game.documentId, { selected = game.documentId }, Modifier.height(148.dp).testTag("gba:${game.documentId}")) { base, focused ->
                        Column(base.clip(RoundedCornerShape(20.dp)).background(Panel)
                            .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Muted.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                            .combinedClickable(enabled = !state.busy, onClick = { selected = game.documentId; model.play(game) }).padding(16.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text("GBA", color = Lime, fontSize = 24.sp, fontWeight = FontWeight.Black)
                                Spacer(Modifier.weight(1f)); Text("LOCAL", color = Muted, fontSize = 9.sp)
                            }
                            Text(game.title, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Play with mGBA", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
            }
            Text("Saves: local in RetroArch / Use GBA setup if a game cannot open.", color = Muted, fontSize = 11.sp)
        }
    }
}
