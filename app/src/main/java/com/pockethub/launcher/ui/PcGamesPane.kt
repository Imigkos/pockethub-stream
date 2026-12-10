@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.PcLibraryState
import com.pockethub.launcher.data.DesktopApp
import com.pockethub.launcher.data.PcGame
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import com.pockethub.launcher.platform.ArtworkMemory
import kotlinx.coroutines.CancellationException
import java.io.File
import java.text.DateFormat
import java.util.Date

/** Your Playnite library, one tile per game. A starts the focused game, waking the PC first if needed. */
@Composable
internal fun PcGamesPane(state: PcLibraryState, status: PcStatus, action: HeroAction, image: (String?) -> File?, artwork: ArtworkMemory,
    selected: String?, select: (String) -> Unit, play: (PcGame) -> Unit, refresh: () -> Unit, connectTailscale: () -> Unit,
    openSettings: () -> Unit, modifier: Modifier = Modifier) {
    // Desktop leads the list once there is a library, so the whole PC is one press away too.
    val games = state.library?.games?.takeIf { it.isNotEmpty() }?.let { listOf(DesktopApp) + it }.orEmpty()
    val current = games.firstOrNull { it.id == selected } ?: games.firstOrNull()
    LaunchedEffect(games, selected) { if (games.isNotEmpty() && games.none { it.id == selected }) select(games.first().id) }
    LaunchedEffect(Unit) { refresh() }
    // A opens a game's page first; Play there starts it. B returns to the grid on the same tile.
    var opened by rememberSaveable { mutableStateOf<String?>(null) }
    val openGame = games.firstOrNull { it.id == opened }
    BackHandler(enabled = openGame != null) { opened = null }
    // The game page slides in from the right and the grid returns from the left.
    Entrance(openGame?.id ?: "", modifier, from = if (openGame != null) 1 else -1, animateFirst = false) {
    if (openGame != null) GamePage(openGame, status, action, image, artwork, { play(openGame) }, connectTailscale, { opened = null }, Modifier.fillMaxSize())
    else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PC games", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            PowerChip(status)
            Spacer(Modifier.weight(1f))
            val note = when {
                state.syncing -> "Refreshing…"
                state.error != null && games.isNotEmpty() -> "Showing saved list"
                games.isNotEmpty() -> "${games.size - 1} ${if (games.size == 2) "game" else "games"}"
                else -> ""
            }
            if (state.syncing) CircularProgressIndicator(Modifier.size(14.dp), color = Second, strokeWidth = 2.dp)
            Text(note, color = Muted, fontSize = 11.sp)
            if (action == HeroAction.CONNECT_TAILSCALE) HubButton("Connect Tailscale", connectTailscale)
            HubButton("Refresh", refresh, Modifier.testTag("pc-games-refresh"), enabled = !state.syncing)
        }
        if (games.isEmpty()) Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Text(if (state.syncing) "Loading your games…" else "No PC games yet", fontSize = 23.sp)
            Text(state.error ?: "Your Playnite library appears here once the add-on on your PC has synced it.", color = Muted, fontSize = 13.sp)
            HubButton("Open settings", openSettings)
        } else Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            if (current != null) GameDetails(current, image, artwork, Modifier.weight(0.38f).fillMaxHeight())
            val grid = rememberLazyGridState()
            LazyVerticalGrid(columns = GridCells.Adaptive(118.dp), state = grid, modifier = Modifier.weight(0.62f).fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(6.dp)) {
                items(games, key = { it.id }) { game ->
                    GameTile(game, image(game.cover), artwork, selected == game.id, { select(game.id) }, { select(game.id); opened = game.id })
                }
            }
        }
    }
    }
}

@Composable
private fun PowerChip(status: PcStatus) {
    val p = LocalConsolePalette.current
    val (label, color) = when (status.power) {
        PcPower.ON, PcPower.DEMO -> (if (status.power == PcPower.DEMO) "Demo" else "PC on") to p.accent
        PcPower.OFF -> "Off or asleep" to p.warning
        PcPower.WAKING -> "Starting" to p.muted
        PcPower.NOT_CONFIGURED -> "Setup needed" to p.muted
        else -> "Checking" to p.muted
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        StatusDot(color, pulsing = status.power == PcPower.WAKING || status.power == PcPower.CHECKING); Spacer(Modifier.width(6.dp))
        Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun rememberArtwork(file: File?, artwork: ArtworkMemory, maxEdge: Int): ImageBitmap? {
    var bitmap by remember(file?.path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(file?.path) {
        bitmap = try { file?.let { artwork.load(it, maxEdge) } } catch (e: Exception) { if (e is CancellationException) throw e; null }
    }
    return bitmap
}

@Composable
private fun GameTile(game: PcGame, cover: File?, artwork: ArtworkMemory, selected: Boolean, onFocus: () -> Unit, open: () -> Unit) {
    TileFocus(selected, onFocus, Modifier.fillMaxWidth().aspectRatio(0.75f).testTag("pc-game:${game.id}")) { base, focused ->
        Box(base.clip(RoundedCornerShape(16.dp)).background(Panel)
            .focusRing(focused, RoundedCornerShape(16.dp), 3.dp, Muted.copy(alpha = 0.18f))
            .clickable(role = Role.Button, onClick = open)) {
            val image = rememberArtwork(cover, artwork, 360)
            if (game.desktop) DesktopArt(Modifier.fillMaxSize())
            else if (image != null) FadeInImage(image, game.name, Modifier.fillMaxSize())
            else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Lime.copy(alpha = 0.16f), Panel))).padding(10.dp),
                contentAlignment = Alignment.BottomStart) {
                Text(game.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
            }
            if (!game.playable) Text("Not in Apollo", color = Cream, fontSize = 10.sp, modifier = Modifier.align(Alignment.TopStart).padding(6.dp)
                .clip(RoundedCornerShape(6.dp)).background(Ink.copy(alpha = 0.8f)).padding(horizontal = 6.dp, vertical = 3.dp))
            if (game.favorite) Text("★", color = Second, fontSize = 13.sp, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
        }
    }
}

@Composable
private fun GameDetails(game: PcGame, image: (String?) -> File?, artwork: ArtworkMemory, modifier: Modifier) {
    val p = LocalConsolePalette.current
    Box(modifier.clip(RoundedCornerShape(24.dp)).background(p.surface.copy(alpha = 0.55f))) {
        val art = rememberArtwork(image(game.background) ?: image(game.cover), artwork, 960)
        if (game.desktop) DesktopArt(Modifier.fillMaxSize())
        else if (art != null) FadeInImage(art, null, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.background.copy(alpha = 0.15f), p.background.copy(alpha = 0.92f)))))
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
            listOfNotNull(game.platform, game.source).distinct().joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                Text(it, color = p.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(game.name, color = p.foreground, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 28.sp)
            val played = game.lastPlayed?.let { "Last played ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))}" }
            Text(if (game.desktop) "Stream your whole Windows desktop" else listOfNotNull(game.playtime, played).joinToString(" · "),
                color = p.muted, fontSize = 12.sp, maxLines = 2)
            Spacer(Modifier.height(4.dp))
            if (!game.playable) Text("Not in Apollo yet", color = p.warning, fontSize = 12.sp)
            Text("A  Details", color = p.background, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(p.accent).padding(horizontal = 14.dp, vertical = 9.dp))
        }
    }
}

/** One game's page: artwork, what Playnite knows about it, and Play. Opened with A from the grid. */
@Composable
private fun GamePage(game: PcGame, status: PcStatus, action: HeroAction, image: (String?) -> File?, artwork: ArtworkMemory,
    play: () -> Unit, connectTailscale: () -> Unit, back: () -> Unit, modifier: Modifier) {
    val p = LocalConsolePalette.current
    val playFocus = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(game.id) {
        inputMode.requestInputMode(InputMode.Keyboard)
        withFrameNanos { }
        runCatching { playFocus.requestFocus() }
    }
    Box(modifier.clip(RoundedCornerShape(28.dp)).background(p.surface.copy(alpha = 0.55f)).testTag("pc-game-page")) {
        val background = rememberArtwork(image(game.background), artwork, 1280)
        if (background != null) FadeInImage(background, null, Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(listOf(p.background.copy(alpha = 0.95f), p.background.copy(alpha = 0.55f)))))
        Row(Modifier.fillMaxSize().padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight(0.92f).aspectRatio(0.75f).clip(RoundedCornerShape(18.dp)).background(Panel)) {
                val cover = rememberArtwork(image(game.cover), artwork, 720)
                if (game.desktop) DesktopArt(Modifier.fillMaxSize())
                else if (cover != null) FadeInImage(cover, game.name, Modifier.fillMaxSize())
                else Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Lime.copy(alpha = 0.16f), Panel))))
            }
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                listOfNotNull(game.platform, game.source).distinct().joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                    Text(it, color = p.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(game.name, color = p.foreground, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, maxLines = 3,
                    overflow = TextOverflow.Ellipsis, lineHeight = 36.sp, letterSpacing = (-0.6).sp)
                val date = DateFormat.getDateInstance(DateFormat.MEDIUM)
                if (game.desktop) Text("Streams your whole Windows desktop through Apollo's Desktop app, for anything that isn't in Playnite.",
                    color = p.muted, fontSize = 13.sp, maxLines = 3)
                else Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Fact("Playtime", if (game.playtimeMinutes <= 0) "Not played yet" else if (game.playtimeMinutes < 60) "${game.playtimeMinutes} min"
                        else "${game.playtimeMinutes / 60} h ${game.playtimeMinutes % 60} min")
                    Fact("Last played", game.lastPlayed?.let { date.format(Date(it)) } ?: "Never")
                    game.added?.let { Fact("Added", date.format(Date(it))) }
                    Fact("On the PC", if (game.installed) "Installed" else "Not installed")
                    if (game.favorite) Fact("Favourite", "★")
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    PowerChip(status)
                    Text(when {
                        !game.playable -> "Not in Apollo yet. Add it with ApolloSync in Playnite."
                        action == HeroAction.CONNECT_TAILSCALE -> "You're away from home and no VPN is on."
                        status.streamReady -> "Ready to stream"
                        else -> "Play wakes the PC first"
                    }, color = p.muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    val needsVpn = action == HeroAction.CONNECT_TAILSCALE && game.playable
                    HubButton(when {
                        needsVpn -> "Connect Tailscale"
                        action == HeroAction.PREPARING -> "Starting…"
                        status.streamReady -> "Play"
                        else -> "Wake & Play"
                    }, if (needsVpn) connectTailscale else play, Modifier.focusRequester(playFocus).testTag("pc-game-play"),
                        enabled = game.playable && action != HeroAction.PREPARING, selected = true)
                    HubButton("Back", back, Modifier.testTag("pc-game-back"))
                }
            }
        }
    }
}

@Composable
private fun Fact(label: String, value: String) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, color = Muted, fontSize = 13.sp, modifier = Modifier.width(96.dp))
        Text(value, color = Cream, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

/** PocketHub's own artwork for the Desktop tile: a monitor on a stand, in the theme's colours. */
@Composable
internal fun DesktopArt(modifier: Modifier) {
    val p = LocalConsolePalette.current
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
