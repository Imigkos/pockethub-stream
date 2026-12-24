@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.os.Build
import android.text.format.Formatter
import android.view.KeyEvent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.StreamPreset
import com.pockethub.launcher.data.StreamQuality
import com.pockethub.launcher.data.Sharpness
import com.pockethub.launcher.data.Upscaler
import com.pockethub.launcher.data.SystemCombo
import com.pockethub.launcher.platform.ScreenTimeout
import com.pockethub.launcher.platform.curatedApps
import com.pockethub.launcher.platform.orderedPinnedApps
import kotlinx.coroutines.delay
import kotlin.math.sign

internal enum class SettingsCategory(val summary: String) {
    DEVICE("This handheld's screen, sound, network, battery and controllers, and PocketHub standing in for Android's own screens."),
    APPEARANCE("Theme, background artwork, motion and sounds."),
    CONNECTION("How PocketHub reaches your gaming PC at home and away, and how the stream looks."),
    UPDATES("New PocketHub Stream builds from its GitHub releases."),
    EMULATION("ROM folder, RomM server, RetroArch and cores."),
    ADVANCED("Addresses, accounts and troubleshooting. Changes here are saved with Start."),
    ABOUT("Version, device and the button map.")
}

private val SettingsCategory.icon: ImageVector get() = when (this) {
    SettingsCategory.DEVICE -> ConsoleIcons.Handheld
    SettingsCategory.APPEARANCE -> ConsoleIcons.Palette
    SettingsCategory.CONNECTION -> ConsoleIcons.Route
    SettingsCategory.UPDATES -> ConsoleIcons.Download
    SettingsCategory.EMULATION -> ConsoleIcons.Gamepad
    SettingsCategory.ADVANCED -> ConsoleIcons.Wrench
    SettingsCategory.ABOUT -> ConsoleIcons.Info
}

/** Dialogs opened from Settings; one at a time, and L1 / R1 stay off while one is open. */
private enum class SettingsDialog { TAILSCALE, CONNECTION_CHECK, ARRANGE_PINS, CONTROLLER_GUIDE, HIDDEN_APPS, RESET, BLUETOOTH, BATTERY, NOTIFICATIONS }

/**
 * Console-style settings: section tabs switched with L1 / R1, one-line rows on the left, the focused
 * row's description on the right and a button legend along the bottom. The cursor starts on the first
 * row and returns to the last row used in a section, after a sub-page or a dialog closes.
 */
@Composable
internal fun SettingsScreen(model: HubViewModel, config: HubSettings, game: ArtEntry?, onBack: () -> Unit,
    onImport: () -> Unit, onWallpaper: () -> Unit, initialCategory: SettingsCategory = SettingsCategory.DEVICE, startPresses: Int = 0,
    focusStream: Boolean = false) {
    var category by rememberSaveable { mutableStateOf(initialCategory) }
    var advanced by rememberSaveable { mutableStateOf<String?>(null) }
    var dialog by remember { mutableStateOf<SettingsDialog?>(null) }
    val backupFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri -> uri?.let(model::exportSettings) }
    val restoreFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(model::importSettings) }
    val apps by model.apps.collectAsStateWithLifecycle()
    val pins by model.favorites.collectAsStateWithLifecycle()
    val pinOrder by model.favoriteOrder.collectAsStateWithLifecycle()
    val hiddenApps by model.hiddenApps.collectAsStateWithLifecycle()
    val pcAppPaired by model.pcAppPaired.collectAsStateWithLifecycle()
    val pinnedApps = remember(apps, pins, pinOrder, hiddenApps) { orderedPinnedApps(curatedApps(apps, hiddenApps), pins, pinOrder) }
    val diagnostics by model.diagnostics.collectAsStateWithLifecycle()
    val device by model.device.collectAsStateWithLifecycle()
    val system by model.system.collectAsStateWithLifecycle()
    val unread by model.notifications.collectAsStateWithLifecycle()
    val nearby = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { model.refreshSystem() }
    val background by model.wallpaper.collectAsStateWithLifecycle()
    val wallpaperBusy by model.wallpaperBusy.collectAsStateWithLifecycle()
    val themeArt by model.themeArt.collectAsStateWithLifecycle()
    val update by model.update.collectAsStateWithLifecycle()
    val status by model.pcStatus.collectAsStateWithLifecycle()
    val route by model.resolvedLocation.collectAsStateWithLifecycle()
    val wake by model.wake.state.collectAsStateWithLifecycle()
    val pane = remember { SettingsPane() }
    val contentFocus = remember { FocusRequester() }
    // Opened from a running game's gear: the cursor starts on the Stream rows (once).
    val streamFocus = remember { FocusRequester() }
    var wantStream by remember { mutableStateOf(focusStream) }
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
        if (wantStream && category == SettingsCategory.CONNECTION) { wantStream = false; runCatching { streamFocus.requestFocus() } }
        else if (!pane.restore(category.name)) runCatching { contentFocus.requestFocus() }
        enterContent = false
    } }
    BackHandler(enabled = advanced == null && dialog == null) { onBack() }
    advanced?.let { section ->
        val back = { advanced = null; enterContent = true; slideFrom = -1 }
        Entrance(section, from = 1) {
            when (section) {
                "Storage" -> StorageScreen(model, back, startPresses)
                "Screenshots" -> ScreenshotsScreen(model, back, startPresses)
                "Transfer" -> TransferScreen(model, back, startPresses)
                "Themes" -> ThemeStoreScreen(model, config.theme, back, startPresses)
                else -> AdvancedSettingsScreen(model, config, game, section, back, onImport, startPresses)
            }
        }
        return
    }
    val adjustable = pane.info?.adjustable == true
    CompositionLocalProvider(LocalSettingsPane provides pane) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PageTitle(ConsoleIcons.Settings, "Settings")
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
                            val writable = system.permissions.writeSettings
                            ToggleSetting("Auto brightness", if (writable) "Lets the light sensor set the brightness." else "Allow PocketHub to change system settings first (Permissions below).",
                                system.autoBrightness, enabled = writable, icon = ConsoleIcons.Brightness) { on -> model.setAutoBrightness(on) }
                            SettingsAction("Screen timeout", if (writable) "How long the screen stays on without input." else "Allow PocketHub to change system settings first (Permissions below).",
                                { model.stepScreenTimeout(1) }, value = ScreenTimeout.label(system.screenTimeoutMs), enabled = writable, onAdjust = model::stepScreenTimeout, icon = ConsoleIcons.Timer)
                            SettingsAction("Wi-Fi", "${system.wifi.label} · ${device.vpn}. Android only lets apps switch networks in its small Wi-Fi panel, which opens over PocketHub.",
                                { model.action { model.systemControls.wifiPanel() } }, value = system.wifi.label, icon = ConsoleIcons.Wifi)
                            SettingsAction("Internet", "Wi-Fi, mobile data and airplane mode in Android's pop-up panel.", { model.action { model.systemControls.internetPanel() } },
                                value = if (system.airplane) "Airplane mode" else device.network, icon = ConsoleIcons.Signal)
                            SettingsAction("Bluetooth", "Paired controllers, headphones and speakers.", { dialog = SettingsDialog.BLUETOOTH }, value = system.bluetooth.label, icon = ConsoleIcons.Bluetooth)
                            SettingsAction("Battery", "Charge, power source, temperature and health.", { dialog = SettingsDialog.BATTERY }, value = system.battery.label, icon = ConsoleIcons.Battery)
                            SettingsAction("Notifications", "Every app's notifications, in PocketHub.", { dialog = SettingsDialog.NOTIFICATIONS },
                                value = if (!system.permissions.notifications) "Allow" else unread.count { !it.ongoing }.let { if (it == 0) "None" else "$it new" }, icon = ConsoleIcons.Bell)
                            SettingsAction("Controller guide", "Connected controllers and PocketHub buttons", { dialog = SettingsDialog.CONTROLLER_GUIDE }, icon = ConsoleIcons.Gamepad)
                            ToggleSetting("Stay awake on the home screen", "Keeps the screen on while PocketHub is visible.", config.keepAwake, icon = ConsoleIcons.Moon) { on -> model.preferences { it.copy(keepAwake = on) } }
                            val startup: (Int) -> Unit = { by -> model.preferences { it.copy(startupPage = it.startupPage.step(by)) } }
                            SettingsAction("When PocketHub starts", "The page PocketHub opens on. Resume last game restarts your last PC or emulated game once after the handheld turns on, then opens Home.",
                                { startup(1) }, value = config.startupPage.title, onAdjust = startup, icon = ConsoleIcons.Power)
                            SettingsAction("Storage", "${Formatter.formatShortFileSize(context, device.storageFree)} free of ${Formatter.formatShortFileSize(context, device.storageTotal)}. Free space on each drive, and your ROMs and APK files.",
                                { advanced = "Storage" }, value = "${Formatter.formatShortFileSize(context, device.storageFree)} free", icon = ConsoleIcons.Storage)
                            SettingsAction("Screenshots", "Your captures, sorted by the game they were taken in", { advanced = "Screenshots" }, icon = ConsoleIcons.Camera)
                            SettingsAction("Date & time", "Android keeps the clock to itself; this opens its date and time page.", { model.action { model.systemControls.dateTime() } },
                                value = remember(system) { android.text.format.DateFormat.getMediumDateFormat(context).format(java.util.Date()) }, icon = ConsoleIcons.Calendar)
                            SettingsAction("Display & refresh rate", "Android keeps display modes to itself; this opens its display page.", { model.action { model.deviceControls.display() } }, icon = ConsoleIcons.Handheld)
                            SettingsAction("Sound & audio output", "Android's sound page", { model.action { model.deviceControls.sound() } }, icon = ConsoleIcons.Volume)
                            SettingsHeading("PocketHub as the system")
                            val controls = system.permissions.controls
                            SettingsAction("PocketHub controls", "Turn on once in Android's accessibility settings. Then the button combo opens the quick panel over any app, the recent apps key opens PocketHub's switcher, Sleep works and PocketHub's lock screen appears. It reads button presses only, never what is on screen.",
                                { model.action { model.systemControls.allowControls() } }, value = if (controls) "On" else "Turn on", icon = ConsoleIcons.Gamepad)
                            SettingsAction("Quick panel combo", "Hold these for half a second, in any app, to open the quick panel. Inside PocketHub it works without PocketHub controls.",
                                { model.preferences { it.copy(systemCombo = SystemCombo.entries[(it.systemCombo.ordinal + 1) % SystemCombo.entries.size]) } },
                                value = config.systemCombo.label, onAdjust = { by -> model.preferences { it.copy(systemCombo = SystemCombo.entries[Math.floorMod(it.systemCombo.ordinal + by, SystemCombo.entries.size)]) } },
                                icon = ConsoleIcons.Sliders)
                            ToggleSetting("PocketHub lock screen", when {
                                !controls -> "Needs PocketHub controls. Shows the time, battery and notifications when the screen wakes; A unlocks."
                                system.permissions.secureLock -> "Android's PIN or pattern still asks after it. Set Android's screen lock to None to see only PocketHub's."
                                else -> "Shows the time, battery and notifications when the screen wakes; A unlocks."
                            }, config.lockScreen, icon = ConsoleIcons.Lock) { on -> model.preferences { it.copy(lockScreen = on) } }
                            ToggleSetting("PocketHub recent apps", "The recent apps key opens PocketHub's switcher instead of Android's. Needs PocketHub controls.", config.replaceRecents,
                                icon = ConsoleIcons.Recent) { on -> model.preferences { it.copy(replaceRecents = on) } }
                            SettingsAction("Sleep", if (controls) "Turn the screen off and lock now" else "Needs PocketHub controls", { model.sleepHandheld() }, enabled = controls, icon = ConsoleIcons.Moon)
                            SettingsHeading("Permissions")
                            PermissionRow("Notification access", "Notifications, app badges and the lock screen", system.permissions.notifications) { model.action { model.systemControls.allowNotifications() } }
                            PermissionRow("Usage access", "Recent apps opened outside PocketHub", system.permissions.usage) { model.action { model.systemControls.allowUsage() } }
                            PermissionRow("Change system settings", "Brightness, auto brightness and screen timeout", system.permissions.writeSettings) { model.action { model.systemControls.allowWriteSettings() } }
                            if (Build.VERSION.SDK_INT >= 31) SettingsAction("Nearby devices", "Lists paired Bluetooth devices", { nearby.launch(android.Manifest.permission.BLUETOOTH_CONNECT) },
                                value = if (system.permissions.bluetooth) "Allowed" else "Allow", enabled = !system.permissions.bluetooth, icon = ConsoleIcons.Shield)
                            SettingsAction("Android screen lock", "Android's own lock. With None, only PocketHub's lock screen shows.", { model.action { model.systemControls.screenLock() } },
                                value = if (system.permissions.secureLock) "PIN or pattern" else "None or swipe", icon = ConsoleIcons.Key)
                            SettingsAction("All Android settings", "Everything else Android keeps to itself", { model.action { model.external.androidSettings() } }, icon = ConsoleIcons.Settings)
                        }
                        SettingsCategory.APPEARANCE -> {
                            SettingsAction("Choose theme", "Every theme with a live preview. Game themes download their picture from hserver.",
                                { advanced = "Themes" }, Modifier.focusRequester(contentFocus), value = config.theme.title, icon = ConsoleIcons.Palette)
                            SettingsAction("Arrange pinned apps", "Choose the order of the Pinned shelf", { dialog = SettingsDialog.ARRANGE_PINS }, enabled = pinnedApps.isNotEmpty(), icon = ConsoleIcons.Reorder)
                            SettingsAction("Hidden apps", "Restore apps hidden from the console library", { dialog = SettingsDialog.HIDDEN_APPS }, value = hiddenApps.size.toString(), icon = ConsoleIcons.Hidden)
                            SettingsAction("Background artwork", when {
                                    wallpaperBusy -> "Updating background…"
                                    config.theme in StoreThemes -> "${config.theme.title} always shows its own picture; this is for the built-in themes"
                                    else -> "Choose a photo or illustration from this device"
                                }, onWallpaper, enabled = !wallpaperBusy, value = if (background == null) "Default" else "Custom", icon = ConsoleIcons.Layers)
                            SettingsAction("Artwork dimming", if (background == null && themeArt == null) "Choose background artwork first" else "Darkens your artwork so text stays readable.",
                                {}, value = "${config.artworkDimPercent}%", enabled = (background != null || themeArt != null) && !wallpaperBusy,
                                onAdjust = model::adjustArtworkDimming, level = config.artworkDimPercent, icon = ConsoleIcons.Brightness)
                            SettingsAction("Use theme background", "Remove custom artwork", model::clearWallpaper, enabled = !wallpaperBusy && background != null, icon = ConsoleIcons.Refresh)
                            ToggleSetting("Reduced motion", "Quiet transitions and a still background.", config.reducedMotion, icon = ConsoleIcons.Layers) { on -> model.preferences { it.copy(reducedMotion = on) } }
                            ToggleSetting("Navigation sounds", "Subtle focus sounds. Uses media volume.", config.navigationSounds, icon = ConsoleIcons.Volume) { on -> model.preferences { it.copy(navigationSounds = on) } }
                            SettingsAction("Sound volume", if (config.navigationSounds) "◀▶ sets how loud interface sounds are." else "Turn on navigation sounds first",
                                {}, value = "${config.uiSoundVolume}%", enabled = config.navigationSounds,
                                onAdjust = model::adjustSoundVolume, level = config.uiSoundVolume, icon = ConsoleIcons.Volume)
                        }
                        SettingsCategory.CONNECTION -> {
                            SettingsAction("Play location", "Automatic checks your home PC or hserver before choosing a route. Home and Remote always use that route.", { model.cycleConnectionMode(1) },
                                Modifier.focusRequester(contentFocus), value = config.connectionMode.label, onAdjust = model::cycleConnectionMode, icon = ConsoleIcons.Route)
                            SettingsStatus(if (config.demo) "Demo · no live connection" else "${if (config.connectionMode == ConnectionMode.AUTO) "Auto · " else ""}${route?.label ?: "Detecting…"} · ${status.detail}")
                            SettingsAction("Wake PC", "Start Apollo without opening a stream", { model.play(false) }, enabled = !wake.busy, icon = ConsoleIcons.Wake)
                            SettingsAction("Run connection check", "Ask Apollo, PocketHub PC, UpSnap and the home server without waking the PC", {
                                dialog = SettingsDialog.CONNECTION_CHECK; model.runConnectionCheck()
                            }, enabled = !wake.busy, icon = ConsoleIcons.Signal)
                            SettingsAction("Tailscale", "Connect, disconnect or open Tailscale. ${device.network} · ${device.vpn}", { dialog = SettingsDialog.TAILSCALE }, value = device.vpn, icon = ConsoleIcons.Route)
                            SettingsAction("PC & network setup", "Addresses and wake configuration", { advanced = "PC" }, icon = ConsoleIcons.Pc)
                            StreamQualitySettings(model, config, streamFocus)
                        }
                        SettingsCategory.UPDATES -> {
                            SettingsAction(if (update.busy) "Working…" else "Check for updates", update.message, model::checkUpdates, Modifier.focusRequester(contentFocus),
                                value = update.release?.versionName?.let { "$it available" } ?: appVersion, icon = ConsoleIcons.Refresh)
                            if (update.release != null && update.apk == null) SettingsAction("Download update", "Version ${update.release?.versionName}", model::downloadUpdate, enabled = !update.busy, icon = ConsoleIcons.Download)
                            if (update.apk != null) SettingsAction("Install update", "Android will ask you to confirm", model::installUpdate, icon = ConsoleIcons.Check)
                            if (update.apk != null && !update.busy) SettingsAction("Remove downloaded update", "Free the APK's storage; download it again later", model::discardUpdate, icon = ConsoleIcons.Trash)
                            if (update.busy) SettingsAction("Cancel", "Stop checking or downloading", model::cancelUpdate, icon = ConsoleIcons.Close)
                            ToggleSetting("Check when PocketHub opens", "Show an update badge when a new release is available.", config.checkUpdatesOnStart, icon = ConsoleIcons.Bolt) { on -> model.preferences { it.copy(checkUpdatesOnStart = on) } }
                            update.release?.changelog?.takeIf { it.isNotBlank() }?.let {
                                SettingsHeading("What's new")
                                Text(it, style = Console.type.body.copy(fontSize = 13.sp), color = Console.palette.muted, modifier = Modifier.padding(horizontal = 8.dp))
                            }
                        }
                        SettingsCategory.EMULATION -> EmulationSettings(Modifier.focusRequester(contentFocus))
                        SettingsCategory.ADVANCED -> {
                            SettingsAction("PC & network addresses", "Home, Remote and wake service", { advanced = "PC" }, Modifier.focusRequester(contentFocus), icon = ConsoleIcons.Pc)
                            SettingsAction("UpSnap account", "Sign in and select the gaming PC", { advanced = "Account" }, icon = ConsoleIcons.Power)
                            SettingsAction("PocketHub PC", "Pair with the PC app for status, the running game and Sleep", { advanced = "PcApp" },
                                value = if (pcAppPaired != null) "Paired" else "Not paired", icon = ConsoleIcons.Handheld)
                            SettingsAction("Playnite launcher", game?.title ?: "Import your .art launcher", { advanced = "Playnite" }, value = if (game == null) "Not imported" else null, icon = ConsoleIcons.Play)
                            SettingsAction("Home server", "hserver address and read token for themes, speed tests and stream stats", { advanced = "Updates" }, icon = ConsoleIcons.Server)
                            SettingsAction("Demo & troubleshooting", "Simulated wake scenarios and timing", { advanced = "Demo" }, value = if (config.demo) "Demo on" else null, icon = ConsoleIcons.Wrench)
                            SettingsAction("Default home app", "Choose PocketHub in Android", { model.action { model.external.homeSettings() } }, icon = ConsoleIcons.Home)
                            SettingsHeading("Backup")
                            val moved by model.transfer.state.collectAsStateWithLifecycle()
                            SettingsAction("Move to a new handheld", "Copy everything, sign-ins and pairing included, from this handheld to another over Wi-Fi or Tailscale, or by file.",
                                { advanced = "Transfer" }, value = if (moved.done != null) "Finish setup" else null, icon = ConsoleIcons.Handheld)
                            SettingsAction("Back up settings", "Save settings, pins, hidden apps, stream values and play history to a file. Sign-ins and tokens aren't included.",
                                { model.action { backupFile.launch("pockethub-stream-backup.json") } }, icon = ConsoleIcons.Download)
                            SettingsAction("Restore from backup", "Replace these settings with a backup file's", { model.action { restoreFile.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) } },
                                icon = ConsoleIcons.Folder)
                            SettingsAction("Reset look & stream settings", "Theme, sounds, motion and stream values back to defaults. Addresses and sign-ins are kept.",
                                { dialog = SettingsDialog.RESET }, icon = ConsoleIcons.Refresh)
                        }
                        SettingsCategory.ABOUT -> {
                            SettingsAction("PocketHub $appVersion", "${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE}. A home for your handheld: your Android apps and one door into your PC library.",
                                {}, Modifier.focusRequester(contentFocus), value = "${Build.MANUFACTURER} ${Build.MODEL}", icon = ConsoleIcons.Info)
                            SettingsAction("Controller guide", "Connected controllers and PocketHub buttons", { dialog = SettingsDialog.CONTROLLER_GUIDE }, icon = ConsoleIcons.Gamepad)
                            ButtonMap(listOf("A" to "Select / toggle", "B" to "Back", "◀▶" to "Change a value in place", "L1" to "Previous section",
                                "R1" to "Next section", "Start" to "Open or close Settings", "Y" to "Quick menu (outside Settings)"))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
            } }
            SettingsInfoPanel(pane, category.label, category.summary, Modifier.weight(0.4f).fillMaxHeight(), icon = category.icon)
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
        SettingsDialog.BLUETOOTH -> BluetoothDialog(model, close)
        SettingsDialog.BATTERY -> BatteryDialog(model, close)
        SettingsDialog.NOTIFICATIONS -> NotificationsDialog(model, close)
        SettingsDialog.RESET -> {
            val keep = remember { FocusRequester() }
            ConsoleAlertDialog(onDismissRequest = close, initialFocus = keep, focusConfirm = false, title = { Text("Reset look & stream settings?") },
                text = { Text("Theme, background dimming, sounds, motion, stay awake and every stream value go back to their defaults. Addresses, sign-ins, pins and libraries stay.") },
                confirmButton = { DialogButton(onClick = { model.resetPreferences(); close() }) { Text("Reset") } },
                dismissButton = { DialogButton(onClick = close, modifier = Modifier.focusRequester(keep)) { Text("Keep") } })
        }
        null -> Unit
    }
}

internal fun onOff(on: Boolean) = if (on) "On" else "Off"

/** A one-time Android permission: A opens Android's page for it, once; afterwards the row reads Allowed. */
@Composable
private fun PermissionRow(label: String, detail: String, granted: Boolean, allow: () -> Unit) {
    SettingsAction(label, "$detail. ${if (granted) "Allowed." else "A opens Android's page to allow it once."}", allow,
        value = if (granted) "Allowed" else "Allow", icon = if (granted) ConsoleIcons.Check else ConsoleIcons.Shield)
}

/**
 * Everything about the PC stream, applied the next time a stream starts. ◀▶ steps each value in place;
 * the two Custom rows take any resolution or bitrate, typed with the on-screen keyboard.
 */
@Composable
private fun StreamQualitySettings(model: HubViewModel, config: HubSettings, focus: FocusRequester) {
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

    SettingsHeading("Stream")
    val upscaling = config.streamUpscaler != Upscaler.OFF
    SettingsAction("Resolution", if (upscaling) "Set by Source while Upscale is on. Turn Upscale off to choose another."
            else "Native matches this screen${nativeSize?.let { " ($it)" } ?: ""}. Lower eases a weak connection; higher looks sharper on a big PC screen.",
        { resolution(1) }, Modifier.focusRequester(focus), value = if (upscaling) "${StreamQuality.resolutionLabel(config.streamUpscaleSource)} · ${config.streamUpscaler.label}"
            else if (config.streamResolution == StreamQuality.NATIVE && nativeSize != null) "Native · $nativeSize"
            else if (config.streamResolution !in StreamQuality.RESOLUTIONS) "Custom · ${config.streamResolution}"
            else StreamQuality.resolutionLabel(config.streamResolution), onAdjust = resolution, enabled = !upscaling, icon = ConsoleIcons.Pc)
    val upscaler = stepper(Upscaler.entries, { it.streamUpscaler }) { copy(streamUpscaler = it) }
    SettingsAction("Upscale", UPSCALE_DETAIL, { upscaler(1) }, value = config.streamUpscaler.label, onAdjust = upscaler, icon = ConsoleIcons.Sliders)
    if (upscaling) {
        val source = stepper(StreamPreset.UPSCALE_SOURCES, { it.streamUpscaleSource }) { copy(streamUpscaleSource = it) }
        SettingsAction("Source", "What the PC streams at before upscaling. 540p and 360p use much less bandwidth for a weak connection, and scale to 1080p by exactly 2x and 3x.",
            { source(1) }, value = StreamQuality.resolutionLabel(config.streamUpscaleSource), onAdjust = source, icon = ConsoleIcons.Pc)
    }
    if (config.streamUpscaler == Upscaler.FSR) {
        var sliding by remember { mutableStateOf(false) }
        val sharpness: (Int) -> Unit = { by -> set { it.copy(streamSharpness = (it.streamSharpness + by.coerceIn(-1, 1)).coerceIn(Sharpness.MIN, Sharpness.MAX)) } }
        SettingsAction("Sharpness", "How much FSR sharpens after upscaling. A opens a slider; ◀▶ steps it. Higher is crisper; too high outlines edges.",
            { sliding = true }, value = if (config.streamSharpness == 0) "Off" else "${config.streamSharpness} / ${Sharpness.MAX}", onAdjust = sharpness,
            icon = ConsoleIcons.Sliders)
        if (sliding) SharpnessSliderDialog(config.streamSharpness, { v -> sliding = false; set { it.copy(streamSharpness = v) } }, { sliding = false })
    }
    TextSetting("Custom resolution", config.streamCustomResolution,
        { text -> model.action { val value = StreamQuality.parseResolution(text)
            set { it.copy(streamResolution = value, streamCustomResolution = if (value == StreamQuality.NATIVE) it.streamCustomResolution else value) } } },
        hint = "Width x height, such as 2400x1080. Type native to follow this screen.", icon = ConsoleIcons.Sliders)
    SettingsAction("Frame rate", "Native follows this screen${screen?.let { " (${it.refreshRate} Hz)" } ?: ""}. Higher needs a strong connection and a PC that keeps up.",
        { fps(1) }, value = if (config.streamFps == 0 && screen != null) "Native · ${screen.refreshRate} fps" else StreamQuality.fpsLabel(config.streamFps), onAdjust = fps,
        icon = ConsoleIcons.Bolt)
    SettingsAction("Bitrate", "Auto picks one from resolution and frame rate. Lower it if the picture stutters. The same values are used at home and away.",
        { bitrate(1) }, value = if (config.streamBitrateMbps !in StreamQuality.BITRATES) "Custom · ${config.streamBitrateMbps} Mbps"
            else StreamQuality.bitrateLabel(config.streamBitrateMbps), onAdjust = bitrate, icon = ConsoleIcons.Signal)
    val speed by model.speed.collectAsStateWithLifecycle()
    var testingSpeed by remember { mutableStateOf(false) }
    SettingsAction("Test connection speed", "Times a download from your PC, shows if Tailscale is direct or relayed, and suggests a bitrate. Run it on the network you'll play on.",
        { testingSpeed = true; model.runSpeedTest() }, value = speed.recommendedMbps?.let { "Suggests $it Mbps" } ?: "Test", icon = ConsoleIcons.Signal)
    if (testingSpeed) SpeedTestDialog(speed, config.streamBitrateMbps, model::runSpeedTest,
        use = { mbps -> testingSpeed = false; model.setStreamBitrate(mbps) }) { testingSpeed = false; model.cancelSpeedTest() }
    TextSetting("Custom bitrate (Mbps)", if (config.streamCustomBitrate == 0) "" else config.streamCustomBitrate.toString(),
        { text -> model.action { val value = StreamQuality.parseBitrate(text); set { it.copy(streamBitrateMbps = value, streamCustomBitrate = value) } } },
        hint = "1 to 500, such as 35", icon = ConsoleIcons.Sliders)
    SettingsHeading("Stream options")
    ToggleSetting("Bad connection mode", "For weak Wi-Fi or mobile data. When frames keep getting lost, the stream reconnects at a lower bitrate and remembers it for this network; clean streams step it back up to yours.",
        config.streamBadConnection, icon = ConsoleIcons.Signal) { on -> set { it.copy(streamBadConnection = on) } }
    SettingsAction("Video codec", "Auto lets the PC and this device agree. HEVC and AV1 look better at the same bitrate if both support them.",
        { codec(1) }, value = StreamQuality.codecLabel(config.streamCodec), onAdjust = codec, icon = ConsoleIcons.Layers)
    ToggleSetting("Play audio on the PC too", "Keeps the PC's speakers on while you stream.", config.streamHostAudio, icon = ConsoleIcons.Volume) { on -> set { it.copy(streamHostAudio = on) } }
    var capturing by remember { mutableStateOf(false) }
    SettingsAction("Quick menu button", "A: press the controller button that should open the menu during a stream. ◀▶ turns it off. Swiping on the screen still works.",
        { capturing = true }, value = StreamQuality.keyLabel(config.streamMenuKey), onAdjust = { set { it.copy(streamMenuKey = 0) } }, icon = ConsoleIcons.Gamepad)
    if (capturing) ButtonCaptureDialog(onDismiss = { capturing = false }) { code -> capturing = false; set { it.copy(streamMenuKey = code) } }
    ToggleSetting("Swap A/B and X/Y", "For every game. A game's page changes this same setting.", config.streamFlipButtons, icon = ConsoleIcons.Gamepad) { on -> set { it.copy(streamFlipButtons = on) } }
    ToggleSetting("Stream stats", "Show frame rate, latency and bitrate over the stream.", config.streamStats, icon = ConsoleIcons.Signal) { on -> set { it.copy(streamStats = on) } }
}

private const val UPSCALE_DETAIL = "Streams at 720p and upscales it to this screen: SGSR (Snapdragon, light sharpening) or FSR (AMD FSR 1, sharper, with a Sharpness setting). Eases the PC and the network; frame rate and bitrate stay yours."

/** An On / Off row: A toggles it and left / right does too, so the D-pad never has to leave the list. */
@Composable
internal fun ToggleSetting(label: String, detail: String, on: Boolean, modifier: Modifier = Modifier, enabled: Boolean = true, icon: ImageVector? = null,
    set: (Boolean) -> Unit) {
    SettingsAction(label, detail, { set(!on) }, modifier, value = onOff(on), enabled = enabled, onAdjust = { set(!on) }, toggle = on, icon = icon)
}

/** Read-only status under a row, indented to line up with row labels. */
@Composable
private fun SettingsStatus(text: String, warning: Boolean = false) {
    val p = Console.palette
    Row(Modifier.padding(horizontal = 14.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        StatusDot(if (warning) p.warning else p.secondary)
        Text(text, style = Console.type.caption, color = if (warning) p.warning else p.muted)
    }
}

/**
 * Theme is one row: left / right steps through the themes and applies each at once, so the whole
 * console is the live preview while you choose. The swatches beneath are for touch and show each
 * theme's background, focus and selection colours in its own typeface.
 */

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
        Column(Modifier.panel(Console.shapes.large, p.surface, p.accent.copy(alpha = 0.4f))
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
            Box(Modifier.size(64.dp).clip(Console.shapes.medium).background(p.accent.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
                ConsoleIcon(ConsoleIcons.Gamepad, p.accent, 32.dp)
            }
            Text("Quick menu button", style = Console.type.label.copy(fontSize = 13.sp), color = p.secondary)
            Text("Press the button to use", style = Console.type.title.copy(fontSize = 24.sp, lineHeight = 28.sp), color = p.foreground)
            Text("Any spare button works, such as a back paddle, L3 or Select. B cancels.", style = Console.type.body.copy(fontSize = 13.sp), color = p.muted)
            Text("$left s", style = Console.type.numeral.copy(fontSize = 14.sp), color = p.muted)
        }
    }
}


/** The speed test's progress and result, with a button to use the suggested bitrate. */
@Composable
private fun SpeedTestDialog(state: com.pockethub.launcher.data.SpeedState, currentMbps: Int, runAgain: () -> Unit, use: (Int) -> Unit, dismiss: () -> Unit) {
    val p = Console.palette
    ConsoleAlertDialog(onDismissRequest = dismiss, title = { Text("Connection speed") }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (state.busy) {
                LinearProgressIndicator(Modifier.fillMaxWidth().height(4.dp).clip(Console.shapes.pill), color = p.accent, trackColor = p.raised)
                Text("Downloading from your PC for a few seconds…", style = Console.type.caption, color = p.muted)
            }
            state.mbps?.let { mbps ->
                Text("${"%.0f".format(mbps)} Mbps from ${if (state.fromPc) "your PC" else "your home server"}", style = Console.type.label, color = p.foreground)
                state.connection?.let { Text(it.describe(), style = Console.type.caption, color = if (it.relayed) p.warning else p.muted) }
                state.recommendedMbps?.let { Text("Suggested bitrate: $it Mbps (60% of it, so loss bursts and other traffic have room). Now: ${StreamQuality.bitrateLabel(currentMbps)}.", style = Console.type.caption, color = p.muted) }
            }
            if (state.message.isNotBlank()) Text(state.message, style = Console.type.caption, color = p.warning)
            SettingsNote("Away from home this is roughly your home upload, the limit for a stream. Doesn't wake the PC.")
        }
    }, confirmButton = {
        val rec = state.recommendedMbps
        if (rec != null && !state.busy) DialogButton(onClick = { use(rec) }) { Text("Use $rec Mbps") } else DialogButton(onClick = dismiss) { Text("Close") }
    }, dismissButton = { DialogButton(onClick = runAgain, enabled = !state.busy) { Text("Test again") } })
}
