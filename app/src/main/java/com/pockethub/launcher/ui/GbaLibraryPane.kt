@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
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
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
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
import com.pockethub.launcher.platform.GbaGame
import com.pockethub.launcher.platform.GbaLibraryState

@Composable
internal fun EmulationLibraryPane(modifier: Modifier = Modifier, model: GbaViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    var setup by rememberSaveable { mutableStateOf(false) }
    var showGames by rememberSaveable { mutableStateOf(false) }
    var overviewSelected by rememberSaveable { mutableStateOf<String?>(null) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var linkError by remember { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val inputMode = LocalInputModeManager.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val entryFocus = remember { FocusRequester() }
    val folderFocus = remember { FocusRequester() }
    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) model.chooseFolder(uri)
    }
    LaunchedEffect(model) {
        model.refresh()
        inputMode.requestInputMode(InputMode.Keyboard)
        withFrameNanos { }
        runCatching { entryFocus.requestFocus() }
    }
    DisposableEffect(lifecycle, model) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME) model.refresh() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(state.games, state.recent, state.busy) {
        if (!state.busy) {
            if (state.games.none { it.documentId == selected }) selected = state.games.firstOrNull()?.documentId
            if (state.folder != null && (overviewSelected == null || (overviewSelected!!.startsWith("recent:") && state.recent.none { "recent:${it.documentId}" == overviewSelected }))) overviewSelected = "console:gba"
        }
    }
    BackHandler(enabled = setup || showGames) { if (setup) setup = false else showGames = false }
    LaunchedEffect(setup, showGames, state.busy) {
        if (!state.busy && (setup || (showGames && state.games.isEmpty()))) {
            inputMode.requestInputMode(InputMode.Keyboard)
            withFrameNanos { }
            if (setup) runCatching { entryFocus.requestFocus() }
            else if (showGames && state.games.isEmpty()) runCatching { folderFocus.requestFocus() }
        }
    }
    fun chooseFolder() {
        val initial = android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:ROMs")
        runCatching { folderPicker.launch(initial) }.onFailure { linkError = "Android could not open the folder picker." }
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(Modifier.weight(1f)) {
                Text(if (setup) "Emulation setup" else if (showGames) "Game Boy Advance" else "Emulation", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                Text(if (setup) "One main folder / console subfolders" else if (!showGames) "Your consoles and recently played games" else "${state.games.size} ${if (state.games.size == 1) "game" else "games"} / local play", color = Muted, fontSize = 11.sp)
            }
            if (state.busy) CircularProgressIndicator(Modifier.size(20.dp), color = Lime, strokeWidth = 2.dp)
            if (showGames && !setup) HubButton("Consoles", { showGames = false })
            HubButton(if (setup) "Back to library" else "Library setup", { setup = !setup }, Modifier.focusRequester(entryFocus).testTag("emulation-setup"))
            if (!setup && !showGames && state.recent.isNotEmpty()) HubButton("Clear recent", model::clearRecent)
            HubButton("Refresh", model::refresh, enabled = !state.busy)
        }
        val error = state.error ?: linkError
        if (error != null) Text(error, color = Coral, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("gba-error"))
        if (state.legacyFolder && !setup) Text("Choose the main ROMs folder in Library setup to switch from your previous GBA folder.", color = Muted, fontSize = 12.sp)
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
                    Text("3  Choose your main ROM folder", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Choose ROMs in internal storage once. PocketHub creates GBA inside it. Put extracted .gba files in that console folder, then refresh. ZIP files, nested game folders and SD cards are not supported yet.", color = Muted, fontSize = 13.sp)
                    HubButton("Choose main folder", ::chooseFolder, Modifier.focusRequester(folderFocus), enabled = !state.busy)
                    Text(state.folder?.let { "${if (state.legacyFolder) "Previous GBA folder" else "Main folder"}: Internal storage/$it" } ?: "No main folder selected", color = Muted, fontSize = 12.sp)
                }
                item {
                    Text("4  Test play and saving", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                    Text("Open one game directly in RetroArch first. Then return to this library and choose its tile. Use RetroArch's menu to Close Content and Quit RetroArch when finished. On POCO you can use touchscreen controls; configure your gamepad inside RetroArch when connected.", color = Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("Saves stay in RetroArch. PocketHub creates console folders but never moves or deletes ROMs or saves. Recently played records launches through PocketHub; cloud saves and server downloads come later.", color = Muted, fontSize = 12.sp)
                    HubButton("Done", { setup = false })
                }
            }
        } else if (!showGames) {
            EmulationOverview(state, overviewSelected, { overviewSelected = it }, { showGames = true }, ::chooseFolder, model::play, Modifier.weight(1f).fillMaxWidth())
        } else if (state.games.isEmpty()) {
            Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (state.busy) "Reading GBA games..." else "No GBA games yet", fontSize = 25.sp)
                Text("Choose the main ROM folder once, then add games to its GBA subfolder.", color = Muted, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubButton("Choose main folder", ::chooseFolder, Modifier.focusRequester(folderFocus), enabled = !state.busy)
                    HubButton("Setup steps", { setup = true })
                }
                if (state.folder != null) Text("Add .gba files to Internal storage/${state.gameFolder ?: "${state.folder}/GBA"}, then refresh.", color = Muted, fontSize = 12.sp)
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
            Text("Saves: local in RetroArch / B returns to consoles", color = Muted, fontSize = 11.sp)
        }
    }
}

@Composable
private fun EmulationOverview(state: GbaLibraryState, selected: String?, select: (String) -> Unit, openConsole: () -> Unit,
    chooseFolder: () -> Unit, play: (GbaGame) -> Unit, modifier: Modifier) {
    LazyColumn(modifier.testTag("emulation-overview"), verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(6.dp)) {
        if (state.folder == null) item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1f)) {
                    Text("One folder for your consoles", fontSize = 17.sp)
                    Text("Choose ROMs once. PocketHub prepares GBA inside it.", color = Muted, fontSize = 12.sp)
                }
                HubButton("Choose main folder", chooseFolder, enabled = !state.busy)
            }
        }
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Recently played", fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.weight(1f))
            }
            if (state.recent.isEmpty()) Text("Games opened through PocketHub appear here.", color = Muted, fontSize = 12.sp)
        }
        if (state.recent.isNotEmpty()) item {
            LazyRow(Modifier.fillMaxWidth().height(100.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(6.dp)) {
                items(state.recent, key = { it.documentId }) { game ->
                    val key = "recent:${game.documentId}"
                    TileFocus(selected == key, { select(key) }, Modifier.width(190.dp).fillMaxHeight().testTag(key)) { base, focused ->
                        Column(base.clip(RoundedCornerShape(20.dp)).background(Panel)
                            .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Muted.copy(alpha = 0.25f), RoundedCornerShape(20.dp))
                            .combinedClickable(enabled = !state.busy, onClick = { select(key); play(game) }).padding(10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                            Text("GBA", color = Lime, fontSize = 18.sp, lineHeight = 20.sp, fontWeight = FontWeight.Black)
                            Text(game.title, fontSize = 14.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text("Play locally", color = Muted, fontSize = 10.sp, lineHeight = 12.sp)
                        }
                    }
                }
            }
        }
        item { Text("Consoles", fontSize = 17.sp, fontWeight = FontWeight.SemiBold) }
        item {
            TileFocus(selected == "console:gba", { select("console:gba") }, Modifier.width(265.dp).height(if (state.recent.isEmpty()) 140.dp else 110.dp).testTag("console:gba")) { base, focused ->
                Column(base.clip(RoundedCornerShape(22.dp)).background(Panel)
                    .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Muted.copy(alpha = 0.25f), RoundedCornerShape(22.dp))
                    .combinedClickable(onClick = { select("console:gba"); openConsole() }).padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Text("GBA", color = Lime, fontSize = 24.sp, lineHeight = 26.sp, fontWeight = FontWeight.Black)
                    Text("Game Boy Advance", fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Medium)
                    Text("${state.games.size} ${if (state.games.size == 1) "game" else "games"} / RetroArch + mGBA", color = Muted, fontSize = 11.sp, lineHeight = 14.sp)
                }
            }
        }
        if (state.recent.isEmpty()) item { Text("More consoles will appear as support is added.", color = Muted, fontSize = 11.sp) }
    }
}
