@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.platform.ExternalApps
import com.pockethub.launcher.platform.InstalledApp
import kotlinx.coroutines.delay
import java.time.LocalTime
import java.time.format.DateTimeFormatter

internal val Ink = Color(0xFF10151D)
internal val Panel = Color(0xFF1B2330)
internal val Lime = Color(0xFFD3F779)
internal val Muted = Color(0xFFA6B0BD)
internal val Cream = Color(0xFFF0F2EB)
internal val Coral = Color(0xFFF19C7D)
private val HubColors = darkColorScheme(primary = Lime, onPrimary = Ink, background = Ink,
    surface = Panel, onSurface = Cream, secondary = Coral, onSecondary = Ink)

@Composable
fun HubApp(model: HubViewModel) {
    MaterialTheme(colorScheme = HubColors) {
        val config by model.settings.collectAsStateWithLifecycle()
        val apps by model.apps.collectAsStateWithLifecycle()
        val pins by model.favorites.collectAsStateWithLifecycle()
        val game by model.game.collectAsStateWithLifecycle()
        val wake by model.wake.state.collectAsStateWithLifecycle()
        val message by model.message.collectAsStateWithLifecycle()
        var page by rememberSaveable { mutableStateOf("Favorites") }
        var tailscaleDialog by rememberSaveable { mutableStateOf(false) }
        var selectedComponent by rememberSaveable { mutableStateOf<String?>(null) }
        LaunchedEffect(page, apps, pins) {
            val visible = if (page == "All Apps") apps else apps.filter { it.component in pins }
            if (page == "Favorites" && (selectedComponent == null || (selectedComponent != "pc-game" && visible.none { it.component == selectedComponent }))) selectedComponent = "pc-game"
            if (page == "All Apps" && visible.none { it.component == selectedComponent }) selectedComponent = visible.firstOrNull()?.component
        }
        val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) model.importGame(uri) }
        val context = LocalContext.current
        DisposableEffect(context) {
            val receiver = object : BroadcastReceiver() { override fun onReceive(context: Context?, intent: Intent?) { model.refreshApps() } }
            val filter = IntentFilter().apply { addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package") }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            onDispose { context.unregisterReceiver(receiver) }
        }
        BackHandler(enabled = wake.busy || page != "Favorites" || tailscaleDialog) {
            when { tailscaleDialog -> tailscaleDialog = false; wake.busy -> model.wake.cancel(); else -> page = "Favorites" }
        }
        Surface(modifier = Modifier.fillMaxSize(), color = Ink, contentColor = Cream) {
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Ink, Color(0xFF18222B), Ink)))) {
            if (page == "Settings") {
                SettingsScreen(model, config, game, onBack = { page = "Favorites" }, onImport = { picker.launch(arrayOf("*/*")) })
            } else {
                Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Header(config.demo, onSettings = { model.wake.cancel(); page = "Settings" })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        listOf("Favorites", "All Apps").forEach { tab ->
                            HubButton(tab, onClick = { page = tab }, selected = page == tab)
                        }
                        Spacer(Modifier.weight(1f))
                        Text(if (page == "Favorites") "YOUR NEXT SESSION" else "${apps.size} INSTALLED APPS", color = Muted, fontSize = 10.sp, letterSpacing = 1.6.sp)
                    }
                    BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
                        val tileHeight = maxHeight.coerceAtMost(202.dp).minus(12.dp).coerceAtLeast(120.dp)
                        if (page == "Favorites") {
                            val list = rememberLazyListState()
                            LazyRow(state = list, horizontalArrangement = Arrangement.spacedBy(16.dp), contentPadding = PaddingValues(6.dp), modifier = Modifier.fillMaxSize()) {
                                item(key = "pc-game") {
                                    PcTile(title = game?.title ?: "Your PC game", demo = config.demo, busy = wake.busy,
                                        height = tileHeight, selected = selectedComponent == "pc-game", onFocus = { selectedComponent = "pc-game" },
                                        onClick = { if (!config.demo && game == null) page = "Settings" else model.play() })
                                }
                                items(apps.filter { it.component in pins }, key = { it.component }) { app ->
                                    AppTile(app, true, selectedComponent == app.component, { selectedComponent = app.component },
                                        { model.openApp(app.component) }, { model.pin(app.component) }, height = tileHeight.coerceAtMost(164.dp))
                                }
                                if (pins.isEmpty()) item(key = "empty") {
                                    Column(Modifier.width(200.dp).height(tileHeight).padding(20.dp), verticalArrangement = Arrangement.Center) {
                                        Text("Make it yours.", fontSize = 23.sp, fontWeight = FontWeight.Medium)
                                        Spacer(Modifier.height(10.dp))
                                        Text("Find an app in All Apps. Hold its tile or press X to pin it here.", color = Muted, fontSize = 13.sp, lineHeight = 19.sp)
                                    }
                                }
                            }
                        } else {
                            LazyVerticalGrid(columns = GridCells.Adaptive(126.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(6.dp), modifier = Modifier.fillMaxSize()) {
                                items(apps, key = { it.component }) { app -> AppTile(app, app.component in pins,
                                    selectedComponent == app.component, { selectedComponent = app.component },
                                    { model.openApp(app.component) }, { model.pin(app.component) }) }
                            }
                            if (apps.isEmpty()) Text("Loading installed apps…", color = Muted, modifier = Modifier.align(Alignment.Center))
                        }
                    }
                    WakeStrip(wake, config.demo, onCancel = { model.wake.cancel() }, onRetry = { model.retry() })
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        HubButton("Tailscale", { model.wake.cancel(); tailscaleDialog = true })
                        HubButton("Wake PC", { model.play(false) }, enabled = !wake.busy)
                        HubButton("Open Artemis", { model.action { model.wake.cancel(); model.external.openPackage(ExternalApps.ARTEMIS_PACKAGE) } })
                        Spacer(Modifier.weight(1f))
                        Text("A  Open    X  Pin    B  Back", color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        }
        if (tailscaleDialog) AlertDialog(onDismissRequest = { tailscaleDialog = false }, title = { Text("Tailscale") },
            text = { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (config.demo) "Connect/disconnect is disabled in demo mode." else "Send a connection request, or open Tailscale to check its status. Disconnecting can interrupt streaming.", color = Muted)
                HubButton("Connect", { tailscaleDialog = false; model.tailscale(true) }, enabled = !config.demo)
                HubButton("Disconnect", { tailscaleDialog = false; model.tailscale(false) }, enabled = !config.demo)
                HubButton("Open Tailscale", { tailscaleDialog = false; model.action { model.external.openPackage(ExternalApps.TAILSCALE_PACKAGE) } })
            } }, confirmButton = { TextButton(onClick = { tailscaleDialog = false }) { Text("Back") } })
        if (message != null) AlertDialog(onDismissRequest = model::dismissMessage, title = { Text("Pocket Hub") }, text = { Text(message.orEmpty()) },
            confirmButton = { TextButton(onClick = model::dismissMessage) { Text("OK") } },
            dismissButton = {
                if (message.orEmpty().contains("Artemis")) TextButton(onClick = { model.dismissMessage(); model.action { model.external.openPackage(ExternalApps.ARTEMIS_PACKAGE) } }) { Text("Open Artemis") }
            })
    }
}

@Composable
private fun Header(demo: Boolean, onSettings: () -> Unit) {
    var time by remember { mutableStateOf(LocalTime.now()) }
    LaunchedEffect(Unit) { while (true) { time = LocalTime.now(); delay(15_000) } }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Box(Modifier.size(30.dp).clip(RoundedCornerShape(9.dp)).background(Lime), contentAlignment = Alignment.Center) { Text("P", color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Black) }
        Spacer(Modifier.width(10.dp))
        Text("pocket", fontSize = 23.sp, fontWeight = FontWeight.Bold, letterSpacing = (-1).sp)
        Text(" hub", color = Muted, fontSize = 23.sp, fontWeight = FontWeight.Light, letterSpacing = (-1).sp)
        Spacer(Modifier.width(16.dp))
        Text(if (demo) "DEMO" else "LOCAL + PC", color = if (demo) Coral else Lime, fontSize = 10.sp, letterSpacing = 1.2.sp)
        Spacer(Modifier.weight(1f))
        Text(time.format(DateTimeFormatter.ofPattern("HH:mm")), fontSize = 17.sp, color = Cream)
        Spacer(Modifier.width(18.dp))
        HubButton("Settings", onSettings)
    }
}

@Composable
internal fun HubButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, selected: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    Button(onClick = onClick, enabled = enabled, interactionSource = interaction,
        modifier = modifier.heightIn(min = 44.dp).then(if (focused) Modifier.border(2.dp, Lime, RoundedCornerShape(14.dp)) else Modifier),
        shape = RoundedCornerShape(14.dp), border = if (selected) BorderStroke(1.dp, Lime.copy(alpha = 0.5f)) else null,
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 9.dp),
        colors = ButtonDefaults.buttonColors(containerColor = if (selected) Lime else Panel, contentColor = if (selected) Ink else Cream)) {
        Text(label, fontSize = 12.sp, maxLines = 1)
    }
}

@Composable
private fun TileFocus(restore: Boolean, onFocus: () -> Unit, modifier: Modifier = Modifier, content: @Composable (Modifier, Boolean) -> Unit) {
    val requester = remember { FocusRequester() }
    var focused by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(restore) { if (restore) runCatching { requester.requestFocus() } }
    DisposableEffect(lifecycle, restore) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_RESUME && restore) runCatching { requester.requestFocus() } }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val scale by animateFloatAsState(if (focused) 1.025f else 1f, label = "focus")
    content(modifier.focusRequester(requester).onFocusChanged { focused = it.isFocused; if (it.isFocused) onFocus() }
        .graphicsLayer { scaleX = scale; scaleY = scale }, focused)
}

@Composable
private fun PcTile(title: String, demo: Boolean, busy: Boolean, height: androidx.compose.ui.unit.Dp, selected: Boolean, onFocus: () -> Unit, onClick: () -> Unit) {
    TileFocus(selected, onFocus, Modifier.width(300.dp).height(height)) { base, focused ->
        Box(base.clip(RoundedCornerShape(22.dp)).background(Brush.linearGradient(listOf(Color(0xFF354D48), Color(0xFF223133), Color(0xFF222B34))))
            .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Color(0xFF435650), RoundedCornerShape(22.dp))
            .combinedClickable(enabled = !busy, onClick = onClick)) {
            Canvas(Modifier.fillMaxSize()) {
                drawCircle(Lime.copy(alpha = 0.07f), 120.dp.toPx(), Offset(size.width * 0.88f, size.height * 0.34f))
                drawCircle(Lime.copy(alpha = 0.10f), 75.dp.toPx(), Offset(size.width * 0.88f, size.height * 0.34f))
                drawRoundRect(Lime.copy(alpha = 0.55f), Offset(size.width - 92.dp.toPx(), 38.dp.toPx()), Size(54.dp.toPx(), 37.dp.toPx()), androidx.compose.ui.geometry.CornerRadius(5.dp.toPx()))
                drawLine(Lime.copy(alpha = 0.65f), Offset(size.width - 66.dp.toPx(), 75.dp.toPx()), Offset(size.width - 66.dp.toPx(), 85.dp.toPx()), 3.dp.toPx())
                drawLine(Lime.copy(alpha = 0.65f), Offset(size.width - 77.dp.toPx(), 85.dp.toPx()), Offset(size.width - 55.dp.toPx(), 85.dp.toPx()), 3.dp.toPx())
            }
            Column(Modifier.fillMaxSize().padding(20.dp), verticalArrangement = Arrangement.SpaceBetween) {
                Text(if (demo) "APOLLO / DEMO" else "APOLLO / PC", color = Lime, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.8.sp)
                Column {
                    Text(title, fontSize = 25.sp, fontWeight = FontWeight.SemiBold, lineHeight = 29.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 245.dp))
                    Spacer(Modifier.height(10.dp))
                    Text(if (busy) "PREPARING YOUR SESSION…" else if (demo) "TRY WAKE & PLAY  →" else "WAKE & PLAY  →", color = Lime, fontSize = 10.sp, letterSpacing = 1.sp)
                }
            }
        }
    }
}

@Composable
private fun AppTile(app: InstalledApp, pinned: Boolean, selected: Boolean, onFocus: () -> Unit, open: () -> Unit, pin: () -> Unit, height: androidx.compose.ui.unit.Dp = 164.dp) {
    TileFocus(selected, onFocus, Modifier.width(126.dp).height(height)) { base, focused ->
        Column(base.clip(RoundedCornerShape(20.dp)).background(Panel)
            .border(if (focused) 3.dp else 1.dp, if (focused) Lime else Color(0xFF2C3745), RoundedCornerShape(20.dp))
            .onPreviewKeyEvent { key ->
                if (key.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BUTTON_X) {
                    if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) pin()
                    true
                } else false
            }.combinedClickable(onClick = open, onLongClick = pin).padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Box(Modifier.fillMaxWidth().height(16.dp), contentAlignment = Alignment.TopEnd) { if (pinned) Text("★", color = Lime, fontSize = 12.sp) }
            if (app.icon != null) Image(app.icon, contentDescription = null, modifier = Modifier.size(58.dp).clip(RoundedCornerShape(14.dp)))
            else Box(Modifier.size(58.dp).background(Color(0xFF344551), CircleShape), contentAlignment = Alignment.Center) { Text(app.label.take(1), fontSize = 25.sp) }
            Spacer(Modifier.height(12.dp))
            Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, lineHeight = 16.sp)
        }
    }
}

@Composable
private fun WakeStrip(state: WakeState, demo: Boolean, onCancel: () -> Unit, onRetry: () -> Unit) {
    val label = when (state.phase) {
        WakePhase.IDLE -> if (demo) "Demo mode" else "Ready to play"
        WakePhase.CHECKING -> "Checking"
        WakePhase.WAKING, WakePhase.WAITING -> "Waking"
        WakePhase.READY -> "Ready"
        WakePhase.LAUNCHING -> "Launching"
        WakePhase.HANDED_OFF -> if (demo) "Demo complete" else "Opened Artemis"
        WakePhase.TIMED_OUT -> "Timed out"
        WakePhase.CANCELLED -> "Cancelled"
        WakePhase.ERROR -> "Couldn't start"
    }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Panel.copy(alpha = 0.7f)).padding(horizontal = 16.dp, vertical = 9.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(7.dp).background(if (state.phase in listOf(WakePhase.ERROR, WakePhase.TIMED_OUT)) Coral else Lime, CircleShape))
        Column(Modifier.weight(1f)) {
            Text(label, fontWeight = FontWeight.Medium, fontSize = 12.sp)
            Text(state.detail, color = Muted, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (state.busy) {
            CircularProgressIndicator(Modifier.size(18.dp), color = Lime, strokeWidth = 2.dp)
            HubButton("Cancel", onCancel)
        } else if (state.phase in listOf(WakePhase.TIMED_OUT, WakePhase.CANCELLED, WakePhase.ERROR)) HubButton("Retry", onRetry)
    }
}
