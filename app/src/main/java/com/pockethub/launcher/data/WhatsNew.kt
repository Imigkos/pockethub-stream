package com.pockethub.launcher.data

import org.json.JSONObject

/** The notes of an update PocketHub installed through Settings > Updates, kept so they can be shown once it runs. */
data class ReleaseNotes(val versionCode: Long, val versionName: String, val notes: String)

object WhatsNew {
    fun encode(notes: ReleaseNotes): String = JSONObject().put("versionCode", notes.versionCode).put("versionName", notes.versionName)
        .put("notes", notes.notes.take(4_000)).toString()

    fun decode(text: String?): ReleaseNotes? = runCatching {
        val json = JSONObject(text ?: return null)
        ReleaseNotes(json.getLong("versionCode"), json.optString("versionName").take(80), json.optString("notes").take(4_000))
    }.getOrNull()

    /**
     * What to do with [saved] notes now that [installed] is running: show them when that exact build is installed,
     * keep them while the install hasn't happened yet, and drop them once a newer build replaced it.
     */
    fun due(saved: ReleaseNotes?, installed: Long): Due = when {
        saved == null -> Due.NONE
        installed < saved.versionCode -> Due.WAIT
        installed == saved.versionCode && saved.notes.isNotBlank() -> Due.SHOW
        else -> Due.DROP
    }

    enum class Due { NONE, WAIT, SHOW, DROP }
}
