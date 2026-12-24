package com.pockethub.launcher.platform

import com.pockethub.launcher.data.ServerGame
import com.pockethub.launcher.data.ServerPlatform
import org.json.JSONObject
import kotlin.test.*

class ConsoleLibraryTest {
    @Test fun validatesConsolePathsCoresAndExtractedFiles() {
        assertEquals("ROMs/SNES/Test.sfc", ConsoleLibrary.relative("primary:ROMs", "primary:ROMs/SNES/Test.sfc", "snes"))
        listOf("primary:ROMs2/SNES/Test.sfc", "primary:ROMs/GBA/Test.sfc", "primary:ROMs/SNES/sub/Test.sfc", "primary:ROMs/SNES/Test.zip", "primary:ROMs/SNES/../Test.sfc").forEach {
            assertFails { ConsoleLibrary.relative("primary:ROMs", it, "snes") }
        }
        assertFails { ConsoleLibrary.slug("../snes") }
        assertFalse(ConsoleLibrary.validCore("../../core"))
        assertTrue(ConsoleLibrary.validCore("snes9x"))
        assertEquals("snes9x", ConsoleLibrary.core("snes"))
        assertEquals("gambatte", ConsoleLibrary.core("gbc"))
        assertEquals("", ConsoleLibrary.core("ps2"))
        assertEquals("ps2", ServerPlatform.parse(JSONObject().put("id", 6).put("slug", "ps2").put("name", "PlayStation 2"))!!.slug)
    }
    @Test fun sourceSelectionKeepsRemoteOnlyGamesOutOfLocalButShowsTheSavedCatalogueOffline() {
        val local = GbaGame("doc", "Local", "Local.gba", "/ROMs/GBA/Local.gba")
        val remote = ServerGame(2, 4, "Server", "Server.gba", 32, "a".repeat(40), "", "", "", "")
        val onDevice = GameEntry("local", "Local", local, null, false, false)
        val serverOnly = GameEntry("remote", "Server", null, remote, false, false)
        val both = GameEntry("download", "Download", local.copy(documentId = "download"), remote.copy(id = 3), true, false)
        val state = RommState(online = true, entries = listOf(onDevice, serverOnly, both))
        assertEquals(listOf(serverOnly, both), libraryEntries(state, false))
        assertEquals(listOf(onDevice, both), libraryEntries(state, true))
        // Offline the saved catalogue stays browsable; downloads are refused in the UI until RomM is back.
        assertEquals(listOf(serverOnly, both), libraryEntries(state.copy(online = false), false))
    }
    @Test fun oldGbaCacheStillLoadsWithDefaultPlatform() {
        val old = ServerGame(1, 2, "Test", "Test.gba", 32, "", "", "", "", "").json()
        listOf("platformSlug", "platformName", "screenshot", "year", "transferSupported").forEach { old.remove(it) }
        assertEquals("gba", ServerGame.cached(old).platformSlug)
        assertEquals("", ServerGame.cached(old).screenshot)
    }
    @Test fun discGamesMayUseAFolderOfTheirOwn() {
        assertEquals("ROMs/PSX/Game/Game.cue", ConsoleLibrary.relative("primary:ROMs", "primary:ROMs/PSX/Game/Game.cue", "psx"))
        listOf("primary:ROMs/PSX/Game/Game.bin", "primary:ROMs/PSX/Game/sub/Game.cue").forEach {
            assertFails { ConsoleLibrary.relative("primary:ROMs", it, "psx") }
        }
    }
    @Test fun aDiscSetOpensThePlaylistThenTheSheetAndNumbersLooseDiscs() {
        assertEquals(DiscSet("Game.cue"), DiscSet.of(listOf("Game (Track 1).bin", "Game (Track 2).bin", "Game.cue"), "Game"))
        assertEquals(DiscSet("All.m3u"), DiscSet.of(listOf("Game (Disc 1).chd", "Game (Disc 2).chd", "All.m3u"), "Game"))
        assertEquals(DiscSet("Game.m3u", listOf("Game (Disc 1).cue", "Game (Disc 2).cue", "Game (Disc 10).cue")),
            DiscSet.of(listOf("Game (Disc 10).cue", "Game (Disc 2).cue", "Game (Disc 1).cue", "Game (Disc 1).bin"), "Game"))
        assertNull(DiscSet.of(listOf("Game (Europe).chd", "Game (USA).chd"), "Game"), "versions aren't discs")
        assertNull(DiscSet.of(listOf("readme.txt", "track.bin"), "Game"))
    }
    @Test fun theOldestCoversMakeRoomForNewOnes() {
        val folder = java.nio.file.Files.createTempDirectory("covers").toFile()
        try {
            (1..5).forEach { n -> java.io.File(folder, "$n").apply { writeBytes(ByteArray(30)); setLastModified(n * 10_000L) } }
            val cache = CoverCache(limit = 120)
            assertNotNull(cache.use(java.io.File(folder, "1")))
            cache.trim(folder)
            assertEquals(setOf("1", "4", "5"), folder.list()!!.toSet(), "the cover just looked at stays")
            cache.trim(folder)
            assertEquals(3, folder.list()!!.size)
            assertNull(cache.use(java.io.File(folder, "2")))
        } finally { folder.deleteRecursively() }
    }
}
