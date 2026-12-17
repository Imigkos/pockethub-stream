@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.data.Bytes
import com.pockethub.launcher.data.ConsoleTheme
import com.pockethub.launcher.data.ThemeStoreState

/*
 * Choose theme: every theme as a card drawn in its own look, and a live preview of the focused one.
 * Picking a card only previews it; the preview's Apply (or Download & apply, for a game theme without its
 * picture) is what changes the theme. X on a card deletes its downloaded picture.
 */

/** What a theme's card says about its picture. */
private enum class ArtState { BUILT_IN, AVAILABLE, DOWNLOADED, UPDATE, DOWNLOADING, UNAVAILABLE }

private fun ThemeStoreState.art(theme: ConsoleTheme): ArtState = when {
    theme !in StoreThemes -> ArtState.BUILT_IN
    downloading == theme.name -> ArtState.DOWNLOADING
    hasUpdate(theme) -> ArtState.UPDATE
    isInstalled(theme) -> ArtState.DOWNLOADED
    entry(theme) != null -> ArtState.AVAILABLE
    else -> ArtState.UNAVAILABLE
}

private fun voiceName(voice: TypeVoice) = when (voice) {
    TypeVoice.SIGNAGE -> "Barlow"
    TypeVoice.ARCADE -> "Barlow Condensed"
    TypeVoice.SOFT -> "Nunito"
    TypeVoice.TERMINAL -> "VT323 terminal"
    TypeVoice.LCD -> "Pixelify LCD"
    TypeVoice.CHRONICLE -> "Cinzel"
    TypeVoice.ADVENTURE -> "Fredoka"
    TypeVoice.NETRUNNER -> "Rajdhani"
    TypeVoice.ELVISH -> "Uncial Antiqua"
    TypeVoice.HALLOWED -> "Cormorant"
}
private fun focusName(focus: FocusStyle) = when (focus) {
    FocusStyle.GLOW -> "Glow"
    FocusStyle.BRACKETS -> "Reticle"
    FocusStyle.PRISM -> "Prism"
    FocusStyle.INVERT -> "Inverse"
    FocusStyle.BLOCK -> "Block"
    FocusStyle.INK -> "Ink"
    FocusStyle.POINTER -> "Pointer"
    FocusStyle.GLITCH -> "Glitch"
    FocusStyle.INSCRIPTION -> "Inscription"
    FocusStyle.SOUL -> "Soul"
}
private fun cornerName(corners: CornerStyle) = when (corners) {
    CornerStyle.ROUNDED -> "Rounded"
    CornerStyle.PILLOWED -> "Pillowed"
    CornerStyle.CUT -> "Notched"
    CornerStyle.SQUARE -> "Square"
    CornerStyle.PIXEL -> "Pixel"
    CornerStyle.BUBBLE -> "Bubble"
    CornerStyle.CHAMFER -> "Chamfer"
    CornerStyle.ARCH -> "Arch"
    CornerStyle.SHELL -> "Shell"
}
private fun soundName(sounds: SoundSet) = when (sounds) {
    SoundSet.STANDARD -> "Soft ticks"
    SoundSet.STEEL -> "Ringing steel"
    SoundSet.SEASIDE -> "Chimes"
    SoundSet.NIGHT_CITY -> "Synth clicks"
    SoundSet.RING -> "Gold and harp"
    SoundSet.HALLOWNEST -> "Echoing chimes"
}

/**
 * The page. [choose] applies a theme (downloading its picture first when it needs one), [delete] removes a
 * downloaded picture, [refresh] asks hserver again. [previews] are hserver's thumbnails by theme name.
 */
@Composable
internal fun ThemeStorePane(current: ConsoleTheme, state: ThemeStoreState, previews: Map<String, ImageBitmap>, choose: (ConsoleTheme) -> Unit,
    delete: (ConsoleTheme) -> Unit, refresh: () -> Unit, modifier: Modifier = Modifier, chrome: @Composable () -> Unit = {}) {
    val p = Console.palette
    var focusedName by remember { mutableStateOf(current.name) }
    val focused = ConsoleTheme.entries.firstOrNull { it.name == focusedName } ?: current
    var confirming by remember { mutableStateOf<ConsoleTheme?>(null) }
    // Picking a card only previews it; the preview's own button is the one thing that applies a theme.
    val applyButton = remember { FocusRequester() }
    val pick: (ConsoleTheme) -> Unit = { theme -> focusedName = theme.name; runCatching { applyButton.requestFocus() } }
    val imageThemes = ConsoleTheme.entries.filter { it in StoreThemes }
    val builtIn = ConsoleTheme.entries.filter { it !in StoreThemes }
    val downloadedBytes = state.installedBytes.filterKeys { name -> imageThemes.any { it.name == name } }.values.sum()
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            PageTitle(ConsoleIcons.Palette, "Choose theme", detail = "${ConsoleTheme.entries.size} themes · " +
                if (downloadedBytes > 0) "${Bytes.format(downloadedBytes)} of theme art downloaded" else "game themes download their art from hserver",
                modifier = Modifier.widthIn(max = 520.dp))
            Spacer(Modifier.weight(1f))
            ConsoleControl(if (state.loading) "Checking hserver" else "Refresh", refresh, enabled = !state.loading, icon = ConsoleIcons.Refresh)
            chrome()
        }
        state.error?.let { OfflineBanner(it, refresh, retrying = state.loading) }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Column(Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                SectionLabel("Game themes")
                ThemeGrid(imageThemes, current, state, previews, focusedName, { focusedName = it.name }, pick, { confirming = it })
                SectionLabel("Built in")
                ThemeGrid(builtIn, current, state, previews, focusedName, { focusedName = it.name }, pick, { confirming = it })
                Spacer(Modifier.height(8.dp))
            }
            ThemeDetail(focused, focused == current, state, previews[focused.name], choose, { confirming = it }, applyButton,
                Modifier.weight(0.4f).fillMaxHeight())
        }
        Text("A previews a theme, then Apply (or Download & apply) uses it · X deletes a downloaded picture", style = Console.type.micro, color = p.muted, modifier = Modifier.padding(start = 2.dp))
    }
    confirming?.let { theme ->
        ConsoleAlertDialog(onDismissRequest = { confirming = null },
            confirmButton = { DialogButton({ confirming = null; delete(theme) }) { Text("Delete") } },
            dismissButton = { DialogButton({ confirming = null }) { Text("Keep") } },
            title = { Text("Delete ${theme.title}'s artwork?") },
            text = { Text("Frees ${Bytes.format(state.installedBytes[theme.name] ?: 0)}. Choose the theme again to download it." +
                if (theme == current) " PocketHub switches to Midnight meanwhile." else "") })
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text.uppercase(), style = Console.type.micro, color = Console.palette.secondary, modifier = Modifier.padding(start = 2.dp, top = 4.dp))
}

@Composable
private fun ThemeGrid(themes: List<ConsoleTheme>, current: ConsoleTheme, state: ThemeStoreState, previews: Map<String, ImageBitmap>, focusedName: String,
    onFocus: (ConsoleTheme) -> Unit, pick: (ConsoleTheme) -> Unit, delete: (ConsoleTheme) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        themes.forEach { theme ->
            ThemeCard(theme, theme == current, state.art(theme), previews[theme.name], restore = theme == current && focusedName == current.name,
                onFocus = { onFocus(theme) }, choose = { pick(theme) },
                delete = { if (state.isInstalled(theme) && theme in StoreThemes) delete(theme) })
        }
    }
}

/** A theme drawn in its own look: its backdrop (or hserver's thumbnail), a mini panel in its corners, and its name in its own letters. */
@Composable
private fun ThemeCard(theme: ConsoleTheme, applied: Boolean, art: ArtState, preview: ImageBitmap?, restore: Boolean, onFocus: () -> Unit,
    choose: () -> Unit, delete: () -> Unit) {
    val look = remember(theme) { look(theme) }
    val tp = look.palette
    val shapes = remember(look.corners) { consoleShapes(look.corners) }
    val type = remember(look.voice) { consoleType(look.voice) }
    val shape = Console.shapes.medium
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    val requester = remember { FocusRequester() }
    var hadFocus by remember { mutableStateOf(false) }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(restore) {
        if (restore) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; runCatching { requester.requestFocus() } }
    }
    FocusSound(focused)
    Column(Modifier.width(164.dp).testTag("theme-card:${theme.name}").semantics { selected = applied }
        .cursor(focused, shape, pressed)
        .clip(shape).background(tp.background)
        .border(if (applied) 2.dp else 1.dp, if (applied) Console.palette.secondary else tp.foreground.copy(alpha = if (tp.light) 0.2f else 0.12f), shape)
        .focusRequester(requester)
        // Only a real gain of focus selects the card. A focused card reports its focus again whenever its modifiers are rebuilt
        // (every theme change does that), which used to snap the preview back to that card: Apply then applied it instead.
        .onFocusChanged { state -> if (state.isFocused && !hadFocus) onFocus(); hadFocus = state.isFocused }
        .tileShortcuts(onX = delete)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = choose)) {
        Box(Modifier.fillMaxWidth().height(80.dp)) {
            if (preview != null) FadeInImage(preview, null, Modifier.matchParentSize())
            else Canvas(Modifier.matchParentSize()) { drawBackdrop(tp) }
            Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(tp.background.copy(alpha = 0f), tp.background.copy(alpha = 0.55f)))))
            Row(Modifier.align(Alignment.BottomStart).padding(8.dp), horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(26.dp, 16.dp).clip(shapes.xs).background(tp.surface).border(2.dp, tp.accent, shapes.xs))
                Box(Modifier.size(16.dp, 16.dp).clip(shapes.xs).background(tp.secondary))
                Box(Modifier.size(16.dp, 16.dp).clip(shapes.xs).background(tp.surface))
            }
            ArtBadge(art, applied, Modifier.align(Alignment.TopEnd).padding(6.dp))
        }
        Text(theme.title, style = type.label.copy(fontSize = 15.sp, lineHeight = 19.sp), color = tp.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp))
    }
}

@Composable
private fun ArtBadge(art: ArtState, applied: Boolean, modifier: Modifier) {
    val (text, icon) = when {
        applied -> "On" to ConsoleIcons.Check
        art == ArtState.AVAILABLE -> "Get" to ConsoleIcons.Download
        art == ArtState.UPDATE -> "New art" to ConsoleIcons.Download
        art == ArtState.DOWNLOADING -> "Downloading" to ConsoleIcons.Download
        art == ArtState.UNAVAILABLE -> "Offline" to ConsoleIcons.Server
        else -> return
    }
    val p = Console.palette
    Row(modifier.clip(Console.shapes.pill).background(if (applied) p.secondary else p.surface.copy(alpha = 0.92f)).padding(horizontal = 7.dp, vertical = 3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        val ink = if (applied) p.onAccent else p.foreground
        ConsoleIcon(icon, ink, 12.dp)
        Text(text, style = Console.type.micro.copy(fontSize = 11.sp), color = ink, maxLines = 1)
    }
}

/** The focused theme, previewed live in its own look: its picture behind a mock page with a focused tile, plus what makes it itself. */
@Composable
private fun ThemeDetail(theme: ConsoleTheme, applied: Boolean, state: ThemeStoreState, preview: ImageBitmap?, choose: (ConsoleTheme) -> Unit,
    delete: (ConsoleTheme) -> Unit, applyButton: FocusRequester, modifier: Modifier) {
    val p = Console.palette
    val target = remember(theme) { look(theme) }
    val art = state.art(theme)
    val entry = state.entry(theme)
    Column(modifier.panel(Console.shapes.large, p.surface.copy(alpha = 0.9f), p.hairline).verticalScroll(rememberScrollState()).padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        ProvideConsoleLook(theme, reducedMotion = true) {
            val tp = Console.palette
            Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(Console.shapes.medium).background(tp.background)) {
                if (preview != null) FadeInImage(preview, null, Modifier.matchParentSize())
                else Canvas(Modifier.matchParentSize()) { drawBackdrop(tp) }
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(tp.background.copy(alpha = 0.75f), tp.background.copy(alpha = 0.25f),
                    tp.background.copy(alpha = 0.85f)))))
                Column(Modifier.matchParentSize().padding(start = 24.dp, end = 12.dp, top = 10.dp, bottom = 10.dp), verticalArrangement = Arrangement.SpaceBetween) {
                    Text(theme.title, style = Console.type.title.copy(fontSize = 22.sp, lineHeight = 26.sp), color = tp.foreground, maxLines = 1)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        listOf(true, false, false).forEach { lit ->
                            Box(Modifier.size(54.dp, 40.dp).cursor(lit, Console.shapes.small, gap = 2.dp).clip(Console.shapes.small)
                                .background(if (lit) actionFill(true, tp.surface) else tp.surface.copy(alpha = 0.85f)))
                        }
                        Box(Modifier.height(40.dp).clip(Console.shapes.pill).background(tp.secondary).padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
                            Text("Play", style = Console.type.label.copy(fontSize = 13.sp), color = tp.onAccent)
                        }
                    }
                }
            }
            Text(theme.tagline, style = Console.type.body, color = p.foreground)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Tag(voiceName(target.voice)); Tag(focusName(target.focus) + " cursor"); Tag(cornerName(target.corners) + " corners"); Tag(soundName(target.sounds))
            if (target.palette.light) Tag("Light")
        }
        entry?.game?.takeIf { it.isNotBlank() }?.let { Text("A love letter to $it", style = Console.type.caption, color = p.muted) }
        Text(when (art) {
            ArtState.BUILT_IN -> "Built in: applies instantly."
            ArtState.AVAILABLE -> "Its picture is on hserver (${Bytes.format(entry?.backdropBytes ?: 0)}). A downloads it and applies the theme."
            ArtState.DOWNLOADED -> "Picture downloaded (${Bytes.format(state.installedBytes[theme.name] ?: 0)})."
            ArtState.UPDATE -> "hserver has a new picture for this theme. A downloads it."
            ArtState.DOWNLOADING -> "Downloading its picture from hserver…"
            ArtState.UNAVAILABLE -> "Its picture is on hserver's theme store, which can't be reached now. It applies once the picture is downloaded."
        }, style = Console.type.caption, color = p.muted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = when {
                art == ArtState.DOWNLOADING -> "Downloading"
                art == ArtState.AVAILABLE || art == ArtState.UPDATE -> "Download & apply"
                applied -> "Applied"
                else -> "Apply"
            }
            HubButton(label, { choose(theme) }, Modifier.focusRequester(applyButton).testTag("theme-apply:${theme.name}"), enabled = art != ArtState.DOWNLOADING && art != ArtState.UNAVAILABLE &&
                !(applied && art != ArtState.UPDATE && art != ArtState.AVAILABLE),
                primary = !applied, icon = if (art == ArtState.AVAILABLE || art == ArtState.UPDATE) ConsoleIcons.Download else ConsoleIcons.Check)
            if (theme in StoreThemes && state.isInstalled(theme)) HubButton("Delete", { delete(theme) }, icon = ConsoleIcons.Trash)
        }
    }
}
