package com.pockethub.launcher.platform

import java.text.Normalizer
import java.util.Locale

enum class GameFilter(val title: String) { ALL("All"), FAVORITES("Favorites"), DOWNLOADED("Downloaded") }
private val gameMarks = Regex("\\p{M}+")
private val gameSpaces = Regex("\\s+")
private fun gameSearchText(value: String): String = Normalizer.normalize(value, Normalizer.Form.NFD)
    .replace(gameMarks, "").lowercase(Locale.ROOT)

/** Preserve catalogue order; only normalise titles when an actual search is applied. */
fun browseGames(entries: List<GameEntry>, query: String, filter: GameFilter): List<GameEntry> {
    val words = gameSearchText(query.take(80)).trim().split(gameSpaces).filter { it.isNotBlank() }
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
