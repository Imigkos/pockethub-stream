@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockethub.launcher.data.Bytes
import com.pockethub.launcher.data.GalleryState
import com.pockethub.launcher.data.Screenshot
import com.pockethub.launcher.data.ScreenshotGroup
import com.pockethub.launcher.data.ShotSource
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import java.text.DateFormat
import java.util.Date

/** Loads picture [Long] at about [Int] pixels on its long side; null when it can't. */
internal typealias PictureLoader = suspend (Long, Int) -> ImageBitmap?

/** A picture from the handheld, loaded once per id while the caller stays composed. */
@Composable
internal fun rememberPicture(id: Long, load: PictureLoader, size: Int): ImageBitmap? {
    var bitmap by remember(id, size) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(id, size) {
        bitmap = try { load(id, size) } catch (e: Exception) { if (e is CancellationException) throw e; null }
    }
    return bitmap
}

private val ShotSource.icon get() = when (this) {
    ShotSource.PC -> ConsoleIcons.Pc
    ShotSource.EMULATION -> ConsoleIcons.Gamepad
    ShotSource.ANDROID -> ConsoleIcons.Apps
    ShotSource.OTHER -> ConsoleIcons.Picture
}

/**
 * Screenshots, one shelf per game: the games down the left (A or L2 / R2 to switch), that game's captures on the
 * right. A opens a capture full screen, where left / right browse and Select deletes.
 */
@Composable
internal fun ScreenshotsPane(state: GalleryState, thumbnail: PictureLoader, picture: PictureLoader, refresh: () -> Unit, allow: () -> Unit,
    delete: (Screenshot) -> Unit, modifier: Modifier = Modifier, events: Flow<Int> = emptyFlow(), chrome: @Composable () -> Unit = {}) {
    val p = Console.palette
    val groups = state.groups
    var groupKey by rememberSaveable { mutableStateOf<String?>(null) }
    val group = groups.firstOrNull { it.key == groupKey } ?: groups.firstOrNull()
    var selectedShot by rememberSaveable { mutableStateOf<Long?>(null) }
    var viewing by rememberSaveable { mutableStateOf<Long?>(null) }
    var confirmDelete by remember { mutableStateOf<Screenshot?>(null) }
    // Bumped to bring the cursor back to the selected capture: after the viewer closes or the game changes.
    var refocus by remember { mutableIntStateOf(0) }
    fun choose(next: ScreenshotGroup) { groupKey = next.key; selectedShot = next.shots.firstOrNull()?.id; refocus++ }
    LaunchedEffect(group?.key, group?.shots) { if (group != null && group.shots.none { it.id == selectedShot }) selectedShot = group.shots.firstOrNull()?.id }
    val stepGroup by rememberUpdatedState<(Int) -> Unit> { by ->
        val at = groups.indexOfFirst { it.key == group?.key }
        if (groups.isNotEmpty() && viewing == null) choose(groups[Math.floorMod(at + by, groups.size)])
    }
    LaunchedEffect(events) { events.collect { code -> if (code == PadKey.L2) stepGroup(-1) else if (code == PadKey.R2) stepGroup(1) } }
    val viewed = group?.shots?.firstOrNull { it.id == viewing }
    BackHandler(enabled = viewed != null) { viewing = null; refocus++ }
    Box(modifier) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PageTitle(ConsoleIcons.Camera, "Screenshots", detail = when {
                    !state.granted -> "Needs access to your pictures"
                    state.loading && groups.isEmpty() -> "Looking for captures…"
                    groups.isEmpty() -> "No captures yet"
                    else -> "${state.count} ${if (state.count == 1) "capture" else "captures"} · ${groups.size} ${if (groups.size == 1) "game" else "games"}"
                }, modifier = Modifier.widthIn(max = 420.dp))
                if (state.granted) ConsoleControl(if (state.loading) "Refreshing" else "Refresh", refresh, Modifier.testTag("screenshots-refresh"),
                    enabled = !state.loading, icon = ConsoleIcons.Refresh)
                Spacer(Modifier.weight(1f))
                chrome()
            }
            state.error?.let { OfflineBanner(it, refresh, retrying = state.loading) }
            when {
                !state.granted -> FocusedEmptyState(ConsoleIcons.Picture, "Let PocketHub see your screenshots",
                    "Android asks once. PocketHub only reads pictures to show them here and never uploads them.", "Allow access", ConsoleIcons.Check, allow)
                group == null -> if (!state.loading) FocusedEmptyState(ConsoleIcons.Camera, "No screenshots yet",
                    "Captures you take while playing show up here, sorted by game. Games started from PocketHub are recognised by when you played them.",
                    "Look again", ConsoleIcons.Refresh, refresh)
                else -> Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    GameRail(groups, group, thumbnail, ::choose, Modifier.weight(0.32f).fillMaxHeight())
                    ShotGrid(group, selectedShot.takeIf { viewed == null }, refocus, thumbnail, { selectedShot = it }, { shot -> selectedShot = shot.id; viewing = shot.id },
                        { confirmDelete = it }, Modifier.weight(0.68f).fillMaxHeight())
                }
            }
        }
        if (viewed != null && group != null) ShotViewer(group, viewed, picture, { viewing = it.id; selectedShot = it.id }, { confirmDelete = it },
            { viewing = null; refocus++ }, Modifier.fillMaxSize())
    }
    confirmDelete?.let { shot ->
        val keep = remember { FocusRequester() }
        ConsoleAlertDialog(onDismissRequest = { confirmDelete = null }, initialFocus = keep, focusConfirm = false, title = { Text("Delete this screenshot?") },
            text = { Text("${shot.name} is removed from the handheld${if (shot.size > 0) " (${Bytes.format(shot.size)})" else ""}. Android may ask you to confirm.") },
            confirmButton = { DialogButton(onClick = {
                val list = group?.shots.orEmpty()
                val at = list.indexOfFirst { it.id == shot.id }
                // The viewer moves on to the next capture; the grid's cursor stays near where it was.
                val next = list.getOrNull(at + 1) ?: list.getOrNull(at - 1)
                if (viewing == shot.id) viewing = next?.id
                if (selectedShot == shot.id) selectedShot = next?.id
                confirmDelete = null; delete(shot)
            }) { Text("Delete") } },
            dismissButton = { DialogButton(onClick = { confirmDelete = null }, modifier = Modifier.focusRequester(keep)) { Text("Keep") } })
    }
}

/** An empty page's message whose one button takes the cursor, so the controller always has somewhere to be. */
@Composable
internal fun FocusedEmptyState(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, body: String, action: String,
    actionIcon: androidx.compose.ui.graphics.vector.ImageVector, onAction: () -> Unit, modifier: Modifier = Modifier) {
    val focus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(title) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; runCatching { focus.requestFocus() } }
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        EmptyState(icon, title, body) { HubButton(action, onAction, Modifier.focusRequester(focus), icon = actionIcon, primary = true) }
    }
}

/** The games down the left: latest capture, name, where it came from and how many. */
@Composable
private fun GameRail(groups: List<ScreenshotGroup>, current: ScreenshotGroup, thumbnail: PictureLoader, choose: (ScreenshotGroup) -> Unit, modifier: Modifier) {
    val list = rememberLazyListState()
    LaunchedEffect(current.key) {
        val at = groups.indexOfFirst { it.key == current.key }
        if (at >= 0 && list.layoutInfo.visibleItemsInfo.none { it.index == at }) list.animateScrollToItem(at)
    }
    LazyColumn(modifier.testTag("screenshot-games"), state = list, verticalArrangement = Arrangement.spacedBy(6.dp), contentPadding = PaddingValues(4.dp)) {
        items(groups, key = { it.key }) { group -> RailRow(group, group.key == current.key, thumbnail) { choose(group) } }
    }
}

@Composable
private fun RailRow(group: ScreenshotGroup, chosen: Boolean, thumbnail: PictureLoader, choose: () -> Unit) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FocusSound(focused)
    val shape = Console.shapes.small
    val ink = actionContent(focused, if (chosen) p.secondary else p.foreground)
    val quiet = actionContent(focused, p.muted)
    Row(Modifier.fillMaxWidth().height(64.dp).testTag("screenshot-game:${group.key}")
        .cursor(focused, shape, lift = false, gap = 2.dp).clip(shape)
        .background(actionFill(focused, if (chosen) p.secondary.copy(alpha = 0.14f) else p.surface.copy(alpha = 0.55f)))
        .clickable(interactionSource = interaction, indication = null, role = Role.Tab, onClick = choose)
        .padding(start = 6.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(84.dp, 50.dp).clip(Console.shapes.xs).background(p.background.copy(alpha = 0.5f)), contentAlignment = Alignment.Center) {
            val image = group.shots.firstOrNull()?.let { rememberPicture(it.id, thumbnail, 192) }
            if (image != null) FadeInImage(image, null, Modifier.fillMaxSize()) else ConsoleIcon(group.source.icon, quiet, 18.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(group.title, style = Console.type.label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                ConsoleIcon(group.source.icon, quiet, 13.dp)
                Text("${group.source.title} · ${group.shots.size}", style = Console.type.caption, color = quiet, maxLines = 1)
            }
        }
    }
}

/** One game's captures, newest first, with the day each was taken. */
@Composable
private fun ShotGrid(group: ScreenshotGroup, selected: Long?, refocus: Int, thumbnail: PictureLoader, select: (Long) -> Unit, open: (Screenshot) -> Unit,
    delete: (Screenshot) -> Unit, modifier: Modifier) {
    val p = Console.palette
    val grid = rememberLazyGridState()
    LaunchedEffect(group.key) { grid.scrollToItem(0) }
    val day = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(start = 16.dp)) {
            Text(group.title, style = Console.type.heading, color = p.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            Tag(group.source.title)
        }
        LazyVerticalGrid(columns = GridCells.Adaptive(176.dp), state = grid, modifier = Modifier.weight(1f).fillMaxWidth().testTag("screenshot-grid"),
            horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(16.dp)) {
            itemsIndexed(group.shots, key = { _, shot -> shot.id }) { _, shot ->
                val shape = Console.shapes.medium
                TileFocus(selected == shot.id, { select(shot.id) }, Modifier.fillMaxWidth().testTag("screenshot:${shot.id}"), restoreGeneration = refocus) { base, focused ->
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(base.fillMaxWidth().aspectRatio(16f / 9f).cursor(focused, shape).clip(shape).background(p.surface).sheen(focused)
                            .tileShortcuts(onSelect = { delete(shot) })
                            .clickable(role = Role.Button, onClick = { open(shot) })
                            .semantics { contentDescription = "Screenshot, ${day.format(Date(shot.takenAt))}" }) {
                            val image = rememberPicture(shot.id, thumbnail, 384)
                            if (image != null) FadeInImage(image, null, Modifier.fillMaxSize())
                            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ConsoleIcon(ConsoleIcons.Picture, p.muted, 22.dp) }
                        }
                        Text(day.format(Date(shot.takenAt)), style = Console.type.caption, color = if (focused) p.foreground else p.muted, maxLines = 1,
                            modifier = Modifier.padding(horizontal = 4.dp))
                    }
                }
            }
        }
    }
}

/** A capture full screen. Left / right step through the game's captures, Select deletes, B returns to the grid. */
@Composable
private fun ShotViewer(group: ScreenshotGroup, shot: Screenshot, picture: PictureLoader, show: (Screenshot) -> Unit, delete: (Screenshot) -> Unit,
    close: () -> Unit, modifier: Modifier) {
    val p = Console.palette
    val focus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; runCatching { focus.requestFocus() } }
    val at = group.shots.indexOfFirst { it.id == shot.id }
    fun step(by: Int) { group.shots.getOrNull(at + by)?.let(show) }
    val day = remember { DateFormat.getDateTimeInstance(DateFormat.FULL, DateFormat.SHORT) }
    Box(modifier.background(p.background.copy(alpha = 0.97f)).testTag("screenshot-viewer")
        .focusRequester(focus)
        .onPreviewKeyEvent { key ->
            val by = when (key.key) { Key.DirectionLeft -> -1; Key.DirectionRight -> 1; else -> 0 }
            when {
                by != 0 -> { if (key.type == KeyEventType.KeyDown) step(by); true }
                key.key == Key.ButtonSelect || key.key == Key.Menu || key.key == Key.ButtonX -> { if (key.type == KeyEventType.KeyUp) delete(shot); true }
                key.key == Key.DirectionUp || key.key == Key.DirectionDown -> true
                else -> false
            }
        }.focusable()) {
        Entrance(shot.id, Modifier.fillMaxSize().padding(top = 64.dp, bottom = 16.dp, start = 24.dp, end = 24.dp), from = 0) {
            val image = rememberPicture(shot.id, picture, 1920)
            if (image != null) FadeInImage(image, shot.name, Modifier.fillMaxSize(), scale = ContentScale.Fit)
            else Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { ConsoleIcon(ConsoleIcons.Picture, p.muted, 36.dp) }
        }
        Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(group.title, style = Console.type.heading, color = p.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${day.format(Date(shot.takenAt))}${if (shot.width > 0) " · ${shot.width}×${shot.height}" else ""}${if (shot.size > 0) " · ${Bytes.format(shot.size)}" else ""}",
                    style = Console.type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Tag("${at + 1} of ${group.shots.size}")
            Row(Modifier.clip(Console.shapes.pill).background(p.surface.copy(alpha = 0.7f)).padding(horizontal = 2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ViewerButton(ConsoleIcons.ChevronLeft, "Previous", at > 0) { step(-1) }
                ViewerButton(ConsoleIcons.ChevronRight, "Next", at < group.shots.lastIndex) { step(1) }
                ViewerButton(ConsoleIcons.Trash, "Delete", true) { delete(shot) }
                ViewerButton(ConsoleIcons.Close, "Close", true, close)
            }
        }
    }
}

/** Touch buttons over the viewer; the controller uses left / right, Select and B, so these never take focus. */
@Composable
private fun ViewerButton(icon: androidx.compose.ui.graphics.vector.ImageVector, description: String, enabled: Boolean, click: () -> Unit) {
    val p = Console.palette
    Box(Modifier.size(40.dp).clip(Console.shapes.pill).focusProperties { canFocus = false }
        .clickable(enabled = enabled, role = Role.Button, onClick = click).semantics { contentDescription = description },
        contentAlignment = Alignment.Center) {
        ConsoleIcon(icon, if (enabled) p.foreground else p.muted.copy(alpha = 0.4f), 20.dp)
    }
}
