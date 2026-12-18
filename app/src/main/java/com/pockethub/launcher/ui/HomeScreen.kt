package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.ConnectionMode
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.platform.ArtworkMemory
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.GbaGame
import kotlinx.coroutines.CancellationException

internal fun heroAction(status: PcStatus, config: HubSettings, route: PlayLocation?, busy: Boolean, configured: Boolean, vpnActive: Boolean?,
    library: Boolean = false) = when {
    busy -> HeroAction.PREPARING
    !configured && !config.demo -> HeroAction.SET_UP_PLAYNITE
    status.power == PcPower.NOT_CONFIGURED -> HeroAction.SET_UP_CONNECTION
    // With a synced library the card opens the game list; each game handles wake and Tailscale itself.
    library -> HeroAction.BROWSE
    // Away from home with no VPN, a wake cannot reach the PC: offer the fix instead of a failing wake.
    !config.demo && route == PlayLocation.REMOTE && vpnActive == false && !status.streamReady -> HeroAction.CONNECT_TAILSCALE
    status.streamReady -> HeroAction.PLAY
    else -> HeroAction.WAKE
}

/**
 * Home's wiring: reads the last emulated game and the PC's artwork, then draws the three bays
 * (HomeBays.kt). [apps] feeds the Apps bay's glimpse of icons.
 */
@Composable
internal fun HomeScreen(gba: GbaViewModel, status: PcStatus, config: HubSettings, route: PlayLocation?, action: HeroAction, focus: HomeFocus,
    onFocus: (HomeFocus) -> Unit, onHero: () -> Unit, onContinue: (GbaGame) -> Unit,
    onApps: () -> Unit, onEmulation: () -> Unit, modifier: Modifier = Modifier, pc: PcHero? = null, artwork: ArtworkMemory? = null,
    onQuit: (() -> Unit)? = null, apps: AppsBay = AppsBay(emptyList(), 0), onForceClose: (() -> Unit)? = null,
    onStayAwake: (() -> Unit)? = null, onStreamSettings: (() -> Unit)? = null) {
    val state by gba.state.collectAsStateWithLifecycle()
    val server by gba.server.collectAsStateWithLifecycle()
    LaunchedEffect(gba) { gba.warm() }
    val game = state.recent.firstOrNull()
    val entry = remember(game, server.entries) { game?.let { g -> server.entries.firstOrNull { it.local?.documentId == g.documentId } } }
    var art by remember(pc?.art?.path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(pc?.art?.path, artwork) {
        art = try { pc?.art?.let { file -> artwork?.load(file, 960) } } catch (e: Exception) { if (e is CancellationException) throw e; null }
    }
    val where = if (config.demo) "Preview"
        else (if (config.connectionMode == ConnectionMode.AUTO) "Auto, " else "") + (route?.label ?: "detecting")
    val emulation = ContinueBay(game?.platformSlug ?: "generic", game?.let { entry?.title ?: it.title },
        game?.let { ConsoleLibrary.name(it.platformSlug) }, state.error.takeIf { game != null }, state.error != null && game != null)
    val found = entry?.takeIf { it.remote?.cover?.isNotBlank() == true }
    val coverArt: @Composable (Modifier) -> Unit = { m -> if (found != null) GameArtwork(found, gba, m, scale = ContentScale.Crop) }
    val cover = if (found != null) coverArt else null
    val sleepsAt = if (config.demo) null else PocketHubPc.clock(status.pcApp?.sleepAt)
    HomeBays(PcBay(status, where, action, pc, onQuit != null, sleepsAt), art, emulation, cover, apps, focus, onFocus, onHero, onQuit, onForceClose, onStayAwake,
        onStreamSettings = onStreamSettings, onContinue = { if (game == null) onEmulation() else onContinue(game) }, onEmulation = onEmulation, onApps = onApps,
        modifier = modifier.padding(4.dp))
}
