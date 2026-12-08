package com.pockethub.launcher.platform

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class GbaPathsTest {
    @Test fun spacesUnicodeAndMixedCaseExtensionsRemainValid() {
        assertEquals("ROMs/GBA/Pokémon test.GBA", GbaPaths.gameRelative("primary:ROMs/GBA", "primary:ROMs/GBA/Pokémon test.GBA"))
        assertEquals("My Game", GbaPaths.title("My_Game.gba"))
    }
    @Test fun rejectsSdCardsAndDocumentIdsWithoutAPrimaryVolume() {
        listOf("1234-ABCD:ROMs/GBA", "/storage/emulated/0/ROMs/GBA", "raw:/ROMs/GBA").forEach {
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
        listOf("primary:ROMs/GBA2/test.gba", "primary:ROMs/GBA/sub/test.gba", "primary:ROMs/GBA/test.zip", "primary:ROMs/GBA/test.gba.zip").forEach {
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
}
