package com.pockethub.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.platform.BatteryDetail
import com.pockethub.launcher.platform.BatteryStatus
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.PairedDevice
import com.pockethub.launcher.platform.PairedKind
import com.pockethub.launcher.platform.PocketNotification
import com.pockethub.launcher.platform.SystemSnapshot
import com.pockethub.launcher.platform.groupNotifications
import com.pockethub.launcher.platform.relativeTime

/*
 * PocketHub's own system pages: the quick panel tiles, notifications, the recent apps switcher, the lock
 * screen and the Bluetooth and battery details. Shared Compose only (no android.*), drawn in the current
 * console look, so every theme carries through and the pages render on desktop.
 */

/** Unread notification counts by package, for the badges on app tiles. */
internal val LocalAppBadges = staticCompositionLocalOf<Map<String, Int>> { emptyMap() }

internal enum class SystemTile(val label: String, val icon: ImageVector) {
    WIFI("Wi-Fi", ConsoleIcons.Wifi),
    BLUETOOTH("Bluetooth", ConsoleIcons.Bluetooth),
    NOTIFICATIONS("Notifications", ConsoleIcons.Bell),
    RECENTS("Recent apps", ConsoleIcons.Recent),
    SLEEP("Sleep", ConsoleIcons.Moon),
    SCREENSHOT("Screenshot", ConsoleIcons.Camera),
    BATTERY("Battery", ConsoleIcons.Battery),
    HOME("PocketHub", ConsoleIcons.Home),
}

/** What the tiles say: the handheld's state plus the unread count. */
internal data class SystemTileState(val system: SystemSnapshot, val notifications: Int) {
    fun status(tile: SystemTile): String = when (tile) {
        SystemTile.WIFI -> system.wifi.label
        SystemTile.BLUETOOTH -> system.bluetooth.label
        SystemTile.NOTIFICATIONS -> when {
            !system.permissions.notifications -> "Allow access"
            notifications == 0 -> "All caught up"
            else -> "$notifications new"
        }
        SystemTile.RECENTS -> "Switch apps"
        SystemTile.SLEEP -> if (system.permissions.controls) "Screen off" else "Set up once"
        SystemTile.SCREENSHOT -> if (system.permissions.controls) "Capture screen" else "Set up once"
        SystemTile.BATTERY -> system.battery.label
        SystemTile.HOME -> "Back to Home"
    }
    fun active(tile: SystemTile): Boolean = when (tile) {
        SystemTile.WIFI -> system.wifi.enabled
        SystemTile.BLUETOOTH -> system.bluetooth.enabled
        SystemTile.NOTIFICATIONS -> notifications > 0
        SystemTile.BATTERY -> system.battery.charging
        else -> false
    }
}

/** Tiles in rows of [columns]; the first takes [first] so a panel can put the cursor there. */
@Composable
internal fun SystemTiles(tiles: List<SystemTile>, state: SystemTileState, onTile: (SystemTile) -> Unit, modifier: Modifier = Modifier,
    columns: Int = 3, first: FocusRequester? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        tiles.chunked(columns).forEachIndexed { row, line ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                line.forEachIndexed { column, tile ->
                    val focus = if (row == 0 && column == 0 && first != null) Modifier.focusRequester(first) else Modifier
                    SystemTileButton(tile, state.status(tile), state.active(tile), { onTile(tile) }, focus.weight(1f))
                }
                repeat(columns - line.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

@Composable
private fun SystemTileButton(tile: SystemTile, status: String, active: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    FocusSound(focused)
    val shape = Console.shapes.medium
    val ink = actionContent(focused)
    val base = if (active) p.secondary.copy(alpha = 0.16f).compositeOver(p.surface) else p.surface.copy(alpha = 0.7f)
    Column(modifier.heightIn(min = 92.dp).testTag("tile:${tile.name.lowercase()}")
        .cursor(focused, shape, pressed, lift = false, gap = 2.dp).clip(shape).background(actionFill(focused, base))
        .semantics { stateDescription = status }
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 11.dp), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        ConsoleIcon(tile.icon, if (active && !focused) p.secondary else ink, 22.dp)
        Text(tile.label, style = Console.type.label.copy(fontSize = 14.sp), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(status, style = Console.type.caption, color = actionContent(focused, p.muted), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** The tiles the quick panel offers over any app. */
internal val QuickPanelTiles = listOf(SystemTile.WIFI, SystemTile.BLUETOOTH, SystemTile.NOTIFICATIONS, SystemTile.RECENTS,
    SystemTile.SLEEP, SystemTile.SCREENSHOT, SystemTile.BATTERY, SystemTile.HOME)

/**
 * The quick panel PocketHub controls opens over any app with the button combo: volume and brightness
 * in place, then the system tiles. A side sheet like the launcher's quick menu, so the game stays visible.
 */
@Composable
internal fun QuickPanel(state: SystemTileState, volume: Int, brightness: Int?, clock: @Composable () -> Unit, battery: @Composable () -> Unit,
    onVolume: (Int) -> Unit, onBrightness: (Int) -> Unit, onTile: (SystemTile) -> Unit, onClose: () -> Unit, first: FocusRequester) {
    val p = Console.palette
    val reduced = Console.reducedMotion
    val slide = remember { Animatable(if (reduced) 0f else 1f) }
    LaunchedEffect(Unit) { slide.animateTo(0f, tween(220, easing = Emphasized)) }
    Box(Modifier.fillMaxSize().background(p.background.copy(alpha = 0.45f * (1f - slide.value))).pointerInput(Unit) { detectTapGestures { onClose() } },
        contentAlignment = Alignment.CenterEnd) {
        Column(Modifier.width(420.dp).fillMaxHeight().padding(12.dp)
            .graphicsLayer { translationX = slide.value * size.width; alpha = 1f - slide.value * 0.4f }
            .pointerInput(Unit) { detectTapGestures { } }
            .panel(Console.shapes.large, p.surface, p.foreground.copy(alpha = if (p.light) 0.16f else 0.10f))
            .padding(horizontal = 20.dp, vertical = 18.dp).testTag("quick-panel"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(10.dp).clip(Console.shapes.xs).background(p.accent))
                Text("Quick panel", style = Console.type.heading, color = p.foreground, modifier = Modifier.weight(1f), maxLines = 1)
                clock()
                battery()
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SettingsAction("Media volume", "Left / right to adjust", {}, Modifier.focusRequester(first), value = "$volume%", onAdjust = onVolume, level = volume,
                    icon = ConsoleIcons.Volume)
                if (brightness != null) SettingsAction("Brightness", "Left / right to adjust", {}, value = "$brightness%", onAdjust = onBrightness, level = brightness,
                    icon = ConsoleIcons.Brightness)
                else SettingsAction("Brightness", "Allow PocketHub to change system settings in Settings > Device", { onTile(SystemTile.HOME) },
                    value = "Allow", icon = ConsoleIcons.Brightness)
                SettingsHeading("System")
                SystemTiles(QuickPanelTiles, state, onTile)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                DialogButton(onClick = onClose) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { ButtonGlyph("B"); Text("Back") }
                }
            }
        }
    }
}

/** Notifications grouped by app, newest first. A opens one, X clears it. */
@Composable
internal fun NotificationList(items: List<PocketNotification>, icon: (String) -> ImageBitmap?, now: Long, open: (PocketNotification) -> Unit,
    dismiss: (PocketNotification) -> Unit, modifier: Modifier = Modifier, first: FocusRequester? = null) {
    val p = Console.palette
    Column(modifier.testTag("notification-list"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        var firstUsed = false
        groupNotifications(items).forEach { (pkg, list) ->
            Row(Modifier.padding(top = 6.dp, start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppBadgeIcon(list.first().app, icon(pkg), 20.dp)
                Text(list.first().app.uppercase(), style = Console.type.micro, color = p.muted, maxLines = 1)
            }
            list.forEach { item ->
                val focus = if (!firstUsed && first != null) Modifier.focusRequester(first).also { firstUsed = true } else Modifier
                NotificationCard(item, icon(pkg), now, { open(item) }, if (item.clearable) ({ dismiss(item) }) else null, focus)
            }
        }
    }
}

@Composable
private fun NotificationCard(item: PocketNotification, icon: ImageBitmap?, now: Long, open: () -> Unit, dismiss: (() -> Unit)?, modifier: Modifier) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    FocusSound(focused)
    val shape = Console.shapes.small
    val ink = actionContent(focused)
    val quiet = actionContent(focused, p.muted)
    Row(modifier.fillMaxWidth().testTag("notification:${item.key}")
        .cursor(focused, shape, pressed, lift = false, gap = 2.dp).clip(shape).background(actionFill(focused, p.surface.copy(alpha = 0.7f)))
        .tileShortcuts(onX = dismiss)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = open)
        .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        AppBadgeIcon(item.app, icon, 36.dp)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(item.title, style = Console.type.label, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (item.text.isNotEmpty()) Text(item.text, style = Console.type.caption, color = quiet, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(relativeTime(item.postedAt, now), style = Console.type.micro, color = quiet, maxLines = 1)
            if (focused && dismiss != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ButtonGlyph("X"); Text("Clear", style = Console.type.micro, color = quiet)
            }
        }
    }
}

/** An app's icon, or its initial on a tinted plate. */
@Composable
private fun AppBadgeIcon(label: String, icon: ImageBitmap?, size: androidx.compose.ui.unit.Dp) {
    AppIcon(InstalledApp("", label, icon), size)
}

/**
 * The recent apps switcher: big cards in a row, newest first. A switches to the app, X closes it.
 * [lastUsed] is null for apps only PocketHub's launch history knows.
 */
@Composable
internal fun RecentsStrip(apps: List<Pair<InstalledApp, Long?>>, now: Long, open: (String) -> Unit, close: (String) -> Unit,
    modifier: Modifier = Modifier, first: FocusRequester? = null) {
    Row(modifier.horizontalScroll(rememberScrollState()).testTag("recents-strip").padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        apps.forEachIndexed { index, (app, used) ->
            RecentCard(app, used?.let { relativeTime(it, now) } ?: "Opened from PocketHub", { open(app.component) }, { close(app.component) },
                if (index == 0 && first != null) Modifier.focusRequester(first) else Modifier)
        }
    }
}

@Composable
private fun RecentCard(app: InstalledApp, used: String, open: () -> Unit, close: () -> Unit, modifier: Modifier) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    FocusSound(focused)
    val shape = Console.shapes.large
    val ink = actionContent(focused)
    Column(modifier.width(176.dp).height(212.dp).testTag("recent:${app.component}")
        .cursor(focused, shape, pressed).clip(shape).background(actionFill(focused, p.surface.copy(alpha = 0.78f))).sheen(focused)
        .tileShortcuts(onX = close)
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = open)
        .padding(14.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
        AppIcon(app, 72.dp, focused)
        Text(app.label, style = Console.type.label, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(used, style = Console.type.micro, color = actionContent(focused, p.muted), maxLines = 1)
        Row(Modifier.graphicsLayer { alpha = if (focused) 1f else 0f }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ButtonGlyph("X"); Text("Close", style = Console.type.micro, color = actionContent(focused, p.muted))
        }
    }
}

/**
 * PocketHub's lock screen, shown when the screen turns off: the time, date, battery and the newest
 * notifications over the theme's backdrop. A, a tap on the prompt or a swipe up unlocks.
 */
@Composable
internal fun LockScreen(time: String, date: String, battery: BatteryDetail, notifications: List<PocketNotification>, icon: (String) -> ImageBitmap?,
    onUnlock: () -> Unit, art: ImageBitmap? = null) {
    val p = Console.palette
    val reduced = Console.reducedMotion
    val pulse = if (reduced) 1f else rememberInfiniteTransition(label = "lock").animateFloat(0.55f, 1f,
        infiniteRepeatable(tween(1_400), RepeatMode.Reverse), label = "lock-prompt").value
    var dragged by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize().background(p.background).testTag("lock-screen")
        .pointerInput(Unit) {
            detectVerticalDragGestures(onDragStart = { dragged = 0f }, onDragEnd = { if (dragged < -120.dp.toPx()) onUnlock(); dragged = 0f }) { _, amount ->
                dragged += amount
            }
        }) {
        if (art != null) FadeInImage(art, null, Modifier.fillMaxSize())
        else if (p.backdrop != Backdrop.NONE) Canvas(Modifier.fillMaxSize()) { drawBackdrop(p) }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(p.background.copy(alpha = 0.55f), p.background.copy(alpha = 0.2f),
            p.background.copy(alpha = 0.9f)))))
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 32.dp).graphicsLayer { translationY = dragged.coerceAtMost(0f) / 3 },
            horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
                Text(time, style = Console.type.numeral.copy(fontSize = 96.sp, lineHeight = 100.sp), color = p.foreground, maxLines = 1)
                Text(date, style = Console.type.heading, color = p.muted, maxLines = 1)
                Spacer(Modifier.height(14.dp))
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BatteryGlyph(BatteryStatus(battery.percent, battery.charging))
                    Text(battery.label, style = Console.type.caption, color = p.muted)
                }
            }
            if (notifications.isNotEmpty()) Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically)) {
                notifications.sortedByDescending { it.postedAt }.take(4).forEach { item ->
                    Row(Modifier.fillMaxWidth().panel(Console.shapes.small, p.surface.copy(alpha = 0.72f), p.foreground.copy(alpha = 0.08f))
                        .padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        AppBadgeIcon(item.app, icon(item.packageName), 30.dp)
                        Column(Modifier.weight(1f)) {
                            Text(item.title, style = Console.type.label, color = p.foreground, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (item.text.isNotEmpty()) Text(item.text, style = Console.type.caption, color = p.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                if (notifications.size > 4) Text("+${notifications.size - 4} more", style = Console.type.micro, color = p.muted, modifier = Modifier.padding(start = 4.dp))
            }
        }
        Row(Modifier.align(Alignment.BottomCenter).padding(bottom = 28.dp).graphicsLayer { alpha = pulse }
            .clip(Console.shapes.pill).background(p.surface.copy(alpha = 0.8f)).clickable(onClick = onUnlock)
            .padding(horizontal = 18.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ConsoleIcon(ConsoleIcons.Lock, p.accent, 18.dp)
            Text("Press", style = Console.type.label, color = p.foreground)
            ButtonGlyph("A")
            Text("or swipe up to unlock", style = Console.type.label, color = p.foreground)
        }
    }
}

/** Paired Bluetooth devices, connected ones first. */
@Composable
internal fun PairedDevices(devices: List<PairedDevice>, modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        devices.forEach { device ->
            SettingsAction(device.name, when (device.kind) {
                PairedKind.CONTROLLER -> "Controller or input device"
                PairedKind.AUDIO -> "Headphones or speaker"
                PairedKind.OTHER -> "Bluetooth device"
            }, {}, value = if (device.connected) "Connected" else "Paired", selected = device.connected, icon = when (device.kind) {
                PairedKind.CONTROLLER -> ConsoleIcons.Gamepad
                PairedKind.AUDIO -> ConsoleIcons.Volume
                PairedKind.OTHER -> ConsoleIcons.Bluetooth
            })
        }
    }
}

/** The battery's details, one row each, as far as Android reports them. */
@Composable
internal fun BatteryDetails(battery: BatteryDetail, modifier: Modifier = Modifier, first: FocusRequester? = null) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SettingsAction("Charge", "How full the battery is", {}, if (first != null) Modifier.focusRequester(first) else Modifier,
            value = battery.percent?.let { "$it%" } ?: "Unknown", level = battery.percent, icon = ConsoleIcons.Battery)
        SettingsAction("Power", "Where power comes from now", {}, value = if (battery.charging) "Charging · ${battery.source ?: "plugged in"}" else "On battery",
            icon = ConsoleIcons.Bolt)
        battery.temperatureC?.let { SettingsAction("Temperature", "Handhelds slow down when the battery runs hot", {}, value = "%.1f °C".format(it), icon = ConsoleIcons.Info) }
        battery.health?.let { SettingsAction("Health", "As the battery reports it", {}, value = it, icon = ConsoleIcons.Shield) }
        battery.voltageMv?.let { SettingsAction("Voltage", "Battery voltage", {}, value = "%.2f V".format(it / 1000f), icon = ConsoleIcons.Signal) }
    }
}
