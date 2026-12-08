package com.pockethub.launcher

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.pockethub.launcher.platform.GbaGame
import com.pockethub.launcher.platform.GbaLibrary
import com.pockethub.launcher.platform.GbaLibraryState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class GbaViewModel(application: Application) : AndroidViewModel(application) {
    private val library = GbaLibrary(application)
    private val mutableState = MutableStateFlow(GbaLibraryState())
    val state = mutableState.asStateFlow()

    private fun operation(block: suspend () -> Unit) {
        if (mutableState.value.busy) return
        mutableState.value = mutableState.value.copy(busy = true, error = null)
        viewModelScope.launch {
            try { block() }
            catch (e: Exception) {
                if (e is CancellationException) throw e
                mutableState.value = mutableState.value.copy(error = when (e) {
                    is SecurityException -> "Folder access was lost. Choose your main ROM folder again and allow access to prepare console folders. RetroArch needs its own file access too."
                    else -> e.message ?: "Emulation action could not finish. Open Library setup and check the main folder and mGBA core."
                })
            } finally { mutableState.value = mutableState.value.copy(busy = false) }
        }
    }
    fun refresh() = operation {
        // Hide stale entries on permission loss rather than presenting them as playable.
        mutableState.value = mutableState.value.copy(games = emptyList(), recent = emptyList())
        mutableState.value = library.read().copy(busy = true)
    }
    fun chooseFolder(uri: Uri) = operation { mutableState.value = library.chooseFolder(uri).copy(busy = true) }
    fun chooseEmulator(packageName: String) { library.chooseEmulator(packageName); mutableState.value = mutableState.value.copy(emulatorPackage = packageName) }
    fun play(game: GbaGame) = operation {
        val emulator = mutableState.value.emulatorPackage ?: error("Install RetroArch and download the mGBA core. Open Library setup for the steps.")
        library.checkGame(game)
        library.launch(game, emulator)
        library.recordLaunch(game)
        mutableState.value = mutableState.value.copy(recent = listOf(game) + mutableState.value.recent.filterNot { it.documentId == game.documentId }.take(11))
    }
    fun openEmulator() = operation {
        library.openEmulator(mutableState.value.emulatorPackage ?: error("Install RetroArch first. Use the official download link in GBA setup."))
    }
    fun clearRecent() { library.clearRecent(); mutableState.value = mutableState.value.copy(recent = emptyList()) }
}
