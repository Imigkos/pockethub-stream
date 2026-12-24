package com.pockethub.launcher.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.ExternalApps

@Composable
internal fun EmulationSettings(first: Modifier, model: GbaViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val server by model.server.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var linkError by remember { mutableStateOf<String?>(null) }
    var editing by remember { mutableStateOf<String?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> if (uri != null) model.chooseFolder(uri) }
    LaunchedEffect(model) { model.refresh() }
    SettingsAction("Choose main folder", state.folder?.let { "${if (state.onCard) "SD card" else "Internal storage"}/$it" } ?: "Select ROMs in internal storage or on the SD card", {
        if (!state.busy) runCatching { picker.launch(android.provider.DocumentsContract.buildDocumentUri("com.android.externalstorage.documents", "primary:ROMs")) }
            .onFailure { linkError = "Android could not open the folder picker." }
    }, first, icon = ConsoleIcons.Folder)
    SettingsNote("One main folder. Console folders use RomM identifiers: GBA, SNES, NES and so on. Downloads create the required folder automatically. GBA also accepts a ZIP containing one .gba game. Other consoles need extracted ROMs. A disc game with several files goes in a folder of its own inside the console folder.")
    (state.error ?: linkError)?.let { SettingsNote(it, warning = true) }
    if (state.legacyFolder) SettingsNote("Your previous GBA folder is still readable. Select its parent folder to enable other consoles and downloads.")
    RommSetup(model)
    SettingsHeading("Emulators")
    SettingsAction("RetroArch", if (state.emulatorPackage == null) "Install the official Android version" else state.emulatorPackage!!, {
        if (state.emulatorPackage == null) runCatching { ExternalApps(context).openUrl("https://www.retroarch.com/?page=platforms") }.onFailure { linkError = "Open retroarch.com in your browser." }
        else model.openEmulator()
    }, icon = ConsoleIcons.Gamepad)
    if (state.emulators.size > 1) state.emulators.forEach { emulator ->
        SettingsAction(emulator.packageName, "RetroArch installation", { model.chooseEmulator(emulator.packageName) }, selected = emulator.packageName == state.emulatorPackage,
            icon = ConsoleIcons.Handheld)
    }
    RetroArchConfiguration(model)
    SettingsHeading("Cores")
    val consoles = (server.platforms.map { it.slug } + state.games.map { it.platformSlug } + "gba").distinct()
    consoles.forEach { slug ->
        SettingsAction(server.platforms.firstOrNull { it.slug == slug }?.name ?: ConsoleLibrary.name(slug),
            model.core(slug).ifBlank { "Choose a RetroArch core" }, { editing = slug }, icon = ConsoleIcons.Cartridge)
    }
    SettingsNote("Install each selected core inside RetroArch: Online Updater > Core Downloader. Keep its default core directory. Some consoles need BIOS files or a standalone emulator; discovering a console on RomM does not install an emulator.")
    SettingsNote("Works directly but loses settings when launched here? Use Saved config above, save your working configuration inside RetroArch and Quit RetroArch once before retrying. Keep its working video driver and save directories. Saves remain in RetroArch.")
    if (editing != null) {
        val slug = editing!!
        var core by remember(slug) { mutableStateOf(model.core(slug)) }
        val focus = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { editing = null }, initialFocus = focus, focusConfirm = false,
            title = { Text(ConsoleLibrary.name(slug)) }, text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("RetroArch core name, for example mgba or snes9x. Install the core in RetroArch before playing.", style = Console.type.caption, color = Console.palette.muted)
                    OutlinedTextField(core, { core = it.lowercase().take(60) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true, label = { Text("Core name") })
                    HubButton("Use default", { core = ConsoleLibrary.core(slug) }, icon = ConsoleIcons.Refresh)
                }
            }, confirmButton = { DialogButton(onClick = { model.chooseCore(slug, core); editing = null }, enabled = ConsoleLibrary.validCore(core) && !state.busy) { Text("Save") } },
            dismissButton = { DialogButton(onClick = { editing = null }) { Text("Cancel") } })
    }
}
