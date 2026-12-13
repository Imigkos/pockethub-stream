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
import com.pockethub.launcher.platform.GameSort
import com.pockethub.launcher.platform.sortGames
import com.pockethub.launcher.data.PlayLog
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
    // Offline, Emulation shows the games on the handheld; Server still opens the saved RomM catalogue to browse.
    var offlineCatalogue by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(server.online) { if (server.online) offlineCatalogue = false }
    val local = preferLocal || (!server.online && (!offlineCatalogue || server.games.isEmpty()))
    val serverOffline = server.address.isNotBlank() && !server.online
    // Opening Emulation starts a probe that can take a few seconds: only say Offline once it has had time to answer.
    var offlineShown by remember { mutableStateOf(false) }
    LaunchedEffect(serverOffline) { offlineShown = false; if (serverOffline) { delay(8_000); offlineShown = true } }
    var console by rememberSaveable { mutableStateOf("recent") }
    var inConsole by rememberSaveable { mutableStateOf(false) }
    var browsing by rememberSaveable { mutableStateOf(false) }
    var restoreConsole by rememberSaveable { mutableStateOf(true) }
    var query by rememberSaveable { mutableStateOf("") }
    var filterName by rememberSaveable { mutableStateOf(GameFilter.ALL.name) }
    val filter = GameFilter.entries.firstOrNull { it.name == filterName } ?: GameFilter.ALL
    var sortName by rememberSaveable { mutableStateOf(GameSort.NAME.name) }
    val sort = GameSort.entries.firstOrNull { it.name == sortName } ?: GameSort.NAME
    val plays by model.playRecords.collectAsStateWithLifecycle()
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
    val games = remember(consoleGames, query, filter, sort, plays, console) {
        val found = browseGames(consoleGames, query, filter)
        // Recently played keeps its own order.
        if (console == "recent") found else sortGames(found, sort) { entry ->
            entry.local?.let { plays[PlayLog.romKey(it.platformSlug, it.documentId)]?.lastPlayed } ?: 0
        }
    }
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
    val p = Console.palette
    Column(modifier.testTag("emulation-browser"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (inConsole) ConsoleControl(name(console), ::backToConsoles,
                toolbar("console-back").widthIn(max = 260.dp).semantics { contentDescription = "Back to consoles" }, icon = ConsoleIcons.ChevronLeft)
            else PageTitle(ConsoleIcons.Gamepad, "Emulation", Modifier.padding(end = 10.dp), detail = when {
                !local && serverOffline -> "RomM is offline · saved catalogue"
                !local -> "Your RomM library"
                serverOffline -> "RomM is offline · games on this handheld"
                else -> "Games on this handheld"
            })
            // Where games come from: the RomM server, or only what is already on the handheld.
            Row(Modifier.clip(Console.shapes.small).background(p.surface.copy(alpha = 0.55f)).padding(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                ConsoleControl("Server", { model.localView(false); offlineCatalogue = !server.online }, toolbar("source-server"), enabled = server.online || server.games.isNotEmpty(), selected = !local, icon = ConsoleIcons.Server)
                ConsoleControl("Local", { model.localView(true); offlineCatalogue = false }, toolbar("source-local"), selected = local, icon = ConsoleIcons.Handheld)
            }
            Spacer(Modifier.weight(1f))
            chrome()
        }
        if (state.error != null) Row(Modifier.fillMaxWidth().clip(Console.shapes.small).background(p.warning.copy(alpha = 0.12f))
            .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ConsoleIcon(ConsoleIcons.Warning, p.warning, 18.dp)
            Text(state.error!!, style = Console.type.caption, color = p.foreground, maxLines = 2,
                overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("gba-error"))
        }
        if (offlineShown && !state.busy) OfflineBanner(if (server.games.isEmpty()) "RomM can't be reached. Showing the games on this handheld."
            else if (local) "RomM can't be reached. Showing the games on this handheld; choose Server to browse your saved catalogue."
            else "RomM can't be reached. Showing your saved catalogue; downloads work again once it's back.", { model.refreshLibrary() },
            Modifier.onFocusChanged { if (it.hasFocus) { browsing = false; restoreConsole = false } })
        // Opening a console slides its games in; B slides the console rail back; L2 / R2 slide between consoles.
        Entrance(if (inConsole) "console:$console" else "picker", Modifier.weight(1f).fillMaxWidth(), from = slideFrom, animateFirst = false) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!inConsole) {
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().testTag("console-picker")) {
                val cardWidth = (maxWidth * 0.36f).coerceIn(240.dp, 340.dp)
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                // Padding inside the rail leaves room for the cursor's glow around the first and focused cards.
                LazyRow(Modifier.weight(1f).fillMaxWidth().testTag("console-rail"), state = galleryState,
                    horizontalArrangement = Arrangement.spacedBy(20.dp), contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp)) {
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
                    toolbar("game-filter:${value.name}"), selected = value == filter, icon = when (value) {
                        GameFilter.ALL -> ConsoleIcons.Layers
                        GameFilter.FAVORITES -> ConsoleIcons.Star
                        GameFilter.DOWNLOADED -> ConsoleIcons.Handheld
                    }) }
                Spacer(Modifier.weight(1f))
                if (console != "recent") ConsoleControl("Sort: ${sort.title}", { sortName = GameSort.entries[(sort.ordinal + 1) % GameSort.entries.size].name },
                    toolbar("game-sort"), icon = ConsoleIcons.Filter)
                ConsoleControl(if (query.isBlank()) "Search" else "Search: ${query.take(14)}", { searching = true }, toolbar("game-search").widthIn(max = 220.dp),
                    selected = if (query.isBlank()) null else true, icon = ConsoleIcons.Search)
                ConsoleControl("", { model.refreshLibrary() }, toolbar("emulation-refresh").semantics { contentDescription = "Refresh library" },
                    enabled = !state.busy, icon = ConsoleIcons.Refresh)
            }
            railStates.SaveableStateProvider(browserKey) {
                val listState = rememberLazyListState()
                if (games.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                    val filtered = query.isNotBlank() || filter != GameFilter.ALL
                    Box(Modifier.size(64.dp).clip(Console.shapes.medium).background(p.accent.copy(alpha = 0.1f)), contentAlignment = Alignment.Center) {
                        ConsoleIcon(when { filtered -> ConsoleIcons.Filter; console == "recent" -> ConsoleIcons.Recent; else -> ConsoleIcons.Cartridge }, p.accent, 30.dp)
                    }
                    Text(if (state.busy) "Loading library" else if (filtered) "No matching games" else if (console == "recent") "No recent games" else if (local) "No local games" else "No games in this console",
                        style = Console.type.heading, color = p.foreground)
                    Text(when {
                        state.busy -> "Reading your folders and RomM."
                        filtered -> "Nothing here fits the filter or search."
                        console == "recent" -> "Games you start from PocketHub show up here."
                        else -> "Add games to your main folder, or connect RomM in emulation settings."
                    }, style = Console.type.body, color = p.muted)
                    TileFocus(browsing, {}, Modifier.padding(top = 6.dp).testTag("emulation-settings"), restoreGeneration = focusRequest) { base, _ ->
                        if (filtered) HubButton("Reset filters", { query = ""; filterName = GameFilter.ALL.name; browsing = true; focusRequest++ }, base, icon = ConsoleIcons.Refresh)
                        else HubButton("Emulation settings", onSettings, base, icon = ConsoleIcons.Settings)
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
