package com.pockethub.launcher.platform

import com.pockethub.launcher.data.ServerGame
import org.junit.Test
import kotlin.test.*

class GameBrowsingTest {
    private val remote = ServerGame(1, 2, "Pokémon Emerald", "Emerald (USA).zip", 32, "a".repeat(40), "", "", "", "")
    private val emerald = GameEntry("emerald", remote.title, null, remote, false, true)
    private val local = GameEntry("local", "Super Adventure", GbaGame("doc", "Super Adventure", "Super.sfc", "/ROMs/SNES/Super.sfc", 32, "snes"), null, false, false)
    private val installed = emerald.copy(key = "installed", local = GbaGame("gba", remote.title, remote.fileName, "/ROMs/GBA/Emerald.zip"), favorite = false)
    private val games = listOf(emerald, local, installed)
    @Test fun searchHandlesAccentsCaseWhitespaceAndFileVariants() {
        assertEquals(listOf(emerald, installed), browseGames(games, " POKEMON  usa ", GameFilter.ALL))
        assertEquals(listOf(local), browseGames(games, "super.sfc", GameFilter.ALL))
        assertTrue(browseGames(games, "emerald super", GameFilter.ALL).isEmpty())
    }
    @Test fun filtersCombineWithSearchWithoutExposingServerOnlyGamesAsDownloaded() {
        assertEquals(listOf(emerald), browseGames(games, "", GameFilter.FAVORITES))
        assertEquals(listOf(local, installed), browseGames(games, "", GameFilter.DOWNLOADED))
        assertEquals(listOf(installed), browseGames(games, "emerald", GameFilter.DOWNLOADED))
        assertTrue(browseGames(games, "super", GameFilter.FAVORITES).isEmpty())
    }
    @Test fun clearingSearchKeepsCatalogueOrderAndAvoidsCopyingTheUnfilteredList() {
        assertSame(games, browseGames(games, "  ", GameFilter.ALL))
        assertEquals(games.filter { it.local != null }, browseGames(games, "", GameFilter.DOWNLOADED))
    }
    @Test fun sortsByLastPlayedAndYearKeepingCatalogueOrderForTies() {
        val old = emerald.copy(key = "old", remote = remote.copy(year = "2001"))
        val new = emerald.copy(key = "new", remote = remote.copy(year = "2004-09-01"))
        val list = listOf(local, old, new)
        assertSame(list, sortGames(list, GameSort.NAME) { 0 })
        assertEquals(listOf(new, old, local), sortGames(list, GameSort.NEWEST) { 0 })
        assertEquals(listOf(new, local, old), sortGames(list, GameSort.PLAYED) { if (it.key == "new") 5 else 0 })
    }
}
