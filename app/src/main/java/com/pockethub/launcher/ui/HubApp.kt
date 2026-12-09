@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockethub.core.ConnectionMode
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.WakePhase
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.Toast
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.platform.orderedPinnedApps
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect
import java.time.LocalTime
import java.time.format.DateTimeFormatter

@Composable
fun HubApp(model: HubViewModel) {
    val config by model.settings.collectAsStateWithLifecycle()
    ConsoleTheme(config.theme, config.reducedMotion, config.navigationSounds) {
        val apps by model.apps.collectAsStateWithLifecycle()
        val hiddenApps by model.hiddenApps.collectAsStateWithLifecycle()
        val libraryShelf by model.libraryShelf.collectAsStateWithLifecycle()
        val libraryApps = remember(apps, hiddenApps) { com.pockethub.launcher.platform.curatedApps(apps, hiddenApps) }
        val pins by model.favorites.collectAsStateWithLifecycle()
        val pinOrder by model.favoriteOrder.collectAsStateWithLifecycle()
        val recentApps by model.recentApps.collectAsStateWithLifecycle()
        val game by model.game.collectAsStateWithLifecycle()
        val wake by model.wake.state.collectAsStateWithLifecycle()
        val status by model.pcStatus.collectAsStateWithLifecycle()
        val route by model.resolvedLocation.collectAsStateWithLifecycle()
        val message by model.message.collectAsStateWithLifecycle()
        val toast by model.toast.collectAsStateWithLifecycle()
        val wallpaper by model.wallpaper.collectAsStateWithLifecycle()
        val update by model.update.collectAsStateWithLifecycle()
        var page by rememberSaveable { mutableStateOf("Home") }
        val pageStates = rememberSaveableStateHolder()
        LaunchedEffect(page) { if (page == "GBA") page = "Emulation" }
        var settingsReturn by rememberSaveable { mutableStateOf("Home") }
        var settingsCategory by rememberSaveable { mutableStateOf("Device") }
        var quick by remember { mutableStateOf(false) }
        var tailscale by remember { mutableStateOf(false) }
        var appActions by remember { mutableStateOf<String?>(null) }
        var arrangeFor by remember { mutableStateOf<String?>(null) }
        var selected by rememberSaveable { mutableStateOf<String?>("pc-game") }
        var homeSelection by rememberSaveable { mutableStateOf("pc-game") }
        val orderedPins = remember(libraryApps, pins, pinOrder) { orderedPinnedApps(libraryApps, pins, pinOrder) }
        val actionApp = apps.firstOrNull { it.component == appActions }
        val overlayOpen = quick || tailscale || appActions != null || arrangeFor != null || message != null
        fun showAppActions(component: String) { selected = component; if (page == "Home") homeSelection = component; appActions = component }
        fun settings(category: String = "Device") { settingsReturn = page; model.wake.cancel(); settingsCategory = category; quick = false; appActions = null; arrangeFor = null; page = "Settings" }
        LaunchedEffect(apps, appActions) { if (appActions != null && actionApp == null) appActions = null }
        LaunchedEffect(model) {
            model.controllerEvents.collect { code ->
                if (page != "Settings" && !overlayOpen) when (code) {
                    KeyEvent.KEYCODE_BUTTON_Y -> quick = true
                    KeyEvent.KEYCODE_BUTTON_START -> settings()
                }
            }
        }
        LaunchedEffect(wake.phase, wake.attempt) {
            if (wake.phase in listOf(WakePhase.READY, WakePhase.HANDED_OFF)) { delay(3_500); model.wake.reset() }
        }
        LaunchedEffect(page, libraryApps, pins) {
            if (page == "Home" && homeSelection !in setOf("pc-game", "home-apps", "home-emulation") && libraryApps.none { it.component == homeSelection && it.component in pins }) homeSelection = "pc-game"
            if (page == "Apps" && libraryApps.none { it.component == selected }) selected = libraryApps.firstOrNull()?.component
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importGame) }
        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importWallpaper) }
        val context = LocalContext.current
        DisposableEffect(context, config.keepAwake) {
            val window = (context as? Activity)?.window
            if (config.keepAwake) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        }
        BackHandler(enabled = page != "Settings" && !quick && !tailscale && appActions == null && arrangeFor == null && (wake.busy || page != "Home")) {
            if (wake.busy) model.wake.cancel() else page = "Home"
        }
        Surface(Modifier.fillMaxSize(), color = Ink, contentColor = Cream) {
            Box(Modifier.fillMaxSize().onPreviewKeyEvent { key ->
                val code = key.nativeKeyEvent.keyCode
                if (page != "Settings" && !overlayOpen && code in listOf(KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START)) {
                    if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) when (code) {
                                KeyEvent.KEYCODE_BUTTON_Y -> quick = true
                        KeyEvent.KEYCODE_BUTTON_START -> settings()
                    }
                    true
                } else false
            }) {
                ConsoleBackdrop(wallpaper, config.artworkDimPercent)
                Entrance(page) { if (page == "Settings") {
                    SettingsScreen(model, config, game, { page = settingsReturn }, { picker.launch(arrayOf("*/*")) },
                        { imagePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) }, settingsCategory)
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (page != "Emulation") Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            ConsoleHeader(update.release != null, { quick = true }, { settings() })
                        }
                        if (page == "Home") {
                            Row(Modifier.weight(1f).fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                PlayniteHero(status, config, route, wake.busy, game != null, homeSelection == "pc-game", { homeSelection = "pc-game" }, {
                                    if (!config.demo && (game == null || status.power == PcPower.NOT_CONFIGURED)) settings("Advanced") else model.play()
                                }, Modifier.weight(0.54f).fillMaxHeight())
                                Column(Modifier.weight(0.46f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Column(Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(Panel.copy(alpha = 0.6f)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        Text("Pinned apps", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.padding(start = 4.dp))
                                        if (orderedPins.isEmpty()) Column(Modifier.weight(1f).padding(10.dp), verticalArrangement = Arrangement.Center) {
                                            Text("Keep your favorites close.", fontSize = 19.sp)
                                            Spacer(Modifier.height(8.dp))
                                            Text("Open Browse apps and press X to pin.", color = Muted, fontSize = 12.sp)
                                        } else LazyVerticalGrid(columns = GridCells.Adaptive(100.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                                            contentPadding = PaddingValues(4.dp), modifier = Modifier.weight(1f)) {
                                            items(orderedPins, key = { it.component }) { app ->
                                                AppTile(app, true, homeSelection == app.component, { homeSelection = app.component }, { model.openApp(app.component) },
                                                    { model.pin(app.component) }, height = 94.dp, compact = true, actions = { showAppActions(app.component) })
                                            }
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().height(96.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                        HomeDestination("Browse apps", "apps", homeSelection == "home-apps", { homeSelection = "home-apps" }, { homeSelection = "home-apps"; page = "Apps" }, Modifier.weight(1f).fillMaxHeight())
                                        HomeDestination("Emulation", "emulation", homeSelection == "home-emulation", { homeSelection = "home-emulation" }, { homeSelection = "home-emulation"; page = "Emulation" }, Modifier.weight(1f).fillMaxHeight())
                                    }
                                }
                            }
                        } else if (page == "Emulation") {
                            pageStates.SaveableStateProvider("emulation") {
                                EmulationLibraryPane(Modifier.weight(1f).fillMaxWidth(), onSettings = { settings("Emulation") },
                                    events = model.controllerEvents, shortcutsEnabled = !overlayOpen,
                                    chrome = { ConsoleHeader(update.release != null, { quick = true }, { settings() }) })
                            }
                        } else {
                            AppLibraryPane(libraryApps, pins, pinOrder, recentApps, libraryShelf, model::chooseShelf, model::stepShelf, selected, { selected = it }, model::openApp, model::pin, model::clearRecentApps, ::showAppActions,
                                model.controllerEvents, !overlayOpen,
                                Modifier.weight(1f).fillMaxWidth())
                        }
                        if (wake.phase != WakePhase.IDLE) WakeStrip(wake, config.demo, model.wake::cancel, model::retry)
                    }
                } }
                ToastBar(toast, model::dismissToast, Modifier.align(Alignment.BottomCenter))
            }
        }
        if (quick) QuickControls(model, config, { quick = false }, { quick = false; tailscale = true }, { settings() })
        if (tailscale) TailscaleDialog(model, config.demo) { tailscale = false }
        if (actionApp != null) AppActionsDialog(actionApp, orderedPins.indexOfFirst { it.component == actionApp.component }.takeIf { it >= 0 }, orderedPins.size,
            { appActions = null; model.openApp(actionApp.component) }, { appActions = null; model.pin(actionApp.component) },
            { model.moveFavorite(actionApp.component, it) }, { appActions = null; arrangeFor = actionApp.component },
            { appActions = null; model.openAppInfo(actionApp.component) }, { appActions = null; model.hideApp(actionApp.component) }, { appActions = null })
        if (arrangeFor != null) ArrangePinnedAppsDialog(orderedPins, model::moveFavorite, model::resetFavoriteOrder, arrangeFor) { arrangeFor = null }
        if (message != null) ConsoleAlertDialog(onDismissRequest = model::dismissMessage, title = { Text("PocketHub") }, text = { Text(message.orEmpty()) }, confirmButton = { TextButton(onClick = model::dismissMessage) { Text("OK") } })
    }
}

@Composable
private fun ConsoleBackdrop(wallpaper: ImageBitmap?, artworkDimPercent: Int) {
    val p = LocalConsolePalette.current
    // Let the GPU idle when the user stops moving.
    val glow = 0.16f
    Box(Modifier.fillMaxSize().background(p.background)) {
        if (wallpaper != null) Image(wallpaper, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else if (p.glow.alpha > 0f) Canvas(Modifier.fillMaxSize()) {
            drawCircle(p.glow.copy(alpha = glow), size.width * 0.5f, Offset(size.width * 0.70f, size.height * 0.4f))
            drawCircle(p.accent.copy(alpha = 0.035f), size.width * 0.28f, Offset(size.width * 0.80f, size.height * 0.80f))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.background.copy(alpha = 0.85f), p.background.copy(alpha = if (wallpaper == null) 0.1f else artworkDimPercent / 100f), p.background.copy(alpha = 0.92f)))))
    }
}

@Composable
private fun ConsoleHeader(hasUpdate: Boolean, quick: () -> Unit, settings: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        BatteryIndicator()
        ChromeButton("menu", "Quick menu", quick)
        ChromeButton("settings", if (hasUpdate) "Settings, update available" else "Settings", settings, badge = hasUpdate)
    }
}

@Composable
private fun PlayniteHero(status: PcStatus, config: HubSettings, route: PlayLocation?, busy: Boolean, configured: Boolean,
    selected: Boolean, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalConsolePalette.current
    val color = when (status.power) { PcPower.ON, PcPower.DEMO -> p.accent; PcPower.OFF -> p.warning; else -> p.muted }
    val label = when (status.power) { PcPower.ON -> "PC on"; PcPower.OFF -> "Off or asleep"; PcPower.WAKING -> "Starting"; PcPower.CHECKING -> "Checking"; PcPower.UNKNOWN -> "Status unknown"; PcPower.DEMO -> "Demo"; PcPower.NOT_CONFIGURED -> "Setup needed" }
    TileFocus(selected, onFocus, modifier) { base, focused ->
        BoxWithConstraints(base.clip(RoundedCornerShape(28.dp)).background(p.surface.copy(alpha = 0.45f))
            .border(if (focused) 2.dp else 1.dp, if (focused) p.accent else p.foreground.copy(alpha = 0.12f), RoundedCornerShape(28.dp))
            .combinedClickable(enabled = !busy, onClick = onClick)) {
            val compact = maxHeight < 210.dp
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.85f, size.height * 0.5f)
                drawCircle(p.secondary.copy(alpha = 0.05f), size.height * 0.7f, center)
                drawCircle(p.secondary.copy(alpha = 0.08f), size.height * 0.48f, center)
                drawPath(Path().apply { moveTo(center.x - 12.dp.toPx(), center.y - 34.dp.toPx()); lineTo(center.x + 34.dp.toPx(), center.y); lineTo(center.x - 12.dp.toPx(), center.y + 34.dp.toPx()); close() }, p.accent.copy(alpha = 0.16f))
            }
            Column(Modifier.fillMaxSize().padding(if (compact) 18.dp else 28.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(color, CircleShape)); Spacer(Modifier.width(7.dp))
                    Text(label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.weight(1f))
                    Text(if (config.demo) "Preview" else "${if (config.connectionMode == ConnectionMode.AUTO) "Auto, " else ""}${route?.label ?: "detecting"}", color = p.muted, fontSize = 11.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
                    if (!compact) Text("Your PC library", color = p.muted, fontSize = 12.sp)
                    Text("Playnite", color = p.foreground, fontSize = if (compact) 34.sp else 48.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.6).sp, maxLines = 1)
                    if (!compact) Text("Pick up where you left off.", color = p.muted, fontSize = 13.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.background(p.accent, RoundedCornerShape(12.dp)).padding(horizontal = 20.dp, vertical = if (compact) 10.dp else 13.dp)) {
                        Text(when { busy -> "Preparing…"; !configured && !config.demo -> "Set up Playnite"; status.power == PcPower.NOT_CONFIGURED -> "Set up connection"; status.streamReady -> "Play now"; else -> "Wake & Play" }, color = p.background, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    if (!compact) Text(status.detail, color = p.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

/** Sentence-case name for settings enums shown in the UI. */
internal val Enum<*>.label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/** One short rise-and-fade when [key] changes. Only the incoming screen is composed, so it costs a few frames, then nothing. */
@Composable
internal fun Entrance(key: Any, modifier: Modifier = Modifier.fillMaxSize(), content: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    val progress = remember(key) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(key) { progress.animateTo(1f, tween(200, easing = FastOutSlowInEasing)) }
    Box(modifier.graphicsLayer {
        val t = progress.value
        alpha = t; translationY = (1f - t) * 14.dp.toPx(); scaleX = 0.985f + 0.015f * t; scaleY = scaleX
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
