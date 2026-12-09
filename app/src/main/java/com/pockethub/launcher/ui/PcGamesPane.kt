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
import androidx.compose.runtime.*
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
import com.pockethub.launcher.data.PcGame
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
    val games = state.library?.games.orEmpty()
    val current = games.firstOrNull { it.id == selected } ?: games.firstOrNull()
    LaunchedEffect(games, selected) { if (games.isNotEmpty() && games.none { it.id == selected }) select(games.first().id) }
    LaunchedEffect(Unit) { refresh() }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PC games", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            PowerChip(status)
            Spacer(Modifier.weight(1f))
            val note = when {
                state.syncing -> "Refreshing…"
                state.error != null && games.isNotEmpty() -> "Showing saved list"
                games.isNotEmpty() -> "${games.size} ${if (games.size == 1) "game" else "games"}"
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
            if (current != null) GameDetails(current, status, action, image, artwork, Modifier.weight(0.38f).fillMaxHeight())
            val grid = rememberLazyGridState()
            LazyVerticalGrid(columns = GridCells.Adaptive(118.dp), state = grid, modifier = Modifier.weight(0.62f).fillMaxHeight(),
                horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(6.dp)) {
                items(games, key = { it.id }) { game ->
                    GameTile(game, image(game.cover), artwork, selected == game.id, { select(game.id) }, { play(game) })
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
        Box(Modifier.size(7.dp).background(color, CircleShape)); Spacer(Modifier.width(6.dp))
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
            .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Muted.copy(alpha = 0.18f), RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = open)) {
            val image = rememberArtwork(cover, artwork, 360)
            if (image != null) Image(image, game.name, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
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
private fun GameDetails(game: PcGame, status: PcStatus, action: HeroAction, image: (String?) -> File?, artwork: ArtworkMemory, modifier: Modifier) {
    val p = LocalConsolePalette.current
    Box(modifier.clip(RoundedCornerShape(24.dp)).background(p.surface.copy(alpha = 0.55f))) {
        val art = rememberArtwork(image(game.background) ?: image(game.cover), artwork, 960)
        if (art != null) Image(art, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.background.copy(alpha = 0.15f), p.background.copy(alpha = 0.92f)))))
        Column(Modifier.fillMaxSize().padding(18.dp), verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom)) {
            listOfNotNull(game.platform, game.source).distinct().joinToString(" · ").takeIf { it.isNotEmpty() }?.let {
                Text(it, color = p.muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(game.name, color = p.foreground, fontSize = 24.sp, fontWeight = FontWeight.SemiBold, maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 28.sp)
            val played = game.lastPlayed?.let { "Last played ${DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(it))}" }
            Text(listOfNotNull(game.playtime, played).joinToString(" · "), color = p.muted, fontSize = 12.sp, maxLines = 2)
            Spacer(Modifier.height(4.dp))
            val label = when {
                !game.playable -> "Add it with ApolloSync to play"
                action == HeroAction.CONNECT_TAILSCALE -> "Connect Tailscale first"
                action == HeroAction.PREPARING -> "Starting…"
                status.streamReady -> "A  Play now"
                else -> "A  Wake & Play"
            }
            Text(label, color = if (game.playable) p.background else p.foreground, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(if (game.playable) p.accent else p.surface).padding(horizontal = 14.dp, vertical = 9.dp))
        }
    }
}
