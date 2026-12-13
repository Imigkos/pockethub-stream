package com.pockethub.launcher.controller

import com.pockethub.core.Failures
import com.pockethub.core.catching
import com.pockethub.launcher.UpdateState
import com.pockethub.launcher.data.AutoUpdateGate
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.autoUpdateSettings
import com.pockethub.launcher.platform.ApkRelease
import com.pockethub.launcher.platform.SavedUpdate
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.io.File

/** Where updates come from. [com.pockethub.launcher.platform.ApkUpdates] is the real one: GitHub releases. */
interface UpdateSource {
    /** A download verified in an earlier session and not installed yet, or null. */
    suspend fun restore(): SavedUpdate?
    /** The newest release, or null when this build is already the newest. */
    suspend fun latest(): ApkRelease?
    /** Downloads and verifies [release]; [progress] gets whole percents. */
    suspend fun download(release: ApkRelease, progress: (Int) -> Unit): File
    /** Deletes a downloaded update. */
    suspend fun discard()
    /** Opens Android's installer; false when PocketHub must first be allowed to install apps. */
    fun install(file: File): Boolean
    /** Keeps [release]'s notes so the new build can show them once after it starts. */
    fun rememberNotes(release: ApkRelease) {}
}

/**
 * Settings > Updates. One job at a time (check, download or discard); a verified download from an earlier session
 * is offered again on start, and survives a failed check. Automatic checks run when PocketHub comes to the front,
 * at most every 30 minutes, and only while the handheld has a network.
 */
class UpdateController(private val scope: CoroutineScope, private val source: UpdateSource, private val notices: UserNotices, clock: () -> Long) {
    private val mutable = MutableStateFlow(UpdateState())
    val state: StateFlow<UpdateState> = mutable.asStateFlow()
    private var job: Job? = null
    private val gate = AutoUpdateGate(clock)
    // A failed restore means there is nothing to offer, never a crash on the first check.
    private val restored = scope.async { catching { source.restore() }.getOrNull() }

    init {
        scope.launch {
            restored.await()?.let { saved ->
                if (job?.isActive != true) mutable.value = UpdateState(message = readyMessage(saved.release), release = saved.release, apk = saved.file)
            }
        }
    }

    /** Checks automatically whenever the opt-in, foreground or connectivity changes, within the gate's limits. */
    fun watch(settings: Flow<HubSettings>, foreground: Flow<Boolean>, online: Flow<Boolean>): Job = scope.launch {
        combine(settings.autoUpdateSettings(), foreground, online) { input, visible, connected -> Triple(input, visible, connected) }
            .collect { (input, visible, connected) ->
                // Offline checks are skipped without using up the gate, so reconnecting checks at once.
                if (connected && gate.shouldCheck(input, visible, job?.isActive == true)) check()
            }
    }

    fun check() {
        if (job?.isActive == true) return
        val previous = mutable.value
        mutable.value = previous.copy(busy = true, message = "Checking for updates…")
        job = scope.launch {
            val recovered = restored.await()
            val pending = if (previous.apk?.isFile == true) previous
                else recovered?.takeIf { it.file.isFile }?.let { UpdateState(release = it.release, apk = it.file) } ?: previous.copy(apk = null)
            catching { source.latest() }
                .onSuccess { release ->
                    val downloaded = pending.release?.takeIf { pending.apk?.isFile == true }
                    mutable.value = if (downloaded != null && (release == null || downloaded.versionCode >= release.versionCode))
                        pending.copy(busy = false, message = readyMessage(downloaded))
                    else UpdateState(message = if (release == null) "You're up to date" else "Version ${release.versionName} is available", release = release)
                }
                .onFailure { error ->
                    val text = Failures.describe(error, "Update check failed")
                    mutable.value = pending.copy(busy = false, message = if (pending.apk != null) text.trimEnd('.') + ". Downloaded update is still ready to install." else text)
                }
        }
    }

    fun download() {
        if (job?.isActive == true) return
        val release = mutable.value.release ?: return
        mutable.value = UpdateState(true, "Downloading…", release)
        job = scope.launch {
            catching { source.download(release) { percent -> mutable.value = UpdateState(true, "Downloading · $percent%", release) } }
                .onSuccess { file -> mutable.value = UpdateState(message = "APK verified · ready to install", release = release, apk = file) }
                .onFailure { error -> mutable.value = UpdateState(message = Failures.describe(error, "Download failed"), release = release) }
        }
    }

    fun cancel() {
        job?.cancel()
        mutable.value = mutable.value.copy(busy = false, message = "Update cancelled")
    }

    fun discard() {
        if (job?.isActive == true) return
        job = scope.launch {
            restored.await()
            catching { source.discard() }
                .onSuccess { mutable.value = mutable.value.copy(busy = false, apk = null, message = "Downloaded update removed") }
                .onFailure { error -> mutable.value = mutable.value.copy(busy = false, message = Failures.describe(error, "Couldn't remove the downloaded update")) }
        }
    }

    fun install() {
        val file = mutable.value.apk ?: return
        mutable.value.release?.let { release -> catching { source.rememberNotes(release) } }
        catching { source.install(file) }
            .onSuccess { opened -> if (!opened) notices.notify("Allow PocketHub to install updates, then return and press Install again") }
            .onFailure { error -> notices.fail(error, "Couldn't open the installer") }
    }

    private fun readyMessage(release: ApkRelease) = "Version ${release.versionName} is ready to install"
}
