@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.PcLibraryState
import com.pockethub.launcher.data.DesktopApp
import com.pockethub.launcher.data.PcGame
import com.pockethub.launcher.data.PcSort
import com.pockethub.launcher.data.PlayLog
import com.pockethub.launcher.data.PlayRecord
import com.pockethub.launcher.data.browsePcGames
import com.pockethub.launcher.data.lastPlayedAnywhere
import com.pockethub.launcher.data.pcGenres
import com.pockethub.launcher.data.totalPlaytime
import kotlinx.coroutines.CancellationException
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Decodes artwork from disk at most [Int] pixels on its longest edge; null when it cannot. */
internal typealias ArtLoader = suspend (File, Int) -> ImageBitmap?

/** Artwork for [file], loaded once per path and kept while the caller stays composed. */
@Composable
internal fun rememberArtwork(file: File?, load: ArtLoader, maxEdge: Int): ImageBitmap? {
    var bitmap by remember(file?.path) { mutableStateOf<ImageBitmap?>(null) }
    // A new size reloads at that size, keeping the current picture until the sharper one is ready.
    LaunchedEffect(file?.path, maxEdge) {
        if (maxEdge <= 0) return@LaunchedEffect
        bitmap = try { file?.let { load(it, maxEdge) } } catch (e: Exception) { if (e is CancellationException) throw e; null } ?: bitmap
    }
    return bitmap
}

/** Apollo's app list on your PC, one cover per game. A opens a game's page; Play there starts it, waking the PC first if needed. */
@Composable
internal fun PcGamesPane(state: PcLibraryState, status: PcStatus, action: HeroAction, image: (String?) -> File?, artwork: ArtLoader,
    selected: String?, select: (String) -> Unit, play: (PcGame) -> Unit, refresh: () -> Unit, connectTailscale: () -> Unit,
    modifier: Modifier = Modifier, chrome: @Composable () -> Unit = {}, plays: Map<String, PlayRecord> = emptyMap(),
    quick: @Composable (PcGame) -> Unit = {}) {
    val p = Console.palette
    // Until Apollo's list has been read once, Desktop stands alone: starting it also pairs with the PC.
    val library = state.library?.takeIf { it.games.isNotEmpty() }
    val all = library?.games ?: listOf(DesktopApp)
    var query by rememberSaveable { mutableStateOf("") }
    var sortName by rememberSaveable { mutableStateOf(PcSort.RECENT.name) }
    val sort = PcSort.entries.firstOrNull { it.name == sortName } ?: PcSort.RECENT
    var searching by remember { mutableStateOf(false) }
    fun record(game: PcGame) = plays[PlayLog.pcKey(game.id)]
    // Both filters use what Playnite knows; without its add-on on the PC they aren't shown.
    val genres = remember(all) { pcGenres(all) }
    val someNotInstalled = remember(all) { all.any { it.playnite?.installed == false } }
    var installedOnly by rememberSaveable { mutableStateOf(false) }
    var genreName by rememberSaveable { mutableStateOf<String?>(null) }
    val genre = genres.firstOrNull { it.equals(genreName, ignoreCase = true) }
    var choosingGenre by remember { mutableStateOf(false) }
    val narrowed = query.isNotBlank() || genre != null || (installedOnly && someNotInstalled)
    fun showAll() { query = ""; genreName = null; installedOnly = false }
    val games = remember(all, query, sort, plays, installedOnly, genre) {
        browsePcGames(all, query, sort, installedOnly, genre) { it.totalPlaytime(record(it)?.playtime ?: 0) }
    }
    val current = games.firstOrNull { it.id == selected } ?: games.firstOrNull()
    LaunchedEffect(games, selected) { if (games.isNotEmpty() && games.none { it.id == selected }) select(games.first().id) }
    LaunchedEffect(Unit) { refresh() }
    // A opens a game's page first; Play there starts it. B returns to the grid on the same tile.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val openGame = all.firstOrNull { it.id == opened }
    BackHandler(enabled = openGame != null) { opened = null }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            if (openGame != null) ConsoleControl("PC games", { opened = null }, Modifier.semantics { contentDescription = "Back to PC games" },
                icon = ConsoleIcons.ChevronLeft)
            else Row(Modifier.widthIn(max = 440.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                PageTitle(ConsoleIcons.Pc, "PC games", detail = when {
                    state.syncing -> "Refreshing from Apollo…"
                    library == null -> state.error ?: "Your games load from Apollo once the PC is awake"
                    state.error != null -> "Showing the saved list · ${library.count} ${if (library.count == 1) "game" else "games"}"
                    else -> "${library.count} ${if (library.count == 1) "game" else "games"} from Apollo"
                }, modifier = Modifier.weight(1f, fill = false))
                PowerChip(status)
            }
            if (openGame == null) {
                if (action == HeroAction.CONNECT_TAILSCALE) ConsoleControl("Connect Tailscale", connectTailscale, icon = ConsoleIcons.Route)
                ConsoleControl(if (state.syncing) "Refreshing" else "Refresh", refresh, Modifier.testTag("pc-games-refresh"), enabled = !state.syncing,
                    icon = ConsoleIcons.Refresh)
            }
            Spacer(Modifier.weight(1f))
            chrome()
        }
    // The game page slides in from the right and the grid returns from the left.
    Entrance(openGame?.id ?: "", Modifier.weight(1f).fillMaxWidth(), from = if (openGame != null) 1 else -1, animateFirst = false) {
    if (openGame != null) GamePage(openGame, record(openGame), status, action, image, artwork, { play(openGame) }, connectTailscale, { opened = null }, Modifier.fillMaxSize(),
        quick = { quick(openGame) })
    else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Offline or asleep: the saved list stays, and Retry reads Apollo's list again.
        state.error?.let { OfflineBanner(it, refresh, retrying = state.syncing) }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ConsoleControl(if (query.isBlank()) "Search" else "Search: ${query.take(14)}", { searching = true },
                Modifier.testTag("pc-games-search").widthIn(max = 220.dp), selected = if (query.isBlank()) null else true, icon = ConsoleIcons.Search)
            if (query.isNotBlank()) ConsoleControl("", { query = "" }, Modifier.semantics { contentDescription = "Clear search" }, icon = ConsoleIcons.Close)
            ConsoleControl("Sort: ${sort.title}", { sortName = PcSort.entries[(sort.ordinal + 1) % PcSort.entries.size].name },
                Modifier.testTag("pc-games-sort"), icon = ConsoleIcons.Filter)
            if (genres.isNotEmpty()) ConsoleControl(genre?.let { "Genre: ${it.take(16)}" } ?: "Genre", { choosingGenre = true },
                Modifier.testTag("pc-games-genre").widthIn(max = 220.dp), selected = if (genre == null) null else true)
            if (someNotInstalled) ConsoleControl("Installed", { installedOnly = !installedOnly }, Modifier.testTag("pc-games-installed"),
                selected = if (installedOnly) true else null)
            Spacer(Modifier.weight(1f))
            if (narrowed) Text("${games.size} matching", style = Console.type.caption, color = p.muted)
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (current != null) Spotlight(current, record(current), image, artwork, Modifier.weight(0.38f).fillMaxHeight())
            else Box(Modifier.weight(0.38f))
            val grid = rememberLazyGridState()
            // Padding inside the grid leaves room for the cursor's glow at the edges.
            LazyVerticalGrid(columns = GridCells.Adaptive(118.dp), state = grid, modifier = Modifier.weight(0.62f).fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(16.dp)) {
                items(games, key = { it.id }) { game ->
                    CoverTile(game, image(game.cover), artwork, selected == game.id, { select(game.id) }, { select(game.id); opened = game.id })
                }
                if (games.isEmpty()) item(key = "pc-games-no-match", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(ConsoleIcons.Search, "No matching games", "Try another name, or show all games again.") {
                        HubButton("Show all games", { showAll() }, icon = ConsoleIcons.Close)
                    }
                }
                if (library == null) item(key = "pc-games-empty", span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(ConsoleIcons.Wake, "Your games show up here",
                        "PocketHub reads Apollo's app list when the PC is awake. Wake it from Home or press Refresh once it's on.")
                }
            }
        }
    }
    }
    }
    if (choosingGenre) {
        val chosen = remember { FocusRequester() }
        val choices = listOf<String?>(null) + genres
        ConsoleAlertDialog(onDismissRequest = { choosingGenre = false }, focusConfirm = false, initialFocus = chosen, title = { Text("Genre") }, text = {
            LazyColumn(Modifier.fillMaxWidth().testTag("pc-games-genres"), verticalArrangement = Arrangement.spacedBy(4.dp),
                state = androidx.compose.foundation.lazy.rememberLazyListState(choices.indexOf(genre).coerceAtLeast(0))) {
                items(choices.size) { index ->
                    val choice = choices[index]
                    DialogButton(onClick = { genreName = choice; choosingGenre = false },
                        modifier = if (choice == genre) Modifier.focusRequester(chosen) else Modifier) { Text(choice ?: "All genres") }
                }
            }
        }, confirmButton = { DialogButton(onClick = { choosingGenre = false }) { Text("Close") } })
    }
    if (searching) {
        var draft by remember { mutableStateOf(query) }
        val focus = remember { FocusRequester() }
        val keyboard = LocalSoftwareKeyboardController.current
        fun apply() { query = draft.trim().take(80); searching = false; keyboard?.hide() }
        ConsoleAlertDialog(onDismissRequest = { searching = false }, focusConfirm = false, initialFocus = focus,
            title = { Text("Search PC games") }, text = {
                OutlinedTextField(draft, { draft = it.take(80) }, Modifier.fillMaxWidth().focusRequester(focus).testTag("pc-games-search-input"),
                    singleLine = true, label = { Text("Game name") }, keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { apply() }))
            }, confirmButton = { DialogButton(onClick = { apply() }) { Text("Search") } },
            dismissButton = { DialogButton(onClick = { draft = ""; apply() }) { Text("Clear") } })
    }
}

/** The PC's power as a small lit label: on, asleep, starting. */
@Composable
internal fun PowerChip(status: PcStatus) {
    val p = Console.palette
    val (label, color) = when (status.power) {
        PcPower.ON, PcPower.DEMO -> (if (status.power == PcPower.DEMO) "Demo" else "PC on") to p.accent
        PcPower.OFF -> "Off or asleep" to p.warning
        PcPower.WAKING -> "Starting" to p.muted
        PcPower.NOT_CONFIGURED -> "Setup needed" to p.muted
        else -> "Checking" to p.muted
    }
    Row(Modifier.clip(Console.shapes.pill).background(color.copy(alpha = 0.12f)).padding(start = 4.dp, end = 12.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically) {
        StatusDot(color, pulsing = status.power == PcPower.WAKING || status.power == PcPower.CHECKING)
        Text(label, style = Console.type.micro, color = color, maxLines = 1)
    }
}

@Composable
private fun CoverTile(game: PcGame, cover: File?, artwork: ArtLoader, selected: Boolean, onFocus: () -> Unit, open: () -> Unit) {
    val p = Console.palette
    val shape = Console.shapes.medium
    TileFocus(selected, onFocus, Modifier.fillMaxWidth().aspectRatio(0.75f).testTag("pc-game:${game.id}")) { base, focused ->
        // Decode at the tile's real pixel size so covers stay sharp on dense screens.
        var edge by remember { mutableStateOf(0) }
        Box(base.cursor(focused, shape).clip(shape).background(p.surface).sheen(focused).clickable(role = Role.Button, onClick = open)
            .onSizeChanged { edge = maxOf(it.width, it.height) }) {
            val image = rememberArtwork(cover, artwork, edge)
            when {
                game.desktop -> DesktopArt(Modifier.fillMaxSize())
                image != null -> FadeInImage(image, game.name, Modifier.fillMaxSize())
                else -> CoverPlaceholder(game.name)
            }
        }
    }
}

/** The focused game, large: its art, its name and when it was last played from here. */
@Composable
private fun Spotlight(game: PcGame, record: PlayRecord?, image: (String?) -> File?, artwork: ArtLoader, modifier: Modifier) {
    val p = Console.palette
    val type = Console.type
    val shape = Console.shapes.large
    Box(modifier.panel(shape, p.surface.copy(alpha = 0.6f), p.hairline)) {
        val art = rememberArtwork(image(game.cover), artwork, 960)
        if (game.desktop) DesktopArt(Modifier.fillMaxSize())
        else if (art != null) FadeInImage(art, null, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to p.background.copy(alpha = 0.05f), 0.45f to p.background.copy(alpha = 0.35f),
            1f to p.background.copy(alpha = 0.95f))))
        Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.Bottom)) {
            Text(game.name, style = type.title, color = p.foreground, maxLines = 3, overflow = TextOverflow.Ellipsis)
            val played = game.lastPlayedAnywhere?.let { "Last played ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))}" }
            val time = PlayLog.formatPlaytime(game.totalPlaytime(record?.playtime ?: 0))?.let { " · $it" }.orEmpty()
            Text(if (game.desktop) "Stream your whole Windows desktop"
                else played?.plus(time) ?: if (game.playnite != null) "Not played yet" else "Not played from here yet",
                style = type.caption, color = p.muted, maxLines = 2)
            game.playnite?.let { facts ->
                val line = listOfNotNull(installState(game)) + facts.genres.take(3)
                if (line.isNotEmpty()) Text(line.joinToString(" · "), style = type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ButtonGlyph("A", strong = true)
                Text("Details", style = type.label, color = p.foreground)
            }
        }
    }
}

/** "Installing on your PC" or "Not installed on your PC"; null when it is installed or Playnite doesn't say. */
private fun installState(game: PcGame): String? = when {
    game.playnite?.installing == true -> "Installing on your PC"
    game.playnite?.installed == false -> "Not installed on your PC"
    else -> null
}

/** One game's page: artwork, when and how long it was played, its genres, and Play. Opened with A from the grid. */
@Composable
private fun GamePage(game: PcGame, record: PlayRecord?, status: PcStatus, action: HeroAction, image: (String?) -> File?, artwork: ArtLoader,
    play: () -> Unit, connectTailscale: () -> Unit, back: () -> Unit, modifier: Modifier, quick: @Composable () -> Unit = {}) {
    val p = Console.palette
    val type = Console.type
    val playFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(game.id) {
        inputMode.requestInputMode(InputMode.Keyboard)
        withFrameNanos { }
        runCatching { playFocus.requestFocus() }
    }
    Box(modifier.panel(Console.shapes.large, p.surface.copy(alpha = 0.6f), p.hairline).testTag("pc-game-page")) {
        val background = if (game.desktop) null else rememberArtwork(image(game.cover), artwork, 1280)
        if (background != null) FadeInImage(background, null, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(p.background.copy(alpha = 0.97f), p.background.copy(alpha = 0.82f),
            p.background.copy(alpha = 0.45f)))))
        Row(Modifier.fillMaxSize().padding(28.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
            val coverShape = Console.shapes.medium
            Box(Modifier.fillMaxHeight(0.94f).aspectRatio(0.75f).launchOrigin().cursor(true, coverShape, lift = false).clip(coverShape).background(p.surface)) {
                val cover = rememberArtwork(image(game.cover), artwork, 720)
                when {
                    game.desktop -> DesktopArt(Modifier.fillMaxSize())
                    cover != null -> FadeInImage(cover, game.name, Modifier.fillMaxSize())
                    else -> CoverPlaceholder(game.name)
                }
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                Text(if (game.desktop) "Apollo app" else "PC game", style = type.caption, color = p.secondary)
                // The title takes only the room the rest leaves, shrinking to fit, so Play and the preset line stay on screen.
                FitTitle(game.name, Modifier.weight(1f, fill = false))
                val date = DateFormat.getDateInstance(DateFormat.MEDIUM)
                if (game.desktop) Text("Streams your whole Windows desktop through Apollo's Desktop app, for anything that isn't one of your games.",
                    style = type.body, color = p.muted, maxLines = 3)
                else {
                    val facts = game.playnite
                    val here = record?.playtime ?: 0
                    Fact("Last played", listOfNotNull(record?.lastPlayed?.takeIf { it > 0 }, game.lastPlayedAnywhere).maxOrNull()?.let { date.format(Date(it)) }
                        ?: if (facts != null) "Never" else "Not from here yet")
                    // Playnite counts every session on the PC, at the desk and streamed; the handheld only its own.
                    val fromHere = PlayLog.formatPlaytime(here)?.takeIf { facts != null && facts.playtime > here }?.let { " · $it from here" }.orEmpty()
                    Fact("Playtime", PlayLog.formatPlaytime(game.totalPlaytime(here))?.plus(fromHere) ?: if (facts != null) "None yet" else "None from here yet")
                    facts?.genres?.takeIf { it.isNotEmpty() }?.let { Fact("Genres", it.take(4).joinToString(", ")) }
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PowerChip(status)
                    Text(when {
                        action == HeroAction.CONNECT_TAILSCALE -> "You're away from home and no VPN is on."
                        installState(game) != null -> installState(game)!!
                        status.streamReady -> "Ready to stream"
                        else -> "Play wakes the PC first"
                    }, style = type.caption, color = p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val needsVpn = action == HeroAction.CONNECT_TAILSCALE
                    HubButton(when {
                        needsVpn -> "Connect Tailscale"
                        action == HeroAction.PREPARING -> "Starting…"
                        status.streamReady -> "Play"
                        else -> "Wake & Play"
                    }, if (needsVpn) connectTailscale else play, Modifier.focusRequester(playFocus).testTag("pc-game-play"),
                        enabled = action != HeroAction.PREPARING, primary = true, icon = if (needsVpn) ConsoleIcons.Route else ConsoleIcons.Play)
                    HubButton("Back", back, Modifier.testTag("pc-game-back"), icon = ConsoleIcons.Back)
                }
                // Resolution, frame rate and bitrate for this game, right under Play.
                quick()
            }
        }
    }
}

/** A game's title in the display face, at most two lines, stepping the size down until it fits the room it is given. */
@Composable
private fun FitTitle(name: String, modifier: Modifier) {
    val base = Console.type.display
    var scale by remember(name) { mutableStateOf(1f) }
    var ready by remember(name) { mutableStateOf(false) }
    Text(name, modifier.drawWithContent { if (ready) drawContent() },
        style = base.copy(fontSize = base.fontSize * scale, lineHeight = if (base.lineHeight.isSpecified) base.lineHeight * scale else base.lineHeight),
        color = Console.palette.foreground, maxLines = 2, overflow = TextOverflow.Ellipsis,
        onTextLayout = { layout ->
            if (layout.hasVisualOverflow && scale > 0.55f) scale -= 0.08f else ready = true
        })
}

@Composable
private fun Fact(label: String, value: String) {
    val p = Console.palette
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = Console.type.caption, color = p.muted)
        Text(value, style = Console.type.label, color = p.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** PocketHub's own artwork for the Desktop tile: a monitor on a stand, in the theme's colours. */
@Composable
internal fun DesktopArt(modifier: Modifier) {
    val p = Console.palette
    Box(modifier.background(Brush.linearGradient(listOf(p.secondary.copy(alpha = 0.28f), p.surface))), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize(0.62f).aspectRatio(1.2f)) {
            val w = size.width; val h = size.height; val line = w * 0.05f
            val screen = Size(w * 0.9f, h * 0.62f)
            val origin = Offset((w - screen.width) / 2, h * 0.08f)
            drawRoundRect(p.foreground.copy(alpha = 0.12f), origin, screen, CornerRadius(w * 0.05f))
            drawRoundRect(p.foreground, origin, screen, CornerRadius(w * 0.05f), style = Stroke(line))
            // A small window and taskbar inside the screen.
            drawRoundRect(p.accent, Offset(origin.x + screen.width * 0.14f, origin.y + screen.height * 0.18f),
                Size(screen.width * 0.42f, screen.height * 0.38f), CornerRadius(w * 0.02f))
            drawLine(p.accent.copy(alpha = 0.7f), Offset(origin.x + line * 1.5f, origin.y + screen.height * 0.84f),
                Offset(origin.x + screen.width - line * 1.5f, origin.y + screen.height * 0.84f), line * 0.8f)
            val neck = origin.y + screen.height
            drawLine(p.foreground, Offset(w / 2, neck), Offset(w / 2, h * 0.86f), line)
            drawLine(p.foreground, Offset(w * 0.3f, h * 0.9f), Offset(w * 0.7f, h * 0.9f), line)
        }
    }
}
