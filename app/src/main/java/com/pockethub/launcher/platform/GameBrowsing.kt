package com.pockethub.launcher.platform

import java.text.Normalizer
import java.util.Locale

enum class GameFilter(val title: String) { ALL("All"), FAVORITES("Favorites"), DOWNLOADED("Downloaded") }

/** How a console's games are ordered. A cycles through them on the Sort control. */
enum class GameSort(val title: String) { NAME("A–Z"), PLAYED("Last played"), NEWEST("Newest") }

private val gameMarks = Regex("\\p{M}+")
private val gameSpaces = Regex("\\s+")
/** Lower case, accents removed: "Pokémon" finds "pokemon". */
internal fun gameSearchText(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(gameMarks, "").lowercase(Locale.ROOT)
/** The words of a search, normalised like [gameSearchText]; empty for a blank search. */
internal fun searchWords(query: String): List<String> = gameSearchText(query.take(80)).trim().split(gameSpaces).filter { it.isNotBlank() }

/** Preserve catalogue order; only normalise titles when an actual search is applied. */
fun browseGames(entries: List<GameEntry>, query: String, filter: GameFilter): List<GameEntry> {
    val words = searchWords(query)
    if (filter == GameFilter.ALL && words.isEmpty()) return entries
    return entries.filter { entry ->
        val available = when (filter) {
            GameFilter.ALL -> true
            GameFilter.FAVORITES -> entry.favorite
            GameFilter.DOWNLOADED -> entry.local != null
        }
        available && (words.isEmpty() || gameSearchText(entry.title + " " +
            (entry.remote?.fileName ?: entry.local?.fileName).orEmpty()).let { text -> words.all { it in text } })
    }
}

/**
 * Orders [entries] by [sort]. [NAME][GameSort.NAME] keeps the catalogue's order, which is already by title.
 * [lastPlayed] is when a game was last started from here, 0 for never; ties fall back to the catalogue order.
 */
fun sortGames(entries: List<GameEntry>, sort: GameSort, lastPlayed: (GameEntry) -> Long): List<GameEntry> = when (sort) {
    GameSort.NAME -> entries
    GameSort.PLAYED -> entries.sortedByDescending(lastPlayed)
    GameSort.NEWEST -> entries.sortedByDescending { entry -> entry.remote?.year?.take(4)?.toIntOrNull() ?: Int.MIN_VALUE }
}
