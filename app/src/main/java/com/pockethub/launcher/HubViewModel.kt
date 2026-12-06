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
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.LiveEnvironment
import com.pockethub.launcher.data.SecretVault
import com.pockethub.launcher.data.SettingsRepository
import com.pockethub.launcher.data.UpSnapApi
import com.pockethub.launcher.data.UpSnapDevice
import com.pockethub.launcher.data.WakeBackend
import com.pockethub.launcher.platform.ApkRelease
import com.pockethub.launcher.platform.ApkUpdates
import com.pockethub.launcher.platform.AppCatalog
import com.pockethub.launcher.platform.ExternalApps
import com.pockethub.launcher.platform.InstalledApp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class UpdateState(val busy: Boolean = false, val message: String = "Check for a newer APK", val release: ApkRelease? = null, val apk: File? = null)
class HubViewModel(application: Application) : AndroidViewModel(application) {
    private val repository = SettingsRepository(application)
    val settings = repository.settings.stateIn(viewModelScope, SharingStarted.Eagerly, HubSettings())
    val favorites = repository.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptySet())
    val vault = SecretVault(application)
    val external = ExternalApps(application)
    private val catalog = AppCatalog(application)
    private val updater = ApkUpdates(application)
    val wake = WakeCoordinator(viewModelScope)
    private val mutableApps = MutableStateFlow<List<InstalledApp>>(emptyList())
    val apps = mutableApps.asStateFlow()
    private val mutableGame = MutableStateFlow<ArtEntry?>(external.importedGame())
    val game = mutableGame.asStateFlow()
    private val mutableMessage = MutableStateFlow<String?>(null)
    val message = mutableMessage.asStateFlow()
    private val mutableDevices = MutableStateFlow<List<UpSnapDevice>>(emptyList())
    val devices = mutableDevices.asStateFlow()
    private val mutableUpdate = MutableStateFlow(UpdateState())
    val update = mutableUpdate.asStateFlow()
    private val mutableSigningIn = MutableStateFlow(false)
    val signingIn = mutableSigningIn.asStateFlow()
    private var updateJob: Job? = null
    private var catalogJob: Job? = null
    private var lastPlay = true

    fun notify(message: String) { mutableMessage.value = message }
    fun dismissMessage() { mutableMessage.value = null }
    fun action(block: () -> Unit) { try { block() } catch (e: Exception) { notify(e.message ?: "Action failed") } }
    fun refreshApps() {
        if (catalogJob?.isActive == true) return
        catalogJob = viewModelScope.launch {
            try { mutableApps.value = catalog.load() }
            catch (e: Exception) { if (e is CancellationException) throw e; notify("Could not load installed apps") }
        }
    }
    fun pin(component: String) { viewModelScope.launch { repository.toggleFavorite(component) } }
    fun openApp(component: String) = action { wake.cancel(); catalog.launch(component) }
    fun importGame(uri: Uri) {
        wake.cancel()
        viewModelScope.launch {
            try { mutableGame.value = external.importGame(uri); notify("Imported ${mutableGame.value?.title}") }
            catch (e: Exception) { if (e is CancellationException) throw e; notify(e.message ?: "Import failed") }
        }
    }
    fun removeGame() { wake.cancel(); external.removeGame(); mutableGame.value = null }
    fun save(config: HubSettings, bridgeToken: String, updateToken: String, onSaved: () -> Unit) {
        viewModelScope.launch {
            try {
                config.validate()
                vault.put("bridge", bridgeToken.trim()); vault.put("updates", updateToken.trim())
                repository.save(config)
                wake.reset()
                onSaved()
                notify("Settings saved")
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
                vault.put("upsnap", token)
                // Bind credentials to their server so editing a URL never forwards an old JWT elsewhere.
                vault.put("upsnap-origin", baseUrl.trimEnd('/'))
                mutableDevices.value = devices
                notify("Signed in · ${devices.size} devices. Select Apollo, then save settings.")
            } catch (e: Exception) { if (e is CancellationException) throw e; notify(e.message ?: "UpSnap sign-in failed") }
            finally { mutableSigningIn.value = false }
        }
    }
    fun play(play: Boolean = true) {
        if (wake.state.value.busy) return
        val config = settings.value
        lastPlay = play
        if (config.demo) {
            wake.start(DemoEnvironment(config.scenario), WakeTiming(if (config.scenario == DemoScenario.TIMEOUT) 6_000 else 12_000, 1_000),
                if (play) ({ "Demo complete · would launch ${game.value?.title ?: "your PC game"}. No real request was sent." }) else null)
            return
        }
        action {
            config.validate()
            if (play) check(game.value != null) { "Import your real .art game export in Settings first" }
            val token = if (config.backend == WakeBackend.UPSNAP) {
                if (vault.get("upsnap-origin") == config.upsnapUrl.trimEnd('/')) vault.get("upsnap") else ""
            } else vault.get("bridge")
            val environment = LiveEnvironment(config, token, if (play) game.value?.hostUuid else null)
            wake.start(environment, WakeTiming(config.timeoutSeconds * 1_000L, config.pollSeconds * 1_000L),
                if (play) ({ external.launchGame() }) else null)
        }
    }
    fun retry() = play(lastPlay)
    fun tailscale(connect: Boolean) = action {
        check(!settings.value.demo) { "Demo mode: switch to live mode in Settings to control Tailscale" }
        wake.cancel()
        notify(external.tailscale(connect))
    }
    fun checkUpdates() {
        if (updateJob?.isActive == true) return
        val config = settings.value
        mutableUpdate.value = UpdateState(true, "Checking for updates…")
        updateJob = viewModelScope.launch {
            try {
                require(config.updateUrl.isNotBlank()) { "Configure the private update service URL and read token in Settings" }
                val release = updater.check(config.updateUrl, vault.get("updates"))
                mutableUpdate.value = UpdateState(message = if (release == null) "You're up to date" else "Version ${release.versionName} is available", release = release)
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableUpdate.value = UpdateState(message = e.message ?: "Update check failed")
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
    fun cancelUpdate() { updateJob?.cancel(); mutableUpdate.value = UpdateState(message = "Update cancelled") }
    fun installUpdate() = action {
        val file = update.value.apk ?: return@action
        if (!updater.install(file)) notify("Allow Pocket Hub to install updates, then return and press Install again")
    }
}
