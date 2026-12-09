@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.os.Build
import android.text.format.Formatter
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockethub.core.ArtEntry
import com.pockethub.core.ConnectionMode
import com.pockethub.launcher.BuildConfig
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.ConsoleTheme
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.platform.orderedPinnedApps
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect

private val categories = listOf("Device", "Appearance", "Connection", "Updates", "Emulation", "Advanced", "About")

@Composable
internal fun SettingsScreen(model: HubViewModel, config: HubSettings, game: ArtEntry?, onBack: () -> Unit,
    onImport: () -> Unit, onWallpaper: () -> Unit, initialCategory: String = "Device") {
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var advanced by rememberSaveable { mutableStateOf<String?>(null) }
    var tailscale by remember { mutableStateOf(false) }
    var adjusting by remember { mutableStateOf<String?>(null) }
    var checkingConnection by remember { mutableStateOf(false) }
    var arrangingPins by remember { mutableStateOf(false) }
    var controllerGuide by remember { mutableStateOf(false) }
    var hiddenAppsOpen by remember { mutableStateOf(false) }
    val apps by model.apps.collectAsStateWithLifecycle()
    val pins by model.favorites.collectAsStateWithLifecycle()
    val pinOrder by model.favoriteOrder.collectAsStateWithLifecycle()
    val hiddenApps by model.hiddenApps.collectAsStateWithLifecycle()
    val pinnedApps = remember(apps, pins, pinOrder, hiddenApps) { orderedPinnedApps(com.pockethub.launcher.platform.curatedApps(apps, hiddenApps), pins, pinOrder) }
    val diagnostics by model.diagnostics.collectAsStateWithLifecycle()
    val device by model.device.collectAsStateWithLifecycle()
    val background by model.wallpaper.collectAsStateWithLifecycle()
    val wallpaperBusy by model.wallpaperBusy.collectAsStateWithLifecycle()
    val update by model.update.collectAsStateWithLifecycle()
    val publishing by model.publishing.collectAsStateWithLifecycle()
    val status by model.pcStatus.collectAsStateWithLifecycle()
    val route by model.resolvedLocation.collectAsStateWithLifecycle()
    val wake by model.wake.state.collectAsStateWithLifecycle()
    val navigation = remember { categories.associateWith { FocusRequester() } }
    val contentFocus = remember { FocusRequester() }
    var enterContent by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(model) { model.controllerEvents.collect { code ->
        if (advanced == null && !tailscale && !checkingConnection && !arrangingPins && !controllerGuide && !hiddenAppsOpen && adjusting == null && code in listOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1)) {
            category = categories[(categories.indexOf(category) + if (code == KeyEvent.KEYCODE_BUTTON_R1) 1 else categories.size - 1) % categories.size]
            enterContent = true
        }
    } }
    LaunchedEffect(lifecycle, category, advanced) {
        if (advanced == null && category in listOf("Device", "Connection")) lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            model.refreshDevice()
            var ticks = 0
            while (true) {
                delay(3_000)
                if (++ticks % 10 == 0) model.refreshDevice() else if (category == "Device") model.refreshDeviceLevels()
            }
        }
    }
    LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; navigation.getValue(category).requestFocus() }
    LaunchedEffect(category, enterContent, advanced) { if (enterContent && advanced == null) {
        inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; contentFocus.requestFocus(); enterContent = false
    } }
    BackHandler(enabled = advanced == null && !tailscale && !checkingConnection && !arrangingPins && !controllerGuide && !hiddenAppsOpen && adjusting == null) { onBack() }
    if (advanced != null) {
        AdvancedSettingsScreen(model, config, game, advanced!!, { advanced = null; enterContent = true }, onImport)
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp).onPreviewKeyEvent { key ->
        val code = key.nativeKeyEvent.keyCode
        if (code in listOf(KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1)) {
            if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) {
                category = categories[(categories.indexOf(category) + if (code == KeyEvent.KEYCODE_BUTTON_R1) 1 else categories.size - 1) % categories.size]
                enterContent = true
            }; true
        } else false
    }, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f)); HubButton("B  Back", onBack)
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(170.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                categories.forEach { tab ->
                    HubButton(tab, { category = tab; enterContent = true }, Modifier.fillMaxWidth().focusRequester(navigation.getValue(tab))
                        .onPreviewKeyEvent { key ->
                            if (key.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                                if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) { category = tab; enterContent = true }; true
                            } else false
                        }, selected = category == tab)
                }
            }
            key(category) { Entrance(category, Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (category) {
                        "Device" -> {
                            SettingsAction("Media volume", "Left / right to adjust", { adjusting = "Volume" }, Modifier.focusRequester(contentFocus),
                                value = "${device.volume * 100 / device.maxVolume}%", onAdjust = model::adjustVolume)
                            SettingsAction("Brightness", if (device.canChangeBrightness) "Manual device brightness · left / right to adjust" else "Allow brightness control once in Android", {
                                if (device.canChangeBrightness) adjusting = "Brightness" else model.action { model.deviceControls.brightnessPermission() }
                            }, value = if (device.canChangeBrightness) "${device.brightness}%" else "Allow", onAdjust = if (device.canChangeBrightness) model::adjustBrightness else null)
                            SettingsAction("Wi-Fi", "${device.network} · ${device.vpn}", { model.action { model.deviceControls.wifi() } })
                            SettingsAction("Bluetooth", "Controllers, headphones and speakers", { model.action { model.deviceControls.bluetooth() } })
                            SettingsAction("Controller guide", "Connected controllers and PocketHub buttons", { controllerGuide = true })
                            SettingsAction("Display & refresh rate", "Open your device's display options", { model.action { model.deviceControls.display() } })
                            SettingsAction("Sound & audio output", "Device sound settings", { model.action { model.deviceControls.sound() } })
                            SettingsAction("Battery saver", "Open Android power options", { model.action { model.deviceControls.battery() } })
                            SettingsAction("Stay awake on the home screen", "Applies while PocketHub is visible", { model.preferences { it.copy(keepAwake = !it.keepAwake) } }, value = if (config.keepAwake) "On" else "Off")
                            SettingsAction("Storage", "${Formatter.formatShortFileSize(context, device.storageFree)} free of ${Formatter.formatShortFileSize(context, device.storageTotal)}", { model.action { model.deviceControls.storage() } })
                            SettingsAction("All Android settings", "More device controls", { model.action { model.external.androidSettings() } })
                        }
                        "Appearance" -> {
                            Text("Theme", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                ConsoleTheme.entries.forEachIndexed { index, theme ->
                                    val p = palette(theme)
                                    val interaction = remember(theme) { MutableInteractionSource() }
                                    val focused by interaction.collectIsFocusedAsState()
                                    FocusSound(focused)
                                    Button(onClick = { model.preferences { it.copy(theme = theme) } }, interactionSource = interaction, modifier = Modifier.weight(1f).height(90.dp)
                                        .then(if (focused) Modifier.border(3.dp, p.accent, RoundedCornerShape(18.dp)) else Modifier)
                                        .then(if (index == 0) Modifier.focusRequester(contentFocus) else Modifier),
                                        colors = ButtonDefaults.buttonColors(containerColor = p.background, contentColor = p.foreground),
                                        border = BorderStroke(if (theme == config.theme) 2.dp else 1.dp, if (theme == config.theme) p.secondary else p.muted.copy(alpha = 0.3f)), shape = RoundedCornerShape(18.dp)) {
                                        // Each swatch previews its own focus and selection colours on its own background.
                                        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                            Row {
                                                Box(Modifier.size(20.dp).background(p.accent, CircleShape))
                                                Box(Modifier.offset(x = (-6).dp).size(20.dp).border(2.dp, p.background, CircleShape).background(p.secondary, CircleShape))
                                            }
                                            Text(theme.title, fontSize = 12.sp, maxLines = 1)
                                        }
                                    }
                                }
                            }
                            SettingsAction("Arrange pinned apps", "Choose the order on Home and the Pinned shelf", { arrangingPins = true }, enabled = pinnedApps.isNotEmpty())
                            SettingsAction("Hidden apps", "Restore apps hidden from the console library", { hiddenAppsOpen = true }, value = hiddenApps.size.toString())
                            SettingsAction("Background artwork", if (wallpaperBusy) "Updating background…" else "Choose a photo or illustration from this device", onWallpaper, enabled = !wallpaperBusy)
                            SettingsAction("Artwork dimming", if (background == null) "Choose background artwork first" else "Left / right to keep your artwork readable", { adjusting = "Artwork dimming" },
                                value = "${config.artworkDimPercent}%", enabled = background != null && !wallpaperBusy, onAdjust = model::adjustArtworkDimming)
                            SettingsAction("Use theme background", "Remove custom artwork", model::clearWallpaper, enabled = !wallpaperBusy && background != null)
                            SettingsAction("Reduced motion", "Quiet transitions and a still background", { model.preferences { it.copy(reducedMotion = !it.reducedMotion) } }, value = if (config.reducedMotion) "On" else "Off")
                            SettingsAction("Navigation sounds", "Subtle focus sounds / uses media volume", { model.preferences { it.copy(navigationSounds = !it.navigationSounds) } }, value = if (config.navigationSounds) "On" else "Off")
                        }
                        "Connection" -> {
                            SettingsAction("Play location", "Automatic checks your home PC or hserver before choosing a route", {
                                model.preferences { it.copy(connectionMode = ConnectionMode.entries[(it.connectionMode.ordinal + 1) % 3]) }
                            }, Modifier.focusRequester(contentFocus), value = config.connectionMode.label,
                                onAdjust = { delta -> model.preferences { it.copy(connectionMode = ConnectionMode.entries[(it.connectionMode.ordinal + delta + 3) % 3]) } })
                            Text(if (config.demo) "Demo · no live connection" else "${if (config.connectionMode == ConnectionMode.AUTO) "Auto · " else ""}${route?.label ?: "Detecting…"} · ${status.detail}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                            SettingsAction("Wake PC", "Start Apollo without opening a stream", { model.play(false) }, enabled = !wake.busy)
                            Text("${device.network} · ${device.vpn}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp))
                            SettingsAction("Run connection check", "Read Apollo, UpSnap and updater status without waking the PC", {
                                checkingConnection = true; model.runConnectionCheck()
                            }, enabled = !wake.busy)
                            SettingsAction("Tailscale", "Connect, disconnect or open Tailscale", { tailscale = true })
                            SettingsAction("PC & network setup", "Addresses and wake configuration", { advanced = "PC" })
                        }
                        "Updates" -> {
                            SettingsAction(if (update.busy) "Working…" else "Check for updates", update.message, model::checkUpdates, Modifier.focusRequester(contentFocus))
                            if (update.release != null && update.apk == null) SettingsAction("Download update", "Version ${update.release?.versionName}", model::downloadUpdate, enabled = !update.busy)
                            if (update.apk != null) SettingsAction("Install update", "Android will ask you to confirm", model::installUpdate)
                            if (update.apk != null && !update.busy) SettingsAction("Remove downloaded update", "Free the APK's storage; download it again later", model::discardUpdate)
                            if (update.busy) SettingsAction("Cancel", "Stop checking or downloading", model::cancelUpdate)
                            SettingsAction("Check when PocketHub opens", "Show an update badge when a new release is available", { model.preferences { it.copy(checkUpdatesOnStart = !it.checkUpdatesOnStart) } }, value = if (config.checkUpdatesOnStart) "On" else "Off")
                            publishing?.let { info ->
                                Text("Automatic publishing: ${if (info.enabled) "On" else "Off"}${info.error?.let { "\n$it" } ?: if (info.enabled) " · hserver checks successful GitHub builds" else ""}", color = if (info.error == null) Muted else Coral, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                            }
                            update.release?.changelog?.takeIf { it.isNotBlank() }?.let {
                                Text("WHAT'S NEW", color = Lime, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp)); Text(it, color = Muted, fontSize = 13.sp)
                            }
                            SettingsAction("Update service setup", "Server address and read token", { advanced = "Updates" })
                            Text("PocketHub ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(12.dp))
                        }
                        "Emulation" -> EmulationSettings(Modifier.focusRequester(contentFocus))
                        "Advanced" -> {
                            SettingsAction("PC & network addresses", "Home, Remote and wake service", { advanced = "PC" }, Modifier.focusRequester(contentFocus))
                            SettingsAction("UpSnap account", "Sign in and select the gaming PC", { advanced = "Account" })
                            SettingsAction("Playnite launcher", game?.title ?: "Import your .art launcher", { advanced = "Playnite" })
                            SettingsAction("Update service", "Server address and read token", { advanced = "Updates" })
                            SettingsAction("Demo & troubleshooting", "Simulated wake scenarios and timing", { advanced = "Demo" })
                            SettingsAction("Default home app", "Choose PocketHub in Android", { model.action { model.external.homeSettings() } })
                        }
                        else -> {
                            SettingsAction("PocketHub ${BuildConfig.VERSION_NAME}", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}", {}, Modifier.focusRequester(contentFocus))
                            Text("A home for your handheld. Your Android apps and one door into your PC library.", color = Muted, fontSize = 14.sp, modifier = Modifier.padding(16.dp))
                            Text("A  Select     B  Back     L1 / R1  Category\nD-pad  Navigate     ← / →  Adjust volume and brightness", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(16.dp))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            } }
        }
    }
    if (tailscale) TailscaleDialog(model, config.demo) { tailscale = false }
    if (checkingConnection) ConnectionCheckDialog(diagnostics, model::runConnectionCheck) { checkingConnection = false; model.cancelConnectionCheck() }
    if (arrangingPins) ArrangePinnedAppsDialog(pinnedApps, model::moveFavorite, model::resetFavoriteOrder) { arrangingPins = false }
    if (controllerGuide) ControllerGuideDialog { controllerGuide = false }
    if (hiddenAppsOpen) HiddenAppsDialog(apps, hiddenApps, { model.hideApp(it, false) }, model::restoreHiddenApps) { hiddenAppsOpen = false }
    adjusting?.let { title ->
        ConsoleAlertDialog(onDismissRequest = { adjusting = null }, title = { Text(title) }, text = {
            Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                HubButton("−", { when (title) { "Volume" -> model.adjustVolume(-1); "Artwork dimming" -> model.adjustArtworkDimming(-1); else -> model.adjustBrightness(-1) } })
                Text(when (title) { "Volume" -> "${device.volume * 100 / device.maxVolume}%"; "Artwork dimming" -> "${config.artworkDimPercent}%"; else -> "${device.brightness}%" }, fontSize = 26.sp)
                HubButton("+", { when (title) { "Volume" -> model.adjustVolume(1); "Artwork dimming" -> model.adjustArtworkDimming(1); else -> model.adjustBrightness(1) } })
            }
        }, confirmButton = { TextButton(onClick = { adjusting = null }) { Text("Done") } })
    }
}
