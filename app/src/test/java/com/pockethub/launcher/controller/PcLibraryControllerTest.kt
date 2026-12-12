@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.launcher.data.ApolloApp
import com.pockethub.launcher.data.PcLibraryStore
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

    private class Fixture(scope: TestScope, val store: PcLibraryStore = PcLibraryStore(Files.createTempDirectory("pc-library").toFile())) {
        val host = FakeHost()
        val controller = PcLibraryController(scope.backgroundScope, store, host, StandardTestDispatcher(scope.testScheduler))
        val profile = liveSettings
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
