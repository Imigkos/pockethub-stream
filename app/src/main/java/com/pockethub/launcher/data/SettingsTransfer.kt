package com.pockethub.launcher.data

import android.content.Context
import com.pockethub.core.ArtEntry
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Copies PocketHub's settings to another PocketHub edition on the same handheld (PocketHub Stream),
 * which installs under its own package and so starts with empty app data.
 *
 * The snapshot holds: every stored preference (server addresses, wake service, theme, sounds, pins,
 * hidden and recent apps), every saved token and sign-in from [SecretVault] (decrypted here, then
 * re-encrypted with the receiving app's own Keystore key), the RomM server address and favourites,
 * and the imported Playnite launcher `.art`. The background image travels separately as a
 * read-only content URI.
 *
 * Not copied, because they belong to this app's storage grants or are re-fetched: the ROM folder
 * picked in Android's folder picker, downloaded ROMs, and the cached PC and RomM libraries.
 */
object SettingsTransfer {
    const val ACTION_EXPORT = "com.pockethub.action.EXPORT_SETTINGS"
    const val EXTRA_SNAPSHOT = "com.pockethub.extra.SETTINGS_SNAPSHOT"
    const val SOURCE_PACKAGE = "com.pockethub.launcher"
    /** Apps that may ask for the snapshot. The person still confirms every request. */
    val ALLOWED_RECEIVERS = setOf("com.pockethub.stream")
    const val FORMAT = 1
    const val MAX_SNAPSHOT_CHARS = 400_000
    private const val ROMM_PREFERENCES = "emulation-server"
    /** A cached catalogue, not a setting; it is fetched again after the transfer. */
    private val skippedSecrets = setOf("romm-library")

    suspend fun collect(context: Context): String {
        val vault = SecretVault(context)
        val secrets = JSONObject()
        for (name in vault.names() - skippedSecrets) vault.get(name).takeIf { it.isNotEmpty() }?.let { secrets.put(name, it) }
        val romm = context.getSharedPreferences(ROMM_PREFERENCES, Context.MODE_PRIVATE)
        val art = File(context.filesDir, "game/selected.art").takeIf { it.isFile && it.length() <= ArtEntry.MAX_BYTES }?.readText()
        return JSONObject()
            .put("format", FORMAT)
            .put("from", context.packageName)
            .put("store", SettingsRepository(context).exportAll())
            .put("secrets", secrets)
            .put("romm", JSONObject()
                .put("address", romm.getString("address", "").orEmpty())
                .put("favorites", JSONArray(romm.getStringSet("favorites", emptySet()).orEmpty().toList())))
            .put("art", art ?: JSONObject.NULL)
            .toString()
            .also { require(it.length <= MAX_SNAPSHOT_CHARS) { "Settings are too large to copy" } }
    }

    /** What an import would bring, for the confirmation and the result message. */
    data class Summary(val preferences: Int, val secrets: Int, val launcher: Boolean, val romm: Boolean)

    fun summarize(raw: String): Summary {
        val json = parse(raw)
        return Summary(json.getJSONObject("store").length(), json.getJSONObject("secrets").length(),
            !json.isNull("art"), json.optJSONObject("romm")?.optString("address").orEmpty().isNotBlank())
    }

    /** Replaces this app's settings with the snapshot. The caller restarts the UI afterwards. */
    suspend fun apply(context: Context, raw: String): Summary {
        val json = parse(raw)
        val art = json.optString("art").takeUnless { json.isNull("art") }
        art?.let { ArtEntry.parse(it) }
        SettingsRepository(context).importAll(json.getJSONObject("store"))
        val vault = SecretVault(context)
        val secrets = json.getJSONObject("secrets")
        for (name in secrets.keys()) vault.put(name, secrets.getString(name))
        json.optJSONObject("romm")?.let { romm ->
            val favorites = romm.optJSONArray("favorites") ?: JSONArray()
            context.getSharedPreferences(ROMM_PREFERENCES, Context.MODE_PRIVATE).edit()
                .putString("address", romm.optString("address"))
                .putStringSet("favorites", (0 until favorites.length()).map(favorites::getString).toSet())
                .commit()
        }
        if (art != null) {
            val file = File(context.filesDir, "game/selected.art")
            file.parentFile?.mkdirs()
            val temporary = File(file.parentFile, "transfer.tmp")
            temporary.writeText(art)
            check(temporary.renameTo(file)) { "Could not save the Playnite launcher" }
        }
        return summarize(raw)
    }

    private fun parse(raw: String): JSONObject {
        require(raw.length <= MAX_SNAPSHOT_CHARS) { "Settings are too large to copy" }
        val json = JSONObject(raw)
        require(json.optInt("format") == FORMAT) { "These settings come from a PocketHub version this one doesn't understand. Update both apps." }
        require(json.optJSONObject("store") != null && json.optJSONObject("secrets") != null) { "The settings snapshot is incomplete" }
        return json
    }
}
