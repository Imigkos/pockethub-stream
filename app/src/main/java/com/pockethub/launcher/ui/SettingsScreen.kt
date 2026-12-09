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
import com.pockethub.launcher.platform.curatedApps
import com.pockethub.launcher.platform.orderedPinnedApps
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collect

internal enum class SettingsCategory { DEVICE, APPEARANCE, CONNECTION, UPDATES, EMULATION, ADVANCED, ABOUT }

/** Dialogs opened from Settings; one at a time, and L1 / R1 stay off while one is open. */
private enum class SettingsDialog { TAILSCALE, CONNECTION_CHECK, ARRANGE_PINS, CONTROLLER_GUIDE, HIDDEN_APPS }

@Composable
internal fun SettingsScreen(model: HubViewModel, config: HubSettings, game: ArtEntry?, onBack: () -> Unit,
    onImport: () -> Unit, onWallpaper: () -> Unit, initialCategory: SettingsCategory = SettingsCategory.DEVICE) {
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var advanced by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    val apps by model.apps.collectAsStateWithLifecycle()
    val pins by model.favorites.collectAsStateWithLifecycle()
    val pinOrder by model.favoriteOrder.collectAsStateWithLifecycle()
    val hiddenApps by model.hiddenApps.collectAsStateWithLifecycle()
    val pinnedApps = remember(apps, pins, pinOrder, hiddenApps) { orderedPinnedApps(curatedApps(apps, hiddenApps), pins, pinOrder) }
    val diagnostics by model.diagnostics.collectAsStateWithLifecycle()
    val device by model.device.collectAsStateWithLifecycle()
    val background by model.wallpaper.collectAsStateWithLifecycle()
    val wallpaperBusy by model.wallpaperBusy.collectAsStateWithLifecycle()
    val update by model.update.collectAsStateWithLifecycle()
    val publishing by model.publishing.collectAsStateWithLifecycle()
    val status by model.pcStatus.collectAsStateWithLifecycle()
    val route by model.resolvedLocation.collectAsStateWithLifecycle()
    val wake by model.wake.state.collectAsStateWithLifecycle()
    val navigation = remember { SettingsCategory.entries.associateWith { FocusRequester() } }
    val contentFocus = remember { FocusRequester() }
    var enterContent by remember { mutableStateOf(false) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    val inputMode = LocalInputModeManager.current
    fun open(next: SettingsCategory) { category = next; enterContent = true }
    // L1 / R1 arrive through MainActivity's single controller path.
    LaunchedEffect(model) { model.controllerEvents.collect { code ->
        if (advanced == null && dialog == null) when (code) {
            KeyEvent.KEYCODE_BUTTON_L1 -> open(SettingsCategory.entries[Math.floorMod(category.ordinal - 1, SettingsCategory.entries.size)])
            KeyEvent.KEYCODE_BUTTON_R1 -> open(SettingsCategory.entries[(category.ordinal + 1) % SettingsCategory.entries.size])
        }
    } }
    LaunchedEffect(lifecycle, category, advanced) {
        if (advanced == null && (category == SettingsCategory.DEVICE || category == SettingsCategory.CONNECTION))
            lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                model.refreshDevice()
                var ticks = 0
                while (true) {
                    delay(3_000)
                    if (++ticks % 10 == 0) model.refreshDevice() else if (category == SettingsCategory.DEVICE) model.refreshDeviceLevels()
                }
            }
    }
    LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; navigation.getValue(category).requestFocus() }
    LaunchedEffect(category, enterContent, advanced) { if (enterContent && advanced == null) {
        inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; contentFocus.requestFocus(); enterContent = false
    } }
    BackHandler(enabled = advanced == null && dialog == null) { onBack() }
    advanced?.let { section ->
        AdvancedSettingsScreen(model, config, game, section, { advanced = null; enterContent = true }, onImport)
        return
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Settings", fontSize = 27.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f)); HubButton("B  Back", onBack)
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(Modifier.width(170.dp).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                SettingsCategory.entries.forEach { tab ->
                    HubButton(tab.label, { open(tab) }, Modifier.fillMaxWidth().focusRequester(navigation.getValue(tab))
                        .onPreviewKeyEvent { key ->
                            if (key.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_DPAD_RIGHT) {
                                if (key.nativeKeyEvent.action == KeyEvent.ACTION_UP) open(tab); true
                            } else false
                        }, selected = category == tab)
                }
            }
            key(category) { Entrance(category, Modifier.weight(1f).fillMaxHeight()) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    when (category) {
                        SettingsCategory.DEVICE -> {
                            VolumeSetting(model, device, Modifier.focusRequester(contentFocus))
                            BrightnessSetting(model, device)
                            SettingsAction("Wi-Fi", "${device.network} · ${device.vpn}", { model.action { model.deviceControls.wifi() } })
                            SettingsAction("Bluetooth", "Controllers, headphones and speakers", { model.action { model.deviceControls.bluetooth() } })
                            SettingsAction("Controller guide", "Connected controllers and PocketHub buttons", { dialog = SettingsDialog.CONTROLLER_GUIDE })
                            SettingsAction("Display & refresh rate", "Open your device's display options", { model.action { model.deviceControls.display() } })
                            SettingsAction("Sound & audio output", "Device sound settings", { model.action { model.deviceControls.sound() } })
                            SettingsAction("Battery saver", "Open Android power options", { model.action { model.deviceControls.battery() } })
                            SettingsAction("Stay awake on the home screen", "Applies while PocketHub is visible", { model.preferences { it.copy(keepAwake = !it.keepAwake) } }, value = onOff(config.keepAwake))
                            SettingsAction("Storage", "${Formatter.formatShortFileSize(context, device.storageFree)} free of ${Formatter.formatShortFileSize(context, device.storageTotal)}", { model.action { model.deviceControls.storage() } })
                            SettingsAction("All Android settings", "More device controls", { model.action { model.external.androidSettings() } })
                        }
                        SettingsCategory.APPEARANCE -> {
                            Text("Theme", color = Muted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                            ThemePicker(config.theme, { theme -> model.preferences { it.copy(theme = theme) } }, Modifier.focusRequester(contentFocus))
                            SettingsAction("Arrange pinned apps", "Choose the order of the Pinned shelf", { dialog = SettingsDialog.ARRANGE_PINS }, enabled = pinnedApps.isNotEmpty())
                            SettingsAction("Hidden apps", "Restore apps hidden from the console library", { dialog = SettingsDialog.HIDDEN_APPS }, value = hiddenApps.size.toString())
                            SettingsAction("Background artwork", if (wallpaperBusy) "Updating background…" else "Choose a photo or illustration from this device", onWallpaper, enabled = !wallpaperBusy)
                            SettingsAction("Artwork dimming", if (background == null) "Choose background artwork first" else "Left / right to keep your artwork readable",
                                {}, value = "${config.artworkDimPercent}%", enabled = background != null && !wallpaperBusy,
                                onAdjust = model::adjustArtworkDimming, level = config.artworkDimPercent)
                            SettingsAction("Use theme background", "Remove custom artwork", model::clearWallpaper, enabled = !wallpaperBusy && background != null)
                            SettingsAction("Reduced motion", "Quiet transitions and a still background", { model.preferences { it.copy(reducedMotion = !it.reducedMotion) } }, value = onOff(config.reducedMotion))
                            SettingsAction("Navigation sounds", "Subtle focus sounds / uses media volume", { model.preferences { it.copy(navigationSounds = !it.navigationSounds) } }, value = onOff(config.navigationSounds))
                        }
                        SettingsCategory.CONNECTION -> {
                            SettingsAction("Play location", "Automatic checks your home PC or hserver before choosing a route", { model.cycleConnectionMode(1) },
                                Modifier.focusRequester(contentFocus), value = config.connectionMode.label, onAdjust = model::cycleConnectionMode)
                            Text(if (config.demo) "Demo · no live connection" else "${if (config.connectionMode == ConnectionMode.AUTO) "Auto · " else ""}${route?.label ?: "Detecting…"} · ${status.detail}", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                            SettingsAction("Wake PC", "Start Apollo without opening a stream", { model.play(false) }, enabled = !wake.busy)
                            Text("${device.network} · ${device.vpn}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 12.dp))
                            SettingsAction("Run connection check", "Read Apollo, UpSnap and updater status without waking the PC", {
                                dialog = SettingsDialog.CONNECTION_CHECK; model.runConnectionCheck()
                            }, enabled = !wake.busy)
                            SettingsAction("Tailscale", "Connect, disconnect or open Tailscale", { dialog = SettingsDialog.TAILSCALE })
                            SettingsAction("PC & network setup", "Addresses and wake configuration", { advanced = "PC" })
                        }
                        SettingsCategory.UPDATES -> {
                            SettingsAction(if (update.busy) "Working…" else "Check for updates", update.message, model::checkUpdates, Modifier.focusRequester(contentFocus))
                            if (update.release != null && update.apk == null) SettingsAction("Download update", "Version ${update.release?.versionName}", model::downloadUpdate, enabled = !update.busy)
                            if (update.apk != null) SettingsAction("Install update", "Android will ask you to confirm", model::installUpdate)
                            if (update.apk != null && !update.busy) SettingsAction("Remove downloaded update", "Free the APK's storage; download it again later", model::discardUpdate)
                            if (update.busy) SettingsAction("Cancel", "Stop checking or downloading", model::cancelUpdate)
                            SettingsAction("Check when PocketHub opens", "Show an update badge when a new release is available", { model.preferences { it.copy(checkUpdatesOnStart = !it.checkUpdatesOnStart) } }, value = onOff(config.checkUpdatesOnStart))
                            publishing?.let { info ->
                                Text("Automatic publishing: ${if (info.enabled) "On" else "Off"}${info.error?.let { "\n$it" } ?: if (info.enabled) " · hserver checks successful GitHub builds" else ""}", color = if (info.error == null) Muted else Coral, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                            }
                            update.release?.changelog?.takeIf { it.isNotBlank() }?.let {
                                Text("WHAT'S NEW", color = Lime, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp)); Text(it, color = Muted, fontSize = 13.sp)
                            }
                            SettingsAction("Update service setup", "Server address and read token", { advanced = "Updates" })
                            Text("PocketHub ${BuildConfig.VERSION_NAME}", color = Muted, fontSize = 11.sp, modifier = Modifier.padding(12.dp))
                        }
                        SettingsCategory.EMULATION -> EmulationSettings(Modifier.focusRequester(contentFocus))
                        SettingsCategory.ADVANCED -> {
                            SettingsAction("PC & network addresses", "Home, Remote and wake service", { advanced = "PC" }, Modifier.focusRequester(contentFocus))
                            SettingsAction("UpSnap account", "Sign in and select the gaming PC", { advanced = "Account" })
                            SettingsAction("Playnite launcher", game?.title ?: "Import your .art launcher", { advanced = "Playnite" })
                            SettingsAction("Update service", "Server address and read token", { advanced = "Updates" })
                            SettingsAction("Demo & troubleshooting", "Simulated wake scenarios and timing", { advanced = "Demo" })
                            SettingsAction("Default home app", "Choose PocketHub in Android", { model.action { model.external.homeSettings() } })
                        }
                        SettingsCategory.ABOUT -> {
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
    val close = { dialog = null }
    when (dialog) {
        SettingsDialog.TAILSCALE -> TailscaleDialog(model, config.demo, close)
        SettingsDialog.CONNECTION_CHECK -> ConnectionCheckDialog(diagnostics, model::runConnectionCheck) { close(); model.cancelConnectionCheck() }
        SettingsDialog.ARRANGE_PINS -> ArrangePinnedAppsDialog(pinnedApps, model::moveFavorite, model::resetFavoriteOrder, dismiss = close)
        SettingsDialog.CONTROLLER_GUIDE -> ControllerGuideDialog(close)
        SettingsDialog.HIDDEN_APPS -> HiddenAppsDialog(apps, hiddenApps, { model.hideApp(it, false) }, model::restoreHiddenApps, close)
        null -> Unit
    }
}

private fun onOff(on: Boolean) = if (on) "On" else "Off"

/** Each swatch previews its theme's background, focus accent and selection colour; [first] takes initial focus. */
@Composable
private fun ThemePicker(current: ConsoleTheme, choose: (ConsoleTheme) -> Unit, first: Modifier) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ConsoleTheme.entries.forEachIndexed { index, theme ->
            val p = palette(theme)
            val interaction = remember(theme) { MutableInteractionSource() }
            val focused by interaction.collectIsFocusedAsState()
            val chosen = theme == current
            FocusSound(focused)
            Button(onClick = { choose(theme) }, interactionSource = interaction,
                modifier = Modifier.weight(1f).height(90.dp).then(if (index == 0) first else Modifier)
                    .then(if (focused) Modifier.border(3.dp, p.accent, RoundedCornerShape(18.dp)) else Modifier),
                colors = ButtonDefaults.buttonColors(containerColor = p.background, contentColor = p.foreground),
                border = BorderStroke(if (chosen) 2.dp else 1.dp, if (chosen) p.secondary else p.muted.copy(alpha = 0.3f)),
                shape = RoundedCornerShape(18.dp)) {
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
}
