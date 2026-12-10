@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.os.Build
import android.text.format.Formatter
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.pockethub.core.ArtEntry
import com.pockethub.core.ConnectionMode
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.ConsoleTheme
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.StreamQuality
import com.pockethub.launcher.platform.curatedApps
import com.pockethub.launcher.platform.orderedPinnedApps
import kotlinx.coroutines.delay
import kotlin.math.sign

internal enum class SettingsCategory(val summary: String) {
    DEVICE("Volume, brightness, network, controllers and power for this handheld."),
    APPEARANCE("Theme, background artwork, motion and sounds."),
    CONNECTION("How PocketHub reaches your gaming PC at home and away, and how the stream looks."),
    UPDATES("New PocketHub Stream builds from its GitHub releases."),
    EMULATION("ROM folder, RomM server, RetroArch and cores."),
    ADVANCED("Addresses, accounts and troubleshooting. Changes here are saved with Start."),
    ABOUT("Version, device and the button map.")
}

/** Dialogs opened from Settings; one at a time, and L1 / R1 stay off while one is open. */
private enum class SettingsDialog { TAILSCALE, CONNECTION_CHECK, ARRANGE_PINS, CONTROLLER_GUIDE, HIDDEN_APPS }

/**
 * Console-style settings: section tabs switched with L1 / R1, one-line rows on the left, the focused
 * row's description on the right and a button legend along the bottom. The cursor starts on the first
 * row and returns to the last row used in a section, after a sub-page or a dialog closes.
 */
@Composable
internal fun SettingsScreen(model: HubViewModel, config: HubSettings, game: ArtEntry?, onBack: () -> Unit,
    onImport: () -> Unit, onWallpaper: () -> Unit, initialCategory: SettingsCategory = SettingsCategory.DEVICE, startPresses: Int = 0) {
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
    val pane = remember { SettingsPane() }
    val contentFocus = remember { FocusRequester() }
    var enterContent by remember { mutableStateOf(true) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val context = LocalContext.current
    // Read from the installed package so the per-run version code never invalidates compiled code.
    val appVersion = remember(context) { runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull() ?: "" }
    val inputMode = LocalInputModeManager.current
    var slideFrom by remember { mutableIntStateOf(0) }
    fun open(next: SettingsCategory, from: Int = (next.ordinal - category.ordinal).sign) {
        if (next != category) { slideFrom = from; category = next; enterContent = true }
    }
    SideEffect { pane.enter(category.name) }
    // L1 / R1 arrive through MainActivity's single controller path.
    LaunchedEffect(model) { model.controllerEvents.collect { code ->
        if (advanced == null && dialog == null) when (code) {
            KeyEvent.KEYCODE_BUTTON_L1 -> open(SettingsCategory.entries[Math.floorMod(category.ordinal - 1, SettingsCategory.entries.size)], -1)
            KeyEvent.KEYCODE_BUTTON_R1 -> open(SettingsCategory.entries[(category.ordinal + 1) % SettingsCategory.entries.size], 1)
        }
    } }
    // START closes Settings, as it opened it; HubApp counts the presses so only one screen acts on each.
    val startBaseline = remember { startPresses }
    LaunchedEffect(startPresses) { if (startPresses != startBaseline && advanced == null && dialog == null) onBack() }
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
    // The cursor always lands on a row: the last one used in this section, else the first.
    LaunchedEffect(category, enterContent, advanced) { if (enterContent && advanced == null) {
        inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }
        if (!pane.restore(category.name)) runCatching { contentFocus.requestFocus() }
        enterContent = false
    } }
    BackHandler(enabled = advanced == null && dialog == null) { onBack() }
    advanced?.let { section ->
        Entrance(section, from = 1) {
            AdvancedSettingsScreen(model, config, game, section, { advanced = null; enterContent = true; slideFrom = -1 }, onImport, startPresses)
        }
        return
    }
    val adjustable = pane.info?.adjustable == true
    CompositionLocalProvider(LocalSettingsPane provides pane) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            SectionTabs(SettingsCategory.entries, category, { it.label }, { open(it) }, Modifier.weight(1f))
            ConsoleClock()
            BatteryIndicator()
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            key(category) { Entrance(category, Modifier.weight(0.6f).fillMaxHeight(), from = slideFrom) {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    when (category) {
                        SettingsCategory.DEVICE -> {
                            VolumeSetting(model, device, Modifier.focusRequester(contentFocus))
                            BrightnessSetting(model, device)
                            SettingsAction("Wi-Fi", "${device.network} · ${device.vpn}. Opens Android's Wi-Fi settings.", { model.action { model.deviceControls.wifi() } }, value = device.network)
                            SettingsAction("Bluetooth", "Controllers, headphones and speakers", { model.action { model.deviceControls.bluetooth() } })
                            SettingsAction("Controller guide", "Connected controllers and PocketHub buttons", { dialog = SettingsDialog.CONTROLLER_GUIDE })
                            SettingsAction("Display & refresh rate", "Open your device's display options", { model.action { model.deviceControls.display() } })
                            SettingsAction("Sound & audio output", "Device sound settings", { model.action { model.deviceControls.sound() } })
                            SettingsAction("Battery saver", "Open Android power options", { model.action { model.deviceControls.battery() } })
                            ToggleSetting("Stay awake on the home screen", "Keeps the screen on while PocketHub is visible.", config.keepAwake) { on -> model.preferences { it.copy(keepAwake = on) } }
                            SettingsAction("Storage", "${Formatter.formatShortFileSize(context, device.storageFree)} free of ${Formatter.formatShortFileSize(context, device.storageTotal)}. Opens Android's storage settings.",
                                { model.action { model.deviceControls.storage() } }, value = "${Formatter.formatShortFileSize(context, device.storageFree)} free")
                            SettingsAction("All Android settings", "More device controls", { model.action { model.external.androidSettings() } })
                        }
                        SettingsCategory.APPEARANCE -> {
                            ThemeSetting(config.theme, { theme -> model.preferences { it.copy(theme = theme) } }, Modifier.focusRequester(contentFocus))
                            SettingsAction("Arrange pinned apps", "Choose the order of the Pinned shelf", { dialog = SettingsDialog.ARRANGE_PINS }, enabled = pinnedApps.isNotEmpty())
                            SettingsAction("Hidden apps", "Restore apps hidden from the console library", { dialog = SettingsDialog.HIDDEN_APPS }, value = hiddenApps.size.toString())
                            SettingsAction("Background artwork", if (wallpaperBusy) "Updating background…" else "Choose a photo or illustration from this device", onWallpaper,
                                enabled = !wallpaperBusy, value = if (background == null) "Default" else "Custom")
                            SettingsAction("Artwork dimming", if (background == null) "Choose background artwork first" else "Darkens your artwork so text stays readable.",
                                {}, value = "${config.artworkDimPercent}%", enabled = background != null && !wallpaperBusy,
                                onAdjust = model::adjustArtworkDimming, level = config.artworkDimPercent)
                            SettingsAction("Use theme background", "Remove custom artwork", model::clearWallpaper, enabled = !wallpaperBusy && background != null)
                            ToggleSetting("Reduced motion", "Quiet transitions and a still background.", config.reducedMotion) { on -> model.preferences { it.copy(reducedMotion = on) } }
                            ToggleSetting("Navigation sounds", "Subtle focus sounds. Uses media volume.", config.navigationSounds) { on -> model.preferences { it.copy(navigationSounds = on) } }
                        }
                        SettingsCategory.CONNECTION -> {
                            SettingsAction("Play location", "Automatic checks your home PC or hserver before choosing a route. Home and Remote always use that route.", { model.cycleConnectionMode(1) },
                                Modifier.focusRequester(contentFocus), value = config.connectionMode.label, onAdjust = model::cycleConnectionMode)
                            SettingsStatus(if (config.demo) "Demo · no live connection" else "${if (config.connectionMode == ConnectionMode.AUTO) "Auto · " else ""}${route?.label ?: "Detecting…"} · ${status.detail}")
                            SettingsAction("Wake PC", "Start Apollo without opening a stream", { model.play(false) }, enabled = !wake.busy)
                            SettingsAction("Run connection check", "Read Apollo, UpSnap and updater status without waking the PC", {
                                dialog = SettingsDialog.CONNECTION_CHECK; model.runConnectionCheck()
                            }, enabled = !wake.busy)
                            SettingsAction("Tailscale", "Connect, disconnect or open Tailscale. ${device.network} · ${device.vpn}", { dialog = SettingsDialog.TAILSCALE }, value = device.vpn)
                            SettingsAction("PC & network setup", "Addresses and wake configuration", { advanced = "PC" })
                            StreamQualitySettings(model, config)
                        }
                        SettingsCategory.UPDATES -> {
                            SettingsAction(if (update.busy) "Working…" else "Check for updates", update.message, model::checkUpdates, Modifier.focusRequester(contentFocus),
                                value = update.release?.versionName?.let { "$it available" } ?: appVersion)
                            if (update.release != null && update.apk == null) SettingsAction("Download update", "Version ${update.release?.versionName}", model::downloadUpdate, enabled = !update.busy)
                            if (update.apk != null) SettingsAction("Install update", "Android will ask you to confirm", model::installUpdate)
                            if (update.apk != null && !update.busy) SettingsAction("Remove downloaded update", "Free the APK's storage; download it again later", model::discardUpdate)
                            if (update.busy) SettingsAction("Cancel", "Stop checking or downloading", model::cancelUpdate)
                            ToggleSetting("Check when PocketHub opens", "Show an update badge when a new release is available.", config.checkUpdatesOnStart) { on -> model.preferences { it.copy(checkUpdatesOnStart = on) } }
                            SettingsAction("Update service setup", "hserver address and read token, used for your Playnite library", { advanced = "Updates" })
                            publishing?.let { info ->
                                SettingsStatus("Automatic publishing: ${if (info.enabled) "On" else "Off"}${info.error?.let { "\n$it" } ?: if (info.enabled) " · hserver checks successful GitHub builds" else ""}", warning = info.error != null)
                            }
                            update.release?.changelog?.takeIf { it.isNotBlank() }?.let {
                                Text("WHAT'S NEW", color = Lime, fontSize = 11.sp, modifier = Modifier.padding(start = 12.dp, top = 8.dp)); Text(it, color = Muted, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 12.dp))
                            }
                        }
                        SettingsCategory.EMULATION -> EmulationSettings(Modifier.focusRequester(contentFocus))
                        SettingsCategory.ADVANCED -> {
                            SettingsAction("PC & network addresses", "Home, Remote and wake service", { advanced = "PC" }, Modifier.focusRequester(contentFocus))
                            SettingsAction("UpSnap account", "Sign in and select the gaming PC", { advanced = "Account" })
                            SettingsAction("Playnite launcher", game?.title ?: "Import your .art launcher", { advanced = "Playnite" }, value = if (game == null) "Not imported" else null)
                            SettingsAction("Update service", "Server address and read token", { advanced = "Updates" })
                            SettingsAction("Demo & troubleshooting", "Simulated wake scenarios and timing", { advanced = "Demo" }, value = if (config.demo) "Demo on" else null)
                            SettingsAction("Default home app", "Choose PocketHub in Android", { model.action { model.external.homeSettings() } })
                        }
                        SettingsCategory.ABOUT -> {
                            SettingsAction("PocketHub $appVersion", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}. A home for your handheld: your Android apps and one door into your PC library.",
                                {}, Modifier.focusRequester(contentFocus), value = "${Build.MANUFACTURER} ${Build.MODEL}")
                            SettingsAction("Controller guide", "Connected controllers and PocketHub buttons", { dialog = SettingsDialog.CONTROLLER_GUIDE })
                            ButtonMap()
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            } }
            SettingsInfoPanel(pane, category.label, category.summary, Modifier.weight(0.4f).fillMaxHeight())
        }
        HintBar(
            left = listOf(ButtonHint("L1 R1", "Section"), ButtonHint("Start", "Close", onBack)),
            right = listOfNotNull(if (adjustable) ButtonHint("◀▶", "Change") else null, ButtonHint("A", "Select"), ButtonHint("B", "Back", onBack)))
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

internal fun onOff(on: Boolean) = if (on) "On" else "Off"

/**
 * Everything about the PC stream, applied the next time a stream starts. ◀▶ steps each value in place;
 * the two Custom rows take any resolution or bitrate, typed with the on-screen keyboard.
 */
@Composable
private fun StreamQualitySettings(model: HubViewModel, config: HubSettings) {
    val context = LocalContext.current
    val screen = remember(context) { runCatching { com.pockethub.launcher.stream.BuiltInStream.nativeMode(context) }.getOrNull() }
    fun set(change: (HubSettings) -> HubSettings) = model.preferences(change)
    fun <T> stepper(options: List<T>, current: (HubSettings) -> T, update: HubSettings.(T) -> HubSettings): (Int) -> Unit =
        { by -> set { settings -> settings.update(StreamQuality.step(options, current(settings), by)) } }
    val resolution = stepper(StreamQuality.resolutionChoices(config.streamCustomResolution), { it.streamResolution }) { copy(streamResolution = it) }
    val fps = stepper(StreamQuality.FRAME_RATES, { it.streamFps }) { copy(streamFps = it) }
    val bitrate = stepper(StreamQuality.bitrateChoices(config.streamCustomBitrate), { it.streamBitrateMbps }) { copy(streamBitrateMbps = it) }
    val codec = stepper(StreamQuality.CODECS, { it.streamCodec }) { copy(streamCodec = it) }
    val nativeSize = screen?.let { "${it.width}x${it.height}" }

    Text("STREAM", color = Lime, fontSize = 11.sp, modifier = Modifier.padding(start = 18.dp, top = 8.dp))
    SettingsAction("Resolution", "Native matches this screen${nativeSize?.let { " ($it)" } ?: ""}. Lower eases a weak connection; higher looks sharper on a big PC screen.",
        { resolution(1) }, value = if (config.streamResolution == StreamQuality.NATIVE && nativeSize != null) "Native · $nativeSize"
            else if (config.streamResolution !in StreamQuality.RESOLUTIONS) "Custom · ${config.streamResolution}"
            else StreamQuality.resolutionLabel(config.streamResolution), onAdjust = resolution)
    TextSetting("Custom resolution", config.streamCustomResolution,
        { text -> model.action { val value = StreamQuality.parseResolution(text)
            set { it.copy(streamResolution = value, streamCustomResolution = if (value == StreamQuality.NATIVE) it.streamCustomResolution else value) } } },
        hint = "Width x height, such as 2400x1080. Type native to follow this screen.")
    SettingsAction("Frame rate", "Native follows this screen${screen?.let { " (${it.refreshRate} Hz)" } ?: ""}. Higher needs a strong connection and a PC that keeps up.",
        { fps(1) }, value = if (config.streamFps == 0 && screen != null) "Native · ${screen.refreshRate} fps" else StreamQuality.fpsLabel(config.streamFps), onAdjust = fps)
    SettingsAction("Bitrate", "Auto picks one from resolution and frame rate. Lower it if the picture stutters away from home.",
        { bitrate(1) }, value = if (config.streamBitrateMbps !in StreamQuality.BITRATES) "Custom · ${config.streamBitrateMbps} Mbps"
            else StreamQuality.bitrateLabel(config.streamBitrateMbps), onAdjust = bitrate)
    TextSetting("Custom bitrate (Mbps)", if (config.streamCustomBitrate == 0) "" else config.streamCustomBitrate.toString(),
        { text -> model.action { val value = StreamQuality.parseBitrate(text); set { it.copy(streamBitrateMbps = value, streamCustomBitrate = value) } } },
        hint = "1 to 500, such as 35")
    SettingsAction("Video codec", "Auto lets the PC and this device agree. HEVC and AV1 look better at the same bitrate if both support them.",
        { codec(1) }, value = StreamQuality.codecLabel(config.streamCodec), onAdjust = codec)
    ToggleSetting("Play audio on the PC too", "Keeps the PC's speakers on while you stream.", config.streamHostAudio) { on -> set { it.copy(streamHostAudio = on) } }
    var capturing by remember { mutableStateOf(false) }
    SettingsAction("Quick menu button", "A: press the controller button that should open the menu during a stream. ◀▶ turns it off. Swiping on the screen still works.",
        { capturing = true }, value = StreamQuality.keyLabel(config.streamMenuKey), onAdjust = { set { it.copy(streamMenuKey = 0) } })
    if (capturing) ButtonCaptureDialog(onDismiss = { capturing = false }) { code -> capturing = false; set { it.copy(streamMenuKey = code) } }
    ToggleSetting("Swap A/B and X/Y", "For games that expect Nintendo-style buttons.", config.streamFlipButtons) { on -> set { it.copy(streamFlipButtons = on) } }
    ToggleSetting("Stream stats", "Show frame rate, latency and bitrate over the stream.", config.streamStats) { on -> set { it.copy(streamStats = on) } }
}

/** An On / Off row: A toggles it and left / right does too, so the D-pad never has to leave the list. */
@Composable
internal fun ToggleSetting(label: String, detail: String, on: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, set: (Boolean) -> Unit) {
    SettingsAction(label, detail, { set(!on) }, modifier, value = onOff(on), enabled = enabled, onAdjust = { set(!on) })
}

/** Read-only status under a row, indented to line up with row labels. */
@Composable
private fun SettingsStatus(text: String, warning: Boolean = false) {
    Text(text, color = if (warning) Coral else Muted, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
}

/**
 * Theme is one row: left / right steps through the themes and applies each at once, so the whole
 * console is the live preview while you choose. The swatches beneath are for touch and show each
 * theme's background, focus and selection colours in its own typeface.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeSetting(current: ConsoleTheme, choose: (ConsoleTheme) -> Unit, modifier: Modifier) {
    val themes = ConsoleTheme.entries
    fun step(by: Int) = choose(themes[Math.floorMod(current.ordinal + by, themes.size)])
    SettingsAction("Theme", "${current.tagline} ◀▶ browses all ${themes.size} themes; each applies right away.",
        { step(1) }, modifier, value = current.title, onAdjust = ::step) {
        FlowRow(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            themes.forEach { theme ->
                val p = palette(theme)
                val chosen = theme == current
                Row(Modifier.clip(RoundedCornerShape(10.dp)).background(p.background)
                    .border(if (chosen) 2.dp else 1.dp, if (chosen) p.secondary else p.muted.copy(alpha = 0.3f), RoundedCornerShape(10.dp))
                    .focusProperties { canFocus = false }.clickable(role = Role.Button) { choose(theme) }
                    .semantics { selected = chosen }.padding(horizontal = 8.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(10.dp).background(p.accent, CircleShape))
                    Box(Modifier.size(10.dp).background(p.secondary, CircleShape))
                    Text(theme.title, fontSize = 11.sp, color = p.foreground, maxLines = 1,
                        fontFamily = if (p.mono) FontFamily.Monospace else null)
                }
            }
        }
    }
}

/** The button map, drawn with the same glyphs as the legend so it reads like a console manual. */
@Composable
private fun ButtonMap() {
    val rows = listOf("A" to "Select / toggle", "B" to "Back", "◀▶" to "Change a value in place", "L1" to "Previous section",
        "R1" to "Next section", "Start" to "Open or close Settings", "Y" to "Quick menu (outside Settings)")
    Text("BUTTONS", color = Lime, fontSize = 11.sp, modifier = Modifier.padding(start = 18.dp, top = 8.dp))
    rows.forEach { (button, action) ->
        Row(Modifier.padding(horizontal = 18.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.width(52.dp)) { ButtonGlyph(button) }
            Text(action, color = Muted, fontSize = 13.sp)
        }
    }
}

/** Waits up to ten seconds for one controller button. B cancels; A and the D-pad stay for navigating. */
@Composable
private fun ButtonCaptureDialog(onDismiss: () -> Unit, onButton: (Int) -> Unit) {
    val p = LocalConsolePalette.current
    val focus = remember { FocusRequester() }
    var left by remember { mutableIntStateOf(10) }
    LaunchedEffect(Unit) {
        runCatching { focus.requestFocus() }
        while (left > 0) { delay(1_000); left-- }
        onDismiss()
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Column(Modifier.clip(RoundedCornerShape(22.dp)).background(p.surface).border(1.dp, p.accent.copy(alpha = 0.4f), RoundedCornerShape(22.dp))
            .focusRequester(focus).focusable()
            .onPreviewKeyEvent { key ->
                val code = key.nativeKeyEvent.keyCode
                val ignored = code in listOf(android.view.KeyEvent.KEYCODE_BUTTON_A, android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER,
                    android.view.KeyEvent.KEYCODE_DPAD_UP, android.view.KeyEvent.KEYCODE_DPAD_DOWN, android.view.KeyEvent.KEYCODE_DPAD_LEFT, android.view.KeyEvent.KEYCODE_DPAD_RIGHT)
                if (key.nativeKeyEvent.action == android.view.KeyEvent.ACTION_UP && !ignored) {
                    if (code == android.view.KeyEvent.KEYCODE_BUTTON_B || code == android.view.KeyEvent.KEYCODE_BACK) onDismiss() else onButton(code)
                }
                true
            }
            .padding(horizontal = 32.dp, vertical = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("QUICK MENU BUTTON", color = p.accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 2.sp)
            Text("Press the button to use", color = p.foreground, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Text("Any spare button works, such as a back paddle, L3 or Select. B cancels.", color = p.muted, fontSize = 13.sp)
            Text("$left s", color = p.muted, fontSize = 12.sp)
        }
    }
}

