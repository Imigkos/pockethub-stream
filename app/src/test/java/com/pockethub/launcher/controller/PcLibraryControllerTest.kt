@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.launcher.data.ApolloApp
import com.pockethub.launcher.data.PcAppGame
import com.pockethub.launcher.data.PcAppLibrary
import com.pockethub.launcher.data.PcAppPairing
import com.pockethub.launcher.data.PcLibraryContract
import com.pockethub.launcher.data.PcLibraryStore
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.PocketHubPcLink
import com.pockethub.launcher.data.PocketHubPcStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.net.ConnectException
import java.nio.file.Files
import kotlin.test.*

class PcLibraryControllerTest {
    private val hades = "0F8FAD5B-D9CB-469F-A165-70867728950E"
    private val apollo = listOf(ApolloApp("D1", "Desktop"), ApolloApp(hades, "Hades"), ApolloApp(null, "Celeste"))

    /** The PocketHub PC app's library side: a list with a revision, and box art by hash. */
    private class LibraryPcApp : PocketHubPcLink {
        var library: PcAppLibrary? = null
        val art = mutableMapOf<String, ByteArray>()
        val asked = mutableListOf<String?>()
        val covers = mutableListOf<String>()
        var failure: Exception? = null
        var coverFailure: Exception? = null
        /** When set, holds the next list request until it completes. */
        var gate: CompletableDeferred<Unit>? = null
        override suspend fun health() = true
        override suspend fun pair(code: String, deviceName: String) = PcAppPairing("t", "PC")
        override suspend fun status(token: String): PocketHubPcStatus = throw UnsupportedOperationException()
        override suspend fun sleep(token: String) = Unit
        override suspend fun cancelSleep(token: String) = false
        override suspend fun unpair(token: String) = Unit
        override suspend fun library(token: String, revision: String?): PcAppLibrary? {
            asked += revision
            gate?.await()
            failure?.let { throw it }
            val now = library!!
            return if (revision == now.revision) null else now
        }
        override suspend fun cover(token: String, sha256: String): ByteArray { covers += sha256; coverFailure?.let { throw it }; return art[sha256] ?: throw java.io.IOException("404") }
    }

    private class Fixture(scope: TestScope, val store: PcLibraryStore = PcLibraryStore(Files.createTempDirectory("pc-library").toFile()),
        val app: LibraryPcApp? = null) {
        val host = FakeHost()
        var unpaired = 0
        val controller = PcLibraryController(scope.backgroundScope, store, host, StandardTestDispatcher(scope.testScheduler)) {
            app?.let { PcAppSource(it, "token") { unpaired++ } }
        }
        val profile = liveSettings
    }

    private fun art(n: Int) = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, n.toByte())
    private fun pcAppLibrary(revision: String, vararg games: Pair<String, ByteArray?>) = PcAppLibrary(revision,
        listOf(PcAppGame("D1", "Desktop", "D1", null, PcLibraryContract.sha256(art(0)), true)) +
            games.map { (name, bytes) -> PcAppGame(name.uppercase(), name, name.uppercase(), null, bytes?.let { PcLibraryContract.sha256(it) }, false) })

    @Test fun thePcAppServesTheListWithoutApolloAndFetchesOnlyNewArt() = runTest {
        val app = LibraryPcApp()
        val fixture = Fixture(this, app = app)
        listOf(art(0), art(1), art(2)).forEach { app.art[PcLibraryContract.sha256(it)] = it }
        app.library = pcAppLibrary("r1", "Hades" to art(1), "Celeste" to null)
        runCurrent()

        // Apollo isn't answering, but the PC app is.
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        var state = fixture.controller.state.value
        assertNull(state.error)
        assertEquals("r1", state.library?.revision)
        assertEquals(listOf("Desktop", "Celeste", "Hades"), state.library?.games?.map { it.name })
        assertNotNull(fixture.controller.image(state.library!!.games.first { it.name == "Hades" }.cover))
        assertNull(state.library!!.games.first { it.desktop }.cover)
        assertEquals(listOf(PcLibraryContract.sha256(art(1))), app.covers)
        assertEquals(0, fixture.host.libraryReads)

        // Nothing changed: the saved revision is sent and nothing else is fetched.
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        assertEquals(listOf(null, "r1"), app.asked)
        assertEquals(1, app.covers.size)

        // A new game: only its art is fetched.
        app.library = pcAppLibrary("r2", "Hades" to art(1), "Celeste" to null, "Hollow Knight" to art(2))
        fixture.controller.changed("r2", fixture.profile, online = true); runCurrent()
        state = fixture.controller.state.value
        assertEquals("r2", state.library?.revision)
        assertEquals(listOf(PcLibraryContract.sha256(art(1)), PcLibraryContract.sha256(art(2))), app.covers)
        fixture.controller.changed("r2", fixture.profile, online = true); runCurrent()
        assertEquals(3, app.asked.size)
    }

    @Test fun missingArtLeavesTheRevisionUnsavedSoTheNextCheckTriesAgain() = runTest {
        val app = LibraryPcApp()
        val fixture = Fixture(this, app = app)
        app.library = pcAppLibrary("r1", "Hades" to art(1))
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        val state = fixture.controller.state.value
        assertNull(state.library?.revision)
        assertNull(state.library!!.games.first { it.name == "Hades" }.cover)
        app.art[PcLibraryContract.sha256(art(1))] = art(1)
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        assertEquals(listOf<String?>(null, null), app.asked)
        assertEquals("r1", fixture.controller.state.value.library?.revision)
        assertNotNull(fixture.controller.state.value.library!!.games.first { it.name == "Hades" }.cover)
    }

    @Test fun aPcThatStopsAnsweringIsNotAskedForEveryRemainingCover() = runTest {
        val app = LibraryPcApp()
        val fixture = Fixture(this, app = app)
        app.library = pcAppLibrary("r1", *(1..20).map { "Game $it" to art(it) }.toTypedArray())
        app.coverFailure = java.net.SocketTimeoutException("timeout")
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        assertEquals(2, app.covers.size)
        assertEquals(20, fixture.controller.state.value.library?.count)
        assertNull(fixture.controller.state.value.library?.revision)

        // Art the PC answers for but doesn't have holds up nothing else.
        app.covers.clear()
        app.coverFailure = java.io.IOException("PocketHub PC answered HTTP 404")
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        assertEquals(20, app.covers.size)
    }

    @Test fun newArtThatCouldNotBeFetchedKeepsTheOldArt() = runTest {
        val app = LibraryPcApp()
        val fixture = Fixture(this, app = app)
        app.art[PcLibraryContract.sha256(art(1))] = art(1)
        app.library = pcAppLibrary("r1", "Hades" to art(1))
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        app.library = pcAppLibrary("r2", "Hades" to art(2))
        fixture.controller.changed("r2", fixture.profile, online = true); runCurrent()
        val library = fixture.controller.state.value.library!!
        assertEquals(PcLibraryContract.sha256(art(1)), library.games.first { it.name == "Hades" }.cover)
        assertNotNull(fixture.controller.image(library.games.first { it.name == "Hades" }.cover))
        assertNull(library.revision)
        // Art that was taken away goes.
        app.library = pcAppLibrary("r3", "Hades" to null)
        fixture.controller.changed("r3", fixture.profile, online = true); runCurrent()
        assertNull(fixture.controller.state.value.library!!.games.first { it.name == "Hades" }.cover)
    }

    @Test fun aChangeAnnouncedDuringASyncIsReadAfterIt() = runTest {
        val app = LibraryPcApp()
        val fixture = Fixture(this, app = app)
        runCurrent()
        app.library = pcAppLibrary("r1", "Hades" to null)
        val gate = CompletableDeferred<Unit>()
        app.gate = gate
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        fixture.controller.changed("r1", fixture.profile, online = true)
        fixture.controller.changed("r2", fixture.profile, online = true); runCurrent()
        assertEquals(1, app.asked.size)
        app.gate = null
        gate.complete(Unit)
        // The first answer was read before the change.
        app.library = pcAppLibrary("r2", "Hades" to null, "Celeste" to null)
        runCurrent()
        assertEquals("r2", fixture.controller.state.value.library?.revision)
        assertFalse(fixture.controller.state.value.syncing)
        assertTrue(app.asked.size <= 2)
    }

    @Test fun aListThePcCannotReadKeepsTheSavedGames() = runTest {
        val app = LibraryPcApp()
        val fixture = Fixture(this, app = app)
        app.library = pcAppLibrary("r1", "Hades" to null)
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true, pcAppUp = true); runCurrent()
        app.failure = java.io.IOException("PocketHub PC can't find Apollo on your PC")
        fixture.controller.changed("r9", fixture.profile, online = true); runCurrent()
        assertEquals(1, fixture.controller.state.value.library?.count)
        assertEquals("r1", fixture.store.cached()?.revision)
    }

    @Test fun anOlderPcAppFallsBackToApolloAndAForgottenHandheldUnpairs() = runTest {
        val app = LibraryPcApp().apply { failure = java.io.IOException("Update PocketHub PC") }
        val fixture = Fixture(this, app = app)
        fixture.host.apps = apollo
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = true, pcAppUp = true); runCurrent()
        assertEquals(1, fixture.host.libraryReads)
        assertEquals(2, fixture.controller.state.value.library?.count)

        app.failure = PocketHubPc.Unpaired()
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = false, pcAppUp = true); runCurrent()
        assertEquals(1, fixture.unpaired)
        assertNotNull(fixture.controller.state.value.error)
        assertEquals(2, fixture.controller.state.value.library?.count)
    }

    @Test fun theSavedListShowsBeforeThePcIsAsked() = runTest {
        val store = PcLibraryStore(Files.createTempDirectory("pc-library").toFile()).apply { save(apollo) }
        val fixture = Fixture(this, store)
        runCurrent()
        assertEquals(listOf("Desktop", "Celeste", "Hades"), fixture.controller.state.value.library?.games?.map { it.name })
        assertEquals(0, fixture.host.libraryReads)
    }

    @Test fun refreshReadsApolloSavesTheListAndSkipsDesktopArt() = runTest {
        val fixture = Fixture(this)
        fixture.host.apps = apollo
        runCurrent()
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = false)
        assertTrue(fixture.controller.state.value.syncing)
        runCurrent()
        val state = fixture.controller.state.value
        assertFalse(state.syncing); assertNull(state.error)
        assertEquals(2, state.library?.count)
        assertEquals(listOf("Hades", "Celeste"), fixture.host.artFetched)
        assertNotNull(fixture.controller.image(state.library!!.games.first { it.name == "Hades" }.cover))
        assertEquals(state.library, fixture.store.cached())
    }

    @Test fun aQuietRefreshFetchesArtOnlyForNewGames() = runTest {
        val fixture = Fixture(this)
        fixture.host.apps = apollo
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = true); runCurrent()
        fixture.host.artFetched.clear()
        fixture.host.apps = apollo + ApolloApp("A3", "Hollow Knight")
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = true); runCurrent()
        assertEquals(listOf("Hollow Knight"), fixture.host.artFetched)
        fixture.host.artFetched.clear()
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = false); runCurrent()
        assertEquals(listOf("Hades", "Celeste", "Hollow Knight"), fixture.host.artFetched)
    }

    @Test fun anAsleepPcIsExplainedOnlyWhenAskedAndNeverContacted() = runTest {
        val fixture = Fixture(this)
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = true); runCurrent()
        assertNull(fixture.controller.state.value.error)
        fixture.controller.refresh(fixture.profile, ready = false, online = true, quiet = false); runCurrent()
        assertEquals("Your PC is asleep or out of reach. Wake it to refresh the list.", fixture.controller.state.value.error)
        fixture.controller.refresh(fixture.profile, ready = false, online = false, quiet = false); runCurrent()
        assertEquals(Offline.PC_LIST, fixture.controller.state.value.error)
        assertEquals(0, fixture.host.libraryReads)
    }

    @Test fun anUnpairedPcSaysHowToPair() = runTest {
        val fixture = Fixture(this)
        fixture.host.apps = null
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = false); runCurrent()
        assertEquals("PocketHub isn't paired with Apollo yet. Start Desktop once to pair, then your games appear here.", fixture.controller.state.value.error)
        assertFalse(fixture.controller.state.value.syncing)
    }

    @Test fun aFailedReadKeepsTheSavedListAndSaysWhatToCheck() = runTest {
        val store = PcLibraryStore(Files.createTempDirectory("pc-library").toFile()).apply { save(apollo) }
        val fixture = Fixture(this, store)
        runCurrent()
        fixture.host.failure = ConnectException("Failed to connect to /100.83.184.83:47984")
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = false); runCurrent()
        val state = fixture.controller.state.value
        assertEquals("Couldn't read your PC's game list: the server didn't answer. Check Wi-Fi or Tailscale, and that the server is running.", state.error)
        assertEquals(2, state.library?.count)
        assertFalse(state.syncing)
    }

    @Test fun oneReadAtATime() = runTest {
        val fixture = Fixture(this)
        fixture.host.gate = CompletableDeferred()
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = true); runCurrent()
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = false); runCurrent()
        assertEquals(1, fixture.host.libraryReads)
        fixture.host.gate!!.complete(Unit); runCurrent()
        assertFalse(fixture.controller.state.value.syncing)
    }

    @Test fun playingAGameMovesItToTheFront() = runTest {
        val fixture = Fixture(this)
        fixture.host.apps = apollo
        fixture.controller.refresh(fixture.profile, ready = true, online = true, quiet = false); runCurrent()
        val celeste = fixture.controller.state.value.library!!.games.first { it.name == "Celeste" }
        fixture.controller.played(celeste); runCurrent()
        val library = fixture.controller.state.value.library!!
        assertEquals("Celeste", library.lastPlayed?.name)
        assertEquals(listOf("Desktop", "Celeste", "Hades"), library.games.map { it.name })
    }
}
