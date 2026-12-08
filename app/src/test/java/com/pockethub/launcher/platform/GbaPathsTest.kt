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
}
