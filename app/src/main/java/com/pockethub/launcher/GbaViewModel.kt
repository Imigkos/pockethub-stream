package com.pockethub.launcher

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pockethub.launcher.platform.GbaGame
import com.pockethub.launcher.platform.GbaLibrary
import com.pockethub.launcher.platform.GbaLibraryState
import com.pockethub.launcher.platform.GameEntry
import com.pockethub.launcher.platform.RommStore
import com.pockethub.launcher.platform.RommState
import com.pockethub.launcher.platform.RomTransfer
import com.pockethub.launcher.data.ServerGame
import com.pockethub.launcher.data.ServerPlatform
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.Job
import java.io.File

class GbaViewModel(application: Application) : AndroidViewModel(application) {
    val artworkMemory = com.pockethub.launcher.platform.ArtworkMemory()
    private val library = GbaLibrary(application)
    private val store = RommStore(application, library)
    private val plays = com.pockethub.launcher.platform.PlayStats.get(application)
    /** Playtime and last played per game, from this handheld. */
    val playRecords = plays.records
    private val mutableServer = MutableStateFlow(RommState())
    val server = mutableServer.asStateFlow()
    private val mutableTransfer = MutableStateFlow(RomTransfer())
    val transfer = mutableTransfer.asStateFlow()
    private var operationJob: Job? = null
    private val mutableState = MutableStateFlow(GbaLibraryState())
    val state = mutableState.asStateFlow()
    private var connectionJob: Job? = null
    private var libraryVisible = false
    private var lastLocalRead = 0L
    val localView = MutableStateFlow(false)
    fun localView(value: Boolean) { localView.value = value }
    fun core(platform: String): String = library.core(platform)
    fun configuration(): String = mutableState.value.emulatorPackage?.let(library::configuration).orEmpty()
    fun chooseConfiguration(path: String?) = operation {
        library.chooseConfiguration(mutableState.value.emulatorPackage ?: error("Install and select RetroArch first."), path)
        apply(library.read(), mutableServer.value)
    }
    fun chooseCore(platform: String, value: String) = operation { library.chooseCore(platform, value); apply(library.read(), mutableServer.value) }

    private fun operation(block: suspend () -> Unit) {
        if (mutableState.value.busy) return
        connectionJob?.cancel()
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        operationJob = viewModelScope.launch {
            try { block() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableState.value = mutableState.value.copy(error = when (e) {
                    is SecurityException -> "Folder access was lost. Choose your main ROM folder again and allow access to prepare console folders. RetroArch needs its own file access too."
                    else -> e.message ?: "Open Settings > Emulation and check the main folder and selected core."
                })
            } finally { mutableState.value = mutableState.value.copy(busy = false) }
        }
    }
    private suspend fun apply(snapshot: GbaLibraryState, server: RommState? = null) {
        lastLocalRead = android.os.SystemClock.elapsedRealtime()
        val merged = store.merge(snapshot.games, server ?: store.cached())
        mutableServer.value = merged
        val names = merged.entries.mapNotNull { entry -> entry.local?.let { it.documentId to entry.title } }.toMap()
        mutableState.value = snapshot.copy(busy = true, games = snapshot.games.map { it.copy(title = names[it.documentId] ?: it.title) }, recent = snapshot.recent.map { it.copy(title = names[it.documentId] ?: it.title) })
    }
    fun refresh() = operation {
        try { apply(library.read(), mutableServer.value.takeIf { it.address.isNotBlank() && it.address == store.address }) }
        catch (e: Exception) {
            if (e is CancellationException) throw e
            // Permission failure must hide stale playable entries; successful scans keep focus.
            mutableState.value = mutableState.value.copy(games = emptyList(), recent = emptyList())
            mutableServer.value = mutableServer.value.copy(entries = mutableServer.value.entries.map { it.copy(local = null, owned = false) })
            throw e
        }
    }
    /**
     * Home's Continue tile only needs the recent games. Read them once, quietly: no busy flag, no server state,
     * and no scan timestamp, so the first visit to Emulation still runs its full refresh. Any real operation wins.
     */
    fun warm() {
        if (lastLocalRead != 0L || mutableState.value.busy || mutableState.value.recent.isNotEmpty()) return
        viewModelScope.launch {
            try {
                val recent = library.read().recent
                if (mutableState.value.busy || lastLocalRead != 0L) return@launch
                mutableState.value = mutableState.value.copy(recent = recent)
            } catch (e: Exception) { if (e is CancellationException) throw e } // Emulation reports folder problems itself.
        }
    }
    /** Checks RomM once from anywhere (Settings opens this), unless it is already known to be online. */
    fun checkNow() {
        if (mutableServer.value.online || store.address.isBlank()) return
        viewModelScope.launch {
            // Settings can open before Emulation ever loaded the saved catalogue.
            if (mutableServer.value.address.isBlank()) runCatching { store.cached() }.getOrNull()?.let { saved ->
                if (mutableServer.value.address.isBlank()) mutableServer.value = saved
            }
            checkConnection(anywhere = true)
        }
    }
    fun enterLibrary() { libraryVisible = true; refreshLibrary(false) }
    fun refreshLibrary(force: Boolean = true) {
        if (mutableState.value.busy) return
        if (!force && lastLocalRead > 0 && android.os.SystemClock.elapsedRealtime() - lastLocalRead < 60_000) {
            checkConnection()
            return
        }
        refresh()
        val scan = operationJob
        viewModelScope.launch {
            scan?.join()
            if (operationJob === scan) checkConnection(refreshCatalog = force)
        }
    }
    fun chooseFolder(uri: Uri) = operation { apply(library.chooseFolder(uri)) }
    fun chooseEmulator(packageName: String) { library.chooseEmulator(packageName); mutableState.value = mutableState.value.copy(emulatorPackage = packageName) }
    fun play(game: GbaGame) = operation {
        mutableServer.value.entries.firstOrNull { it.local?.documentId == game.documentId }?.let { store.verify(it) }
        launch(game)
    }
    /** Settings > Device > Storage: deletes a ROM file and reads the library again. */
    fun delete(game: GbaGame, done: (failure: String?) -> Unit) {
        viewModelScope.launch {
            val failure = com.pockethub.core.catching { library.delete(game) }.exceptionOrNull()?.let { e ->
                if (e is SecurityException) "Folder access was lost. Choose your main ROM folder again in Settings > Emulation." else e.message ?: "Couldn't delete ${game.fileName}"
            }
            if (failure == null) mutableState.value = mutableState.value.copy(games = mutableState.value.games.filterNot { it.documentId == game.documentId },
                recent = mutableState.value.recent.filterNot { it.documentId == game.documentId })
            done(failure)
            if (failure == null) refresh()
        }
    }
    /** Resume last game at startup: plays the ROM with [documentId] if it is still on the handheld. */
    fun resume(documentId: String) = operation {
        val snapshot = library.read()
        apply(snapshot, mutableServer.value)
        val game = snapshot.games.firstOrNull { it.documentId == documentId } ?: error("Your last game isn't on this handheld any more.")
        launch(game)
    }
    private suspend fun launch(game: GbaGame) {
        val emulator = mutableState.value.emulatorPackage ?: error("Install RetroArch and the selected console core in Settings > Emulation.")
        library.checkGame(game)
        library.launch(game, emulator)
        library.recordLaunch(game)
        plays.start(com.pockethub.launcher.data.PlayLog.romKey(game.platformSlug, game.documentId))
        mutableState.value = mutableState.value.copy(recent = listOf(game) + mutableState.value.recent.filterNot { it.documentId == game.documentId }.take(11))
    }
    fun openEmulator() = operation {
        library.openEmulator(mutableState.value.emulatorPackage ?: error("Install RetroArch first. Use the download link in Settings > Emulation."))
    }
    fun clearRecent() { library.clearRecent(); mutableState.value = mutableState.value.copy(recent = emptyList()) }
    fun connect(address: String, credential: String) = operation { val remote = store.connect(address, credential); apply(library.read(), remote) }
    fun syncServer() = operation {
        try { val remote = store.sync(); apply(library.read(), remote) }
        catch (e: Exception) { mutableServer.value = mutableServer.value.copy(online = false, note = "Server unavailable / cached catalogue"); throw e }
    }
    /** A lightweight authenticated probe runs only while Emulation is resumed. */
    fun checkConnection(refreshCatalog: Boolean = false, anywhere: Boolean = false) {
        if ((!libraryVisible && !anywhere) || connectionJob?.isActive == true || mutableState.value.busy || store.address.isBlank()) return
        connectionJob = viewModelScope.launch {
            val platforms = try { probeWithRetry() } catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableServer.value = mutableServer.value.copy(online = false, note = "Offline")
                if (operationJob?.isActive != true) mutableState.value = mutableState.value.copy(busy = false)
                return@launch
            }
            // RomM answered: it is online now, even while the catalogue below is still syncing.
            mutableServer.value = mutableServer.value.copy(online = true, note = if (mutableServer.value.note == "Offline") "Connected" else mutableServer.value.note)
            try {
                if (mutableState.value.busy) return@launch
                if (refreshCatalog || mutableServer.value.lastSync == 0L ||
                    System.currentTimeMillis() - mutableServer.value.lastSync > FULL_SYNC_MS || platforms != mutableServer.value.platforms) {
                    mutableServer.value = mutableServer.value.copy(note = "Connected · syncing catalogue…")
                    val remote = store.sync()
                    // The folder was just scanned when the library opened: merge with that instead of scanning again.
                    if (!mutableState.value.busy) apply(if (lastLocalRead > 0) mutableState.value else library.read(), remote)
                    else mutableServer.value = mutableServer.value.copy(note = remote.note)
                }
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                // The server answered the probe, so only the catalogue is stale: keep it online with the saved copy.
                mutableServer.value = mutableServer.value.copy(online = true, note = "Connected · catalogue sync failed, showing the saved copy")
            } finally { if (operationJob?.isActive != true) mutableState.value = mutableState.value.copy(busy = false) }
        }
    }
    /**
     * Right after the handheld wakes or PocketHub returns, Wi-Fi or Tailscale may still be reconnecting, so one
     * failed probe doesn't mean RomM is down: try three times over about five seconds before showing Offline.
     */
    private suspend fun probeWithRetry(): List<ServerPlatform> {
        var last: Exception? = null
        for (wait in listOf(0L, 1_500L, 3_000L)) {
            if (wait > 0) delay(wait)
            try { return store.probe() }
            catch (e: Exception) { if (e is CancellationException) throw e; last = e }
        }
        throw last ?: IllegalStateException("RomM didn't answer")
    }
    // A network coming up (Wi-Fi after sleep, Tailscale connecting) re-checks RomM at once while Emulation is open.
    private val networkWatch = object : android.net.ConnectivityManager.NetworkCallback() {
        override fun onAvailable(network: android.net.Network) {
            viewModelScope.launch { delay(500); if (mutableServer.value.online.not()) checkConnection() }
        }
    }
    private val connectivity = application.getSystemService(android.net.ConnectivityManager::class.java)
    init { runCatching { connectivity?.registerDefaultNetworkCallback(networkWatch) } }
    override fun onCleared() {
        runCatching { connectivity?.unregisterNetworkCallback(networkWatch) }
        super.onCleared()
    }
    fun stopConnectionChecks() { libraryVisible = false; connectionJob?.cancel() }
    fun disconnectServer() = operation { store.disconnect(); apply(library.read()) }
    fun favorite(entry: GameEntry) = operation { store.favorite(entry); apply(library.read(), mutableServer.value) }
    fun download(entry: GameEntry, playAfter: Boolean) = operation {
        val game = entry.remote ?: error("This game is already a local ROM.")
        check(mutableState.value.folder != null && !mutableState.value.legacyFolder) { "Choose the main ROM folder before downloading." }
        mutableTransfer.value = RomTransfer(entry.key, total = game.size, phase = "Downloading")
        try {
            var lastPercent = -1L
            val installed = store.download(game) { bytes, phase ->
                val percent = bytes * 100 / game.size.coerceAtLeast(1)
                if (percent != lastPercent || phase != mutableTransfer.value.phase) {
                    lastPercent = percent; mutableTransfer.value = RomTransfer(entry.key, bytes, game.size, phase)
                }
            }
            apply(library.read(), mutableServer.value)
            if (playAfter) launch(installed.copy(title = game.title))
        } catch (e: CancellationException) {
            mutableState.value = mutableState.value.copy(error = "Download cancelled. You can retry from the game details.")
            throw e
        } finally { mutableTransfer.value = RomTransfer() }
    }
    fun cancelDownload() { if (mutableTransfer.value.phase == "Downloading") { operationJob?.cancel(); store.cancelDownload() } }
    fun remove(entry: GameEntry) = operation { store.remove(entry); apply(library.read(), mutableServer.value) }
    suspend fun cover(game: ServerGame, screenshot: Boolean = false): File? = try { store.cover(game, mutableServer.value.online, screenshot) } catch (e: Exception) { if (e is CancellationException) throw e; null }
    private companion object {
        /**
         * RomM's platform list carries each console's game count and last update, so a changed catalogue shows up in
         * the quick probe. Without a change the full game list is read again only this often, or on Refresh.
         */
        const val FULL_SYNC_MS = 6 * 60 * 60 * 1000L
    }
}
