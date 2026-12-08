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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.ConnectionMode
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.WakePhase
import com.pockethub.launcher.HubViewModel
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
    ConsoleTheme(config.theme, config.reducedMotion) {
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
        val wallpaper by model.wallpaper.collectAsStateWithLifecycle()
        val update by model.update.collectAsStateWithLifecycle()
        var page by rememberSaveable { mutableStateOf("Home") }
        LaunchedEffect(page) { if (page == "GBA") page = "Emulation" }
        var settingsCategory by rememberSaveable { mutableStateOf("Device") }
        var quick by remember { mutableStateOf(false) }
        var tailscale by remember { mutableStateOf(false) }
        var appActions by remember { mutableStateOf<String?>(null) }
        var arrangeFor by remember { mutableStateOf<String?>(null) }
        var selected by rememberSaveable { mutableStateOf<String?>("pc-game") }
        val orderedPins = remember(libraryApps, pins, pinOrder) { orderedPinnedApps(libraryApps, pins, pinOrder) }
        val actionApp = apps.firstOrNull { it.component == appActions }
        fun stepPage(delta: Int) {
            val pages = listOf("Home", "Apps", "Emulation")
            page = pages[Math.floorMod(pages.indexOf(page) + delta, pages.size)]
        }
        fun showAppActions(component: String) { selected = component; appActions = component }
        fun settings(category: String = "Device") { model.wake.cancel(); settingsCategory = category; quick = false; appActions = null; arrangeFor = null; page = "Settings" }
        LaunchedEffect(apps, appActions) { if (appActions != null && actionApp == null) appActions = null }
        LaunchedEffect(model) {
            model.controllerEvents.collect { code ->
                if (page != "Settings" && !quick && !tailscale && appActions == null && arrangeFor == null && message == null) when (code) {
                    KeyEvent.KEYCODE_BUTTON_L1 -> stepPage(-1)
                    KeyEvent.KEYCODE_BUTTON_R1 -> stepPage(1)
                    KeyEvent.KEYCODE_BUTTON_Y -> quick = true
                    KeyEvent.KEYCODE_BUTTON_START -> settings()
                }
            }
        }
        LaunchedEffect(wake.phase, wake.attempt) {
            if (wake.phase in listOf(WakePhase.READY, WakePhase.HANDED_OFF)) { delay(3_500); model.wake.reset() }
        }
        LaunchedEffect(page, libraryApps, pins) {
            if (page == "Home" && selected != "pc-game" && libraryApps.none { it.component == selected && it.component in pins }) selected = "pc-game"
            if (page == "Apps" && libraryApps.none { it.component == selected }) selected = libraryApps.firstOrNull()?.component
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importGame) }
        val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { it?.let(model::importWallpaper) }
        val context = LocalContext.current
        DisposableEffect(context) {
            val receiver = object : BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { model.refreshApps() } }
            val filter = IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package") }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            onDispose { context.unregisterReceiver(receiver) }
        }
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
                if (page != "Settings" && !quick && !tailscale && appActions == null && arrangeFor == null && message == null && code in listOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_START)) {
                    if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) when (code) {
                        KeyEvent.KEYCODE_BUTTON_L1 -> stepPage(-1)
                        KeyEvent.KEYCODE_BUTTON_R1 -> stepPage(1)
                        KeyEvent.KEYCODE_BUTTON_Y -> quick = true
                        KeyEvent.KEYCODE_BUTTON_START -> settings()
                    }
                    true
                } else false
            }) {
                ConsoleBackdrop(wallpaper, config.reducedMotion, config.artworkDimPercent)
                if (page == "Settings") {
                    SettingsScreen(model, config, game, { page = "Home" }, { picker.launch(arrayOf("*/*")) },
                        { imagePicker.launch(arrayOf("image/jpeg", "image/png", "image/webp")) }, settingsCategory)
                } else {
                    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        ConsoleHeader(page, update.release != null, { page = it }, { quick = true }, { settings() }, { settings("Updates") })
                        if (page == "Home") {
                            Row(Modifier.weight(1f).fillMaxWidth().padding(4.dp), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                                PlayniteHero(status, config, route, wake.busy, game != null, selected == "pc-game", { selected = "pc-game" }, {
                                    if (!config.demo && (game == null || status.power == PcPower.NOT_CONFIGURED)) settings("Advanced") else model.play()
                                }, Modifier.weight(0.66f).fillMaxHeight())
                                Column(Modifier.weight(0.34f).fillMaxHeight().clip(RoundedCornerShape(24.dp)).background(Panel.copy(alpha = 0.6f)).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Text("YOUR APPS", color = Muted, fontSize = 10.sp, letterSpacing = 1.8.sp, modifier = Modifier.padding(start = 4.dp, top = 2.dp))
                                    val favorites = orderedPins
                                    if (favorites.isEmpty()) Column(Modifier.weight(1f).padding(10.dp), verticalArrangement = Arrangement.Center) {
                                        Text("Keep your favorites close.", fontSize = 19.sp, fontWeight = FontWeight.Medium)
                                        Spacer(Modifier.height(8.dp)); Text("Open Apps. Press X to pin, or hold a tile for its actions.", color = Muted, fontSize = 12.sp)
                                        Spacer(Modifier.height(12.dp)); HubButton("Browse apps", { page = "Apps" })
                                    } else LazyVerticalGrid(columns = GridCells.Adaptive(100.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp),
                                        contentPadding = PaddingValues(4.dp), modifier = Modifier.weight(1f)) {
                                        items(favorites, key = { it.component }) { app -> AppTile(app, true, selected == app.component, { selected = app.component }, { model.openApp(app.component) }, { model.pin(app.component) }, height = 94.dp, compact = true, actions = { showAppActions(app.component) }) }
                                    }
                                }
                            }
                        } else if (page == "Emulation") {
                            EmulationLibraryPane(Modifier.weight(1f).fillMaxWidth())
                        } else {
                            AppLibraryPane(libraryApps, pins, pinOrder, recentApps, libraryShelf, model::chooseShelf, model::stepShelf, selected, { selected = it }, model::openApp, model::pin, model::clearRecentApps, ::showAppActions,
                                model.controllerEvents, !quick && !tailscale && appActions == null && arrangeFor == null && message == null,
                                Modifier.weight(1f).fillMaxWidth())
                        }
                        if (wake.phase != WakePhase.IDLE) WakeStrip(wake, config.demo, model.wake::cancel, model::retry)
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (page == "Emulation") "A  Select / Play     B  Back" else if (apps.any { it.component == selected }) "A  Open     B  Back     X  Pin     Select  Actions" else "A  Select     B  Back", color = Muted, fontSize = 10.sp)
                            Spacer(Modifier.weight(1f)); Text(if (page == "Apps") "L1 / R1  Tabs     L2 / R2  Shelves     Y  Menu     Start  Settings" else "L1 / R1  Tabs     Y  Menu     Start  Settings", color = Muted, fontSize = 10.sp)
                        }
                    }
                }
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
private fun ConsoleBackdrop(wallpaper: ImageBitmap?, reducedMotion: Boolean, artworkDimPercent: Int) {
    val p = LocalConsolePalette.current
    val glow = if (reducedMotion) 0.16f else {
        val transition = rememberInfiniteTransition(label = "ambient")
        transition.animateFloat(0.13f, 0.22f, infiniteRepeatable(tween(7_000), RepeatMode.Reverse), label = "glow").value
    }
    Box(Modifier.fillMaxSize().background(p.background)) {
        if (wallpaper != null) Image(wallpaper, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Canvas(Modifier.fillMaxSize()) {
            drawCircle(p.glow.copy(alpha = glow), size.width * 0.5f, Offset(size.width * 0.70f, size.height * 0.4f))
            drawCircle(p.accent.copy(alpha = 0.035f), size.width * 0.28f, Offset(size.width * 0.80f, size.height * 0.80f))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.background.copy(alpha = 0.85f), p.background.copy(alpha = if (wallpaper == null) 0.1f else artworkDimPercent / 100f), p.background.copy(alpha = 0.92f)))))
    }
}

@Composable
private fun ConsoleHeader(page: String, hasUpdate: Boolean, navigate: (String) -> Unit, quick: () -> Unit, settings: () -> Unit, updates: () -> Unit) {
    var time by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { time = LocalTime.now(); delay(15_000) } }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val compact = maxWidth < 920.dp
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(28.dp).background(Lime, RoundedCornerShape(9.dp)), contentAlignment = Alignment.Center) { Text("P", color = Ink, fontWeight = FontWeight.Black, fontSize = 20.sp) }
            if (!compact) { Text("pocket hub", fontWeight = FontWeight.SemiBold, fontSize = 19.sp); Spacer(Modifier.width(10.dp)) }
            HubButton("Home", { navigate("Home") }, selected = page == "Home")
            HubButton("Apps", { navigate("Apps") }, selected = page == "Apps")
            HubButton("Emulation", { navigate("Emulation") }, selected = page == "Emulation")
            Spacer(Modifier.weight(1f))
            BatteryIndicator()
            if (!compact) Text(time.format(DateTimeFormatter.ofPattern("HH:mm")), color = Cream, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 7.dp))
            if (hasUpdate) HubButton("↑", updates)
            HubButton("Y  Menu", quick)
            HubButton("Settings", settings)
        }
    }
}

@Composable
private fun PlayniteHero(status: PcStatus, config: HubSettings, route: PlayLocation?, busy: Boolean, configured: Boolean,
    selected: Boolean, onFocus: () -> Unit, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = LocalConsolePalette.current
    val color = when (status.power) { PcPower.ON, PcPower.DEMO -> p.accent; PcPower.OFF -> p.warning; else -> p.muted }
    val label = when (status.power) { PcPower.ON -> "PC ON"; PcPower.OFF -> "OFF / ASLEEP"; PcPower.WAKING -> "STARTING"; PcPower.CHECKING -> "CHECKING"; PcPower.UNKNOWN -> "UNKNOWN"; PcPower.DEMO -> "DEMO"; PcPower.NOT_CONFIGURED -> "SETUP NEEDED" }
    TileFocus(selected, onFocus, modifier) { base, focused ->
        BoxWithConstraints(base.clip(RoundedCornerShape(28.dp)).background(p.surface.copy(alpha = 0.45f))
            .border(if (focused) 2.dp else 1.dp, if (focused) p.accent else p.foreground.copy(alpha = 0.12f), RoundedCornerShape(28.dp))
            .combinedClickable(enabled = !busy, onClick = onClick)) {
            val compact = maxHeight < 210.dp
            Canvas(Modifier.fillMaxSize()) {
                val center = Offset(size.width * 0.85f, size.height * 0.5f)
                drawCircle(p.accent.copy(alpha = 0.035f), size.height * 0.7f, center)
                drawCircle(p.accent.copy(alpha = 0.06f), size.height * 0.48f, center)
                drawPath(Path().apply { moveTo(center.x - 12.dp.toPx(), center.y - 34.dp.toPx()); lineTo(center.x + 34.dp.toPx(), center.y); lineTo(center.x - 12.dp.toPx(), center.y + 34.dp.toPx()); close() }, p.accent.copy(alpha = 0.16f))
            }
            Column(Modifier.fillMaxSize().padding(if (compact) 18.dp else 28.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(7.dp).background(color, CircleShape)); Spacer(Modifier.width(7.dp))
                    Text("APOLLO  /  $label", color = color, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.sp)
                    Spacer(Modifier.weight(1f))
                    Text(if (config.demo) "PREVIEW" else "${if (config.connectionMode == ConnectionMode.AUTO) "AUTO · " else ""}${route?.name ?: "…"}", color = p.muted, fontSize = 9.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 6.dp)) {
                    if (!compact) Text("YOUR PC LIBRARY", color = p.muted, fontSize = 10.sp, letterSpacing = 2.sp)
                    Text("Playnite", color = p.foreground, fontSize = if (compact) 34.sp else 48.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-1.6).sp, maxLines = 1)
                    if (!compact) Text("Pick up where you left off.", color = p.muted, fontSize = 13.sp)
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.background(p.accent, RoundedCornerShape(12.dp)).padding(horizontal = 20.dp, vertical = if (compact) 10.dp else 13.dp)) {
                        Text(when { busy -> "Preparing…"; !configured && !config.demo -> "Set up Playnite"; status.power == PcPower.NOT_CONFIGURED -> "Set up connection"; status.streamReady -> "Play now  →"; else -> "Wake & Play  →" }, color = p.background, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                    }
                    if (!compact) Text(status.detail, color = p.muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}
