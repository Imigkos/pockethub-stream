package com.pockethub.launcher.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.NotificationFeed
import com.pockethub.launcher.platform.packageOf
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * The launcher's system dialogs: notifications, the recent apps switcher, Bluetooth and battery. They open
 * from the quick menu, the status bar, Settings > Device and PocketHub controls' quick panel, in place of
 * Android's shade, recents screen and settings pages.
 */

/** The tiles in the launcher's quick menu (the over-any-app panel adds Screenshot and Home). */
internal val LauncherTiles = listOf(SystemTile.WIFI, SystemTile.BLUETOOTH, SystemTile.NOTIFICATIONS, SystemTile.RECENTS,
    SystemTile.BATTERY, SystemTile.SLEEP)

/** App icons by package, for notifications. */
@Composable
private fun rememberIcons(apps: List<InstalledApp>) = remember(apps) {
    val byPackage = apps.groupBy { packageOf(it.component) }.mapValues { (_, list) -> list.firstNotNullOfOrNull { it.icon } }
    ({ pkg: String -> byPackage[pkg] })
}

@Composable
private fun rememberNow(): Long {
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) { while (true) { delay(30_000); now = System.currentTimeMillis() } }
    return now
}

/** Puts the cursor back on the first row after the focused one leaves the list. */
@Composable
private fun rememberRefocus(first: FocusRequester): () -> Unit {
    val scope = rememberCoroutineScope()
    return { scope.launch { withFrameNanos { }; withFrameNanos { }; runCatching { first.requestFocus() } } }
}

@Composable
internal fun NotificationsDialog(model: HubViewModel, dismiss: () -> Unit) {
    val items by model.notifications.collectAsStateWithLifecycle()
    val connected by NotificationFeed.connected.collectAsStateWithLifecycle()
    val system by model.system.collectAsStateWithLifecycle()
    val apps by model.apps.collectAsStateWithLifecycle()
    val icon = rememberIcons(apps)
    val now = rememberNow()
    val first = remember { FocusRequester() }
    val allow = remember { FocusRequester() }
    val refocus = rememberRefocus(first)
    LaunchedEffect(Unit) { model.refreshSystem() }
    val access = connected || system.permissions.notifications
    ConsoleAlertDialog(onDismissRequest = dismiss, sheet = true, focusConfirm = access && items.isEmpty(),
        initialFocus = when { !access -> allow; items.isNotEmpty() -> first; else -> null },
        title = { Text("Notifications") }, text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when {
                    !access -> {
                        SettingsNote("Allow notification access once and every app's notifications appear here, as badges on your apps and on PocketHub's lock screen, so Android's shade can stay closed.")
                        HubButton("Allow notification access", { model.action { model.systemControls.allowNotifications() } },
                            Modifier.fillMaxWidth().focusRequester(allow), icon = ConsoleIcons.Bell, primary = true)
                    }
                    items.isEmpty() -> EmptyState(ConsoleIcons.Bell, "All caught up", "New notifications appear here and as badges on your apps.")
                    else -> {
                        NotificationList(items, icon, now, { dismiss(); model.openNotification(it) }, { model.dismissNotification(it); refocus() }, first = first)
                        SettingsNote("A opens · X clears")
                    }
                }
            }
        },
        dismissButton = if (items.any { it.clearable }) ({ DialogButton(onClick = model::clearNotifications) { Text("Clear all") } }) else null,
        confirmButton = { DialogButton(onClick = dismiss) { BackLabel() } })
}

@Composable
internal fun RecentsDialog(model: HubViewModel, dismiss: () -> Unit) {
    val recents by model.recents.collectAsStateWithLifecycle()
    val apps by model.apps.collectAsStateWithLifecycle()
    val system by model.system.collectAsStateWithLifecycle()
    LaunchedEffect(apps) { model.refreshRecents() }
    LaunchedEffect(Unit) { model.refreshSystem() }
    val cards = remember(recents, apps) {
        val byComponent = apps.associateBy { it.component }
        recents.mapNotNull { recent -> byComponent[recent.component]?.let { it to recent.lastUsed } }
    }
    val now = rememberNow()
    val first = remember { FocusRequester() }
    val refocus = rememberRefocus(first)
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = cards.isEmpty(), initialFocus = if (cards.isEmpty()) null else first,
        title = { Text("Recent apps") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (cards.isEmpty()) EmptyState(ConsoleIcons.Recent, "No recent apps", "Apps you open appear here, newest first.")
                else RecentsStrip(cards, now, { dismiss(); model.switchTo(it) }, { model.closeRecent(it); refocus() }, first = first)
                if (!system.permissions.usage) SettingsAction("Include apps opened elsewhere", "Allow usage access once so apps opened outside PocketHub appear too",
                    { model.action { model.systemControls.allowUsage() } }, value = "Allow", icon = ConsoleIcons.Shield)
            }
        }, confirmButton = { DialogButton(onClick = dismiss) { BackLabel() } })
}

@Composable
internal fun BluetoothDialog(model: HubViewModel, dismiss: () -> Unit) {
    val system by model.system.collectAsStateWithLifecycle()
    val bluetooth = system.bluetooth
    val focus = remember { FocusRequester() }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.refreshSystem() }
    LaunchedEffect(Unit) { while (true) { model.refreshSystem(); delay(4_000) } }
    ConsoleAlertDialog(onDismissRequest = dismiss, sheet = true, focusConfirm = false, initialFocus = focus, title = { Text("Bluetooth") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsAction("Bluetooth", when {
                !bluetooth.available -> "This handheld reports no Bluetooth"
                bluetooth.enabled -> "Android turns Bluetooth off only from its own quick settings; A opens pairing"
                else -> "A asks Android to turn it on"
            }, {
                if (!bluetooth.enabled) model.action { model.systemControls.bluetoothOn() } else model.action { model.systemControls.pairNew() }
            }, Modifier.focusRequester(focus), value = bluetooth.label, enabled = bluetooth.available, toggle = bluetooth.enabled, icon = ConsoleIcons.Bluetooth)
            if (bluetooth.enabled && !bluetooth.canList && Build.VERSION.SDK_INT >= 31) SettingsAction("Show paired devices", "Allow Nearby devices once",
                { permission.launch(Manifest.permission.BLUETOOTH_CONNECT) }, value = "Allow", icon = ConsoleIcons.Shield)
            if (bluetooth.paired.isNotEmpty()) {
                SettingsHeading("Paired")
                PairedDevices(bluetooth.paired)
            } else if (bluetooth.enabled && bluetooth.canList) SettingsNote("No paired devices yet.")
            if (bluetooth.available) SettingsAction("Pair a new device", "Pairing happens in Android's Bluetooth screen", { model.action { model.systemControls.pairNew() } },
                icon = ConsoleIcons.Plus)
        }
    }, confirmButton = { DialogButton(onClick = dismiss) { BackLabel() } })
}

@Composable
internal fun BatteryDialog(model: HubViewModel, dismiss: () -> Unit) {
    val system by model.system.collectAsStateWithLifecycle()
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { while (true) { model.refreshSystem(); delay(5_000) } }
    ConsoleAlertDialog(onDismissRequest = dismiss, sheet = true, focusConfirm = false, initialFocus = focus, title = { Text("Battery") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            BatteryDetails(system.battery, first = focus)
            SettingsAction("Battery saver", "Android's power saving options", { model.action { model.systemControls.batterySaver() } }, icon = ConsoleIcons.Bolt)
        }
    }, confirmButton = { DialogButton(onClick = dismiss) { BackLabel() } })
}
