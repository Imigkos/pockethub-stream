package com.pockethub.launcher.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.FileKind
import com.pockethub.launcher.data.Screenshot
import com.pockethub.launcher.data.StoredFile
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.MediaImages

/*
 * The Android side of Settings > Device > Storage and Screenshots, and of app artwork: permissions, Android's
 * pickers and confirmations, and the view models. The pages themselves are StoragePane and ScreenshotsPane.
 */

/** Emulated games' names by document id, for naming their screenshots. */
@Composable
private fun rememberRomTitles(gba: GbaViewModel): Map<String, String> {
    val state by gba.state.collectAsStateWithLifecycle()
    return remember(state.games, state.recent) { (state.games + state.recent).associate { it.documentId to it.title } }
}

/** Reads again each time the page comes back to the front, such as after Android's photos prompt or a deletion. */
@Composable
internal fun OnResumed(key: Any, block: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val action by rememberUpdatedState(block)
    LaunchedEffect(lifecycle, key) { lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) { action() } }
}

@Composable
internal fun StorageScreen(model: HubViewModel, onBack: () -> Unit, startPresses: Int) {
    val gba: GbaViewModel = viewModel()
    val state by model.storage.collectAsStateWithLifecycle()
    val library by gba.state.collectAsStateWithLifecycle()
    val folder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(model::chooseApkFolder) }
    BackHandler { onBack() }
    val startBaseline = remember { startPresses }
    LaunchedEffect(startPresses) { if (startPresses != startBaseline) onBack() }
    OnResumed(Unit) { model.refreshStorage() }
    LaunchedEffect(Unit) { gba.refresh() }
    val roms = remember(library.games) {
        library.games.map { game ->
            StoredFile(game.documentId, game.fileName, game.title, game.size, FileKind.ROM, ConsoleLibrary.name(game.platformSlug), detail = game.fileName)
        }
    }
    StoragePane(state, roms, library.folder, { model.refreshStorage(); gba.refresh() }, { model.action { folder.launch(null) } },
        play = { file -> library.games.firstOrNull { it.documentId == file.id }?.let(gba::play) },
        install = model::installApk,
        delete = { file ->
            when (file.kind) {
                FileKind.APK -> model.deleteApk(file)
                FileKind.ROM -> library.games.firstOrNull { it.documentId == file.id }?.let { game ->
                    gba.delete(game) { failure -> if (failure != null) model.notify(failure) else { model.inform("Deleted ${game.fileName}"); model.refreshStorage() } }
                }
            }
        },
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), events = model.controllerEvents,
        chrome = { ConsoleClock(); BatteryIndicator() })
}

@Composable
internal fun ScreenshotsScreen(model: HubViewModel, onBack: () -> Unit, startPresses: Int) {
    val gba: GbaViewModel = viewModel()
    val state by model.gallery.collectAsStateWithLifecycle()
    val titles = rememberRomTitles(gba)
    val currentTitles by rememberUpdatedState(titles)
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.refreshGallery(currentTitles) }
    val confirm = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) model.inform("Screenshot deleted")
        model.refreshGallery(currentTitles)
    }
    BackHandler(enabled = true) { onBack() }
    val startBaseline = remember { startPresses }
    LaunchedEffect(startPresses) { if (startPresses != startBaseline) onBack() }
    LaunchedEffect(Unit) { gba.warm() }
    OnResumed(titles) { model.refreshGallery(currentTitles) }
    ScreenshotsPane(state, model::thumbnail, model::picture, { model.refreshGallery(currentTitles) }, { model.action { permission.launch(MediaImages.permission) } },
        delete = { shot -> model.deleteScreenshots(listOf(shot.id), { request -> confirm.launch(IntentSenderRequest.Builder(request).build()) }, currentTitles) },
        modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), events = model.controllerEvents,
        chrome = { ConsoleClock(); BatteryIndicator() })
}

/**
 * App actions > Artwork: pictures on the handheld, or Android's file picker for anything else. [browse] opens that
 * picker from HubApp, which stays composed while it is open so its answer isn't lost.
 */
@Composable
internal fun AppArtworkPicker(model: HubViewModel, app: InstalledApp, browse: () -> Unit, dismiss: () -> Unit) {
    var granted by remember { mutableStateOf(model.picturesAllowed()) }
    var pictures by remember { mutableStateOf<List<Screenshot>?>(null) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted = model.picturesAllowed() }
    LaunchedEffect(granted) { if (granted) pictures = model.pictures() }
    AppArtworkDialog(app, granted, pictures, model::thumbnail, { model.action { permission.launch(MediaImages.permission) } },
        browse, { model.setAppArt(app.component, it.id) }, { model.clearAppArt(app.component) }, dismiss)
}

@Composable
internal fun ThemeStoreScreen(model: HubViewModel, current: com.pockethub.launcher.data.ConsoleTheme, onBack: () -> Unit, startPresses: Int) {
    val state by model.themeStore.collectAsStateWithLifecycle()
    val previews by model.themePreviews.collectAsStateWithLifecycle()
    BackHandler { onBack() }
    val startBaseline = remember { startPresses }
    LaunchedEffect(startPresses) { if (startPresses != startBaseline) onBack() }
    LaunchedEffect(Unit) { model.openThemeStore() }
    DisposableEffect(Unit) { onDispose { model.closeThemeStore() } }
    ThemeStorePane(current, state, previews, model::chooseTheme, model::removeTheme, model::openThemeStore,
        Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), chrome = { ConsoleClock(); BatteryIndicator() })
}
