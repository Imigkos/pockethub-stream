package com.pockethub.launcher.controller

import com.pockethub.core.Failures
import com.pockethub.core.catching
import com.pockethub.launcher.PcLibraryState
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcGame
import com.pockethub.launcher.data.PcLibraryStore
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * PC Games: Apollo's app list and box art, read from the PC and kept on the handheld so the games show while the PC
 * sleeps or the handheld is offline. File work runs on [io].
 */
class PcLibraryController(
    private val scope: CoroutineScope,
    private val store: PcLibraryStore,
    private val host: PcHost,
    private val io: CoroutineDispatcher,
) {
    private val mutable = MutableStateFlow(PcLibraryState())
    val state: StateFlow<PcLibraryState> = mutable.asStateFlow()
    private var job: Job? = null

    init {
        scope.launch {
            val cached = catching { withContext(io) { store.cached() } }.getOrNull()
            if (mutable.value.library == null) mutable.value = mutable.value.copy(library = cached)
        }
    }

    /** A box-art file saved on the handheld, by its hash. */
    fun image(hash: String?): File? = store.image(hash)

    /**
     * Reads the game list and box art from Apollo on the PC at [profile]. [quiet] fetches art only for new apps and
     * says nothing when the PC can't be asked; a manual refresh fetches all art again and explains why it couldn't.
     */
    fun refresh(profile: HubSettings, ready: Boolean, online: Boolean, quiet: Boolean) {
        if (job?.isActive == true) return
        if (!ready) {
            if (!quiet) mutable.value = mutable.value.copy(error = if (online) ASLEEP else Offline.PC_LIST)
            return
        }
        mutable.value = mutable.value.copy(syncing = true)
        job = scope.launch {
            catching {
                val needsArt = withContext(io) { store.artNeeded(allArt = !quiet) }
                // Desktop has no box art: it streams the whole Windows desktop.
                host.library(profile) { uuid, name -> !name.equals("Desktop", ignoreCase = true) && needsArt(uuid, name) }
                    ?.let { apps -> withContext(io) { store.save(apps) } }
            }.onSuccess { library ->
                mutable.value = if (library == null) mutable.value.copy(syncing = false, error = NOT_PAIRED) else PcLibraryState(library)
            }.onFailure { error ->
                mutable.value = mutable.value.copy(syncing = false, error = Failures.describe(error, "Couldn't read your PC's game list"))
            }
        }
    }

    /** Remembers that [game] was started now, so Home can offer it again. A failed save only loses that order. */
    fun played(game: PcGame) {
        scope.launch {
            catching { withContext(io) { store.played(game) } }.getOrNull()?.let { mutable.value = mutable.value.copy(library = it) }
        }
    }

    private companion object {
        const val ASLEEP = "Your PC is asleep or out of reach. Wake it to refresh the list."
        const val NOT_PAIRED = "PocketHub isn't paired with Apollo yet. Start Desktop once to pair, then your games appear here."
    }
}
