@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.data.Bytes
import com.pockethub.launcher.data.DriveSpace
import com.pockethub.launcher.data.FileKind
import com.pockethub.launcher.data.StorageState
import com.pockethub.launcher.data.StoredFile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.text.DateFormat
import java.util.Date

/** The Storage page's two shelves, switched with L2 / R2. */
internal enum class StorageShelf(val title: String) { ROMS("ROMs"), APKS("APK files") }

/** How the ROM shelf is ordered. */
private enum class RomOrder(val title: String) { CONSOLE("By console"), SIZE("Largest first") }

/**
 * Storage: free space on each drive down the left, and the files PocketHub manages on the right: ROMs from the
 * Emulation folder and APK files from a folder you choose. A on a file offers Play or Install, and Delete.
 */
@Composable
internal fun StoragePane(state: StorageState, roms: List<StoredFile>, romFolder: String?, refresh: () -> Unit, chooseApkFolder: () -> Unit,
    play: (StoredFile) -> Unit, install: (StoredFile) -> Unit, delete: (StoredFile) -> Unit, modifier: Modifier = Modifier,
    events: Flow<Int> = emptyFlow(), chrome: @Composable () -> Unit = {}) {
    val p = Console.palette
    var shelfName by rememberSaveable { mutableStateOf(StorageShelf.ROMS.name) }
    val shelf = StorageShelf.entries.firstOrNull { it.name == shelfName } ?: StorageShelf.ROMS
    var orderName by rememberSaveable { mutableStateOf(RomOrder.CONSOLE.name) }
    val order = RomOrder.entries.firstOrNull { it.name == orderName } ?: RomOrder.CONSOLE
    var acting by remember { mutableStateOf<StoredFile?>(null) }
    var confirming by remember { mutableStateOf<StoredFile?>(null) }
    val step by rememberUpdatedState<(Int) -> Unit> { by -> shelfName = StorageShelf.entries[Math.floorMod(shelf.ordinal + by, StorageShelf.entries.size)].name }
    LaunchedEffect(events) { events.collect { code -> if (code == PadKey.L2) step(-1) else if (code == PadKey.R2) step(1) } }
    val romBytes = remember(roms) { roms.sumOf { it.size } }
    val apkBytes = remember(state.apks) { state.apks.sumOf { it.size } }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            val internal = state.drives.firstOrNull { !it.removable }
            PageTitle(ConsoleIcons.Storage, "Storage", detail = internal?.let { "${Bytes.format(it.free)} free on ${it.label.lowercase()}" } ?: "Reading drives…",
                modifier = Modifier.widthIn(max = 380.dp))
            Row(Modifier.clip(Console.shapes.small).background(p.surface.copy(alpha = 0.55f)).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                StorageShelf.entries.forEach { entry ->
                    ConsoleControl(entry.title, { shelfName = entry.name }, Modifier.testTag("storage-shelf:${entry.name}"), selected = shelf == entry,
                        icon = if (entry == StorageShelf.ROMS) ConsoleIcons.Gamepad else ConsoleIcons.Download)
                }
            }
            ConsoleControl(if (state.loading) "Refreshing" else "Refresh", refresh, enabled = !state.loading, icon = ConsoleIcons.Refresh)
            Spacer(Modifier.weight(1f))
            chrome()
        }
        state.error?.let { OfflineBanner(it, refresh, retrying = state.loading) }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(0.36f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                state.drives.forEach { DriveCard(it) }
                UsageLegend(listOf(
                    Triple(ConsoleIcons.Gamepad, "ROMs", if (romFolder == null) "No ROM folder yet" else "${Bytes.format(romBytes)} · ${roms.size} ${if (roms.size == 1) "file" else "files"}"),
                    Triple(ConsoleIcons.Download, "APK files", if (state.apkFolder == null) "No folder chosen" else "${Bytes.format(apkBytes)} · ${state.apks.size} in ${state.apkFolder}")))
            }
            Entrance(shelf, Modifier.weight(0.64f).fillMaxHeight(), from = if (shelf == StorageShelf.APKS) 1 else -1, animateFirst = false) {
                when (shelf) {
                    StorageShelf.ROMS -> if (romFolder == null || roms.isEmpty()) FocusedEmptyState(ConsoleIcons.Gamepad,
                        if (romFolder == null) "No ROM folder yet" else "No ROMs on the handheld",
                        if (romFolder == null) "Choose your main ROM folder in Settings > Emulation. Its console folders show up here with their sizes."
                        else "Games you download from RomM or copy into $romFolder show up here.", "Show APK files", ConsoleIcons.Download, { step(1) })
                    else FileList(sortedRoms(roms, order), order == RomOrder.CONSOLE, { acting = it }) {
                        ConsoleControl("Sort: ${order.title}", { orderName = RomOrder.entries[(order.ordinal + 1) % RomOrder.entries.size].name },
                            Modifier.testTag("storage-sort"), icon = ConsoleIcons.Filter)
                        Text("in $romFolder", style = Console.type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    StorageShelf.APKS -> if (state.apkFolder == null) FocusedEmptyState(ConsoleIcons.Folder, "Choose your APK folder",
                        "Pick the folder your APK downloads go to, usually Download. PocketHub lists the APKs there so you can install or delete them.",
                        "Choose folder", ConsoleIcons.Folder, chooseApkFolder)
                    else if (state.apks.isEmpty() && !state.loading) FocusedEmptyState(ConsoleIcons.Download, "No APK files",
                        "Nothing to install in ${state.apkFolder} or the folders inside it.", "Choose another folder", ConsoleIcons.Folder, chooseApkFolder)
                    else FileList(state.apks, false, { acting = it }) {
                        ConsoleControl("Folder: ${state.apkFolder}", chooseApkFolder, Modifier.widthIn(max = 320.dp).testTag("storage-apk-folder"), icon = ConsoleIcons.Folder)
                    }
                }
            }
        }
    }
    acting?.let { file ->
        val first = remember { FocusRequester() }
        val day = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
        ConsoleAlertDialog(onDismissRequest = { acting = null }, focusConfirm = false, initialFocus = first, title = { Text(file.title, maxLines = 2, overflow = TextOverflow.Ellipsis) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(listOfNotNull(file.name, Bytes.format(file.size), file.modified.takeIf { it > 0 }?.let { day.format(Date(it)) }).joinToString(" · "),
                        style = Console.type.caption, color = Console.palette.muted)
                    if (file.kind == FileKind.ROM) SettingsAction("Play", "Opens it in RetroArch", { acting = null; play(file) }, Modifier.focusRequester(first), icon = ConsoleIcons.Play)
                    else SettingsAction("Install", "Android asks you to confirm the install", { acting = null; install(file) }, Modifier.focusRequester(first), icon = ConsoleIcons.Download)
                    SettingsAction("Delete", "Frees ${Bytes.format(file.size)}. This can't be undone.", { acting = null; confirming = file }, icon = ConsoleIcons.Trash)
                }
            }, confirmButton = { DialogButton(onClick = { acting = null }) { Text("Close") } })
    }
    confirming?.let { file ->
        val keep = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { confirming = null }, initialFocus = keep, focusConfirm = false, title = { Text("Delete ${file.title}?") },
            text = { Text(if (file.kind == FileKind.ROM) "${file.name} is removed from ${file.group}. Saves and states in RetroArch stay. A RomM game can be downloaded again."
                else "${file.name} is removed from the handheld. Installed apps aren't affected.") },
            confirmButton = { DialogButton(onClick = { confirming = null; delete(file) }) { Text("Delete") } },
            dismissButton = { DialogButton(onClick = { confirming = null }, modifier = Modifier.focusRequester(keep)) { Text("Keep") } })
    }
}

private fun sortedRoms(roms: List<StoredFile>, order: RomOrder): List<StoredFile> = when (order) {
    RomOrder.CONSOLE -> roms.sortedWith(compareBy<StoredFile> { it.group.lowercase() }.thenBy { it.title.lowercase() })
    RomOrder.SIZE -> roms.sortedByDescending { it.size }
}

/** A drive: its name, free space as the big number and a meter of what is used. */
@Composable
private fun DriveCard(drive: DriveSpace) {
    val p = Console.palette
    Column(Modifier.fillMaxWidth().panel(Console.shapes.medium, p.surface.copy(alpha = 0.72f), p.hairline).padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleIcon(if (drive.removable) ConsoleIcons.Storage else ConsoleIcons.Handheld, p.accent, 18.dp)
            Text(drive.label, style = Console.type.label, color = p.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Tag(if (drive.removable) "Removable" else "Built in")
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(Bytes.format(drive.free), style = Console.type.numeral.copy(fontSize = 26.sp), color = if (drive.percentUsed >= 90) p.warning else p.foreground)
            Text("free", style = Console.type.caption, color = p.muted, modifier = Modifier.padding(bottom = 4.dp))
        }
        LevelMeter(drive.percentUsed, lit = drive.percentUsed >= 90)
        Text("${Bytes.format(drive.used)} used of ${Bytes.format(drive.total)} · ${drive.percentUsed}%", style = Console.type.caption, color = p.muted)
    }
}

@Composable
private fun UsageLegend(rows: List<Triple<androidx.compose.ui.graphics.vector.ImageVector, String, String>>) {
    val p = Console.palette
    Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        rows.forEach { (icon, title, detail) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ConsoleIcon(icon, p.secondary, 16.dp)
                Text(title, style = Console.type.label.copy(fontSize = 14.sp), color = p.foreground)
                Text(detail, style = Console.type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** Files as rows, optionally under a heading per console. The first row takes the cursor when the shelf opens. */
@Composable
private fun FileList(files: List<StoredFile>, grouped: Boolean, act: (StoredFile) -> Unit, tools: @Composable RowScope.() -> Unit) {
    val p = Console.palette
    val requesters = remember { mutableMapOf<String, FocusRequester>() }
    fun requester(id: String) = requesters.getOrPut(id) { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    // Where the cursor was, so a deleted file hands it to its neighbour instead of losing it.
    var focusedId by remember { mutableStateOf<String?>(null) }
    var focusedIndex by remember { mutableIntStateOf(0) }
    LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; files.firstOrNull()?.let { runCatching { requester(it.id).requestFocus() } } }
    LaunchedEffect(files) {
        val lost = focusedId ?: return@LaunchedEffect
        if (files.any { it.id == lost }) return@LaunchedEffect
        val next = files.getOrNull(focusedIndex.coerceAtMost(files.lastIndex)) ?: return@LaunchedEffect
        withFrameNanos { }
        runCatching { requester(next.id).requestFocus() }
    }
    val list = rememberLazyListState()
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp), content = tools)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("storage-files"), state = list, verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp, horizontal = 4.dp)) {
            files.forEachIndexed { index, file ->
                if (grouped && (index == 0 || files[index - 1].group != file.group)) item(key = "heading:${file.group}") {
                    val count = files.count { it.group == file.group }
                    SettingsHeading("${file.group} · $count · ${Bytes.format(files.filter { it.group == file.group }.sumOf { it.size })}")
                }
                item(key = file.id) {
                    SettingsAction(file.title, listOf(file.name, file.detail).filter { it.isNotBlank() && it != file.title }.distinct().joinToString(" · "),
                        { act(file) }, Modifier.focusRequester(requester(file.id)).onFocusChanged { if (it.isFocused) { focusedId = file.id; focusedIndex = index } }
                            .testTag("storage-file:${file.name}"),
                        value = Bytes.format(file.size), icon = if (file.kind == FileKind.ROM) ConsoleIcons.Cartridge else ConsoleIcons.Download)
                }
            }
            if (files.isEmpty()) item(key = "empty") { Text("Nothing here", style = Console.type.caption, color = p.muted) }
        }
    }
}
