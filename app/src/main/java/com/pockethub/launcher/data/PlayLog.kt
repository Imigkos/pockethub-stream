package com.pockethub.launcher.data

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject

/** When a game was last started from this handheld and how long it has been played from here, in milliseconds. */
data class PlayRecord(val lastPlayed: Long, val playtime: Long)

/**
 * Play history kept on the handheld for PC and RomM games. A session runs from the moment PocketHub leaves for the
 * game (the stream or RetroArch covers it) until PocketHub is back in front; one session counts at most [MAX_SESSION].
 * Keys are "pc:<game id>" and "rom:<console>:<document id>".
 */
class PlayLog(private val read: () -> String?, private val write: (String) -> Unit, private val clock: () -> Long = System::currentTimeMillis) {
    private data class Pending(val key: String, val at: Long, val left: Long?)
    private var pending: Pending? = null
    private val mutable = MutableStateFlow<Map<String, PlayRecord>>(emptyMap())
    val records: StateFlow<Map<String, PlayRecord>> = mutable.asStateFlow()

    init {
        runCatching { read()?.let { JSONObject(it) } }.getOrNull()?.let { json ->
            json.optJSONObject("games")?.let { games ->
                mutable.value = games.keys().asSequence().take(MAX_GAMES).mapNotNull { key ->
                    games.optJSONObject(key)?.let { key to PlayRecord(it.optLong("last"), it.optLong("total").coerceAtLeast(0)) }
                }.toMap()
            }
            json.optJSONObject("pending")?.let { p ->
                p.optString("key").takeIf { it.isNotBlank() }?.let { pending = Pending(it, p.optLong("at"), if (p.isNull("left")) null else p.optLong("left")) }
            }
        }
    }

    @Synchronized fun start(key: String) {
        val now = clock()
        pending = Pending(key, now, null)
        mutable.value = mutable.value + (key to PlayRecord(now, mutable.value[key]?.playtime ?: 0))
        save()
    }

    /** PocketHub went to the background; a started game is now in front. */
    @Synchronized fun left() {
        val p = pending ?: return
        if (p.left == null) { pending = p.copy(left = clock()); save() }
    }

    /** PocketHub is in front again: the time away counts for the game that was started. */
    @Synchronized fun returned() {
        val p = pending ?: return
        val now = clock()
        val left = p.left
        if (left == null) {
            // Play never left PocketHub (the PC didn't wake, RetroArch failed to open): forget it after a while.
            if (now - p.at > ABANDON) { pending = null; save() }
            return
        }
        val played = (now - left).coerceIn(0, MAX_SESSION)
        val old = mutable.value[p.key]
        mutable.value = mutable.value + (p.key to PlayRecord(old?.lastPlayed ?: p.at, (old?.playtime ?: 0) + played))
        pending = null
        save()
    }

    /** The whole history as JSON, for a settings backup. */
    @Synchronized fun export(): String = json().toString()

    /** Replaces the history with a backup's [text]; a session in progress is forgotten. */
    @Synchronized fun restore(text: String) {
        val games = JSONObject(text).getJSONObject("games")
        mutable.value = games.keys().asSequence().take(MAX_GAMES).mapNotNull { key ->
            games.optJSONObject(key)?.let { key to PlayRecord(it.optLong("last"), it.optLong("total").coerceAtLeast(0)) }
        }.toMap()
        pending = null
        save()
    }

    private fun save() { runCatching { write(json().toString()) } }

    private fun json(): JSONObject {
        val games = JSONObject()
        mutable.value.forEach { (key, r) -> games.put(key, JSONObject().put("last", r.lastPlayed).put("total", r.playtime)) }
        val json = JSONObject().put("schema", 1).put("games", games)
        pending?.let { json.put("pending", JSONObject().put("key", it.key).put("at", it.at).put("left", it.left ?: JSONObject.NULL)) }
        return json
    }

    companion object {
        const val MAX_SESSION = 8 * 60 * 60 * 1000L
        const val ABANDON = 5 * 60 * 1000L
        private const val MAX_GAMES = 10_000
        fun pcKey(id: String) = "pc:$id"
        fun romKey(platform: String, documentId: String) = "rom:$platform:$documentId"

        /** "45 min", "3 h 20 min", or null when never played from here. */
        fun formatPlaytime(ms: Long): String? {
            val minutes = ms / 60_000
            return when {
                ms <= 0 -> null
                minutes < 1 -> "Under a minute"
                minutes < 60 -> "$minutes min"
                minutes % 60 == 0L -> "${minutes / 60} h"
                else -> "${minutes / 60} h ${minutes % 60} min"
            }
        }
    }
}
