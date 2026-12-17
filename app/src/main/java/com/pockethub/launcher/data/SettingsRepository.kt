package com.pockethub.launcher.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pockethub.launcher.platform.AppHistory
import com.pockethub.launcher.platform.AppNames
import com.pockethub.launcher.platform.AppShelf
import com.pockethub.launcher.platform.PinnedOrder
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray

private val Context.hubStore by preferencesDataStore("pocket_hub")

/** PocketHub's preferences: settings (as one JSON document), pinned apps and their order, hidden and recent apps, and the app shelf. */
class SettingsRepository(context: Context) {
    private val store = context.hubStore
    private val configKey = stringPreferencesKey("config")
    private val pinsKey = stringSetPreferencesKey("pins")
    private val recentKey = stringPreferencesKey("recent_apps")
    private val pinOrderKey = stringPreferencesKey("pin_order")
    private val hiddenKey = stringSetPreferencesKey("hidden_apps")
    private val shelfKey = stringPreferencesKey("library_shelf")
    private val profilesKey = stringPreferencesKey("stream_profiles")
    private val namesKey = stringPreferencesKey("app_names")
    val settings = store.data.map { HubSettings.fromJson(it[configKey]) }
    val favorites = store.data.map { it[pinsKey] ?: emptySet() }
    val recentApps = store.data.map { AppHistory.decode(it[recentKey]) }
    val favoriteOrder = store.data.map { PinnedOrder.decode(it[pinOrderKey]) }
    val hiddenApps = store.data.map { it[hiddenKey] ?: emptySet() }
    val libraryShelf = store.data.map { AppShelf.restore(it[shelfKey]) }
    /** Names given to apps in PocketHub, by component. */
    val appNames = store.data.map { AppNames.decode(it[namesKey]) }
    /** Gives [component] a name in PocketHub; a blank name, or Android's own [original], goes back to Android's. */
    suspend fun renameApp(component: String, name: String?, original: String) {
        store.edit { prefs ->
            val next = AppNames.rename(AppNames.decode(prefs[namesKey]), component, name, original)
            if (next.isEmpty()) prefs.remove(namesKey) else prefs[namesKey] = AppNames.encode(next)
        }
    }
    /** Per-game stream values, keyed by [StreamProfiles.key]. */
    val streamProfiles = store.data.map { StreamProfiles.decode(it[profilesKey]) }
    /** Saves [preset] for one game on one route, or forgets it when [preset] is null. */
    suspend fun setStreamProfile(key: String, preset: StreamPreset?) {
        store.edit { prefs ->
            val all = StreamProfiles.decode(prefs[profilesKey]).toMutableMap()
            all.remove(key)
            if (preset != null) { require(preset.valid()) { "Unsupported stream values" }; all[key] = preset }
            prefs[profilesKey] = StreamProfiles.encode(all, StreamProfiles.decodeFlips(prefs[profilesKey]))
        }
    }
    /** Per-game A/B X/Y swap choices, keyed by [StreamProfiles.flipKey]. */
    val streamFlips = store.data.map { StreamProfiles.decodeFlips(it[profilesKey]) }
    /** Saves one game's A/B X/Y swap choice, or forgets it (the game follows Settings again) when [on] is null. */
    suspend fun setStreamFlip(key: String, on: Boolean?) {
        store.edit { prefs ->
            val flips = StreamProfiles.decodeFlips(prefs[profilesKey]).toMutableMap()
            flips.remove(key)
            if (on != null) flips[key] = on
            prefs[profilesKey] = StreamProfiles.encode(StreamProfiles.decode(prefs[profilesKey]), flips)
        }
    }
    suspend fun setLibraryShelf(shelf: AppShelf) { store.edit { it[shelfKey] = shelf.name } }
    suspend fun stepLibraryShelf(direction: Int) { store.edit { it[shelfKey] = AppShelf.restore(it[shelfKey]).step(direction).name } }
    suspend fun setAppHidden(component: String, hidden: Boolean) {
        store.edit { prefs ->
            val entries = (prefs[hiddenKey] ?: emptySet()).toMutableSet()
            if (hidden) entries.add(component) else entries.remove(component)
            prefs[hiddenKey] = entries
        }
    }
    suspend fun restoreHiddenApps() { store.edit { it.remove(hiddenKey) } }
    suspend fun recordLaunch(component: String) {
        store.edit { prefs -> prefs[recentKey] = JSONArray(AppHistory.record(AppHistory.decode(prefs[recentKey]), component)).toString() }
    }
    suspend fun clearRecentApps() { store.edit { it.remove(recentKey) } }
    suspend fun save(settings: HubSettings) { settings.validate(); store.edit { it[configKey] = settings.json() } }
    suspend fun update(transform: (HubSettings) -> HubSettings) {
        store.edit { prefs -> val next = transform(HubSettings.fromJson(prefs[configKey])); next.validate(); prefs[configKey] = next.json() }
    }
    suspend fun toggleFavorite(component: String, fallback: List<String> = emptyList()) {
        store.edit { prefs ->
            val previous = prefs[pinsKey] ?: emptySet()
            val set = previous.toMutableSet()
            val order = PinnedOrder.resolve(previous, PinnedOrder.decode(prefs[pinOrderKey]), fallback)
            val added = set.add(component)
            if (!added) set.remove(component)
            prefs[pinsKey] = set
            prefs[pinOrderKey] = JSONArray(if (added) order + component else order.filter { it != component }).toString()
        }
    }
    suspend fun moveFavorite(component: String, direction: Int, all: List<String>, hidden: Set<String>) {
        store.edit { prefs -> prefs[pinOrderKey] = JSONArray(PinnedOrder.moveVisible(prefs[pinsKey] ?: emptySet(), PinnedOrder.decode(prefs[pinOrderKey]), all, hidden, component, direction)).toString() }
    }
    suspend fun resetFavoriteOrder() { store.edit { it.remove(pinOrderKey) } }

    /** Everything here as a backup, with [plays] (the play history) added. */
    suspend fun backup(plays: String?): SettingsBackup {
        val prefs = store.data.first()
        return SettingsBackup(HubSettings.fromJson(prefs[configKey]), prefs[pinsKey].orEmpty(), prefs[pinOrderKey], prefs[hiddenKey].orEmpty(),
            prefs[recentKey], prefs[shelfKey], prefs[profilesKey], plays, prefs[namesKey])
    }
    /** Replaces every preference here with [backup]'s, in one write. */
    suspend fun restore(backup: SettingsBackup) {
        backup.settings.validate()
        store.edit { prefs ->
            prefs[configKey] = backup.settings.json().toString()
            prefs[pinsKey] = backup.pins
            prefs[hiddenKey] = backup.hidden
            fun put(key: androidx.datastore.preferences.core.Preferences.Key<String>, value: String?) { if (value == null) prefs.remove(key) else prefs[key] = value }
            put(pinOrderKey, backup.pinOrder); put(recentKey, backup.recentApps); put(shelfKey, backup.shelf); put(profilesKey, backup.streamProfiles)
            put(namesKey, backup.appNames)
        }
    }
}
