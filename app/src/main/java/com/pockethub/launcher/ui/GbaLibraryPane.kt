@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.unit.Dp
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
    events: Flow<Int> = emptyFlow(), shortcutsEnabled: Boolean = true, chrome: @Composable () -> Unit = {}) {
    val state by model.state.collectAsStateWithLifecycle()
    val server by model.server.collectAsStateWithLifecycle()
    val preferLocal by model.localView.collectAsStateWithLifecycle()
    val local = preferLocal || !server.online
    var console by rememberSaveable { mutableStateOf("recent") }
    var inConsole by rememberSaveable { mutableStateOf(false) }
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
    val galleryState = rememberLazyListState()
    val entries = remember(server.entries, local) { libraryEntries(server, local) }
    val recent = remember(state.recent) { state.recent.map { it.documentId } }
    val recentGames = remember(entries, recent) { entries.filter { it.local?.documentId in recent }.sortedBy { recent.indexOf(it.local?.documentId) } }
    val grouped = remember(entries) { entries.groupBy { it.platformSlug } }
    val consoles = remember(server.platforms, grouped, local) { ((if (!local) server.platforms.map { it.slug } else emptyList()) + grouped.keys).distinct() }
    val choices = remember(consoles) { listOf("recent") + consoles }
    val names = remember(server.platforms) { server.platforms.associate { it.slug to it.name } }
    fun name(slug: String) = if (slug == "recent") "Recently played" else names[slug] ?: ConsoleLibrary.name(slug)
    val consoleGames = if (console == "recent") recentGames else grouped[console].orEmpty()
    val games = remember(consoleGames, query, filter) { browseGames(consoleGames, query, filter) }
    val browserKey = (if (local) "local" else server.address) + ":" + console
    val selected = selections[browserKey]
    var slideFrom by remember { mutableIntStateOf(1) }
    fun chooseConsole(value: String, open: Boolean) {
        if (open && !inConsole) slideFrom = 1
        if (console != value) { console = value; query = "" }
        inConsole = open; browsing = open; restoreConsole = !open
        if (open) focusRequest++
    }
    fun backToConsoles() { slideFrom = -1; inConsole = false; browsing = false; restoreConsole = true; focusRequest++ }
    fun toolbar(tag: String) = Modifier.testTag(tag).onFocusChanged { if (it.isFocused) { browsing = false; restoreConsole = false } }
    val canSwitch by rememberUpdatedState(shortcutsEnabled && !searching && !modalOpen)
    val switchConsole by rememberUpdatedState<(Int) -> Unit>({ delta ->
        slideFrom = delta.coerceIn(-1, 1)
        chooseConsole(choices[Math.floorMod(choices.indexOf(console).coerceAtLeast(0) + delta, choices.size)], inConsole)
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
    LaunchedEffect(choices, console) { if (console !in choices) chooseConsole("recent", inConsole) }
    LaunchedEffect(games, browserKey) {
        if (games.none { it.key == selections[browserKey] }) games.firstOrNull()?.let { selections[browserKey] = it.key }
    }
    LaunchedEffect(console, inConsole, choices) {
        if (!inConsole) {
            withFrameNanos { }
            val index = choices.indexOf(console).coerceAtLeast(0)
            if (galleryState.layoutInfo.visibleItemsInfo.none { it.index == index }) galleryState.scrollToItem(index)
        }
    }
    BackHandler(enabled = inConsole && !searching && !modalOpen) { backToConsoles() }
    Column(modifier.testTag("emulation-browser"), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (inConsole) ConsoleControl("\u2039  ${name(console)}", ::backToConsoles,
                toolbar("console-back").widthIn(max = 230.dp).semantics { contentDescription = "Back to consoles" })
            ConsoleControl("Server", { model.localView(false) }, toolbar("source-server"), enabled = server.online, selected = !local)
            ConsoleControl("Local", { model.localView(true) }, toolbar("source-local"), selected = local)
            Spacer(Modifier.weight(1f))
            chrome()
        }
        if (state.error != null) Text(state.error!!, color = Coral, fontSize = 12.sp, maxLines = 2,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("gba-error"))
        // Opening a console slides its games in; B slides the console rail back; L2 / R2 slide between consoles.
        Entrance(if (inConsole) "console:$console" else "picker", Modifier.weight(1f).fillMaxWidth(), from = slideFrom, animateFirst = false) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!inConsole) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("console-picker")) {
                val cardWidth = (maxWidth * 0.53f).coerceIn(260.dp, 440.dp)
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                LazyRow(Modifier.weight(1f).fillMaxWidth().testTag("console-rail"), state = galleryState,
                    horizontalArrangement = Arrangement.spacedBy(18.dp), contentPadding = PaddingValues(horizontal = 6.dp, vertical = 6.dp)) {
                    items(choices, key = { it }) { slug ->
                        ConsoleCard(slug, name(slug), if (slug == "recent") recentGames.size else grouped[slug].orEmpty().size,
                            restoreConsole && console == slug, focusRequest, { chooseConsole(slug, false) }, { chooseConsole(slug, true) },
                            Modifier.width(cardWidth).fillMaxHeight())
                    }
                }
                if (choices.size > 1) RailPosition(choices.indexOf(console), choices.size)
                }
            }
        } else {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                GameFilter.entries.forEach { value -> ConsoleControl(value.title, { filterName = value.name },
                    toolbar("game-filter:${value.name}"), selected = value == filter) }
                Spacer(Modifier.weight(1f))
                ConsoleControl(if (query.isBlank()) "Search" else "Search: ${query.take(14)}", { searching = true }, toolbar("game-search").widthIn(max = 200.dp))
                ConsoleControl("\u21bb", { model.refreshLibrary() }, toolbar("emulation-refresh").semantics { contentDescription = "Refresh library" }, enabled = !state.busy)
            }
            railStates.SaveableStateProvider(browserKey) {
                val listState = rememberLazyListState()
                if (games.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                    val filtered = query.isNotBlank() || filter != GameFilter.ALL
                    Text(if (state.busy) "Loading library" else if (filtered) "No matching games" else if (console == "recent") "No recent games" else if (local) "No local games" else "No games in this console", fontSize = 22.sp)
                    TileFocus(browsing, {}, Modifier.testTag("emulation-settings"), restoreGeneration = focusRequest) { base, _ ->
                        if (filtered) HubButton("Reset filters", { query = ""; filterName = GameFilter.ALL.name; browsing = true; focusRequest++ }, base)
                        else HubButton("Emulation settings", onSettings, base)
                    }
                } else ServerGameLibrary(model, games, selected, browsing, { selections[browserKey] = it; browsing = true; restoreConsole = false },
                    onSettings, Modifier.weight(1f).fillMaxWidth(), listState, { modalOpen = it }, focusRequest)
            }
        }
        }
        }
    }
    if (searching) {
        var draft by remember { mutableStateOf(query) }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        fun apply() { query = draft.trim().take(80); searching = false; browsing = true; restoreConsole = false; focusRequest++; keyboard?.hide() }
        ConsoleAlertDialog(onDismissRequest = { searching = false; browsing = true; focusRequest++ }, initialFocus = focus, focusConfirm = false,
            title = { Text("Search games") }, text = {
                OutlinedTextField(draft, { draft = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus).testTag("game-search-input"),
                    singleLine = true, label = { Text("Game title or filename") },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { apply() }))
            }, confirmButton = { DialogButton(onClick = { apply() }) { Text("Search") } },
            dismissButton = { DialogButton(onClick = { draft = ""; apply() }) { Text("Clear") } })
    }
}

@Composable
private fun ConsoleCard(slug: String, name: String, count: Int, restore: Boolean, generation: Int,
    focus: () -> Unit, open: () -> Unit, modifier: Modifier) {
    TileFocus(restore, focus, modifier.testTag("console:$slug"), restoreGeneration = generation) { base, focused ->
        Column(base.clip(RoundedCornerShape(28.dp)).background(Panel.copy(alpha = if (focused) 0.9f else 0.55f))
            .focusRing(focused, RoundedCornerShape(28.dp), idle = Muted.copy(alpha = 0.12f))
            .combinedClickable(onClick = open).padding(24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleArtwork(slug, Modifier.weight(1f).fillMaxWidth())
            Text(name, color = if (focused) Lime else Cream, fontSize = 25.sp, lineHeight = 29.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(if (slug == "recent" && count == 0) "Your next game starts here" else "$count ${if (count == 1) "game" else "games"}",
                color = Muted, fontSize = 12.sp)
        }
    }
}

/** Where you are in the console rail: the current console's dot stretches into a pill. L2 / R2 also switch consoles. */
@Composable
private fun RailPosition(index: Int, count: Int) {
    val reduced = LocalReducedMotion.current
    Row(Modifier.padding(vertical = 2.dp).semantics(mergeDescendants = true) { contentDescription = "Console ${index + 1} of $count" },
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text("L2", color = Muted, fontSize = 11.sp)
        repeat(count) { n ->
            val width by animateDpAsState(if (n == index) 18.dp else 6.dp, if (reduced) snap<Dp>() else snappy<Dp>(), label = "rail-dot")
            Box(Modifier.size(width, 6.dp).clip(CircleShape).background(if (n == index) Second else Muted.copy(alpha = 0.35f)))
        }
        Text("R2", color = Muted, fontSize = 11.sp)
    }
}
