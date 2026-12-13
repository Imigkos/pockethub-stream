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
}
