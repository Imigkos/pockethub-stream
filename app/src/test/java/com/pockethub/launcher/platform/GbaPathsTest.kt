package com.pockethub.launcher.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GbaPathsTest {
    @Test fun spacesUnicodeAndMixedCaseExtensionsRemainValid() {
        assertEquals("ROMs/GBA/Pokémon test.GBA", GbaPaths.gameRelative("primary:ROMs/GBA", "primary:ROMs/GBA/Pokémon test.GBA"))
        assertEquals("My Game", GbaPaths.title("My_Game.gba"))
    }
    @Test fun rejectsDocumentIdsWithoutAKnownVolume() {
        listOf("home:ROMs/GBA", "msf:12", "1234-ABCD", "../x:ROMs", "/storage/emulated/0/ROMs/GBA", "raw:/ROMs/GBA").forEach {
            assertFailsWith<IllegalArgumentException> { GbaPaths.relative(it) }
        }
    }
    @Test fun rejectsStorageRootTraversalAndPrivateDirectories() {
        listOf("primary:", "primary:/", "primary:ROMs/../GBA", "primary:ROMs/./GBA", "primary:ROMs//GBA",
            "primary:Android/data/other.app", "primary:android/media", "primary:ROMs\\GBA", "primary:ROMs/GBA\n").forEach {
            assertFailsWith<IllegalArgumentException> { GbaPaths.relative(it) }
        }
    }
    @Test fun siblingPrefixesSubfoldersAndZipFilesAreNotLaunchable() {
        listOf("primary:ROMs/GBA2/test.gba", "primary:ROMs/GBA/sub/test.gba", "primary:ROMs/GBA/test.7z", "primary:ROMs/GBA/test.gba.7z").forEach {
            assertFailsWith<IllegalArgumentException> { GbaPaths.gameRelative("primary:ROMs/GBA", it) }
        }
    }
    @Test fun mainFolderMapsOnlyItsOwnConsoleSubfolder() {
        assertEquals("ROMs/GBA/Test.gba", GbaPaths.rootGameRelative("primary:ROMs", "primary:ROMs/GBA/Test.gba"))
        assertEquals("ROMs/gba/Test.gba", GbaPaths.rootGameRelative("primary:ROMs", "primary:ROMs/gba/Test.gba"))
        listOf("primary:ROMs2/GBA/Test.gba", "primary:ROMs/GBA2/Test.gba", "primary:ROMs/Test.gba", "primary:ROMs/GBA/nested/Test.gba").forEach {
            assertFailsWith<IllegalArgumentException> { GbaPaths.rootGameRelative("primary:ROMs", it) }
        }
        assertFailsWith<IllegalArgumentException> { GbaPaths.mainFolder("primary:ROMs/GBA") }
    }
    @Test fun recentGamesAreOrderedDeduplicatedAndLimitedToAvailableContent() {
        val first = GbaGame("a", "First", "First.gba", "/ROMs/GBA/First.gba")
        val second = GbaGame("b", "Second", "Second.gba", "/ROMs/GBA/Second.gba")
        assertEquals(listOf("b", "a"), GbaHistory.record(listOf("a", "b", "a"), "b"))
        assertEquals(listOf(second, first), GbaHistory.visible(listOf(first, second), listOf("gone", "b", "b", "a")))
        assertEquals(12, GbaHistory.record((0..20).map(Int::toString), "new").size)
    }
    @Test fun sdCardFoldersMapToTheirOwnMountAndNeverMixWithInternalStorage() {
        assertEquals("/storage/1234-ABCD/ROMs/GBA/Test.gba", GbaPaths.absolute("1234-ABCD:ROMs/GBA/Test.gba", "/storage/emulated/0"))
        assertEquals("/storage/emulated/0/ROMs/GBA/Test.gba", GbaPaths.absolute("primary:ROMs/GBA/Test.gba", "/storage/emulated/0"))
        assertEquals(listOf(true, false), listOf("1234-ABCD:ROMs", "primary:ROMs").map(GbaPaths::onCard))
        assertEquals("ROMs/GBA/Test.gba", GbaPaths.rootGameRelative("1234-ABCD:ROMs", "1234-ABCD:ROMs/GBA/Test.gba"))
        assertFailsWith<IllegalArgumentException> { GbaPaths.rootGameRelative("primary:ROMs", "1234-ABCD:ROMs/GBA/Test.gba") }
        assertFailsWith<IllegalArgumentException> { ConsoleLibrary.relative("1234-ABCD:ROMs", "primary:ROMs/SNES/Test.sfc", "snes") }
        assertFailsWith<IllegalArgumentException> { GbaPaths.mainFolder("1234-ABCD:") }
    }
}
