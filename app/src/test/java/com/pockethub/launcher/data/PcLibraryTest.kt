package com.pockethub.launcher.data

import java.io.File
import java.nio.file.Files
import kotlin.test.*

class PcLibraryTest {
    private val cover = byteArrayOf(0x89.toByte(), 0x50, 0x4e, 0x47, 1, 2, 3)
    private val coverHash = PcLibraryContract.sha256(cover)
    private val hades = "0F8FAD5B-D9CB-469F-A165-70867728950E"
    private fun folder(): File = Files.createTempDirectory("pc-library").toFile()

    @Test fun savesApolloListWithArtDesktopFirstThenByName() {
        val store = PcLibraryStore(folder())
        val library = store.save(listOf(ApolloApp(hades.lowercase(), "Hades", cover), ApolloApp(null, "Celeste"), ApolloApp("D1", "Desktop")))
        assertEquals(listOf("Desktop", "Celeste", "Hades"), library.games.map { it.name })
        assertTrue(library.games.first().desktop)
        assertEquals(2, library.count)
        val game = library.games.first { it.name == "Hades" }
        assertEquals(hades, game.apolloUuid)
        assertEquals(coverHash, game.cover)
        assertContentEquals(cover, store.image(coverHash)!!.readBytes())
        assertEquals(library, store.cached())
    }

    @Test fun keepsArtAndPlayTimesAcrossRefreshesAndDropsRemovedApps() {
        val store = PcLibraryStore(folder())
        store.save(listOf(ApolloApp(hades, "Hades", cover), ApolloApp("A2", "Celeste", cover + 9.toByte())))
        assertFalse(store.artNeeded(allArt = false)(hades.lowercase(), "Hades"))
        assertTrue(store.artNeeded(allArt = true)(hades, "Hades"))
        assertTrue(store.artNeeded(allArt = false)("NEW", "New game"))
        val played = store.played(store.cached()!!.games.first { it.name == "Hades" }, at = 1_000L)!!
        assertEquals("Hades", played.lastPlayed?.name)
        assertEquals("Hades", played.games.first().name)
        // Art that wasn't fetched again keeps the saved copy; the removed app's art is deleted.
        val next = store.save(listOf(ApolloApp(hades, "Hades")))
        assertEquals(coverHash, next.games.single().cover)
        assertEquals(1_000L, next.games.single().lastPlayed)
        assertNull(store.image(PcLibraryContract.sha256(cover + 9.toByte())))
    }

    @Test fun ignoresTheOldBridgeListFormat() {
        val dir = folder()
        File(dir, "apollo-library.json").writeText("""{"schema":1,"revision":"aaaa","games":[]}""")
        assertNull(PcLibraryStore(dir).cached())
    }
    @Test fun searchAndSortKeepDesktopFirstOnlyWithoutASearch() {
        val celeste = PcGame("c", "Céleste", null, null, lastPlayed = 1)
        val hades = PcGame("h", "Hades", null, null, lastPlayed = 2)
        val list = listOf(DesktopApp, hades, celeste)
        assertEquals(list, browsePcGames(list, "", PcSort.RECENT) { 0 })
        assertEquals(listOf(DesktopApp, celeste, hades), browsePcGames(list, " ", PcSort.NAME) { 0 })
        assertEquals(listOf(DesktopApp, celeste, hades), browsePcGames(list, "", PcSort.PLAYTIME) { if (it.id == "c") 60_000 else 0 })
        assertEquals(listOf(celeste), browsePcGames(list, "CELESTE", PcSort.RECENT) { 0 })
        assertEquals(listOf(DesktopApp), browsePcGames(list, "desk", PcSort.NAME) { 0 })
    }

    @Test fun playniteFactsAreKeptAndFilterTheList() {
        val rpg = PlayniteFacts(installed = true, playtime = 7_200_000, lastPlayed = 5_000, genres = listOf("RPG", "Action"), source = "Steam")
        val store = PcLibraryStore(folder())
        val saved = store.savePcApp(PcAppLibrary("r1", listOf(
            PcAppGame("H", "Hades", "H", null, null, false, rpg),
            PcAppGame("C", "Celeste", "C", null, null, false, PlayniteFacts(installed = false, genres = listOf("action"))),
            PcAppGame("M", "Added by hand", "M", null, null, false))), complete = true)
        assertEquals(saved, store.cached())
        assertEquals("Hades", saved.games.first().name)
        // Played at the desk isn't started from here: Home's last game stays this handheld's.
        assertNull(saved.lastPlayed)
        assertEquals(listOf("Action", "RPG"), pcGenres(saved.games))
        fun names(installed: Boolean = false, genre: String? = null) = browsePcGames(saved.games, "", PcSort.NAME, installed, genre) { 0 }.map { it.name }
        assertEquals(listOf("Added by hand", "Hades"), names(installed = true))
        assertEquals(listOf("Celeste", "Hades"), names(genre = "Action"))
        assertEquals(listOf("Hades"), names(installed = true, genre = "Action"))
        val hades = saved.games.first()
        assertEquals(7_200_000, hades.totalPlaytime(60_000))
        assertEquals(9_000_000, hades.totalPlaytime(9_000_000))
    }

    @Test fun aListSavedBeforePlayniteFactsIsFetchedAgain() {
        val dir = folder()
        File(dir, "apollo-library.json").writeText("""{"schema":2,"revision":"r1","games":[{"id":"H","name":"Hades"}]}""")
        val cached = PcLibraryStore(dir).cached()!!
        assertEquals("Hades", cached.games.single().name)
        assertNull(cached.revision)
    }
}
