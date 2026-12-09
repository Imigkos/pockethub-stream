@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.mapSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.GameFilter
import com.pockethub.launcher.platform.browseGames
import com.pockethub.launcher.platform.libraryEntries
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.collect

@Composable
internal fun EmulationLibraryPane(modifier: Modifier = Modifier, onSettings: () -> Unit = {}, model: GbaViewModel = viewModel(),
    events: Flow<Int> = emptyFlow(), shortcutsEnabled: Boolean = true) {
    val state by model.state.collectAsStateWithLifecycle()
    val server by model.server.collectAsStateWithLifecycle()
    val preferLocal by model.localView.collectAsStateWithLifecycle()
    val local = preferLocal || !server.online
    var console by rememberSaveable { mutableStateOf("") }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var restoreConsole by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(GameFilter.ALL.name) }
    val filter = GameFilter.entries.firstOrNull { it.name == filterName } ?: GameFilter.ALL
    var searching by remember { mutableStateOf(false) }
    var modalOpen by remember { mutableStateOf(false) }
    var focusRequest by remember { mutableIntStateOf(0) }
    val selections = rememberSaveable(saver = mapSaver<SnapshotStateMap<String, String>>(
        save = { selection -> selection.entries.associate { entry -> entry.key to entry.value } },
        restore = { saved -> mutableStateMapOf<String, String>().apply {
            saved.forEach { (key, value) -> put(key, value as String) }
        } })) { mutableStateMapOf<String, String>() }
    val railStates = rememberSaveableStateHolder()
    val entries = remember(server.entries, local) { libraryEntries(server, local) }
    val recent = remember(state.recent) { state.recent.map { it.documentId } }
    val recentGames = remember(entries, recent) { entries.filter { it.local?.documentId in recent }.sortedBy { recent.indexOf(it.local?.documentId) } }
    val grouped = remember(entries) { entries.groupBy { it.platformSlug } }
    val consoles = remember(server.platforms, grouped, local) { ((if (!local) server.platforms.map { it.slug } else emptyList()) + grouped.keys).distinct() }
    val choices = remember(consoles, recentGames) { (if (recentGames.isEmpty()) emptyList() else listOf("recent")) + consoles }
    val names = remember(server.platforms) { server.platforms.associate { it.slug to it.name } }
    val consoleGames = if (console == "recent") recentGames else grouped[console].orEmpty()
    val games = remember(consoleGames, query, filter) { browseGames(consoleGames, query, filter) }
    val browserKey = (if (local) "local" else server.address) + ":" + console
    val selected = selections[browserKey]
    fun chooseConsole(value: String, open: Boolean) {
        if (console != value) { console = value; query = "" }
        browsing = open; restoreConsole = !open
        if (open) focusRequest++
    }
    fun toolbar(tag: String) = Modifier.testTag(tag).onFocusChanged { if (it.isFocused) { browsing = false; restoreConsole = false } }
    val canSwitch by rememberUpdatedState(shortcutsEnabled && !searching && !modalOpen)
    val switchConsole by rememberUpdatedState<(Int) -> Unit>({ delta ->
        if (choices.isNotEmpty()) chooseConsole(choices[Math.floorMod(choices.indexOf(console).coerceAtLeast(0) + delta, choices.size)], browsing)
    })
    LaunchedEffect(events) { events.collect { code ->
        if (canSwitch) when (code) {
            KeyEvent.KEYCODE_BUTTON_L2 -> switchConsole(-1)
            KeyEvent.KEYCODE_BUTTON_R2 -> switchConsole(1)
        }
    } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            model.enterLibrary()
            try { while (true) { delay(20_000); model.checkConnection() } }
            finally { model.stopConnectionChecks() }
        }
    }
    DisposableEffect(model, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_STOP) model.artworkMemory.clear() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); model.stopConnectionChecks(); model.artworkMemory.clear() }
    }
    LaunchedEffect(choices, console) { if (console !in choices) chooseConsole(choices.firstOrNull().orEmpty(), false) }
    LaunchedEffect(games, browserKey) {
        if (games.none { it.key == selections[browserKey] }) {
            games.firstOrNull()?.let { selections[browserKey] = it.key }
        }
    }
    BackHandler(enabled = !searching && !modalOpen && (browsing || !restoreConsole)) { browsing = false; restoreConsole = true }
    Column(modifier.testTag("emulation-browser"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ConsoleControl("Server", { model.localView(false) }, toolbar("source-server"), enabled = server.online, selected = !local)
            ConsoleControl("Local", { model.localView(true) }, toolbar("source-local"), selected = local)
            if (!server.online && server.address.isNotBlank()) Text("Offline", color = Muted, fontSize = 10.sp, modifier = Modifier.padding(horizontal = 4.dp))
            Spacer(Modifier.weight(1f))
            GameFilter.entries.forEach { value -> ConsoleControl(value.title, { filterName = value.name },
                toolbar("game-filter:${value.name}"), selected = value == filter) }
            ConsoleControl(if (query.isBlank()) "Search" else "Search: ${query.take(14)}", { searching = true }, toolbar("game-search").widthIn(max = 170.dp))
            ConsoleControl("↻", { model.refreshLibrary() }, toolbar("emulation-refresh").semantics { contentDescription = "Refresh library" }, enabled = !state.busy)
        }
        if (state.error != null) Text(state.error!!, color = Coral, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("gba-error"))
        if (consoles.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().height(46.dp).testTag("console-rail"), horizontalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(3.dp)) {
            if (recentGames.isNotEmpty()) item(key = "recent") {
                ConsoleChip("recent", "Recently played", recentGames.size, console == "recent", !browsing && restoreConsole && console == "recent",
                    { chooseConsole("recent", false) }, { chooseConsole("recent", true) })
            }
            items(consoles, key = { it }) { slug ->
                ConsoleChip(slug, names[slug] ?: ConsoleLibrary.name(slug), grouped[slug].orEmpty().size,
                    console == slug, !browsing && restoreConsole && console == slug,
                    { chooseConsole(slug, false) }, { chooseConsole(slug, true) })
            }
        }
        railStates.SaveableStateProvider(browserKey) {
            val listState = rememberLazyListState()
            if (games.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                val filtered = query.isNotBlank() || filter != GameFilter.ALL
                Text(if (state.busy) "Loading library" else if (filtered) "No matching games" else if (local) "No local games" else "No games in this console", fontSize = 22.sp)
                TileFocus(browsing || consoles.isEmpty(), {}, Modifier.testTag("emulation-settings")) { base, _ ->
                    if (filtered) HubButton("Reset filters", { query = ""; filterName = GameFilter.ALL.name }, base)
                    else HubButton("Emulation settings", onSettings, base)
                }
            } else ServerGameLibrary(model, games, selected, browsing, { selections[browserKey] = it; browsing = true; restoreConsole = false },
                onSettings, Modifier.weight(1f).fillMaxWidth(), listState, { modalOpen = it }, focusRequest)
        }
    }
    if (searching) {
        var draft by remember { mutableStateOf(query) }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        fun apply() { query = draft.trim().take(80); searching = false; browsing = true; restoreConsole = false; focusRequest++; keyboard?.hide() }
        ConsoleAlertDialog(onDismissRequest = { searching = false }, initialFocus = focus, focusConfirm = false,
            title = { Text("Search games") }, text = {
                OutlinedTextField(draft, { draft = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus).testTag("game-search-input"),
                    singleLine = true, label = { Text("Game title or filename") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { apply() }))
            }, confirmButton = { TextButton(onClick = { apply() }) { Text("Search") } },
            dismissButton = { TextButton(onClick = { draft = ""; apply() }) { Text("Clear") } })
    }
}

@Composable
private fun ConsoleChip(slug: String, name: String, count: Int, active: Boolean, restore: Boolean, focus: () -> Unit, open: () -> Unit) {
    TileFocus(restore, focus, Modifier.widthIn(min = 142.dp, max = 238.dp).fillMaxHeight().testTag("console:$slug")) { base, focused ->
        Row(base.clip(RoundedCornerShape(12.dp)).background(if (active) Lime.copy(alpha = 0.12f) else Panel.copy(alpha = 0.65f))
            .border(if (focused) 2.dp else 1.dp, if (focused || active) Lime else Muted.copy(alpha = 0.15f), RoundedCornerShape(12.dp))
            .combinedClickable(onClick = open).padding(horizontal = 12.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(name, color = if (active) Lime else Cream, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
            Text(count.toString(), color = Muted, fontSize = 11.sp)
        }
    }
}
