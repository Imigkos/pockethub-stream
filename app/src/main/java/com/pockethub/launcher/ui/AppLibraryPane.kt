@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.platform.AppShelf
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.shelfApps
import com.pockethub.launcher.platform.searchApps
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import com.pockethub.launcher.platform.letterJump

@Composable
internal fun AppLibraryPane(apps: List<InstalledApp>, pins: Set<String>, pinOrder: List<String>, recent: List<String>, shelf: AppShelf,
    chooseShelf: (AppShelf) -> Unit, onStepShelf: (Int) -> Unit, selected: String?, select: (String?) -> Unit, open: (String) -> Unit, pin: (String) -> Unit,
    clearRecent: () -> Unit, actions: (String) -> Unit, events: Flow<Int>, shortcutsEnabled: Boolean, modifier: Modifier = Modifier,
    chrome: @Composable () -> Unit = {}) {
    var query by rememberSaveable { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val shelfItems = remember(apps, pins, pinOrder, recent, shelf) { shelfApps(apps, pins, recent, shelf, pinOrder) }
    val visible = remember(shelfItems, query) { searchApps(shelfItems, query) }
    val stepShelf by rememberUpdatedState(onStepShelf)
    val grid = rememberLazyGridState()
    val jump by rememberUpdatedState<(Int) -> Unit> { direction ->
        letterJump(visible, selected, direction)?.let { index ->
            select(visible[index].component)
            if (grid.layoutInfo.visibleItemsInfo.none { it.index == index }) scope.launch { grid.scrollToItem(index) }
        }
    }
    LaunchedEffect(events, shortcutsEnabled, searching) {
        events.collect { code ->
            if (shortcutsEnabled && !searching) when (code) {
                PadKey.L2 -> stepShelf(-1)
                PadKey.R2 -> stepShelf(1)
                PadKey.L1 -> jump(-1)
                PadKey.R1 -> jump(1)
            }
        }
    }
    LaunchedEffect(shelf, query) { select(visible.firstOrNull()?.component) }
    LaunchedEffect(visible, selected) { if (visible.none { it.component == selected }) select(visible.firstOrNull()?.component) }
    val p = Console.palette
    Column(modifier, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            PageTitle(ConsoleIcons.Apps, "Apps", Modifier.padding(end = 10.dp), detail = when {
                query.isNotBlank() -> "${visible.size} matching \u201c${query.take(18)}\u201d"
                else -> "${visible.size} ${if (visible.size == 1) "app" else "apps"}"
            })
            // The three shelves as one segmented control; L2 / R2 step through them.
            Row(Modifier.clip(Console.shapes.small).background(p.surface.copy(alpha = 0.55f)).padding(2.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                AppShelf.entries.forEach { entry -> ConsoleControl(entry.title, { chooseShelf(entry) }, selected = shelf == entry, icon = when (entry) {
                    AppShelf.ALL -> ConsoleIcons.Apps
                    AppShelf.PINNED -> ConsoleIcons.Pin
                    AppShelf.RECENT -> ConsoleIcons.Recent
                }) }
            }
            ConsoleControl(if (query.isBlank()) "Search" else "Search: ${query.take(14)}", { searching = true },
                Modifier.testTag("library-search-button").widthIn(max = 220.dp), selected = if (query.isBlank()) null else true, icon = ConsoleIcons.Search)
            if (query.isNotBlank()) ConsoleControl("", { query = "" }, Modifier.semantics { contentDescription = "Clear search" }, icon = ConsoleIcons.Close)
            if (shelf == AppShelf.RECENT && visible.isNotEmpty()) ConsoleControl("Clear recent", clearRecent, icon = ConsoleIcons.Trash)
            Spacer(Modifier.weight(1f))
            chrome()
        }
        if (visible.isEmpty()) EmptyState(when {
                query.isNotBlank() -> ConsoleIcons.Search
                shelf == AppShelf.PINNED -> ConsoleIcons.Pin
                shelf == AppShelf.RECENT -> ConsoleIcons.Recent
                else -> ConsoleIcons.Hidden
            }, if (query.isNotBlank()) "No matching apps" else when (shelf) { AppShelf.PINNED -> "Nothing pinned yet"; AppShelf.RECENT -> "Your next launch starts here"; AppShelf.ALL -> "No visible apps" },
            if (query.isNotBlank()) "Try a name or package, or clear the search." else when (shelf) { AppShelf.PINNED -> "Press X to pin, or hold an app for its actions."; AppShelf.RECENT -> "Apps opened through PocketHub appear here, most recent first."; AppShelf.ALL -> "Restore hidden apps in Settings > Appearance." },
            Modifier.fillMaxWidth().weight(1f).wrapContentHeight()) {
            if (query.isNotBlank()) HubButton("Clear search", { query = "" }, icon = ConsoleIcons.Close)
            else if (shelf != AppShelf.ALL) HubButton("Show all apps", { chooseShelf(AppShelf.ALL) }, icon = ConsoleIcons.Apps)
        } else LazyVerticalGrid(columns = GridCells.Adaptive(126.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(16.dp), modifier = Modifier.weight(1f).fillMaxWidth(), state = grid) {
            items(visible, key = { it.component }) { app -> AppTile(app, app.component in pins, selected == app.component, { select(app.component) }, { open(app.component) }, { pin(app.component) }, actions = { actions(app.component) }) }
        }
    }
    if (searching) {
        var draft by remember { mutableStateOf(query) }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        fun apply() { query = draft.trim(); searching = false; keyboard?.hide() }
        ConsoleAlertDialog(onDismissRequest = { searching = false }, focusConfirm = false, initialFocus = focus,
            title = { Text("Find an app") }, text = {
                OutlinedTextField(draft, { draft = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                    label = { Text("App name or package") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { apply() }))
            }, confirmButton = { DialogButton(onClick = { apply() }) { Text("Apply") } },
            dismissButton = { DialogButton(onClick = { searching = false }) { Text("Cancel") } })
    }
}
