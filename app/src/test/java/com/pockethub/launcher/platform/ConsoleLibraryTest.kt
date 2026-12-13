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
}
