package com.pockethub.launcher.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.IntSize
import kotlin.math.sign
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.Toast
import com.pockethub.launcher.platform.UiSound
import com.pockethub.launcher.platform.curatedApps
import com.pockethub.launcher.platform.orderedPinnedApps
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.merge

/** Top-level screens. Settings remembers where it was opened from. */
internal enum class Page { HOME, APPS, EMULATION, PC_GAMES, SETTINGS }

/** At most one overlay is open; while one is, page shortcuts stay off. */
private sealed interface Overlay {
    data object Quick : Overlay
    data object Tailscale : Overlay
    data class AppActions(val component: String) : Overlay
    data class Arrange(val component: String?) : Overlay
}

@Composable
fun HubApp(model: HubViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    ConsoleTheme(config.theme, config.reducedMotion, config.navigationSounds) {
        val gba: GbaViewModel = viewModel()
        val apps by model.apps.collectAsStateWithLifecycle()
        val hiddenApps by model.hiddenApps.collectAsStateWithLifecycle()
        val libraryShelf by model.libraryShelf.collectAsStateWithLifecycle()
        val libraryApps = remember(apps, hiddenApps) { curatedApps(apps, hiddenApps) }
        val pins by model.favorites.collectAsStateWithLifecycle()
        val pcRunning by model.pcRunning.collectAsStateWithLifecycle()
        val pinOrder by model.favoriteOrder.collectAsStateWithLifecycle()
        val recentApps by model.recentApps.collectAsStateWithLifecycle()
        val game by model.game.collectAsStateWithLifecycle()
        val wake by model.wake.state.collectAsStateWithLifecycle()
        val status by model.pcStatus.collectAsStateWithLifecycle()
        val route by model.resolvedLocation.collectAsStateWithLifecycle()
        val device by model.device.collectAsStateWithLifecycle()
        val message by model.message.collectAsStateWithLifecycle()
        val toast by model.toast.collectAsStateWithLifecycle()
        val wallpaper by model.wallpaper.collectAsStateWithLifecycle()
        val update by model.update.collectAsStateWithLifecycle()
        val pcLibrary by model.pcLibrary.collectAsStateWithLifecycle()
        val launching by model.launching.collectAsStateWithLifecycle()
        var selectedPcGame by rememberSaveable { mutableStateOf<String?>(null) }

        var page by rememberSaveable { mutableStateOf(Page.HOME) }
        var settingsReturn by rememberSaveable { mutableStateOf(Page.HOME) }
        var settingsCategory by rememberSaveable { mutableStateOf(SettingsCategory.DEVICE) }
        var homeFocus by rememberSaveable { mutableStateOf(HomeFocus.PLAYNITE) }
        var selectedApp by rememberSaveable { mutableStateOf<String?>(null) }
        var overlay by remember { mutableStateOf<Overlay?>(null) }
        var settingsStart by remember { mutableIntStateOf(0) }
        val pageStates = rememberSaveableStateHolder()
        val shortcutsEnabled = overlay == null && message == null
        val orderedPins = remember(libraryApps, pins, pinOrder) { orderedPinnedApps(libraryApps, pins, pinOrder) }

        fun openSettings(category: SettingsCategory = SettingsCategory.DEVICE) {
            settingsReturn = page; model.wake.cancel(); settingsCategory = category; overlay = null; page = Page.SETTINGS
        }
        // Status checks only run where the status is shown.
        LaunchedEffect(page) { model.showingStatus(page == Page.HOME || page == Page.SETTINGS || page == Page.PC_GAMES) }
        // START and Y arrive through MainActivity's single controller path.
        LaunchedEffect(model) {
            model.controllerEvents.collect { code ->
                // START has one consumer: here. In Settings it is passed on as a press count (close, or save on a sub-page).
                if (overlay == null && message == null) when {
                    page == Page.SETTINGS -> if (code == KeyEvent.KEYCODE_BUTTON_START) settingsStart++
                    code == KeyEvent.KEYCODE_BUTTON_Y -> overlay = Overlay.Quick
                    code == KeyEvent.KEYCODE_BUTTON_START -> openSettings()
                }
            }
        }
        val view = LocalView.current
        val sound = rememberUiSounds()
        LaunchedEffect(model, sound) { model.sounds.collect { sound(it) } }
        // Errors arrive as the modal below; a low two-note tone says so before you read it.
        LaunchedEffect(message != null) { if (message != null) sound(UiSound.ERROR) }
        LaunchedEffect(wake.phase, wake.attempt) {
            if (wake.phase == WakePhase.TIMED_OUT || wake.phase == WakePhase.ERROR) sound(UiSound.ERROR)
            if (wake.phase in listOf(WakePhase.READY, WakePhase.HANDED_OFF)) {
                // A short buzz and chime so you can put the handheld down during a long wake.
                if (wake.phase == WakePhase.READY) {
                    view.performHapticFeedback(if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.LONG_PRESS)
                    sound(UiSound.READY)
                }
                delay(3_500); model.wake.reset()
            }
        }
        LaunchedEffect(apps, overlay) {
            val open = overlay
            if (open is Overlay.AppActions && apps.none { it.component == open.component }) overlay = null
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importGame) }
        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importWallpaper) }
        KeepScreenOn(config.keepAwake)
        BackHandler(enabled = page != Page.SETTINGS && overlay == null && (wake.busy || page != Page.HOME)) {
            if (wake.busy) model.wake.cancel() else page = Page.HOME
        }
        Surface(Modifier.fillMaxSize(), color = Ink, contentColor = Cream) {
            Box(Modifier.fillMaxSize()) {
                ConsoleBackdrop(wallpaper, config.artworkDimPercent)
                val header = @Composable { ConsoleHeader(update.release != null, { overlay = Overlay.Quick }, { openSettings() }) }
                // Going deeper slides in from the right, coming back from the left; Home rises into place.
                val lastDepth = remember { intArrayOf(page.depth) }
                val direction = remember(page) { (page.depth - lastDepth[0]).sign.also { lastDepth[0] = page.depth } }
                Entrance(page, from = direction) {
                    if (page == Page.SETTINGS) SettingsScreen(model, config, game, { page = settingsReturn }, { picker.launch(arrayOf("*/*")) },
                        { imagePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) }, settingsCategory, settingsStart)
                    else Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (page != Page.EMULATION) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) { header() }
                        val body = Modifier.weight(1f).fillMaxWidth()
                        when (page) {
                            Page.HOME -> {
                                val library = pcLibrary.library?.takeIf { it.games.isNotEmpty() }
                                val action = heroAction(status, config, route, wake.busy, game != null, device.vpnActive, library != null)
                                val hero = library?.let { lib ->
                                    val last = lib.lastPlayed
                                    PcHero(last?.name ?: "Your games", last?.let { "Last played · ${it.playtime}" } ?: "Pick a game to stream", lib.games.size,
                                        last?.let { model.pcImage(it.background) ?: model.pcImage(it.cover) })
                                }
                                // A game already running on the PC takes the card: A resumes it, X quits it.
                                val running = pcRunning?.takeIf { !wake.busy && status.streamReady }
                                val runningHero = running?.let { now ->
                                    val known = library?.games?.firstOrNull { now.appUuid != null && it.apolloUuid.equals(now.appUuid, ignoreCase = true) }
                                    PcHero(known?.name ?: now.name, "Running on your PC", library?.games?.size ?: 0,
                                        known?.let { model.pcImage(it.background) ?: model.pcImage(it.cover) })
                                }
                                HomeScreen(gba, status, config, route, if (running != null) HeroAction.RESUME else action, homeFocus, { homeFocus = it }, onHero = {
                                    if (running != null) model.resumeRunning() else when (action) {
                                        HeroAction.SET_UP_PLAYNITE, HeroAction.SET_UP_CONNECTION -> openSettings(SettingsCategory.ADVANCED)
                                        HeroAction.CONNECT_TAILSCALE -> model.tailscale(true)
                                        HeroAction.BROWSE -> { selectedPcGame = library?.lastPlayed?.id ?: selectedPcGame; page = Page.PC_GAMES }
                                        else -> model.play()
                                    }
                                }, onContinue = { played ->
                                    if (gba.core(played.platformSlug).isBlank()) openSettings(SettingsCategory.EMULATION) else gba.play(played)
                                }, onApps = { page = Page.APPS }, onEmulation = { page = Page.EMULATION }, modifier = body, pc = runningHero ?: hero, artwork = model.pcArtwork,
                                    onQuit = if (running != null) model::quitRunning else null)
                            }
                            Page.PC_GAMES -> {
                                val action = heroAction(status, config, route, wake.busy, game != null, device.vpnActive)
                                PcGamesPane(pcLibrary, status, action, model::pcImage, model.pcArtwork, selectedPcGame, { selectedPcGame = it },
                                    model::playPcGame, { model.refreshPcLibrary() }, { model.tailscale(true) },
                                    { openSettings(SettingsCategory.ADVANCED) }, body)
                            }
                            Page.EMULATION -> pageStates.SaveableStateProvider("emulation") {
                                EmulationLibraryPane(body, onSettings = { openSettings(SettingsCategory.EMULATION) }, model = gba,
                                    events = model.controllerEvents, shortcutsEnabled = shortcutsEnabled, chrome = header)
                            }
                            else -> AppLibraryPane(libraryApps, pins, pinOrder, recentApps, libraryShelf, model::chooseShelf, model::stepShelf,
                                selectedApp, { selectedApp = it }, model::openApp, model::pin, model::clearRecentApps,
                                { selectedApp = it; overlay = Overlay.AppActions(it) }, model.controllerEvents, shortcutsEnabled, body)
                        }
                        // The strip grows in and folds away; it keeps its last words while it leaves.
                        val shownWake = remember { arrayOfNulls<WakeState>(1) }
                        if (wake.phase != WakePhase.IDLE) shownWake[0] = wake
                        val reduced = LocalReducedMotion.current
                        AnimatedVisibility(wake.phase != WakePhase.IDLE,
                            enter = if (reduced) EnterTransition.None else fadeIn(tween(180)) + expandVertically(snappy<IntSize>()),
                            exit = if (reduced) ExitTransition.None else fadeOut(tween(160)) + shrinkVertically(tween(220))) {
                            shownWake[0]?.let { WakeStrip(it, config.demo, model.wake::cancel, model::retry) }
                        }
                    }
                }
                Column(Modifier.align(Alignment.BottomCenter), horizontalAlignment = Alignment.CenterHorizontally) {
                    ToastBar(toast, model::dismissToast, Modifier)
                    // Settings draws its own button legend.
                    if (shortcutsEnabled && toast == null && page != Page.SETTINGS) IdleHint(page, model.inputs)
                }
                // Over everything: the stream opens over the game's launch screen, never over Home.
                LaunchCurtain(wake, launching, config.demo, model.pcArtwork)
            }
        }
        when (val open = overlay) {
            Overlay.Quick -> QuickControls(model, config, { overlay = null }, { overlay = Overlay.Tailscale }, { openSettings() })
            Overlay.Tailscale -> TailscaleDialog(model, config.demo) { overlay = null }
            is Overlay.AppActions -> apps.firstOrNull { it.component == open.component }?.let { app ->
                val close = { overlay = null }
                AppActionsDialog(app, orderedPins.indexOfFirst { it.component == app.component }.takeIf { it >= 0 }, orderedPins.size,
                    { close(); model.openApp(app.component) }, { close(); model.pin(app.component) },
                    { model.moveFavorite(app.component, it) }, { overlay = Overlay.Arrange(app.component) },
                    { close(); model.openAppInfo(app.component) }, { close(); model.hideApp(app.component) }, close)
            }
            is Overlay.Arrange -> ArrangePinnedAppsDialog(orderedPins, model::moveFavorite, model::resetFavoriteOrder, open.component) { overlay = null }
            null -> Unit
        }
        if (message != null) ConsoleAlertDialog(onDismissRequest = model::dismissMessage, title = { Text("PocketHub") },
            text = { Text(message.orEmpty()) }, confirmButton = { DialogButton(onClick = model::dismissMessage) { Text("OK") } })
    }
}

@Composable
private fun KeepScreenOn(enabled: Boolean) {
    val view = LocalView.current
    DisposableEffect(view, enabled) {
        view.keepScreenOn = enabled
        onDispose { view.keepScreenOn = false }
    }
}

/**
 * Button hints that appear only after a few idle seconds and fade again, so they teach the
 * shortcuts without holding the same OLED pixels lit. Any key press hides them.
 */
@Composable
private fun IdleHint(page: Page, inputs: Flow<Unit>) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(page, inputs) {
        merge(flowOf(Unit), inputs).collectLatest {
            visible = false
            delay(6_000); visible = true
            delay(8_000); visible = false
        }
    }
    val hints = when (page) {
        Page.HOME -> listOf("A" to "Open", "Y" to "Quick menu", "Start" to "Settings")
        Page.APPS -> listOf("X" to "Pin", "Select" to "Actions", "L1 R1" to "Jump by letter", "L2 R2" to "Shelf")
        Page.EMULATION -> listOf("X" to "Favorite", "Select" to "Actions", "L2 R2" to "Console")
        Page.PC_GAMES -> listOf("A" to "Details", "B" to "Back", "Y" to "Quick menu")
        Page.SETTINGS -> emptyList()
    }
    AnimatedVisibility(visible, enter = fadeIn(tween(400)), exit = fadeOut(tween(400))) {
        // Drawn like Settings' legend: button glyphs on a quiet pill, read out as one sentence.
        Row(Modifier.padding(bottom = 10.dp).clip(RoundedCornerShape(14.dp)).background(Ink.copy(alpha = 0.6f))
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .clearAndSetSemantics { contentDescription = hints.joinToString(", ") { (button, action) -> "$button $action" } },
            horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
            hints.forEach { (button, action) ->
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    ButtonGlyph(button)
                    Text(action, color = Muted, fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun ConsoleBackdrop(wallpaper: ImageBitmap?, artworkDimPercent: Int) {
    val p = LocalConsolePalette.current
    Box(Modifier.fillMaxSize().background(p.background)) {
        if (wallpaper != null) FadeInImage(wallpaper, null, Modifier.fillMaxSize())
        else if (p.backdrop != Backdrop.NONE) Canvas(Modifier.fillMaxSize()) { drawBackdrop(p) }
        val middle = if (wallpaper == null) 0.1f else artworkDimPercent / 100f
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(p.background.copy(alpha = 0.85f), p.background.copy(alpha = middle), p.background.copy(alpha = 0.92f)))))
    }
}

@Composable
private fun ConsoleHeader(hasUpdate: Boolean, quick: () -> Unit, settings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        ConsoleClock(Modifier.padding(end = 8.dp))
        BatteryIndicator()
        ChromeButton("menu", "Quick menu", quick)
        ChromeButton("settings", if (hasUpdate) "Settings, update available" else "Settings", settings, badge = hasUpdate)
    }
}

private val Page.depth: Int get() = when (this) { Page.HOME -> 0; Page.SETTINGS -> 2; else -> 1 }

/** Sentence-case name for settings enums shown in the UI. */
internal val Enum<*>.label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/**
 * One short entrance when [key] changes: a slide from the right ([from] = 1) or left (-1), or a rise (0), with a fade.
 * Only the incoming screen is composed, so it costs a few frames, then nothing.
 */
@Composable
internal fun Entrance(key: Any, modifier: Modifier = Modifier.fillMaxSize(), from: Int = 0, animateFirst: Boolean = true,
    content: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    // With [animateFirst] off, only later changes of [key] animate (the parent already animated this screen in).
    val first = remember { booleanArrayOf(true) }
    val progress = remember(key) { Animatable(if (reduced || (first[0] && !animateFirst)) 1f else 0f) }
    SideEffect { first[0] = false }
    LaunchedEffect(key) { progress.animateTo(1f, tween(220, easing = LinearOutSlowInEasing)) }
    Box(modifier.graphicsLayer {
        val t = progress.value
        alpha = t
        if (from == 0) translationY = (1f - t) * 14.dp.toPx() else translationX = (1f - t) * from * 28.dp.toPx()
        scaleX = 0.985f + 0.015f * t; scaleY = scaleX
    }) { content() }
}

/** Short confirmations that clear themselves; errors still use the modal so they are not missed. */
@Composable
private fun ToastBar(toast: Toast?, dismiss: (Long) -> Unit, modifier: Modifier) {
    val last = remember { arrayOfNulls<Toast>(1) } // keeps the text during the exit fade
    if (toast != null) last[0] = toast
    LaunchedEffect(toast?.id) { toast?.let { delay(if (it.text.length > 60) 4_000 else 2_600); dismiss(it.id) } }
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(toast != null, modifier.padding(bottom = 18.dp),
        enter = if (reduced) EnterTransition.None else fadeIn(tween(160)) + slideInVertically(snappy<IntOffset>()) { it / 2 },
        exit = if (reduced) ExitTransition.None else fadeOut(tween(200)) + slideOutVertically(tween(200)) { it / 3 }) {
        Text(last[0]?.text.orEmpty(), Modifier.widthIn(max = 520.dp).clip(RoundedCornerShape(14.dp)).background(Panel)
            .border(1.dp, Second.copy(alpha = 0.45f), RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 11.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }, color = Cream, fontSize = 13.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
    }
}
