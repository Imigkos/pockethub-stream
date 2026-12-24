package com.pockethub.launcher.controller

import com.pockethub.core.Failures
import com.pockethub.core.catching
import com.pockethub.launcher.PcLibraryState
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcGame
import com.pockethub.launcher.data.PcLibrary
import com.pockethub.launcher.data.PcLibraryStore
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.PocketHubPcLink
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/** The paired PocketHub PC app on the route in use, with this handheld's token. */
class PcAppSource(val link: PocketHubPcLink, val token: String, val onUnpaired: () -> Unit = {})

/**
 * PC Games: the PC's game list and box art, kept on the handheld so the games show while the PC sleeps or the
 * handheld is offline. When paired with the PocketHub PC app the list comes from it (no Apollo pairing needed, and only
 * new box art is fetched); otherwise from Apollo's app list through the stream client. File work runs on [io].
 */
class PcLibraryController(
    private val scope: CoroutineScope,
    private val store: PcLibraryStore,
    private val host: PcHost,
    private val io: CoroutineDispatcher,
    /** The PocketHub PC app for a route's settings, or null when not paired. */
    private val pcApp: (HubSettings) -> PcAppSource? = { null },
) {
    private val mutable = MutableStateFlow(PcLibraryState())
    val state: StateFlow<PcLibraryState> = mutable.asStateFlow()
    private var job: Job? = null
    /** A change the PC announced while a sync was running, which that sync may have been too early for. */
    private var announced: Pair<String, HubSettings>? = null

    init {
        scope.launch {
            val cached = catching { withContext(io) { store.cached() } }.getOrNull()
            if (mutable.value.library == null) mutable.value = mutable.value.copy(library = cached)
        }
    }

    /** A box-art file saved on the handheld, by its hash. */
    fun image(hash: String?): File? = store.image(hash)

    /**
     * Reads the game list and box art from the PC at [profile] (the PocketHub PC app when [pcAppUp] or Apollo [ready], else
     * Apollo). [quiet] fetches art only for new apps and
     * says nothing when the PC can't be asked; a manual refresh fetches all art again and explains why it couldn't.
     */
    fun refresh(profile: HubSettings, ready: Boolean, online: Boolean, quiet: Boolean, pcAppUp: Boolean = false) {
        if (job?.isActive == true) return
        val app = pcApp(profile)?.takeIf { pcAppUp || ready }
        if (!ready && app == null) {
            if (!quiet) mutable.value = mutable.value.copy(error = if (online) ASLEEP else Offline.PC_LIST)
            return
        }
        mutable.value = mutable.value.copy(syncing = true)
        job = scope.launch {
            sync(app, profile, ready, quiet)
            while (true) {
                val (revision, at) = announced ?: break
                announced = null
                if (revision == mutable.value.library?.revision) continue
                val again = pcApp(at) ?: break
                mutable.value = mutable.value.copy(syncing = true)
                sync(again, at, ready = false, quiet = true)
            }
        }
    }

    private suspend fun sync(app: PcAppSource?, profile: HubSettings, ready: Boolean, quiet: Boolean) {
        catching {
            if (app == null) fromApollo(profile, quiet)
            else try { fromPcApp(app, quiet) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (unpaired: PocketHubPc.Unpaired) { app.onUnpaired(); if (ready) fromApollo(profile, quiet) else throw unpaired }
            // An older PC app, or one that stopped answering: Apollo's list still works while Apollo answers.
            catch (error: Exception) { if (ready) fromApollo(profile, quiet) else throw error }
        }.onSuccess { library ->
            mutable.value = if (library == null) mutable.value.copy(syncing = false, error = NOT_PAIRED) else PcLibraryState(library)
        }.onFailure { error ->
            mutable.value = mutable.value.copy(syncing = false, error = Failures.describe(error, "Couldn't read your PC's game list"))
        }
    }

    /**
     * The PC app said its library is now at [revision]: fetches it when the saved copy is older. Quiet, like the check
     * Home makes on its own.
     */
    fun changed(revision: String?, profile: HubSettings, online: Boolean) {
        if (revision == null || revision == mutable.value.library?.revision) return
        if (job?.isActive == true) { announced = revision to profile; return }
        refresh(profile, ready = false, online = online, quiet = true, pcAppUp = true)
    }

    private suspend fun fromApollo(profile: HubSettings, quiet: Boolean): PcLibrary? {
        val needsArt = withContext(io) { store.artNeeded(allArt = !quiet) }
        // Desktop has no box art: it streams the whole Windows desktop.
        return host.library(profile) { uuid, name -> !name.equals("Desktop", ignoreCase = true) && needsArt(uuid, name) }
            ?.let { apps -> withContext(io) { store.save(apps) } }
    }

    /**
     * Reads the list from the PocketHub PC app. Box art is named by its hash, so only images not saved yet are fetched.
     * A quiet check sends the saved revision and keeps the saved copy when the PC says nothing changed.
     */
    private suspend fun fromPcApp(app: PcAppSource, quiet: Boolean): PcLibrary {
        val saved = mutable.value.library
        val fresh = app.link.library(app.token, saved?.revision?.takeIf { quiet })
            ?: return saved ?: throw java.io.IOException("Your PC sent no game list")
        var complete = true
        var silent = 0
        for (hash in fresh.games.filter { !it.desktop }.mapNotNull { it.cover }.distinct()) {
            if (withContext(io) { store.image(hash) } != null) continue
            try {
                val bytes = app.link.cover(app.token, hash)
                silent = 0
                withContext(io) { store.saveImage(hash, bytes) }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (unpaired: PocketHubPc.Unpaired) { throw unpaired }
            catch (error: Exception) {
                complete = false
                // The PC went away: every image left would wait for its own timeout. The next check fetches the rest.
                silent = if (PocketHubPc.lineDown(error)) silent + 1 else 0
                if (silent >= MAX_SILENT) break
            }
        }
        return withContext(io) { store.savePcApp(fresh, complete) }
    }

    /** Remembers that [game] was started now, so Home can offer it again. A failed save only loses that order. */
    fun played(game: PcGame) {
        scope.launch {
            catching { withContext(io) { store.played(game) } }.getOrNull()?.let { mutable.value = mutable.value.copy(library = it) }
        }
    }

    private companion object {
        const val MAX_SILENT = 2
        const val ASLEEP = "Your PC is asleep or out of reach. Wake it to refresh the list."
        const val NOT_PAIRED = "PocketHub isn't paired with Apollo yet. Start Desktop once to pair, then your games appear here."
    }
}
