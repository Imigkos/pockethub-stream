package com.pockethub.launcher

import android.app.ActivityOptions
import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.limelight.Game
import com.pockethub.core.ArtEntry
import com.pockethub.core.ConnectionMode
import com.pockethub.core.WakeCoordinator
import com.pockethub.core.catching
import com.pockethub.launcher.controller.ActiveRoute
import com.pockethub.launcher.controller.DiagnosticsController
import com.pockethub.launcher.controller.LaunchController
import com.pockethub.launcher.controller.LaunchQuestions
import com.pockethub.launcher.controller.LivePcLinks
import com.pockethub.launcher.controller.OtherGameRunning
import com.pockethub.launcher.controller.PcLibraryController
import com.pockethub.launcher.controller.PcAppAccess
import com.pockethub.launcher.controller.PcGameActions
import com.pockethub.launcher.controller.PcPowerController
import com.pockethub.launcher.controller.PocketHubPcController
import com.pockethub.launcher.controller.PcStatusController
import com.pockethub.launcher.controller.RunningGameController
import com.pockethub.launcher.controller.StreamOpener
import com.pockethub.launcher.controller.blocks
import com.pockethub.launcher.controller.UpdateController
import com.pockethub.launcher.controller.UserNotices
import com.pockethub.launcher.data.ConnectionDiagnostics
import com.pockethub.launcher.data.ConsoleTheme
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcGame
import com.pockethub.launcher.data.PcLibraryStore
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.StreamQuality
import com.pockethub.launcher.data.SecretVault
import com.pockethub.launcher.data.SecureSignIn
import com.pockethub.launcher.data.SettingsRepository
import com.pockethub.launcher.data.StreamField
import com.pockethub.launcher.data.StreamPreset
import com.pockethub.launcher.data.StreamProfiles
import com.pockethub.launcher.data.StreamStatsUploader
import com.pockethub.launcher.data.UpSnapApi
import com.pockethub.launcher.data.UpSnapDevice
import com.pockethub.launcher.data.UpSnapRenewal
import com.pockethub.launcher.data.statusInput
import com.pockethub.launcher.platform.ApkUpdates
import com.pockethub.launcher.platform.AppArtStore
import com.pockethub.launcher.platform.AppCatalog
import com.pockethub.launcher.platform.DeviceStorage
import com.pockethub.launcher.platform.MediaImages
import com.pockethub.launcher.platform.StartupGate
import com.pockethub.launcher.platform.customizedApps
import com.pockethub.launcher.data.GalleryState
import com.pockethub.launcher.data.Screenshot
import com.pockethub.launcher.data.ScreenshotGrouping
import com.pockethub.launcher.data.StartupPage
import com.pockethub.launcher.data.StorageState
import com.pockethub.launcher.data.StoredFile
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull
import com.pockethub.launcher.platform.AppShelf
import com.pockethub.launcher.platform.ArtworkMemory
import com.pockethub.launcher.platform.DeviceControls
import com.pockethub.launcher.platform.DeviceState
import com.pockethub.launcher.platform.ExternalApps
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.NetworkMonitor
import com.pockethub.launcher.platform.NetworkState
import com.pockethub.launcher.platform.UiSound
import com.pockethub.launcher.platform.WallpaperStore
import com.pockethub.launcher.platform.ThemeDownloads
import com.pockethub.launcher.ui.title
import com.pockethub.launcher.ui.StoreThemes
import com.pockethub.launcher.data.ThemeStoreState
import com.pockethub.launcher.data.StoreTheme
import com.pockethub.launcher.data.ThemeChoice
import com.pockethub.launcher.data.choose
import com.pockethub.launcher.platform.NotificationFeed
import com.pockethub.launcher.platform.PocketNotification
import com.pockethub.launcher.platform.RecentApp
import com.pockethub.launcher.platform.ScreenTimeout
import com.pockethub.launcher.platform.SystemControls
import com.pockethub.launcher.platform.SystemControlsService
import com.pockethub.launcher.platform.SystemPanel
import com.pockethub.launcher.platform.SystemSnapshot
import com.pockethub.launcher.platform.mergeRecentApps
import com.pockethub.launcher.platform.packageOf
import com.pockethub.launcher.stream.BuiltInStream
import com.pockethub.launcher.stream.StreamSkin
import com.pockethub.launcher.ui.LAUNCH_ART_EDGE
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.pockethub.launcher.data.readBytesBounded
import com.pockethub.launcher.data.withDefaultPreferences
import java.io.File

/**
 * Everything Home, Settings and the quick menu show and do. The behaviour lives in the controllers under
 * [com.pockethub.launcher.controller], which have their own unit tests; this class keeps the screens' API stable,
 * builds the controllers with Android's pieces and follows the app's lifecycle.
 */
class HubViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)
    val settings = repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, HubSettings())
    val favorites = repository.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val favoriteOrder = repository.favoriteOrder.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recentApps = repository.recentApps.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val hiddenApps = repository.hiddenApps.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val libraryShelf = repository.libraryShelf.stateIn(viewModelScope, SharingStarted.Eagerly, AppShelf.ALL)
    /** Per-game stream values from a game's quick settings, by route. */
    val vault = SecretVault(application)
    val external = ExternalApps(application)
    val deviceControls = DeviceControls(application)
    val systemControls = SystemControls(application)
    private val builtInStream = BuiltInStream(application)
    private val catalog = AppCatalog(application)
    private val wallpaperStore = WallpaperStore(application)
    private val themeDownloads = ThemeDownloads(application, wallpaperStore)
    /** The handheld's network; nothing is sent to the PC or hserver while it is offline. */
    private val network = NetworkMonitor(application).states().stateIn(viewModelScope, SharingStarted.Eagerly, NetworkState())

    private val notices = UserNotices()
    /** A failure that waits to be dismissed. */
    val message = notices.message
    /** A confirmation that fades on its own. */
    val toast = notices.toast

    private val mutableGame = MutableStateFlow<ArtEntry?>(external.importedGame())
    /** The game from the imported .art launcher; it names the Apollo host to expect. */
    val game = mutableGame.asStateFlow()

    // While PocketHub is in front, and while a screen that shows PC status is open, the PC is checked.
    private val foreground = MutableStateFlow(false)
    private val statusShown = MutableStateFlow(true)
    private val authRevision = MutableStateFlow(0)

    private val route = ActiveRoute()
    /** The play location the PC was last found on, or null before the first check. */
    val resolvedLocation = route.location
    val wake = WakeCoordinator(viewModelScope)
    private val pcAppAccess = PcAppAccess(vault, notices)
    /** The PC's name while paired with the PocketHub PC app, else null. */
    val pcAppPaired = pcAppAccess.pairedPc
    private val links = LivePcLinks(vault, pcAppAccess)
    private val upSnapRenewal = UpSnapRenewal(vault::upSnapToken, vault::putUpSnapToken)
    private val status = PcStatusController(viewModelScope, links, route, wakeBusy = { wake.state.value.busy }, pcAppPaired = pcAppAccess::paired)
    private val pcApp = PocketHubPcController(viewModelScope, links, pcAppAccess, notices, route) { authRevision.value++ }
    val pcAppBusy = pcApp.busy
    /** Pairs with PocketHub PC using the 6-digit code it shows; [config] is the PC page's unsaved draft (its port). */
    fun pairPcApp(config: HubSettings, code: String) = action {
        config.validate()
        pcApp.pair(config, code, android.os.Build.MODEL?.takeIf { it.isNotBlank() } ?: "Handheld")
    }
    fun testPcApp(config: HubSettings) = action { config.validate(); pcApp.test(config) }
    fun forgetPcApp(config: HubSettings) = pcApp.forget(config)
    val pcStatus = status.state
    private val gameActions = PcGameActions(links, pcAppAccess)
    private val running = RunningGameController(viewModelScope, builtInStream, notices, route, settings, pcStatus, gameActions)
    /** The game Apollo is running on the PC, shown on Home with Resume and Quit. */
    val pcRunning = running.state
    private val pcGames = PcLibraryController(viewModelScope, PcLibraryStore(File(application.filesDir, "pc-library")), builtInStream, Dispatchers.IO) { profile ->
        pcAppAccess.token().takeIf { it.isNotBlank() }?.let { com.pockethub.launcher.controller.PcAppSource(links.pcApp(profile), it, pcAppAccess::revoked) }
    }
    val pcLibrary = pcGames.state
    /** Game start/stop and library changes pushed by the PocketHub PC app, so Home doesn't wait for the next check. */
    private val pcEvents = com.pockethub.launcher.controller.PcEventsController(viewModelScope, links, pcAppAccess, route, settings,
        onStream = { event -> running.pushed(event); authRevision.value++ },
        onLibrary = { revision -> pcGames.changed(revision, route.profile(settings.value), network.value.online) })
    private val plays = com.pockethub.launcher.platform.PlayStats.get(application)
    /** Moving PocketHub to a new handheld, in Settings > Advanced > Transfer. */
    val transfer = com.pockethub.launcher.platform.DeviceTransferLink(application,
        com.pockethub.launcher.platform.DeviceTransfer(application, vault), viewModelScope)
    init {
        transfer.takeFailure()?.let(::notify)
        transfer.state.value.done?.let { inform("Copied from ${it.from}. Settings > Advanced > Transfer lists what Android needs you to allow again.") }
    }
    override fun onCleared() { transfer.close(); super.onCleared() }
    /** Playtime and last played per game, from this handheld. */
    val playRecords = plays.records
    /** Decoded box art, shared by the Home card and the game list. Apollo's covers are large, so the budget is too. */
    val pcArtwork = ArtworkMemory(20 * 1024 * 1024)
    private val power = PcPowerController(viewModelScope, notices, vault, links, route, settings, game, network, wakeBusy = { wake.state.value.busy }, pcApp = pcAppAccess)
    private val launcher = LaunchController(wake, notices, links, route, settings, game, network,
        StreamOpener { profile, config, entry, card, progress -> openStream(profile, config, entry, card, progress) })
    private val questions = LaunchQuestions()
    /** Another game is running on the PC; the launch waits for [agreeToReplace] or a cancel. */
    val replaceQuestion = questions.replace
    fun agreeToReplace() = questions.agreeToReplace()
    /** The one-time PIN to enter in Apollo's page, while pairing. */
    val pairingQuestion = questions.pairing
    /** Copies the PIN and opens Apollo's page in the browser; pairing goes on meanwhile. */
    fun openPairingPage() = action {
        val ask = questions.pairing.value ?: return@action
        getApplication<Application>().getSystemService(android.content.ClipboardManager::class.java)
            ?.setPrimaryClip(android.content.ClipData.newPlainText("PIN", ask.pin))
        external.openUrl(ask.page)
    }
    /** PocketHub went out of sight: a launch stops, except while its PIN is being entered in the browser. */
    fun onHidden() { if (questions.pairing.value == null) wake.cancel() }
    /** What the full-screen launch screen shows while a game starts. */
    val launching = launcher.launching
    /** The launch screen is up: only B (cancel) does anything. */
    val launchScreenUp: Boolean get() = launcher.covering
    private val checks = DiagnosticsController(viewModelScope)
    val diagnostics = checks.state
    private val apkUpdates = ApkUpdates(application)
    private val updates = UpdateController(viewModelScope, apkUpdates, notices) { SystemClock.elapsedRealtime() }
    val update = updates.state
    private val mutableWhatsNew = MutableStateFlow<com.pockethub.launcher.data.ReleaseNotes?>(null)
    /** The notes of the update that was just installed, shown once on Home. */
    val whatsNew = mutableWhatsNew.asStateFlow()
    fun dismissWhatsNew() { mutableWhatsNew.value = null; viewModelScope.launch(Dispatchers.IO) { apkUpdates.clearNotes() } }

    private val mutableApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    private val appArtStore = AppArtStore(application)
    private val appArt = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    private var artLoadedFor: List<InstalledApp>? = null
    /** Names given to apps in PocketHub, by component. */
    val appNames = repository.appNames.stateIn(viewModelScope, SharingStarted.Eagerly, emptyMap())
    /** Installed apps as the library shows them: given names and artwork applied. */
    val apps = combine(mutableApps, appNames, appArt) { installed, names, art -> customizedApps(installed, names, art) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    private var catalogJob: Job? = null
    private val media = MediaImages(application)
    private val thumbnails = android.util.LruCache<String, ImageBitmap>(240)
    private val mutableGallery = MutableStateFlow(GalleryState())
    /** Settings > Device > Screenshots: captures grouped by the game they were taken in. */
    val gallery = mutableGallery.asStateFlow()
    private val storageAccess = DeviceStorage(application)
    private val mutableStorage = MutableStateFlow(StorageState())
    /** Settings > Device > Storage: drives and APK files. */
    val storage = mutableStorage.asStateFlow()
    private val startupGate = StartupGate(application)
    private var startupTaken = false
    private val mutableDevice = MutableStateFlow(DeviceState())
    val device = mutableDevice.asStateFlow()
    private val mutableSystem = MutableStateFlow(SystemSnapshot())
    /** Wi-Fi, Bluetooth, battery, screen and permission state for PocketHub's own system pages. */
    val system = mutableSystem.asStateFlow()
    val notifications = NotificationFeed.items
    private val mutableRecents = MutableStateFlow<List<RecentApp>>(emptyList())
    val recents = mutableRecents.asStateFlow()
    private val mutablePanel = MutableStateFlow<SystemPanel?>(null)
    /** A launcher panel asked for from outside (PocketHub controls, the button combo); cleared once shown. */
    val panelRequest = mutablePanel.asStateFlow()
    private val mutableDevices = MutableStateFlow<List<UpSnapDevice>>(emptyList())
    /** UpSnap's devices after a sign-in, to pick the PC from. */
    val devices = mutableDevices.asStateFlow()
    private val mutableSigningIn = MutableStateFlow(false)
    val signingIn = mutableSigningIn.asStateFlow()

    private val mutableWallpaper = MutableStateFlow<ImageBitmap?>(null)
    val wallpaper = mutableWallpaper.asStateFlow()
    private val wallpaperMutex = Mutex()
    private var wallpaperOperations = 0
    private val mutableWallpaperBusy = MutableStateFlow(false)
    val wallpaperBusy = mutableWallpaperBusy.asStateFlow()
    /** The current theme's own artwork, when one was chosen for it. Shown in place of the custom background. */
    private val mutableThemeArt = MutableStateFlow<ImageBitmap?>(null)
    val themeArt = mutableThemeArt.asStateFlow()
    private var themeArtFor: ConsoleTheme? = null
    /** The theme store: image themes on hserver, what is downloaded, and their previews (kept only while the store is open). */
    private val mutableThemeStore = MutableStateFlow(ThemeStoreState())
    val themeStore = mutableThemeStore.asStateFlow()
    private val mutableThemePreviews = MutableStateFlow<Map<String, ImageBitmap>>(emptyMap())
    val themePreviews = mutableThemePreviews.asStateFlow()

    private val mutableInputs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Every controller press; drives idle-only hints. */
    val inputs = mutableInputs.asSharedFlow()
    private val mutableController = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    /** Controller shortcuts (Start, Y, L1/R1, L2/R2) that MainActivity routes to the screen in front. */
    val controllerEvents = mutableController.asSharedFlow()
    private val mutableSounds = MutableSharedFlow<UiSound>(extraBufferCapacity = 4)
    /** Press cues from the controller path; the UI plays them when navigation sounds are on. */
    val sounds = mutableSounds.asSharedFlow()

    init {
        // While Home can see a ready PC, check what it is running every 15 s. Each start also warms what an instant
        // Play needs: the video decoders and Apollo's game list.
        val watching = combine(pcStatus.map { it.streamReady }.distinctUntilChanged(), foreground, statusShown) { ready, visible, shown -> ready && visible && shown }
        running.watch(watching) { BuiltInStream.warmDecoders(); refreshPcLibrary(quiet = true) }
        pcEvents.watch(combine(pcStatus.map { it.pcApp != null }.distinctUntilChanged(), foreground, pcAppPaired) { up, visible, paired ->
            up && visible && paired != null && !settings.value.demo
        })
        status.watch(settings, game.map { it?.hostUuid }, combine(foreground, statusShown) { visible, shown -> visible && shown }, authRevision, network)
        updates.watch(settings, foreground, network.map { it.online })
        artwork { mutableWallpaper.value = wallpaperStore.load() }
        viewModelScope.launch { settings.map { it.theme }.distinctUntilChanged().collect { theme -> artwork { loadThemeArt(theme) } } }
        viewModelScope.launch(Dispatchers.IO) { runCatching { apkUpdates.dueNotes() }.getOrNull()?.let { mutableWhatsNew.value = it } }
    }

    fun showingStatus(shown: Boolean) { statusShown.value = shown }
    fun onInput() { mutableInputs.tryEmit(Unit) }
    fun controllerShortcut(key: Int) { mutableController.tryEmit(key) }
    fun sound(cue: UiSound) { mutableSounds.tryEmit(cue) }

    fun onForeground() {
        launcher.takeHandoff()?.let { inform("Welcome back from ${if (it.desktop) "your Desktop" else it.title}") }
        wake.returnedToHub()
        foreground.value = true
        authRevision.value++
        refreshApps()
        refreshDevice()
        refreshPcLibrary(quiet = true)
        sendStreamStats()
        renewUpSnapSignIn()
        // Artwork released in the background comes back here. One queued step reloads both: the theme's picture used to be
        // skipped when the wallpaper reload had just started (the busy count was no longer 0), leaving the drawn backdrop.
        if (mutableWallpaper.value == null || mutableThemeArt.value == null) artwork {
            if (mutableWallpaper.value == null) mutableWallpaper.value = wallpaperStore.load()
            if (mutableThemeArt.value == null) loadThemeArt(settings.value.theme)
        }
    }

    /** Home and remote are two addresses of one UpSnap. Reads the saved settings: at a cold start [settings] still holds the defaults. */
    private fun renewUpSnapSignIn() {
        viewModelScope.launch(Dispatchers.IO) {
            val config = repository.settings.first()
            if (!config.demo) upSnapRenewal.renew(listOf(config.upsnapUrl, config.homeUpsnapUrl))
        }
    }

    fun onBackground() { foreground.value = false; status.stop(); cancelConnectionCheck() }
    fun releaseArtwork() = artwork { if (!foreground.value) { mutableWallpaper.value = null; mutableThemeArt.value = null } }

    // Messages.
    fun notify(message: String) = notices.notify(message)
    fun dismissMessage() = notices.dismissMessage()
    /** Non-blocking confirmation; use [notify] for failures that need attention. */
    fun inform(text: String) = notices.inform(text)
    fun dismissToast(id: Long) = notices.dismissToast(id)
    fun action(block: () -> Unit) { catching(block).onFailure { notices.fail(it, "Action failed") } }

    // Wake & Play and the PC.
    fun play(play: Boolean = true, target: ArtEntry? = null, card: LaunchCard? = null) = launcher.play(play, target, card)
    fun retry() = launcher.retry()
    /** Wakes the PC if needed and starts this one game through Apollo. */
    fun playPcGame(pcGame: PcGame) {
        val config = settings.value
        val (target, card) = LaunchController.target(pcGame, game.value, config.demo, ::pcImage)
        if (!config.demo && !pcGame.desktop) { pcGames.played(pcGame); plays.start(com.pockethub.launcher.data.PlayLog.pcKey(pcGame.id)) }
        launcher.play(true, target, card)
    }
    /** The stream values every game uses, at home or away: one set, the Settings rows (the stream* fields). */
    fun currentStream(config: HubSettings): StreamPreset = config.preset(PlayLocation.HOME)
    /** Quick settings on a game's page: the same Settings values, stepped in place for every game. */
    fun stepStream(field: StreamField, by: Int) = preferences { s ->
        s.withPreset(PlayLocation.HOME, StreamProfiles.step(s.preset(PlayLocation.HOME), field, by, s))
    }
    /** The bitrate picked on a game's page slider; 0 is Auto. */
    fun setStreamBitrate(mbps: Int) = preferences { s ->
        s.withPreset(PlayLocation.HOME, s.preset(PlayLocation.HOME).copy(bitrateMbps = if (mbps == 0) 0 else mbps.coerceIn(1, 500)))
    }
    /** The A/B X/Y swap from a game's page: the same Settings row. */
    fun toggleFlip() = preferences { it.copy(streamFlipButtons = !it.streamFlipButtons) }
    /** Streams the game already running on the PC. */
    fun resumeRunning() {
        val now = running.state.value ?: return
        val (target, card) = LaunchController.resume(now, game.value, pcLibrary.value.library, ::pcImage)
        launcher.play(true, target, card)
    }
    /** Closes the game running on the PC. */
    fun quitRunning() = running.quit()
    /** Force closes a frozen game through PocketHub PC; the first press asks for a second. */
    fun forceCloseRunning() = running.forceClose()
    /** Sends one wake request and stops there: no waiting for Apollo and no stream. */
    fun wakePc() = power.wake()
    /** Puts the PC to sleep through the PocketHub PC app, else UpSnap's Sleep-On-LAN. */
    fun pcSleep() = power.sleep { running.clear(); authRevision.value++ }
    /** Stops the PC's idle sleep (Home's "PC sleeps at"), then checks the status again so the countdown goes. */
    fun pcStayAwake() = power.stayAwake { authRevision.value++ }
    fun pcImage(hash: String?): File? = pcGames.image(hash)
    /** Reads the game list and box art from Apollo; [quiet] skips explanations and box art that is already saved. */
    fun refreshPcLibrary(quiet: Boolean = false) {
        val config = settings.value
        if (config.demo) return
        pcGames.refresh(route.profile(config), pcStatus.value.streamReady, network.value.online, quiet, pcAppUp = pcStatus.value.pcApp != null)
    }

    fun runConnectionCheck() {
        if (wake.state.value.busy) return
        val config = settings.value
        val hostUuid = game.value?.hostUuid
        checks.run(online = config.demo || network.value.online) {
            ConnectionDiagnostics(config, hostUuid, vault::upSnapToken, vault.updateToken(), links::pcApp, pcAppAccess.token()).run()
        }
    }
    fun cancelConnectionCheck() = checks.cancel()

    private val mutableSpeed = MutableStateFlow(com.pockethub.launcher.data.SpeedState())
    /** The last connection speed test, how the PC is reached and the bitrate it suggests. */
    val speed: kotlinx.coroutines.flow.StateFlow<com.pockethub.launcher.data.SpeedState> = mutableSpeed
    private var speedJob: kotlinx.coroutines.Job? = null
    fun runSpeedTest() {
        if (mutableSpeed.value.busy) return
        val config = settings.value
        mutableSpeed.value = com.pockethub.launcher.data.SpeedState(busy = true)
        speedJob = viewModelScope.launch {
            mutableSpeed.value = catching {
                val active = config.activeProfile(links.route(config, game.value?.hostUuid)())
                com.pockethub.launcher.data.SpeedCheck(links.pcApp(active), active.pcAppUrl(), pcAppAccess.token(),
                    config.updateUrl, vault.updateToken(), pcAppAccess::revoked).run()
            }.getOrElse { com.pockethub.launcher.data.SpeedState(message = com.pockethub.core.Failures.describe(it, "Couldn't test the connection")) }
        }
    }
    fun cancelSpeedTest() { speedJob?.cancel(); if (mutableSpeed.value.busy) mutableSpeed.value = com.pockethub.launcher.data.SpeedState() }

    // Settings.
    fun preferences(change: (HubSettings) -> HubSettings) {
        // Appearance and device preferences apply at any time; only route changes wait for a running wake.
        if (wake.state.value.busy && change(settings.value).statusInput() != settings.value.statusInput()) {
            inform("Finish or cancel the wake to change connection settings"); return
        }
        launchCatching { repository.update(change) }
    }
    /** Writes settings, pins, hidden and recent apps, stream values and play history to [uri]. No sign-ins or tokens. */
    fun exportSettings(uri: Uri) = launchCatching {
        val text = repository.backup(plays.export()).encode()
        withContext(Dispatchers.IO) {
            getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { it.write(text.toByteArray()) } ?: error("Couldn't write the backup file")
        }
        inform("Backup saved")
    }
    /** Replaces settings and play history with the backup at [uri]. */
    fun importSettings(uri: Uri) = launchCatching {
        if (wake.state.value.busy) { inform("Finish or cancel the wake first"); return@launchCatching }
        val backup = withContext(Dispatchers.IO) {
            val bytes = getApplication<Application>().contentResolver.openInputStream(uri)?.use { it.readBytesBounded(com.pockethub.launcher.data.SettingsBackup.MAX_BYTES) }
                ?: error("Couldn't read the backup file")
            com.pockethub.launcher.data.SettingsBackup.decode(bytes.toString(Charsets.UTF_8))
        }
        repository.restore(backup)
        backup.plays?.let { text -> runCatching { plays.restore(text) } }
        inform("Backup restored")
    }
    /** Theme, device and stream preferences back to defaults; addresses, sign-ins and libraries are kept. */
    fun resetPreferences() {
        preferences { it.withDefaultPreferences() }
        inform("Look and stream settings reset")
    }
    fun cycleConnectionMode(delta: Int) = preferences {
        it.copy(connectionMode = ConnectionMode.entries[Math.floorMod(it.connectionMode.ordinal + delta, ConnectionMode.entries.size)])
    }
    fun adjustSoundVolume(delta: Int) = preferences {
        it.copy(uiSoundVolume = (it.uiSoundVolume + delta.coerceIn(-1, 1) * 10).coerceIn(10, 100))
    }
    fun adjustArtworkDimming(delta: Int) = preferences {
        it.copy(artworkDimPercent = (it.artworkDimPercent + delta.coerceIn(-1, 1) * 5).coerceIn(20, 85))
    }
    fun save(config: HubSettings, bridgeToken: String, updateToken: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            catching {
                config.validate()
                vault.put(SecretVault.BRIDGE, bridgeToken.trim()); vault.put(SecretVault.UPDATES, updateToken.trim())
                repository.save(config)
                wake.reset()
                onSaved()
                inform("Settings saved")
            }.onFailure { notices.fail(it, "Could not save settings") }
        }
    }
    fun signIn(baseUrl: String, tailscaleUrl: String, identity: String, password: String) {
        if (mutableSigningIn.value) return
        mutableSigningIn.value = true
        viewModelScope.launch {
            try {
                catching {
                    require(identity.isNotBlank() && password.isNotBlank()) { "Enter an UpSnap user email and password" }
                    // The password goes through Tailscale's encryption when it can, also at home, where plain HTTP would show it.
                    val signedIn = SecureSignIn.login(baseUrl, tailscaleUrl) { url -> UpSnapApi(url, "").login(identity, password) }
                    val token = signedIn.token
                    val found = UpSnapApi(baseUrl, token).devices()
                    // Keep separate tokens per origin; preserve the old installation's legacy token.
                    vault.putUpSnapToken(baseUrl, token)
                    authRevision.value++
                    mutableDevices.value = found
                    inform("Signed in, ${found.size} devices found. Select Apollo, then save settings." + if (signedIn.encrypted) "" else " Without Tailscale the password wasn't encrypted.")
                }.onFailure { notices.fail(it, "UpSnap sign-in failed") }
            } finally { mutableSigningIn.value = false }
        }
    }

    // Device.
    // Storage, network and settings reads stay off the main thread so focus animations never stall.
    fun refreshDevice() {
        launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.read() } }
        refreshSystem()
    }
    fun refreshDeviceLevels() = launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.readLevels(mutableDevice.value) } }
    fun adjustVolume(delta: Int) = launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.volume(delta); deviceControls.readLevels(mutableDevice.value) } }
    fun adjustBrightness(delta: Int) = launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.brightness(delta); deviceControls.readLevels(mutableDevice.value) } }

    // The handheld's system: PocketHub's own pages in place of Android's.
    fun refreshSystem() = launchCatching { mutableSystem.value = withContext(Dispatchers.IO) { systemControls.read() } }
    fun stepScreenTimeout(by: Int) = launchCatching {
        mutableSystem.value = withContext(Dispatchers.IO) { systemControls.screenTimeout(ScreenTimeout.step(mutableSystem.value.screenTimeoutMs, by)); systemControls.read() }
    }
    fun setAutoBrightness(on: Boolean) = launchCatching {
        mutableSystem.value = withContext(Dispatchers.IO) { systemControls.autoBrightness(on); systemControls.read() }
        refreshDeviceLevels()
    }
    fun requestPanel(panel: SystemPanel) { mutablePanel.value = panel }
    fun panelShown() { mutablePanel.value = null }
    fun refreshRecents() = launchCatching {
        val usage = withContext(Dispatchers.IO) { systemControls.recentPackages() }
        mutableRecents.value = mergeRecentApps(usage, recentApps.value, apps.value.map { it.component }, getApplication<Application>().packageName)
    }
    fun closeRecent(component: String) = action {
        systemControls.close(packageOf(component))
        mutableRecents.value = mutableRecents.value.filterNot { it.component == component }
    }
    fun switchTo(component: String) = action { wake.cancel(); catalog.launch(component) }
    fun openNotification(item: PocketNotification) = action {
        if (!NotificationFeed.open(getApplication<Application>(), item.key)) inform("${item.app} has nothing to open for this notification")
    }
    fun dismissNotification(item: PocketNotification) = NotificationFeed.dismiss(item.key)
    fun clearNotifications() = NotificationFeed.clearAll()
    /** Screen off and lock, through PocketHub controls. */
    fun sleepHandheld() = action {
        check(SystemControlsService.sleep()) { "Sleep needs PocketHub controls. Turn it on once in Settings > Device > PocketHub controls." }
    }

    fun tailscale(connect: Boolean) = action {
        check(!settings.value.demo) { "Demo mode: switch to live mode in Settings to control Tailscale" }
        wake.cancel()
        inform(external.tailscale(connect))
        // Tailscale applies the request asynchronously; re-read the VPN state so Home updates its action.
        viewModelScope.launch { delay(2_500); refreshDevice() }
    }

    // Background artwork.
    fun importWallpaper(uri: Uri) = artwork { mutableWallpaper.value = wallpaperStore.import(uri) }
    fun clearWallpaper() = artwork {
        withContext(Dispatchers.IO) { wallpaperStore.clear() }
        mutableWallpaper.value = null
    }
    // Theme store.
    /** Reads what is downloaded, then the catalog and previews from hserver. Offline, downloaded themes still show. */
    fun openThemeStore() {
        mutableThemeStore.value = mutableThemeStore.value.copy(loading = true, error = null)
        viewModelScope.launch {
            refreshInstalledThemes()
            val config = settings.value
            catching { themeDownloads.catalog(config.updateUrl, vault.updateToken()) }
                .onSuccess { catalog ->
                    mutableThemeStore.value = mutableThemeStore.value.copy(loading = false, catalog = catalog)
                    catalog.forEach { theme ->
                        if (theme.id in mutableThemePreviews.value) return@forEach
                        catching { themeDownloads.preview(config.updateUrl, vault.updateToken(), theme) }.getOrNull()?.let { image ->
                            mutableThemePreviews.value = mutableThemePreviews.value + (theme.id to image)
                        }
                    }
                }
                .onFailure { mutableThemeStore.value = mutableThemeStore.value.copy(loading = false,
                    error = com.pockethub.core.Failures.describe(it, "Couldn't reach the theme store on hserver")) }
        }
    }
    fun closeThemeStore() { mutableThemePreviews.value = emptyMap() }
    private suspend fun refreshInstalledThemes() {
        val installed = catching { themeDownloads.installed() }.getOrDefault(emptyMap())
        val bytes = catching { themeDownloads.installedBytes() }.getOrDefault(emptyMap())
        mutableThemeStore.value = mutableThemeStore.value.copy(installed = installed, installedBytes = bytes)
    }
    /**
     * Applies [theme]. A game theme only ever applies with its own picture: if it isn't downloaded (or hserver has a
     * newer one) it downloads first and applies once the picture is saved; with no picture and hserver out of reach
     * it is not applied at all.
     */
    fun chooseTheme(theme: ConsoleTheme) {
        when (val choice = mutableThemeStore.value.choose(theme, StoreThemes)) {
            is ThemeChoice.Apply -> preferences { it.copy(theme = choice.theme) }
            is ThemeChoice.Download -> downloadTheme(choice.entry, apply = true)
            ThemeChoice.Busy -> inform("Wait for the current download to finish")
            ThemeChoice.Checking -> inform("Checking hserver's theme store, try again in a moment")
            ThemeChoice.Unavailable -> inform("${theme.title} needs its picture from hserver's theme store, which can't be reached. Check Settings > Advanced > Home server.")
        }
    }
    fun downloadTheme(entry: StoreTheme, apply: Boolean = false) {
        if (mutableThemeStore.value.downloading != null) return
        mutableThemeStore.value = mutableThemeStore.value.copy(downloading = entry.id)
        viewModelScope.launch {
            val config = settings.value
            catching { themeDownloads.install(config.updateUrl, vault.updateToken(), entry) }
                .onSuccess { image ->
                    wallpaperMutex.withLock {
                        if (settings.value.theme.name == entry.id) { mutableThemeArt.value = image; themeArtFor = settings.value.theme }
                        else if (themeArtFor?.name == entry.id) themeArtFor = null
                    }
                    if (apply) entry.theme?.let { theme -> preferences { it.copy(theme = theme) } }
                    inform("${entry.name} downloaded")
                }
                .onFailure { notify(com.pockethub.core.Failures.describe(it, "Couldn't download ${entry.name}")) }
            mutableThemeStore.value = mutableThemeStore.value.copy(downloading = null)
            refreshInstalledThemes()
        }
    }
    /** Deletes a downloaded theme's picture to free space; the theme keeps working over its drawn backdrop. */
    fun removeTheme(theme: ConsoleTheme) = artwork {
        themeDownloads.remove(theme.name)
        // A game theme never runs without its picture, so deleting the applied one goes back to the default theme.
        if (settings.value.theme == theme) preferences { it.copy(theme = ConsoleTheme.MIDNIGHT) }
        if (settings.value.theme == theme) mutableThemeArt.value = null
        if (themeArtFor == theme) themeArtFor = null
        refreshInstalledThemes()
        inform("${theme.title} artwork deleted")
    }

    private suspend fun loadThemeArt(theme: ConsoleTheme) {
        if (themeArtFor == theme && mutableThemeArt.value != null) return
        // Pictures are locked to game themes: built-in themes never show one, and a game theme only shows the picture the
        // store downloaded for it (installed() also deletes any other, such as one picked by hand in 0.20-0.22). A game
        // theme left without its picture falls back to Midnight, as game themes never run without one.
        val own = theme in StoreThemes && theme.name in catching { themeDownloads.installed() }.getOrDefault(emptyMap())
        if (theme in StoreThemes && !own) preferences { it.copy(theme = ConsoleTheme.MIDNIGHT) }
        mutableThemeArt.value = if (own) wallpaperStore.loadTheme(theme.name) else null
        themeArtFor = theme
    }
    /** Artwork changes run one at a time, in order, so a clear always wins over an import started before it. */
    private fun artwork(block: suspend () -> Unit) {
        wallpaperOperations++; mutableWallpaperBusy.value = true
        viewModelScope.launch {
            try { catching { wallpaperMutex.withLock { block() } }.onFailure { notices.fail(it, "Could not change background") } }
            finally { wallpaperOperations--; mutableWallpaperBusy.value = wallpaperOperations > 0 }
        }
    }

    // Android apps.
    fun refreshApps(invalidate: Boolean = false) {
        if (invalidate) catalog.invalidate()
        if (catalogJob?.isActive == true) return
        catalogJob = viewModelScope.launch {
            catching { catalog.load() }.onSuccess { list ->
                if (list !== artLoadedFor) { artLoadedFor = list; catching { appArt.value = appArtStore.load(list.map { it.component }) } }
                mutableApps.value = list
            }.onFailure { notify("Could not load installed apps") }
        }
    }
    fun pin(component: String) = launchCatching("Could not change pinned apps") { repository.toggleFavorite(component, apps.value.map { it.component }) }
    fun moveFavorite(component: String, direction: Int) = launchCatching("Could not arrange pinned apps") {
        repository.moveFavorite(component, direction, apps.value.map { it.component }, hiddenApps.value)
    }
    fun resetFavoriteOrder() = launchCatching("Could not reset pinned order") { repository.resetFavoriteOrder() }
    fun chooseShelf(shelf: AppShelf) = launchCatching("Could not save app shelf") { repository.setLibraryShelf(shelf) }
    fun stepShelf(direction: Int) = launchCatching("Could not change app shelf") { repository.stepLibraryShelf(direction) }
    fun hideApp(component: String, hidden: Boolean = true) = launchCatching("Could not change hidden apps") { repository.setAppHidden(component, hidden) }
    fun restoreHiddenApps() = launchCatching("Could not restore hidden apps") { repository.restoreHiddenApps() }
    fun openApp(component: String) = action {
        wake.cancel(); catalog.launch(component)
        // Time in the app counts as a play session, so its screenshots can be grouped under it.
        plays.start(com.pockethub.launcher.data.PlayLog.appKey(component))
        // The launch succeeded; the recent-apps history is optional.
        viewModelScope.launch { catching { repository.recordLaunch(component) } }
    }
    /** Gives the app a name in PocketHub; blank goes back to Android's name. */
    fun renameApp(component: String, name: String) = launchCatching("Could not rename the app") {
        val original = mutableApps.value.firstOrNull { it.component == component }?.systemLabel ?: error("That app isn't installed")
        repository.renameApp(component, name, original)
        inform(if (name.isBlank() || name.trim() == original) "Back to \u201c$original\u201d" else "Renamed to \u201c${com.pockethub.launcher.platform.AppNames.clean(name)}\u201d")
    }
    /** Uses picture [uri] (a file) as the app's artwork in the library. */
    fun setAppArt(component: String, uri: Uri) = launchCatching("Could not use that picture") {
        val image = appArtStore.save(component, uri)
        appArt.value = appArt.value + (component to image)
        inform("Artwork updated")
    }
    /** Uses picture [id] from the handheld's pictures as the app's artwork. */
    fun setAppArt(component: String, id: Long) = setAppArt(component, media.uri(id))
    fun clearAppArt(component: String) = launchCatching("Could not remove the artwork") {
        appArtStore.clear(component)
        appArt.value = appArt.value - component
        inform("Using the app's own icon")
    }
    /** Android asks to confirm; the library updates when the app is gone. */
    fun uninstallApp(component: String) = action { wake.cancel(); catalog.uninstall(component) }

    // Pictures: the screenshot gallery and artwork choices.
    fun picturesAllowed(): Boolean = media.granted()
    /** Reads the screenshots and groups them; [romTitles] names emulated games by document id. */
    fun refreshGallery(romTitles: Map<String, String>) {
        if (!media.granted()) { mutableGallery.value = GalleryState(granted = false); return }
        mutableGallery.value = mutableGallery.value.copy(loading = true, granted = true, error = null)
        viewModelScope.launch {
            catching {
                val shots = media.screenshots()
                val names = pcLibrary.value.library?.games.orEmpty().associate { it.id to it.name }
                val labels = apps.value.associate { it.component to it.label }
                val groups = withContext(Dispatchers.Default) {
                    ScreenshotGrouping.group(shots, plays.sessions()) { key ->
                        val id = key.substringAfter(':')
                        when (key.substringBefore(':')) {
                            "pc" -> names[id]
                            "rom" -> romTitles[id.substringAfter(':')]
                            "app" -> labels[id]
                            else -> null
                        }
                    }
                }
                mutableGallery.value = GalleryState(granted = true, groups = groups)
            }.onFailure { mutableGallery.value = mutableGallery.value.copy(loading = false, error = com.pockethub.core.Failures.describe(it, "Couldn't read your screenshots")) }
        }
    }
    /** Every picture, newest first, for choosing artwork. */
    suspend fun pictures(): List<Screenshot> = runCatching { media.pictures() }.getOrDefault(emptyList())
    suspend fun thumbnail(id: Long, size: Int): ImageBitmap? = "$id:$size".let { key -> thumbnails.get(key) ?: media.thumbnail(id, size)?.also { thumbnails.put(key, it) } }
    suspend fun picture(id: Long, maxSide: Int): ImageBitmap? = media.picture(id, maxSide)
    /**
     * Deletes screenshots. When Android must confirm, [confirm] gets its request; after it is accepted, call
     * [refreshGallery] again.
     */
    fun deleteScreenshots(ids: List<Long>, confirm: (android.content.IntentSender) -> Unit, romTitles: Map<String, String>) = launchCatching("Could not delete the screenshot") {
        val request = media.delete(ids)
        if (request != null) confirm(request) else { inform(if (ids.size == 1) "Screenshot deleted" else "${ids.size} screenshots deleted"); refreshGallery(romTitles) }
    }

    // Storage.
    fun refreshStorage() {
        mutableStorage.value = mutableStorage.value.copy(loading = true, error = null)
        viewModelScope.launch {
            catching {
                val drives = withContext(Dispatchers.IO) { storageAccess.drives() }
                val folder = withContext(Dispatchers.IO) { storageAccess.apkFolder() }
                mutableStorage.value = mutableStorage.value.copy(drives = drives, apkFolder = folder)
                mutableStorage.value = StorageState(drives = drives, apkFolder = folder, apks = storageAccess.apks())
            }.onFailure { mutableStorage.value = mutableStorage.value.copy(loading = false, error = com.pockethub.core.Failures.describe(it, "Couldn't read storage")) }
        }
    }
    fun chooseApkFolder(tree: Uri) = launchCatching("Couldn't use that folder") {
        withContext(Dispatchers.IO) { storageAccess.chooseApkFolder(tree) }
        refreshStorage()
    }
    fun installApk(file: StoredFile) = action {
        wake.cancel()
        if (!storageAccess.install(file)) inform("Allow installs from PocketHub, then press Install again")
    }
    fun deleteApk(file: StoredFile) = launchCatching("Couldn't delete ${file.name}") {
        storageAccess.delete(file)
        mutableStorage.value = mutableStorage.value.copy(apks = mutableStorage.value.apks.filterNot { it.id == file.id })
        inform("Deleted ${file.name}")
        refreshStorage()
    }

    // Startup.
    /**
     * Once per launch: where PocketHub should open. Resume last game only counts on the first start after the
     * handheld boots (and never in demo mode); later starts open Home instead.
     */
    suspend fun startup(): StartupPage? {
        if (startupTaken) return null
        startupTaken = true
        val config = repository.settings.first()
        val firstSinceBoot = withContext(Dispatchers.IO) { startupGate.firstSinceBoot() }
        return when {
            config.startupPage != StartupPage.LAST_GAME -> config.startupPage
            firstSinceBoot && !config.demo -> StartupPage.LAST_GAME
            else -> StartupPage.HOME
        }
    }
    /** The play key of the PC or emulated game started last ("pc:…" or "rom:…"), if any. Android apps don't count. */
    fun lastGame(): String? = plays.lastPlayed { it.startsWith("pc:") || it.startsWith("rom:") }
    /** The PC game with [id] from the saved game list, waiting briefly for the list to load. */
    suspend fun pcGame(id: String): PcGame? = withTimeoutOrNull(4_000) { pcLibrary.first { it.library != null }.library }?.games?.firstOrNull { it.id == id }
    fun clearRecentApps() = launchCatching("Could not clear recent apps") { repository.clearRecentApps() }
    fun openAppInfo(component: String) = action { wake.cancel(); external.appInfo(component) }

    // The imported .art launcher.
    fun importGame(uri: Uri) {
        wake.cancel()
        launchCatching { mutableGame.value = external.importGame(uri); inform("Imported ${mutableGame.value?.title}") }
    }
    fun removeGame() { wake.cancel(); external.removeGame(); mutableGame.value = null }

    // Updates.
    fun checkUpdates() = updates.check()
    fun downloadUpdate() = updates.download()
    fun cancelUpdate() = updates.cancel()
    fun discardUpdate() = updates.discard()
    fun installUpdate() = updates.install()

    /** Runs [block] in the view model scope; a failure shows [failure], or the error's own words when that is null. */
    private fun launchCatching(failure: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            catching { block() }.onFailure { notify(failure ?: com.pockethub.core.Failures.describe(it, "Something went wrong")) }
        }
    }

    /** Pairs once if needed, then opens the built-in stream screen over the launch curtain. */
    private suspend fun openStream(profile: HubSettings, config: HubSettings, entry: ArtEntry, card: LaunchCard?, progress: (String) -> Unit): String {
        val app = getApplication<Application>()
        val target = BuiltInStream.Target(entry.appUuid, entry.appName ?: "Desktop")
        val preset = currentStream(config)
        BuiltInStream.applyQuality(app, config, preset, config.streamFlipButtons)
        // One-tap launch: PocketHub PC starts the game at the stream's size first; the stream then resumes it.
        val shownTitle = card?.title ?: entry.title
        var replace = false
        if (!target.appName.equals("Desktop", ignoreCase = true) && gameActions.startsFirst(config, target.appUuid)) BuiltInStream.streamSize(app, preset)?.let { size ->
            // Another game's unsaved progress is never dropped without asking; when Apollo can't say, the PC won't replace it.
            val running = catching { builtInStream.running(profile) }.getOrNull()
            if (running?.blocks(target.appUuid, target.appName) == true) questions.confirmReplace(running.name, shownTitle)
            replace = running != null
            if (gameActions.startFirst(profile, config, target.appUuid, shownTitle, size, replace, progress) != PcGameActions.Started.SKIPPED) builtInStream.dropWarm()
        }
        val intent = try { builtInStream.prepare(profile, target, replace, questions::showPairing, progress) }
            catch (busy: OtherGameRunning) {
                questions.confirmReplace(busy.name, shownTitle)
                builtInStream.prepare(profile, target, replace = true, questions::showPairing, progress)
            }
        // The PIN may have been entered in this handheld's browser: Android opens the stream only from PocketHub itself.
        if (!foreground.value) { progress("Ready. Come back to PocketHub to start."); foreground.first { it } }
        intent.putExtra(Game.EXTRA_ROUTE, (route.location.value ?: profile.location).name)
        val shown = card ?: LaunchCard(entry.title)
        StreamSkin.session = StreamSkin.Session(shown, config.theme, config.reducedMotion, config.navigationSounds, pcArtwork, config.uiSoundVolume,
            art = shown.art?.let { catching { pcArtwork.load(it, LAUNCH_ART_EDGE) }.getOrNull() },
            onScreen = if (shown.desktop) null else ({ gameActions.awaitOnScreen(profile, target.appUuid) }))
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), handoffAnimation(config.reducedMotion))
        return "Streaming ${if (shown.desktop) "your Desktop" else shown.title} · end the stream to come back here"
    }

    /** The stream fades in over the launch screen instead of sliding across Home. */
    private fun handoffAnimation(reduced: Boolean): Bundle? = if (reduced) null
        else ActivityOptions.makeCustomAnimation(getApplication<Application>(), android.R.anim.fade_in, android.R.anim.fade_out).toBundle()

    /** Sends finished streams' stats to hserver for later settings tuning. Quiet: unsent sessions wait for next time. */
    private fun sendStreamStats() {
        val config = settings.value
        if (config.demo || config.updateUrl.isBlank() || !network.value.online) return
        val pending = File(getApplication<Application>().filesDir, Game.SESSION_STATS_FILE)
        viewModelScope.launch { catching { StreamStatsUploader.upload(pending, config.updateUrl, vault.updateToken()) } }
    }
}
