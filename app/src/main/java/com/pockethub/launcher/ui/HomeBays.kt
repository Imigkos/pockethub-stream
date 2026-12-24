@file:OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
package com.pockethub.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.lerp
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.launcher.platform.InstalledApp

/*
 * Home: three bays side by side, one for each library, kept separate on purpose. The bay holding
 * the cursor opens wide and shows everything it knows; the other two fold down to their art and
 * name. PC streams games from your computer, Emulation resumes your last game or opens the
 * console shelf, and Apps opens the Android app library.
 */

/** What the Playnite card's main action does right now. */
internal enum class HeroAction(val label: String) {
    PREPARING("Preparing…"), SET_UP_PLAYNITE("Set up Playnite"), SET_UP_CONNECTION("Set up connection"),
    CONNECT_TAILSCALE("Connect Tailscale"), PLAY("Play now"), WAKE("Wake & Play"), BROWSE("Choose a game"), RESUME("Resume")
}

/** What the Playnite card shows once the PC has synced its library: the last game played and how many there are. */
internal data class PcHero(val title: String, val detail: String, val count: Int, val art: java.io.File?)

/** Home destinations that can hold focus; restored when returning to Home. */
internal enum class HomeFocus { PLAYNITE, CONTINUE, APPS, EMULATION }

/**
 * The PC bay: the PC's status, where you are playing from, the main action and the game it would start. [sleepsAt] is
 * the time the PocketHub PC app will put the PC to sleep after the last stream ("21:40"), which the bay offers to stop.
 */
internal data class PcBay(val status: PcStatus, val where: String, val action: HeroAction, val hero: PcHero?, val running: Boolean,
    val sleepsAt: String? = null)

/** The last emulated game, or none yet. [title] is null until a game has been played from Emulation. */
internal data class ContinueBay(val slug: String, val title: String?, val console: String?, val note: String?, val failed: Boolean)

/** A few apps to show on the Apps bay, and how many there are in all. */
internal data class AppsBay(val apps: List<InstalledApp>, val total: Int)

private enum class Bay { PC, EMULATION, APPS }

private val HomeFocus.bay: Bay get() = when (this) {
    HomeFocus.PLAYNITE -> Bay.PC
    HomeFocus.CONTINUE, HomeFocus.EMULATION -> Bay.EMULATION
    HomeFocus.APPS -> Bay.APPS
}

@Composable
internal fun HomeBays(pc: PcBay, pcArt: ImageBitmap?, emulation: ContinueBay, continueArt: (@Composable (Modifier) -> Unit)?, apps: AppsBay,
    focus: HomeFocus, onFocus: (HomeFocus) -> Unit, onHero: () -> Unit, onQuit: (() -> Unit)?, onForceClose: (() -> Unit)?, onStayAwake: (() -> Unit)?,
    onStreamSettings: (() -> Unit)? = null, onContinue: () -> Unit,
    onEmulation: () -> Unit, onApps: () -> Unit, modifier: Modifier = Modifier) {
    val open = focus.bay
    val reduced = Console.reducedMotion
    @Composable
    fun expansion(bay: Bay) = animateFloatAsState(if (open == bay) 1f else 0f, if (reduced) snap() else settle(), label = "bay-${bay.name}")
    val pcOpen by expansion(Bay.PC)
    val emulationOpen by expansion(Bay.EMULATION)
    val appsOpen by expansion(Bay.APPS)
    // Room below and around for the cursor's glow: the bays fill the page otherwise.
    Row(modifier.padding(start = 2.dp, end = 2.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        PcBayCard(pc, pcArt, pcOpen, focus == HomeFocus.PLAYNITE, { onFocus(HomeFocus.PLAYNITE) }, onHero, onQuit, onForceClose, onStayAwake, onStreamSettings,
            Modifier.weight(1f + 1.35f * pcOpen).fillMaxHeight().zIndex(if (open == Bay.PC) 1f else 0f))
        EmulationBayCard(emulation, continueArt, emulationOpen, focus, onFocus, onContinue, onEmulation,
            Modifier.weight(1f + 1.35f * emulationOpen).fillMaxHeight().zIndex(if (open == Bay.EMULATION) 1f else 0f))
        AppsBayCard(apps, appsOpen, focus == HomeFocus.APPS, { onFocus(HomeFocus.APPS) }, onApps,
            Modifier.weight(1f + 1.35f * appsOpen).fillMaxHeight().zIndex(if (open == Bay.APPS) 1f else 0f))
    }
}

/** Fades details in as a bay opens, and folds them away as it closes. */
@Composable
private fun Details(visible: Boolean, content: @Composable ColumnScope.() -> Unit) {
    val reduced = Console.reducedMotion
    AnimatedVisibility(visible, enter = if (reduced) EnterTransition.None else fadeIn(tween(220, delayMillis = 90)) + expandVertically(tween(260)),
        exit = if (reduced) ExitTransition.None else fadeOut(tween(120)) + shrinkVertically(tween(220))) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp), content = content)
    }
}

/** The pill that names what A does on a bay. */
@Composable
private fun ActionPill(button: String, label: String, focused: Boolean, modifier: Modifier = Modifier, tone: Color = Console.palette.accent) {
    val p = Console.palette
    val strong = focused || tone == p.accent
    Row(modifier.clip(Console.shapes.small).background(if (focused) tone else tone.copy(alpha = 0.16f))
        .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (focused) Box(Modifier.size(22.dp).clip(Console.shapes.pill).background(p.onAccent), contentAlignment = Alignment.Center) {
            Text(button, style = Console.type.micro, color = tone)
        } else ButtonGlyph(button, strong = strong)
        Text(label, style = Console.type.label, color = if (focused) p.onAccent else tone, maxLines = 1)
    }
}

private fun powerLabel(power: PcPower) = when (power) {
    PcPower.ON -> "PC on"; PcPower.OFF -> "Off or asleep"; PcPower.WAKING -> "Starting"; PcPower.CHECKING -> "Checking"
    PcPower.UNKNOWN -> "Status unknown"; PcPower.DEMO -> "Demo"; PcPower.NOT_CONFIGURED -> "Setup needed"
}

@Composable
private fun PcBayCard(bay: PcBay, art: ImageBitmap?, open: Float, selected: Boolean, onFocus: () -> Unit, onHero: () -> Unit, onQuit: (() -> Unit)?,
    onForceClose: (() -> Unit)?, onStayAwake: (() -> Unit)?, onStreamSettings: (() -> Unit)?, modifier: Modifier) {
    val p = Console.palette
    val type = Console.type
    // X quits a running game; with none running, X stops the PC's coming sleep. Touch reaches both pills.
    val stayAwake = onStayAwake?.takeIf { bay.sleepsAt != null }
    val onX = if (bay.running && onQuit != null) onQuit else stayAwake
    val shape = Console.shapes.large
    val status = bay.status
    val tone = when (status.power) { PcPower.ON, PcPower.DEMO -> p.accent; PcPower.OFF -> p.warning; else -> p.muted }
    TileFocus(selected, onFocus, modifier.launchOrigin()) { base, focused ->
        Box(base.cursor(focused, shape).clip(shape).background(p.surface.copy(alpha = 0.62f))
            // Select opens the stream settings while a game runs, to change them before resuming.
            .tileShortcuts(onX = onX, onY = onForceClose.takeIf { bay.running }, onSelect = onStreamSettings.takeIf { bay.running })
            .clickable(enabled = bay.action != HeroAction.PREPARING, role = Role.Button, onClick = onHero)) {
            if (art != null) {
                FadeInImage(art, null, Modifier.fillMaxSize())
                // Darker at the top for the status line and at the bottom for the title; the art shows in between.
                // Light themes wash the art further: their dark text needs a pale ground.
                val wash = if (p.light) 0.25f else 0f
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to p.background.copy(alpha = 0.72f + wash / 2),
                    0.3f to p.background.copy(alpha = 0.3f + wash), 0.62f to p.background.copy(alpha = 0.6f + wash), 1f to p.background.copy(alpha = 0.96f))))
            } else PcMotif(open, Modifier.fillMaxSize())
            Column(Modifier.fillMaxSize().padding(horizontal = 22.dp + 6.dp * open, vertical = 20.dp + 4.dp * open), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    StatusDot(tone, pulsing = status.power == PcPower.WAKING || status.power == PcPower.CHECKING)
                    Spacer(Modifier.width(4.dp))
                    Text(powerLabel(status.power), style = type.micro, color = tone, maxLines = 1)
                    Spacer(Modifier.weight(1f))
                    if (open > 0.6f) Text(bay.where, style = type.micro, color = p.muted, maxLines = 1,
                        modifier = Modifier.graphicsLayer { alpha = ((open - 0.6f) / 0.4f).coerceIn(0f, 1f) })
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    val hero = bay.hero
                    val caption = when {
                        bay.running -> "Running on your PC"
                        hero != null -> "PC library · ${hero.count} ${if (hero.count == 1) "game" else "games"}"
                        else -> "Your PC library"
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ConsoleIcon(ConsoleIcons.Pc, if (bay.running) p.accent else p.muted, 16.dp)
                        Text(caption, style = type.caption, color = if (bay.running) p.accent else p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(hero?.title ?: "Playnite", style = lerp(type.heading, type.display, open), color = p.foreground,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Details(open > 0.5f) {
                        Text(hero?.detail ?: "Pick up where you left off.", style = type.body, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Details(open > 0.5f) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        ActionPill("A", if (bay.running) "Resume" else bay.action.label, focused)
                        if (bay.running && onQuit != null && open > 0.5f) Row(Modifier.clip(Console.shapes.small).background(p.warning.copy(alpha = 0.16f))
                            .clickable(role = Role.Button, onClick = onQuit).padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            ButtonGlyph("X")
                            Text("Quit on PC", style = type.label, color = p.warning, maxLines = 1)
                        }
                        // Paired with PocketHub PC: Y ends a frozen game's process (asks for a second press first).
                        if (bay.running && onForceClose != null && open > 0.5f) Row(Modifier.clip(Console.shapes.small).background(p.warning.copy(alpha = 0.16f))
                            .clickable(role = Role.Button, onClick = onForceClose).padding(start = 8.dp, end = 14.dp, top = 8.dp, bottom = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            ButtonGlyph("Y")
                            Text("Force close", style = type.label, color = p.warning, maxLines = 1)
                        }
                        if (bay.running && onStreamSettings != null && open > 0.5f) Row(Modifier.clip(Console.shapes.small).background(p.surface.copy(alpha = 0.5f))
                            .clickable(role = Role.Button, onClickLabel = "Stream settings", onClick = onStreamSettings)
                            .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp).testTag("home-stream-settings"),
                            horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                            ButtonGlyph("Select")
                            ConsoleIcon(ConsoleIcons.Settings, p.foreground, 18.dp, contentDescription = "Stream settings")
                        }
                        if (stayAwake != null && open > 0.5f) Row(Modifier.clip(Console.shapes.small).background(p.secondary.copy(alpha = 0.16f))
                            .clickable(role = Role.Button, onClickLabel = "Stop the PC's sleep at ${bay.sleepsAt}", onClick = stayAwake)
                            .padding(start = if (onX == stayAwake) 8.dp else 14.dp, end = 14.dp, top = 8.dp, bottom = 8.dp)
                            .testTag("home-stay-awake"),
                            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (onX == stayAwake) ButtonGlyph("X")
                            Text("Stop sleep at ${bay.sleepsAt}", style = type.label, color = p.secondary, maxLines = 1)
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    val detail = if (bay.action == HeroAction.CONNECT_TAILSCALE) "You're away from home and no VPN is on." else status.detail
                    Text(detail, style = type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Without artwork the PC bay draws a play mark in rings of the theme's colours, larger as the bay opens. */
@Composable
private fun PcMotif(open: Float, modifier: Modifier) {
    val p = Console.palette
    Canvas(modifier) {
        val centre = Offset(size.width * (0.78f - 0.06f * open), size.height * 0.42f)
        val r = size.height * (0.34f + 0.08f * open)
        drawCircle(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.5f), Color.Transparent), centre, r * 2.1f), r * 2.1f, centre)
        drawCircle(p.secondary.copy(alpha = 0.10f), r * 1.35f, centre, style = Stroke(1.dp.toPx()))
        drawCircle(p.secondary.copy(alpha = 0.16f), r, centre, style = Stroke(1.5f.dp.toPx()))
        drawCircle(p.accent.copy(alpha = 0.07f), r * 0.72f, centre)
        val arm = r * 0.42f
        val back = r * 0.2f
        drawPath(Path().apply {
            moveTo(centre.x - back, centre.y - arm); lineTo(centre.x + arm * 0.95f, centre.y); lineTo(centre.x - back, centre.y + arm); close()
        }, p.accent.copy(alpha = 0.22f + 0.1f * open))
    }
}

@Composable
private fun EmulationBayCard(bay: ContinueBay, art: (@Composable (Modifier) -> Unit)?, open: Float, focus: HomeFocus, onFocus: (HomeFocus) -> Unit,
    onContinue: () -> Unit, onEmulation: () -> Unit, modifier: Modifier) {
    val p = Console.palette
    val type = Console.type
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        val shape = Console.shapes.large
        TileFocus(focus == HomeFocus.CONTINUE, { onFocus(HomeFocus.CONTINUE) }, Modifier.weight(1f).fillMaxWidth().testTag("home-continue")) { base, focused ->
            Box(base.cursor(focused, shape).clip(shape).background(p.surface.copy(alpha = 0.62f))
                .clickable(role = Role.Button) { if (bay.title == null) onEmulation() else onContinue() }) {
                // The game's cover washes the whole card; a crisp copy sits beside the words once the bay opens.
                if (art != null) Box(Modifier.fillMaxSize().graphicsLayer { alpha = 0.32f }) { art(Modifier.fillMaxSize()) }
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.background.copy(alpha = 0.1f), p.background.copy(alpha = 0.85f)))))
                Row(Modifier.fillMaxSize().padding(horizontal = 20.dp + 4.dp * open, vertical = 18.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            ConsoleIcon(ConsoleIcons.Recent, p.secondary, 16.dp)
                            Text(if (bay.title == null) "Continue" else bay.console ?: "Continue", style = type.caption, color = p.secondary, maxLines = 1,
                                overflow = TextOverflow.Ellipsis)
                        }
                        if (art == null) ConsoleArtwork(bay.slug, Modifier.fillMaxWidth().weight(1f).padding(vertical = 10.dp))
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(bay.title ?: "No game yet", style = lerp(type.heading, type.title, open), color = p.foreground, maxLines = 2,
                                overflow = TextOverflow.Ellipsis)
                            val note = bay.note ?: if (bay.title == null) "Your last emulated game will wait here." else null
                            if (note != null) Details(open > 0.5f) {
                                Text(note, style = type.caption, color = if (bay.failed) p.warning else p.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            Details(open > 0.5f) { ActionPill("A", if (bay.title == null) "Open Emulation" else "Continue", focused) }
                        }
                    }
                    if (art != null) AnimatedVisibility(open > 0.6f, enter = fadeIn(tween(200, delayMillis = 120)), exit = fadeOut(tween(90))) {
                        Box(Modifier.fillMaxHeight().aspectRatio(0.75f).clip(Console.shapes.medium).background(p.background)) { art(Modifier.fillMaxSize()) }
                    }
                }
            }
        }
        TileFocus(focus == HomeFocus.EMULATION, { onFocus(HomeFocus.EMULATION) }, Modifier.fillMaxWidth().height(68.dp).testTag("home-emulation")) { base, focused ->
            val small = Console.shapes.medium
            val ink = actionContent(focused)
            Row(base.cursor(focused, small).clip(small).background(actionFill(focused, p.surface.copy(alpha = 0.72f)))
                .clickable(role = Role.Button, onClick = onEmulation).padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                ConsoleIcon(ConsoleIcons.Cartridge, if (focused && !Console.look.fillsFocus) p.accent else ink, 24.dp)
                Column(Modifier.weight(1f)) {
                    Text("Emulation", style = type.label, color = ink, maxLines = 1)
                    if (open > 0.5f) Text("Consoles, saves and your RomM server", style = type.caption, maxLines = 1, overflow = TextOverflow.Ellipsis,
                        color = actionContent(focused, p.muted), modifier = Modifier.graphicsLayer { alpha = ((open - 0.5f) * 2f).coerceIn(0f, 1f) })
                }
                ConsoleIcon(ConsoleIcons.ChevronRight, ink, 20.dp)
            }
        }
    }
}

@Composable
private fun AppsBayCard(bay: AppsBay, open: Float, selected: Boolean, onFocus: () -> Unit, onApps: () -> Unit, modifier: Modifier) {
    val p = Console.palette
    val type = Console.type
    val shape = Console.shapes.large
    TileFocus(selected, onFocus, modifier.testTag("home-apps")) { base, focused ->
        // Named for touch and accessibility: the bay only shows its "Browse apps" pill while it is open.
        Box(base.cursor(focused, shape).clip(shape).background(p.surface.copy(alpha = 0.62f)).clickable(role = Role.Button, onClick = onApps)
            .semantics { contentDescription = "Browse apps" }) {
            Column(Modifier.fillMaxSize().padding(horizontal = 20.dp + 6.dp * open, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ConsoleIcon(ConsoleIcons.Apps, p.muted, 16.dp)
                    Text(if (bay.total == 1) "1 app" else "${bay.total} apps", style = type.caption, color = p.muted, maxLines = 1)
                }
                AppMosaic(bay.apps, open, Modifier.weight(1f).fillMaxWidth())
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Apps", style = lerp(type.heading, type.display, open), color = p.foreground, maxLines = 1)
                    Details(open > 0.5f) {
                        Text("Pinned first, then everything else, A to Z.", style = type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Spacer(Modifier.height(4.dp))
                        ActionPill("A", "Browse apps", focused)
                    }
                }
            }
        }
    }
}

/** App icons arranged on a grid: decoration only. Opening an app happens in the library. */
@Composable
private fun AppMosaic(apps: List<InstalledApp>, open: Float, modifier: Modifier) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.CenterStart) {
        val gap = 10.dp
        // Rows set the icon size; as many columns as fit the bay's width, so an open bay shows more apps.
        val target = ((maxHeight - gap * 2) / 3).coerceIn(0.dp, 92.dp)
        val columns = ((maxWidth + gap) / (target + gap)).toInt().coerceIn(2, 6)
        val cell = minOf((maxWidth - gap * (columns - 1)) / columns, target).coerceAtLeast(0.dp)
        val shown = apps.take(columns * 3)
        if (cell > 12.dp) Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            shown.chunked(columns).forEachIndexed { row, line ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    line.forEachIndexed { column, app ->
                        // Icons further down and right fade, so the grid reads as a glimpse rather than a menu.
                        val fade = 1f - (row * 0.22f + column * 0.06f)
                        Box(Modifier.graphicsLayer { alpha = fade.coerceIn(0.25f, 1f) }) { AppIcon(app, cell) }
                    }
                }
            }
        }
    }
}
