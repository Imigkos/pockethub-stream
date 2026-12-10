@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.ConnectionMode
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.platform.ArtworkMemory
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.GbaGame

/** What the Playnite card's main action does right now. */
internal enum class HeroAction(val label: String) {
    PREPARING("Preparing…"), SET_UP_PLAYNITE("Set up Playnite"), SET_UP_CONNECTION("Set up connection"),
    CONNECT_TAILSCALE("Connect Tailscale"), PLAY("Play now"), WAKE("Wake & Play"), BROWSE("Choose a game"), RESUME("Resume")
}

/** What the Playnite card shows once the PC has synced its library: the last game played and how many there are. */
internal data class PcHero(val title: String, val detail: String, val count: Int, val art: java.io.File?)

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

/** Home destinations that can hold focus; restored when returning to Home. */
internal enum class HomeFocus { PLAYNITE, CONTINUE, APPS, EMULATION }

@Composable
internal fun HomeScreen(gba: GbaViewModel, status: PcStatus, config: HubSettings, route: PlayLocation?, action: HeroAction, focus: HomeFocus,
    onFocus: (HomeFocus) -> Unit, onHero: () -> Unit, onContinue: (GbaGame) -> Unit,
    onApps: () -> Unit, onEmulation: () -> Unit, modifier: Modifier = Modifier, pc: PcHero? = null, artwork: ArtworkMemory? = null,
    onQuit: (() -> Unit)? = null) {
    Row(modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        PlayniteHero(status, config, route, action, focus == HomeFocus.PLAYNITE, { onFocus(HomeFocus.PLAYNITE) }, onHero,
            Modifier.weight(0.54f).fillMaxHeight(), pc, artwork, onQuit)
        Column(Modifier.weight(0.46f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ContinueTile(gba, focus == HomeFocus.CONTINUE, { onFocus(HomeFocus.CONTINUE) }, onContinue, onEmulation,
                Modifier.weight(1f).fillMaxWidth())
            Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                HomeDestination("Browse apps", "apps", focus == HomeFocus.APPS, { onFocus(HomeFocus.APPS) }, onApps,
                    Modifier.weight(1f).fillMaxHeight())
                HomeDestination("Emulation", "emulation", focus == HomeFocus.EMULATION, { onFocus(HomeFocus.EMULATION) }, onEmulation,
                    Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** The last game you played, ready to resume with one press. Empty until a game is launched from Emulation. */
@Composable
private fun ContinueTile(gba: GbaViewModel, selected: Boolean, onFocus: () -> Unit, onContinue: (GbaGame) -> Unit,
    onEmulation: () -> Unit, modifier: Modifier) {
    val state by gba.state.collectAsStateWithLifecycle()
    val server by gba.server.collectAsStateWithLifecycle()
    LaunchedEffect(gba) { gba.warm() }
    val game = state.recent.firstOrNull()
    val entry = remember(game, server.entries) { game?.let { g -> server.entries.firstOrNull { it.local?.documentId == g.documentId } } }
    TileFocus(selected, onFocus, modifier.testTag("home-continue")) { base, focused ->
        Row(base.clip(RoundedCornerShape(24.dp)).background(Panel.copy(alpha = if (focused) 0.85f else 0.6f))
            .focusRing(focused, RoundedCornerShape(24.dp))
            .clickable(role = Role.Button) { if (game == null) onEmulation() else onContinue(game) }.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.fillMaxHeight().aspectRatio(0.75f), contentAlignment = Alignment.Center) {
                if (entry?.remote?.cover?.isNotBlank() == true) GameArtwork(entry, gba, Modifier.fillMaxSize(), scale = ContentScale.Crop)
                else ConsoleArtwork(game?.platformSlug ?: "generic", Modifier.fillMaxWidth())
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (game == null) "Continue" else ConsoleLibrary.name(game.platformSlug), color = Muted, fontSize = 12.sp)
                Text(game?.let { entry?.title ?: it.title } ?: "No game yet", fontSize = 22.sp, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 26.sp)
                val note = state.error.takeIf { game != null } ?: if (game == null) "Your last emulated game will wait here." else null
                if (note != null) Text(note, color = if (state.error != null && game != null) Coral else Muted, fontSize = 12.sp, maxLines = 2,
                    overflow = TextOverflow.Ellipsis)
                Spacer(Modifier.height(4.dp))
                Text(if (game == null) "Open Emulation" else "Continue", color = if (focused) Ink else Lime, fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold, modifier = Modifier.clip(RoundedCornerShape(10.dp))
                        .background(if (focused) Lime else Lime.copy(alpha = 0.12f)).padding(horizontal = 14.dp, vertical = 8.dp))
            }
        }
    }
}

@Composable
private fun PlayniteHero(status: PcStatus, config: HubSettings, route: PlayLocation?, action: HeroAction,
    selected: Boolean, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier, pc: PcHero? = null, artwork: ArtworkMemory? = null,
    onQuit: (() -> Unit)? = null) {
    val p = LocalConsolePalette.current
    val color = when (status.power) { PcPower.ON, PcPower.DEMO -> p.accent; PcPower.OFF -> p.warning; else -> p.muted }
    val label = when (status.power) {
        PcPower.ON -> "PC on"; PcPower.OFF -> "Off or asleep"; PcPower.WAKING -> "Starting"; PcPower.CHECKING -> "Checking"
        PcPower.UNKNOWN -> "Status unknown"; PcPower.DEMO -> "Demo"; PcPower.NOT_CONFIGURED -> "Setup needed"
    }
    TileFocus(selected, onFocus, modifier) { base, focused ->
        BoxWithConstraints(base.clip(RoundedCornerShape(28.dp)).background(p.surface.copy(alpha = 0.45f))
            .focusRing(focused, RoundedCornerShape(28.dp), idle = p.foreground.copy(alpha = 0.12f))
            .onPreviewKeyEvent { key ->
                // X closes the game running on the PC, the same button that pins in the app grid.
                if (onQuit != null && key.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_BUTTON_X) {
                    if (key.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP) onQuit()
                    true
                } else false
            }
            .combinedClickable(enabled = action != HeroAction.PREPARING, onClick = onClick)) {
            val compact = maxHeight < 210.dp
            var art by remember(pc?.art?.path) { mutableStateOf<ImageBitmap?>(null) }
            LaunchedEffect(pc?.art?.path, artwork) {
                art = try { pc?.art?.let { file -> artwork?.load(file, 960) } } catch (e: Exception) { if (e is CancellationException) throw e; null }
            }
            art?.let { image ->
                FadeInImage(image, null, Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.background.copy(alpha = 0.35f), p.background.copy(alpha = 0.9f)))))
            }
            if (art == null) Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.85f, size.height * 0.5f)
                drawCircle(p.secondary.copy(alpha = 0.05f), size.height * 0.7f, center)
                drawCircle(p.secondary.copy(alpha = 0.08f), size.height * 0.48f, center)
                val arm = 34.dp.toPx(); val back = 12.dp.toPx()
                drawPath(Path().apply {
                    moveTo(center.x - back, center.y - arm); lineTo(center.x + arm, center.y); lineTo(center.x - back, center.y + arm); close()
                }, p.accent.copy(alpha = 0.16f))
            }
            Column(Modifier.fillMaxSize().padding(if (compact) 18.dp else 28.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(color, pulsing = status.power == PcPower.WAKING || status.power == PcPower.CHECKING); Spacer(Modifier.width(7.dp))
                    Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    val where = if (config.demo) "Preview"
                        else (if (config.connectionMode == ConnectionMode.AUTO) "Auto, " else "") + (route?.label ?: "detecting")
                    Text(where, color = p.muted, fontSize = 11.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
                    if (pc == null) {
                        if (!compact) Text("Your PC library", color = p.muted, fontSize = 12.sp)
                        Text("Playnite", color = p.foreground, fontSize = if (compact) 34.sp else 48.sp, fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-1.6).sp, maxLines = 1)
                        if (!compact) Text("Pick up where you left off.", color = p.muted, fontSize = 13.sp)
                    } else {
                        Text(if (onQuit != null) "Running on your PC" else "Playnite · ${pc.count} ${if (pc.count == 1) "game" else "games"}",
                            color = if (onQuit != null) p.accent else p.muted, fontSize = 12.sp, fontWeight = if (onQuit != null) FontWeight.SemiBold else null)
                        Text(pc.title, color = p.foreground, fontSize = if (compact) 26.sp else 34.sp, fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.8).sp, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = if (compact) 30.sp else 38.sp)
                        if (!compact) Text(pc.detail, color = p.muted, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.background(p.accent, RoundedCornerShape(12.dp))
                            .padding(horizontal = 20.dp, vertical = if (compact) 10.dp else 13.dp)) {
                            Text(if (onQuit != null) "A  Resume" else action.label, color = p.background, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                        if (onQuit != null) Box(Modifier.clip(RoundedCornerShape(12.dp)).background(p.warning.copy(alpha = 0.16f))
                            .clickable(role = Role.Button, onClick = onQuit)
                            .padding(horizontal = 18.dp, vertical = if (compact) 10.dp else 13.dp)) {
                            Text("X  Quit on PC", color = p.warning, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        }
                    }
                    val detail = if (action == HeroAction.CONNECT_TAILSCALE) "You're away from home and no VPN is on." else status.detail
                    if (!compact) Text(detail, color = p.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
