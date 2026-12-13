package com.pockethub.launcher.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * A backup of PocketHub's own preferences: settings, pinned apps and their order, hidden and recent apps, app names,
 * the app shelf, per-game stream values and play history. Sign-ins and tokens are never in it: they stay in the device's
 * keystore and are entered again after a reinstall.
 */
data class SettingsBackup(
    val settings: HubSettings,
    val pins: Set<String> = emptySet(),
    val pinOrder: String? = null,
    val hidden: Set<String> = emptySet(),
    val recentApps: String? = null,
    val shelf: String? = null,
    val streamProfiles: String? = null,
    val plays: String? = null,
    /** Names given to apps in PocketHub (a JSON object by component). Custom app artwork isn't included. */
    val appNames: String? = null,
) {
    fun encode(): String = JSONObject().put("kind", KIND).put("schema", 1).put("settings", JSONObject(settings.json().toString()))
        .put("pins", JSONArray(pins.sorted())).put("pinOrder", pinOrder ?: JSONObject.NULL).put("hidden", JSONArray(hidden.sorted()))
        .put("recentApps", recentApps ?: JSONObject.NULL).put("shelf", shelf ?: JSONObject.NULL)
        .put("streamProfiles", streamProfiles ?: JSONObject.NULL).put("plays", plays ?: JSONObject.NULL)
        .put("appNames", appNames ?: JSONObject.NULL).toString(2)

    companion object {
        private const val KIND = "pockethub-stream-backup"
        const val MAX_BYTES = 4 * 1024 * 1024

        /** Reads a backup file; refuses anything that isn't one, or whose settings aren't valid. */
        fun decode(text: String): SettingsBackup {
            require(text.length <= MAX_BYTES) { "This backup is too large" }
            val json = runCatching { JSONObject(text) }.getOrNull()
            require(json != null && json.optString("kind") == KIND) { "This file isn't a PocketHub Stream backup" }
            require(json.optInt("schema") == 1) { "This backup is from a newer PocketHub Stream. Update first." }
            val settings = HubSettings.fromJson(json.getJSONObject("settings").toString()).also { it.validate() }
            fun strings(key: String): Set<String> = json.optJSONArray(key)?.let { a -> (0 until minOf(a.length(), 2_000)).mapNotNull { a.optString(it).takeIf(String::isNotBlank) }.toSet() }.orEmpty()
            fun text(key: String): String? = if (json.isNull(key)) null else json.optString(key).takeIf { it.isNotBlank() }
            return SettingsBackup(settings, strings("pins"), text("pinOrder"), strings("hidden"), text("recentApps"), text("shelf"), text("streamProfiles"), text("plays"),
                if (json.has("appNames")) text("appNames") else null)
        }
    }
}

/** Appearance, device and stream preferences back to their defaults; addresses, wake and update settings are kept. */
fun HubSettings.withDefaultPreferences(): HubSettings {
    val d = HubSettings()
    return d.copy(demo = demo, scenario = scenario, readinessUrl = readinessUrl, upsnapUrl = upsnapUrl, deviceId = deviceId, upsnapVersion = upsnapVersion,
        bridgeUrl = bridgeUrl, backend = backend, timeoutSeconds = timeoutSeconds, pollSeconds = pollSeconds, requestSeconds = requestSeconds,
        updateUrl = updateUrl, location = location, homeReadinessUrl = homeReadinessUrl, homeUpsnapUrl = homeUpsnapUrl, connectionMode = connectionMode,
        checkUpdatesOnStart = checkUpdatesOnStart, systemCombo = systemCombo, lockScreen = lockScreen, replaceRecents = replaceRecents, startupPage = startupPage)
}
