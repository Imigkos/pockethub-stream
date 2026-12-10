package com.pockethub.launcher

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pockethub.core.ArtEntry
import com.pockethub.core.DemoEnvironment
import com.pockethub.core.DemoScenario
import com.pockethub.core.WakeCoordinator
import com.pockethub.core.WakeTiming
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.PcStatusMonitor
import com.pockethub.core.ConnectionMode
import com.pockethub.core.WakeEnvironment
import com.pockethub.core.Probe
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.LiveEnvironment
import com.pockethub.launcher.data.LivePcStatus
import com.pockethub.launcher.data.LiveRouteResolver
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.SecretVault
import com.pockethub.launcher.data.SettingsRepository
import com.pockethub.launcher.data.UpSnapApi
import com.pockethub.launcher.data.StreamStatsUploader
import com.pockethub.launcher.data.UpSnapDevice
import com.pockethub.launcher.data.ConnectionDiagnostics
import com.pockethub.launcher.data.DiagnosticsState
import com.pockethub.launcher.data.WakeBackend
import com.pockethub.launcher.data.PcGame
import com.pockethub.launcher.data.PcLibrary
import com.pockethub.launcher.data.PcLibraryStore
import com.pockethub.launcher.data.AutoUpdateGate
import com.pockethub.launcher.data.autoUpdateSettings
import com.pockethub.launcher.data.pcStatusSettings
import com.pockethub.launcher.data.statusInput
import com.pockethub.launcher.platform.ApkRelease
import com.pockethub.launcher.platform.ApkUpdates
import com.pockethub.launcher.platform.AppCatalog
import com.pockethub.launcher.platform.AppShelf
import com.pockethub.launcher.platform.ExternalApps
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.DeviceControls
import com.pockethub.launcher.platform.DeviceState
import com.pockethub.launcher.platform.PublishingInfo
import com.pockethub.launcher.platform.WallpaperStore
import androidx.compose.ui.graphics.ImageBitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.async
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File
import android.app.ActivityOptions
import android.os.Bundle
import android.content.Intent
import com.pockethub.launcher.stream.BuiltInStream
import com.pockethub.launcher.stream.StreamSkin

data class Toast(val text: String, val id: Long)
private const val HANDOFF_MS = 450L
/** How long after the screen goes off mid-stream PocketHub still reopens the stream on return. */
private const val RESUME_WINDOW_MS = 15 * 60 * 1000L
/** What the full-screen launch screen shows while PocketHub hands a game to Artemis. */
data class LaunchCard(val title: String, val art: File? = null, val desktop: Boolean = false)
/** Playnite games synced through the bridge. [library] is the last good copy, kept while the PC sleeps. */
data class PcLibraryState(val library: PcLibrary? = null, val syncing: Boolean = false, val error: String? = null)
data class UpdateState(val busy: Boolean = false, val message: String = "Check for a newer APK", val release: ApkRelease? = null, val apk: File? = null)
class HubViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)
    val settings = repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, HubSettings())
    val favorites = repository.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val favoriteOrder = repository.favoriteOrder.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recentApps = repository.recentApps.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val hiddenApps = repository.hiddenApps.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val libraryShelf = repository.libraryShelf.stateIn(viewModelScope, SharingStarted.Eagerly, AppShelf.ALL)
    val vault = SecretVault(application)
    val external = ExternalApps(application)
    private val builtInStream = BuiltInStream(application)
    private val catalog = AppCatalog(application)
    private val updater = ApkUpdates(application)
    private val restoredUpdate = viewModelScope.async { updater.restore() }
    val deviceControls = DeviceControls(application)
    private val wallpaperStore = WallpaperStore(application)
    private val mutableWallpaper = MutableStateFlow<ImageBitmap?>(null)
    val wallpaper = mutableWallpaper.asStateFlow()
    private val wallpaperMutex = Mutex()
    private var wallpaperOperations = 0
    private val mutableWallpaperBusy = MutableStateFlow(false)
    val wallpaperBusy = mutableWallpaperBusy.asStateFlow()
    private val mutableDevice = MutableStateFlow(DeviceState())
    val device = mutableDevice.asStateFlow()
    private val mutableRoute = MutableStateFlow<PlayLocation?>(null)
    val resolvedLocation = mutableRoute.asStateFlow()
    val wake = WakeCoordinator(viewModelScope)
    private val mutableApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps = mutableApps.asStateFlow()
    private val mutableGame = MutableStateFlow<ArtEntry?>(external.importedGame())
    val game = mutableGame.asStateFlow()
    private val mutableMessage = MutableStateFlow<String?>(null)
    val message = mutableMessage.asStateFlow()
    private val mutableToast = MutableStateFlow<Toast?>(null)
    val toast = mutableToast.asStateFlow()
    private val mutableDevices = MutableStateFlow<List<UpSnapDevice>>(emptyList())
    val devices = mutableDevices.asStateFlow()
    private val mutableUpdate = MutableStateFlow(UpdateState())
    val update = mutableUpdate.asStateFlow()
    private val mutablePublishing = MutableStateFlow<PublishingInfo?>(null)
    val publishing = mutablePublishing.asStateFlow()
    private val mutableSigningIn = MutableStateFlow(false)
    private val mutableDiagnostics = MutableStateFlow(DiagnosticsState())
    val diagnostics = mutableDiagnostics.asStateFlow()
    private var diagnosticsJob: Job? = null
    private var diagnosticsGeneration = 0L
    val signingIn = mutableSigningIn.asStateFlow()
    private var updateJob: Job? = null
    private var catalogJob: Job? = null
    private var lastPlay = true
    private var lastTarget: ArtEntry? = null
    private var lastCard: LaunchCard? = null
    private val mutableLaunching = MutableStateFlow<LaunchCard?>(null)
    val launching = mutableLaunching.asStateFlow()
    /** Set once Artemis has taken the stream; the next return to PocketHub greets you back. */
    private var handedOff: LaunchCard? = null
    private val pcStore = PcLibraryStore(File(application.filesDir, "pc-library"))
    private val mutablePcLibrary = MutableStateFlow(PcLibraryState())
    val pcLibrary = mutablePcLibrary.asStateFlow()
    /** Decoded Playnite artwork, shared by the Home card and the game list. */
    // Playnite backgrounds are large (up to 1280 px); a bigger budget keeps the grid and game page from re-decoding.
    val pcArtwork = com.pockethub.launcher.platform.ArtworkMemory(20 * 1024 * 1024)
    private var pcLibraryJob: Job? = null
    private val autoUpdateGate = AutoUpdateGate({ android.os.SystemClock.elapsedRealtime() })
    private val updateAuthRevision = MutableStateFlow(0)
    private val foreground = MutableStateFlow(false)
    /** True while a screen that shows PC status is open; polling stops elsewhere. */
    private val statusShown = MutableStateFlow(true)
    fun showingStatus(shown: Boolean) { statusShown.value = shown }
    private val mutableInputs = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    /** Every controller press; drives idle-only hints. */
    val inputs = mutableInputs.asSharedFlow()
    fun onInput() { mutableInputs.tryEmit(Unit) }
    private val authRevision = MutableStateFlow(0)
    private val statusMonitor = PcStatusMonitor(viewModelScope)
    private var lastStatusInputs: Any? = null
    val pcStatus = statusMonitor.state
    private val mutableController = MutableSharedFlow<Int>(extraBufferCapacity = 8)
    val controllerEvents = mutableController.asSharedFlow()
    fun controllerShortcut(key: Int) { mutableController.tryEmit(key) }
    private val mutableSounds = MutableSharedFlow<com.pockethub.launcher.platform.UiSound>(extraBufferCapacity = 4)
    /** Press cues from the controller path; the UI plays them when navigation sounds are on. */
    val sounds = mutableSounds.asSharedFlow()
    fun sound(cue: com.pockethub.launcher.platform.UiSound) { mutableSounds.tryEmit(cue) }

    private val mutablePcRunning = MutableStateFlow<BuiltInStream.Running?>(null)
    /** The game Apollo is running on the PC, shown on Home with Resume and Quit. */
    val pcRunning = mutablePcRunning.asStateFlow()
    private var runningJob: Job? = null

    /** Asks the paired PC what it is running. Quiet: a failed check keeps the last answer. */
    fun refreshRunning() {
        val config = settings.value
        if (config.demo || config.streamWithArtemisApp || !pcStatus.value.streamReady) { if (!pcStatus.value.streamReady) mutablePcRunning.value = null; return }
        if (runningJob?.isActive == true) return
        val profile = config.activeProfile(mutableRoute.value ?: config.location)
        runningJob = viewModelScope.launch {
            try { mutablePcRunning.value = builtInStream.running(profile) }
            catch (e: Exception) { if (e is CancellationException) throw e }
        }
    }

    /** Streams the game already running on the PC. */
    fun resumeRunning() {
        val running = mutablePcRunning.value ?: return
        val host = game.value
        val desktop = running.name.equals("Desktop", ignoreCase = true)
        val pcGame = pcLibrary.value.library?.games.orEmpty().firstOrNull { running.appUuid != null && it.apolloUuid.equals(running.appUuid, ignoreCase = true) }
        val target = ArtEntry(host?.hostUuid, host?.hostName, running.appUuid, null, running.name)
        play(true, target, LaunchCard(pcGame?.name ?: running.name, if (desktop || pcGame == null) null else pcImage(pcGame.background) ?: pcImage(pcGame.cover), desktop))
    }

    enum class PcPowerAction(val upsnap: String, val label: String, val done: String) {
        SLEEP("sleep", "Sleep", "Putting your PC to sleep"),
        RESTART("reboot", "Restart", "Restarting your PC"),
        SHUT_DOWN("shutdown", "Shut down", "Shutting down your PC")
    }

    /** Sleeps, restarts or shuts down the PC through UpSnap, on the route Home is using. */
    fun pcPower(action: PcPowerAction) {
        val config = settings.value
        if (config.demo) { inform("Demo · would ${action.label.lowercase()} your PC. Nothing was sent."); return }
        val profile = config.activeProfile(mutableRoute.value ?: config.location)
        viewModelScope.launch {
            try {
                check(profile.backend == WakeBackend.UPSNAP) { "PC power uses UpSnap. Choose UpSnap as the wake method in Settings." }
                UpSnapApi(profile.upsnapUrl, vault.upSnapToken(profile.upsnapUrl), profile.requestSeconds).power(profile.deviceId, action.upsnap)
                mutablePcRunning.value = null
                builtInStream.dropWarm()
                inform("${action.done}. UpSnap reports any problem on its own page.")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                notify(e.message ?: "Couldn't ${action.label.lowercase()} your PC")
            }
        }
    }

    /** Closes the game running on the PC. */
    fun quitRunning() {
        val running = mutablePcRunning.value ?: return
        val config = settings.value
        val profile = config.activeProfile(mutableRoute.value ?: config.location)
        viewModelScope.launch {
            try {
                builtInStream.quitRunning(profile)
                mutablePcRunning.value = null
                inform("Closed ${running.name} on your PC")
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                notify(e.message ?: "Couldn't close ${running.name} on your PC")
            }
        }
    }

    init {
        viewModelScope.launch {
            // While Home can see a ready PC, check what it is running every 15 s.
            combine(pcStatus.map { it.streamReady }.distinctUntilChanged(), foreground, statusShown) { ready, visible, shown -> ready && visible && shown }
                .distinctUntilChanged()
                .collectLatest { watching ->
                    if (!pcStatus.value.streamReady) mutablePcRunning.value = null
                    // Instant start: each check also keeps Apollo's answers warm for Play. Dropped when Home can't see a ready PC.
                    if (!watching) builtInStream.dropWarm() else BuiltInStream.warmDecoders()
                    while (watching) { refreshRunning(); delay(15_000) }
                }
        }
        viewModelScope.launch {
            restoredUpdate.await()?.let { saved ->
                if (updateJob?.isActive != true) mutableUpdate.value = UpdateState(message = "Version ${saved.release.versionName} is ready to install", release = saved.release, apk = saved.file)
            }
        }
        artwork { mutableWallpaper.value = wallpaperStore.load() }
        viewModelScope.launch {
            val cached = withContext(Dispatchers.IO) { pcStore.cached() }
            if (mutablePcLibrary.value.library == null) mutablePcLibrary.value = mutablePcLibrary.value.copy(library = cached)
        }
        viewModelScope.launch {
            combine(settings.pcStatusSettings(), game.map { it?.hostUuid }.distinctUntilChanged(),
                combine(foreground, statusShown) { visible, shown -> visible && shown }, authRevision) { config, hostUuid, visible, _ ->
                Triple(config, hostUuid, visible)
            }.collect { (config, hostUuid, visible) ->
                // Returning to PocketHub re-checks without flashing "Checking"; only new connection inputs clear the status.
                val inputs = config.statusInput() to hostUuid
                val keep = inputs == lastStatusInputs
                lastStatusInputs = inputs
                if (!visible) statusMonitor.stop()
                else if (config.demo) { mutableRoute.value = null; statusMonitor.start(keepLast = keep) { PcStatus(PcPower.DEMO, detail = "Demo · no live PC checks") } }
                else {
                    if (!keep) mutableRoute.value = null
                    val resolver = LiveRouteResolver(config, vault::upSnapToken, hostUuid)
                    val sources = PlayLocation.entries.associateWith { target ->
                        val active = config.activeProfile(target)
                        LivePcStatus(active, vault.upSnapToken(active.upsnapUrl), hostUuid)
                    }
                    statusMonitor.start(keepLast = keep) {
                        val target = if (wake.state.value.busy) mutableRoute.value ?: resolver.resolve() else resolver.resolve()
                        if (!wake.state.value.busy || mutableRoute.value == null) mutableRoute.value = target
                        sources.getValue(mutableRoute.value ?: target).observe()
                    }
                }
            }
        }
        viewModelScope.launch {
            combine(settings.autoUpdateSettings(), foreground, updateAuthRevision) { input, visible, _ -> input to visible }
                .collect { (input, visible) ->
                    if (autoUpdateGate.shouldCheck(input, visible, updateJob?.isActive == true)) checkUpdates()
                }
        }
    }

    fun onForeground() {
        // The handheld slept mid-stream: go straight back into the game, which kept running on the PC.
        val resume = com.limelight.PocketHubResume.intent
        if (resume != null) {
            com.limelight.PocketHubResume.intent = null
            if (System.currentTimeMillis() - com.limelight.PocketHubResume.at < RESUME_WINDOW_MS && !settings.value.streamWithArtemisApp) {
                val app = getApplication<Application>()
                runCatching { app.startActivity(Intent(resume).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), handoffAnimation(settings.value.reducedMotion)) }
                    .onSuccess { handedOff = null }
            }
        }
        handedOff?.let { inform("Welcome back from ${if (it.desktop) "your Desktop" else it.title}") }
        handedOff = null
        wake.returnedToHub()
        foreground.value = true
        authRevision.value++
        refreshApps()
        refreshDevice()
        refreshPcLibrary(quiet = true)
        sendStreamStats()
        if (mutableWallpaper.value == null && wallpaperOperations == 0) artwork { mutableWallpaper.value = wallpaperStore.load() }
    }
    fun releaseArtwork() = artwork { if (!foreground.value) mutableWallpaper.value = null }
    fun onBackground() { foreground.value = false; statusMonitor.stop(); cancelConnectionCheck() }
    fun runConnectionCheck() {
        if (diagnosticsJob?.isActive == true || wake.state.value.busy) return
        val generation = ++diagnosticsGeneration
        val runner = ConnectionDiagnostics(settings.value, game.value?.hostUuid, vault::upSnapToken, vault.get("updates"))
        mutableDiagnostics.value = mutableDiagnostics.value.copy(busy = true, message = "")
        diagnosticsJob = viewModelScope.launch {
            try {
                val report = runner.run()
                if (generation == diagnosticsGeneration) mutableDiagnostics.value = DiagnosticsState(report = report)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                if (generation == diagnosticsGeneration) mutableDiagnostics.value = DiagnosticsState(message = "Connection check couldn't finish. Check the network and saved addresses.")
            } finally {
                if (generation == diagnosticsGeneration) mutableDiagnostics.value = mutableDiagnostics.value.copy(busy = false)
            }
        }
    }
    fun cancelConnectionCheck() {
        diagnosticsGeneration++; diagnosticsJob?.cancel()
        mutableDiagnostics.value = mutableDiagnostics.value.copy(busy = false)
    }
    fun preferences(change: (HubSettings) -> HubSettings) {
        // Appearance and device preferences apply at any time; only route changes wait for a running wake.
        if (wake.state.value.busy && change(settings.value).statusInput() != settings.value.statusInput()) {
            inform("Finish or cancel the wake to change connection settings"); return
        }
        launchCatching { repository.update(change) }
    }
    fun cycleConnectionMode(delta: Int) = preferences {
        it.copy(connectionMode = ConnectionMode.entries[Math.floorMod(it.connectionMode.ordinal + delta, ConnectionMode.entries.size)])
    }
    // Storage, network and settings reads stay off the main thread so focus animations never stall.
    fun refreshDevice() = launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.read() } }
    fun refreshDeviceLevels() = launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.readLevels(mutableDevice.value) } }
    fun adjustVolume(delta: Int) = launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.volume(delta); deviceControls.readLevels(mutableDevice.value) } }
    fun adjustBrightness(delta: Int) = launchCatching { mutableDevice.value = withContext(Dispatchers.IO) { deviceControls.brightness(delta); deviceControls.readLevels(mutableDevice.value) } }
    private fun artwork(block: suspend () -> Unit) {
        wallpaperOperations++; mutableWallpaperBusy.value = true
        viewModelScope.launch {
            try { wallpaperMutex.withLock { block() } }
            catch (e: Exception) { if (e is CancellationException) throw e; notify(e.message ?: "Could not change background") }
            finally { wallpaperOperations--; mutableWallpaperBusy.value = wallpaperOperations > 0 }
        }
    }
    fun importWallpaper(uri: Uri) = artwork { mutableWallpaper.value = wallpaperStore.import(uri) }
    fun clearWallpaper() = artwork {
        withContext(Dispatchers.IO) { wallpaperStore.clear() }
        mutableWallpaper.value = null
    }
    fun adjustArtworkDimming(delta: Int) = preferences {
        it.copy(artworkDimPercent = (it.artworkDimPercent + delta.coerceIn(-1, 1) * 5).coerceIn(20, 85))
    }

    fun notify(message: String) { mutableMessage.value = message }
    /** Runs [block] in the view model scope; a failure shows [failure] (or the error's own message when [failure] is null). */
    private fun launchCatching(failure: String? = null, block: suspend () -> Unit) {
        viewModelScope.launch {
            try { block() } catch (e: Exception) { if (e is CancellationException) throw e; notify(failure ?: e.message ?: "Something went wrong") }
        }
    }
    fun dismissMessage() { mutableMessage.value = null }
    /** Non-blocking confirmation; use [notify] for failures that need attention. */
    fun inform(text: String) { mutableToast.value = Toast(text, (mutableToast.value?.id ?: 0) + 1) }
    fun dismissToast(id: Long) { if (mutableToast.value?.id == id) mutableToast.value = null }
    fun action(block: () -> Unit) { try { block() } catch (e: Exception) { notify(e.message ?: "Action failed") } }
    fun refreshApps(invalidate: Boolean = false) {
        if (invalidate) catalog.invalidate()
        if (catalogJob?.isActive == true) return
        catalogJob = viewModelScope.launch {
            try { mutableApps.value = catalog.load() }
            catch (e: Exception) { if (e is CancellationException) throw e; notify("Could not load installed apps") }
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
        viewModelScope.launch {
            try { repository.recordLaunch(component) }
            catch (e: Exception) { if (e is CancellationException) throw e } // Launch succeeded; history is optional.
        }
    }
    fun clearRecentApps() = launchCatching("Could not clear recent apps") { repository.clearRecentApps() }
    fun openAppInfo(component: String) = action { wake.cancel(); external.appInfo(component) }
    fun importGame(uri: Uri) {
        wake.cancel()
        launchCatching { mutableGame.value = external.importGame(uri); inform("Imported ${mutableGame.value?.title}") }
    }
    fun removeGame() { wake.cancel(); external.removeGame(); mutableGame.value = null }
    fun save(config: HubSettings, bridgeToken: String, updateToken: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            try {
                config.validate()
                val sameUpdateSource = config.updateUrl == settings.value.updateUrl
                val updateTokenChanged = updateToken.trim() != vault.get("updates")
                vault.put("bridge", bridgeToken.trim()); vault.put("updates", updateToken.trim())
                repository.save(config)
                // A new URL has its own gate. For a replacement credential on the same
                // source, allow an immediate check without restarting PC monitoring.
                if (sameUpdateSource && updateTokenChanged) {
                    autoUpdateGate.invalidate()
                    if (config.checkUpdatesOnStart && !config.demo) updateAuthRevision.value++
                }
                wake.reset()
                onSaved()
                inform("Settings saved")
            } catch (e: Exception) { if (e is CancellationException) throw e; notify(e.message ?: "Could not save settings") }
        }
    }
    fun signIn(baseUrl: String, identity: String, password: String) {
        if (mutableSigningIn.value) return
        mutableSigningIn.value = true
        viewModelScope.launch {
            try {
                require(identity.isNotBlank() && password.isNotBlank()) { "Enter an UpSnap user email and password" }
                val token = UpSnapApi(baseUrl, "").login(identity, password)
                val devices = UpSnapApi(baseUrl, token).devices()
                // Keep separate tokens per origin; preserve the old installation's legacy token.
                vault.putUpSnapToken(baseUrl, token)
                authRevision.value++
                mutableDevices.value = devices
                inform("Signed in, ${devices.size} devices found. Select Apollo, then save settings.")
            } catch (e: Exception) { if (e is CancellationException) throw e; notify(e.message ?: "UpSnap sign-in failed") }
            finally { mutableSigningIn.value = false }
        }
    }
    fun play(play: Boolean = true, target: ArtEntry? = null, card: LaunchCard? = null) {
        if (wake.state.value.busy) return
        val config = settings.value
        lastPlay = play
        lastTarget = target
        lastCard = card
        mutableLaunching.value = if (play) card ?: LaunchCard(target?.title ?: game.value?.title ?: if (config.demo) "Demo game" else "your PC game") else null
        // Built-in streaming unless the hidden fallback hands games to the separate Artemis app.
        val builtIn = !config.streamWithArtemisApp
        // A short beat on LAUNCHING lets the launch screen fade in before the stream opens over it.
        val handoff = if (config.reducedMotion) 0L else HANDOFF_MS
        if (config.demo) {
            val demoLaunch: suspend ((String) -> Unit) -> String = { "Demo complete · would launch ${target?.title ?: game.value?.title ?: "your PC game"}. No real request was sent." }
            wake.start(DemoEnvironment(config.scenario), WakeTiming(if (config.scenario == DemoScenario.TIMEOUT) 6_000 else 12_000, 1_000, handoff),
                if (play) demoLaunch else null)
            return
        }
        action {
            config.validate()
            if (play) {
                check(target != null || game.value != null) { "Import your real .art game export in Settings first" }
                // Before any wake request: a PC woken for an Artemis that can't take the game helps no one.
                if (!builtIn) external.checkArtemisLauncher()
            }
            val resolver = LiveRouteResolver(config, vault::upSnapToken, game.value?.hostUuid)
            var streamProfile = config.activeProfile()
            val environment = object : WakeEnvironment {
                private var chosen: LiveEnvironment? = null
                override suspend fun probe(): Probe {
                    if (chosen == null) {
                        val target = resolver.resolve()
                        mutableRoute.value = target
                        val active = config.activeProfile(target)
                        streamProfile = active
                        val token = if (active.backend == WakeBackend.UPSNAP) vault.upSnapToken(active.upsnapUrl) else vault.get("bridge")
                        chosen = LiveEnvironment(active, token, game.value?.hostUuid)
                    }
                    return chosen!!.probe()
                }
                override suspend fun wake() { checkNotNull(chosen) { "No connection route was selected" }.wake() }
            }
            val card = mutableLaunching.value
            val launch: suspend ((String) -> Unit) -> String = { progress ->
                (if (builtIn) streamBuiltIn(streamProfile, config, target ?: checkNotNull(game.value) { "Import your .art export in Settings first" }, card, progress)
                else external.launchGame(target, handoffAnimation(config.reducedMotion))).also { handedOff = card }
            }
            wake.start(environment, WakeTiming(config.timeoutSeconds * 1_000L, config.pollSeconds * 1_000L, handoff), if (play) launch else null)
        }
    }
    fun retry() = play(lastPlay, lastTarget, lastCard)
    /** Pairs once if needed, then opens the built-in stream screen over the launch curtain. */
    private suspend fun streamBuiltIn(profile: HubSettings, config: HubSettings, entry: ArtEntry, card: LaunchCard?, progress: (String) -> Unit): String {
        val app = getApplication<Application>()
        BuiltInStream.applyQuality(app, config)
        val intent = builtInStream.prepare(profile, BuiltInStream.Target(entry.appUuid, entry.appName ?: "Desktop"), progress)
        intent.putExtra(com.limelight.Game.EXTRA_ROUTE, (mutableRoute.value ?: profile.location).name)
        val shown = card ?: LaunchCard(entry.title)
        StreamSkin.session = StreamSkin.Session(shown, config.theme, config.reducedMotion, config.navigationSounds, pcArtwork)
        app.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), handoffAnimation(config.reducedMotion))
        return "Streaming ${if (shown.desktop) "your Desktop" else shown.title} · end the stream to come back here"
    }
    /** Artemis fades in over the launch screen instead of sliding across Home. */
    private fun handoffAnimation(reduced: Boolean): Bundle? = if (reduced) null
        else ActivityOptions.makeCustomAnimation(getApplication<Application>(), android.R.anim.fade_in, android.R.anim.fade_out).toBundle()

    /** Sends finished streams' stats to hserver for later settings tuning. Quiet: unsent sessions wait for next time. */
    private fun sendStreamStats() {
        val config = settings.value
        if (config.demo || config.updateUrl.isBlank()) return
        viewModelScope.launch {
            try { StreamStatsUploader.upload(getApplication(), config.updateUrl, vault.get("updates")) }
            catch (e: Exception) { if (e is CancellationException) throw e }
        }
    }
    fun pcImage(hash: String?): File? = pcStore.image(hash)
    /** Fetches the Playnite list from the bridge if it changed. [quiet] skips the request when nothing is set up yet. */
    fun refreshPcLibrary(quiet: Boolean = false) {
        if (pcLibraryJob?.isActive == true) return
        val config = settings.value
        if (config.demo) return
        if (config.updateUrl.isBlank()) {
            if (!quiet) mutablePcLibrary.value = mutablePcLibrary.value.copy(error = "Set the update service address and read token in Settings > Advanced first.")
            return
        }
        mutablePcLibrary.value = mutablePcLibrary.value.copy(syncing = true)
        pcLibraryJob = viewModelScope.launch {
            try {
                val library = pcStore.sync(config.updateUrl, vault.get("updates"))
                mutablePcLibrary.value = PcLibraryState(library, error = if (library == null) "No games synced yet. Set up the Playnite add-on on your PC (see docs/PLAYNITE.md)." else null)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutablePcLibrary.value = mutablePcLibrary.value.copy(syncing = false, error = e.message ?: "Couldn't refresh your PC games")
            }
        }
    }
    /** Wakes the PC if needed and starts this one game through Apollo. */
    fun playPcGame(pcGame: PcGame) {
        val config = settings.value
        if (!config.demo && !pcGame.playable) { notify("${pcGame.name} isn't in Apollo yet. Add it with ApolloSync in Playnite on your PC, then sync again."); return }
        val host = game.value
        // Built-in streaming finds the game on the PC by Apollo's app UUID, or by name for Desktop.
        if (!config.demo && !config.streamWithArtemisApp) {
            val target = ArtEntry(host?.hostUuid, host?.hostName, if (pcGame.desktop) null else pcGame.apolloUuid, null, if (pcGame.desktop) "Desktop" else pcGame.name)
            play(true, target, LaunchCard(pcGame.name, if (pcGame.desktop) null else pcImage(pcGame.background) ?: pcImage(pcGame.cover), pcGame.desktop))
            return
        }
        if (!config.demo && host == null) { notify("Import your Apollo .art export in Settings > Advanced first. PocketHub uses it to find your PC in Artemis."); return }
        // Apollo's Desktop app is matched by name, which Artemis's .art format allows without an app UUID.
        val target = runCatching { if (pcGame.desktop) host?.let { ArtEntry.parse(ArtEntry(it.hostUuid, it.hostName, null, null, "Desktop").toArt()) }
            else host?.forApp(pcGame.apolloUuid ?: pcGame.id, pcGame.name) }.getOrNull()
            ?: if (config.demo) ArtEntry(null, "Demo PC", null, null, pcGame.name) else { notify("Couldn't prepare ${pcGame.name} for Artemis"); return }
        play(true, target, LaunchCard(pcGame.name, if (pcGame.desktop) null else pcImage(pcGame.background) ?: pcImage(pcGame.cover), pcGame.desktop))
    }
    fun tailscale(connect: Boolean) = action {
        check(!settings.value.demo) { "Demo mode: switch to live mode in Settings to control Tailscale" }
        wake.cancel()
        inform(external.tailscale(connect))
        // Tailscale applies the request asynchronously; re-read the VPN state so Home updates its action.
        viewModelScope.launch { delay(2_500); refreshDevice() }
    }
    fun checkUpdates() {
        if (updateJob?.isActive == true) return
        val config = settings.value
        val previous = update.value
        mutableUpdate.value = previous.copy(busy = true, message = "Checking for updates…")
        updateJob = viewModelScope.launch {
            val recovered = restoredUpdate.await()
            val pending = if (previous.apk?.isFile == true) previous else recovered?.takeIf { it.file.isFile }?.let {
                UpdateState(release = it.release, apk = it.file)
            } ?: previous.copy(apk = null)
            try {
                // PocketHub Stream updates from its public GitHub releases; no server or token is needed.
                val release = updater.checkGitHub()
                mutablePublishing.value = null
                mutableUpdate.value = if (pending.apk?.isFile == true && (release == null || pending.release!!.versionCode >= release.versionCode))
                    pending.copy(busy = false, message = "Version ${pending.release!!.versionName} is ready to install")
                else UpdateState(message = if (release == null) "You're up to date" else "Version ${release.versionName} is available", release = release)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableUpdate.value = pending.copy(busy = false, message = (e.message ?: "Update check failed") + if (pending.apk != null) ". Downloaded update is still ready to install." else "")
            }
        }
    }
    fun downloadUpdate() {
        if (updateJob?.isActive == true) return
        val release = update.value.release ?: return
        mutableUpdate.value = UpdateState(true, "Downloading…", release)
        updateJob = viewModelScope.launch {
            try {
                val file = updater.download(release, vault.get("updates")) { percent -> mutableUpdate.value = UpdateState(true, "Downloading · $percent%", release) }
                mutableUpdate.value = UpdateState(message = "APK verified · ready to install", release = release, apk = file)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableUpdate.value = UpdateState(message = e.message ?: "Download failed", release = release)
            }
        }
    }
    fun cancelUpdate() { updateJob?.cancel(); mutableUpdate.value = update.value.copy(busy = false, message = "Update cancelled") }
    fun discardUpdate() {
        if (updateJob?.isActive == true) return
        updateJob = viewModelScope.launch {
            restoredUpdate.await()
            updater.discard()
            mutableUpdate.value = update.value.copy(busy = false, apk = null, message = "Downloaded update removed")
        }
    }
    fun installUpdate() = action {
        val file = update.value.apk ?: return@action
        if (!updater.install(file)) notify("Allow PocketHub to install updates, then return and press Install again")
    }
}
