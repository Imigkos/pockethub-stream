package com.pockethub.launcher.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.pockethub.core.DemoScenario
import com.pockethub.core.PrivateEndpoints
import com.pockethub.core.ConnectionMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import com.pockethub.launcher.platform.AppHistory
import com.pockethub.launcher.platform.PinnedOrder
import com.pockethub.launcher.platform.AppShelf

private val Context.hubStore by preferencesDataStore("pocket_hub")
enum class WakeBackend { UPSNAP, BRIDGE }
enum class PlayLocation { HOME, REMOTE }
/** Stored by name, so new themes are appended and an unknown name falls back to Midnight. */
enum class ConsoleTheme { MIDNIGHT, GLACIER, EMBER, AMOLED, NEON, PHOSPHOR, DOT_MATRIX, PAPER, SAKURA, MOSS, ABYSS, SUNSET, CRIMSON, GRAPE, MOCHA, VOLT }
data class HubSettings(
    val demo: Boolean = true,
    val scenario: DemoScenario = DemoScenario.WAKING,
    val readinessUrl: String = "",
    val upsnapUrl: String = "http://100.96.25.125:8091",
    val deviceId: String = "",
    val upsnapVersion: String = "",
    val bridgeUrl: String = "",
    val backend: WakeBackend = WakeBackend.UPSNAP,
    val timeoutSeconds: Int = 90,
    val pollSeconds: Int = 2,
    val requestSeconds: Int = 5,
    val updateUrl: String = "",
    val location: PlayLocation = PlayLocation.REMOTE,
    val homeReadinessUrl: String = "",
    val homeUpsnapUrl: String = "",
    val connectionMode: ConnectionMode = ConnectionMode.AUTO,
    val theme: ConsoleTheme = ConsoleTheme.MIDNIGHT,
    val keepAwake: Boolean = false,
    val reducedMotion: Boolean = false,
    val checkUpdatesOnStart: Boolean = true,
    val artworkDimPercent: Int = 50,
    val navigationSounds: Boolean = true,
    /** Built-in stream: "native" (this screen), a preset or a custom WIDTHxHEIGHT. */
    val streamResolution: String = StreamQuality.DEFAULT_RESOLUTION,
    /** Frames per second; 0 follows this screen's refresh rate. */
    val streamFps: Int = StreamQuality.DEFAULT_FPS,
    /** 0 picks a bitrate from the resolution and frame rate. */
    val streamBitrateMbps: Int = 0,
    val streamStats: Boolean = false,
    val streamCodec: String = "auto",
    val streamHostAudio: Boolean = false,
    val streamFlipButtons: Boolean = false,
    /** Android key code of the controller button that opens the in-stream quick menu; 0 for none. */
    val streamMenuKey: Int = 0,
    /** The last custom resolution typed (WIDTHxHEIGHT), kept as its own choice on the Resolution row; blank for none. */
    val streamCustomResolution: String = "",
    /** The last custom bitrate typed, kept as its own choice on the Bitrate row; 0 for none. */
    val streamCustomBitrate: Int = 0,
    /** Hidden fallback: hand games to the separate Artemis app instead of streaming in PocketHub. */
    val streamWithArtemisApp: Boolean = false
) {
    val activeReadinessUrl: String get() = if (location == PlayLocation.HOME) homeReadinessUrl else readinessUrl
    val activeUpsnapUrl: String get() = if (location == PlayLocation.HOME) homeUpsnapUrl.ifBlank { upsnapUrl } else upsnapUrl
    fun activeProfile(target: PlayLocation = location): HubSettings = copy(location = target,
        readinessUrl = if (target == PlayLocation.HOME) homeReadinessUrl else readinessUrl,
        upsnapUrl = if (target == PlayLocation.HOME) homeUpsnapUrl.ifBlank { upsnapUrl } else upsnapUrl)
    fun validate() {
        listOf(readinessUrl, upsnapUrl, homeReadinessUrl, homeUpsnapUrl, bridgeUrl, updateUrl).filter { it.isNotBlank() }.forEach { PrivateEndpoints.parse(it) }
        require(timeoutSeconds in 5..300) { "Timeout must be 5–300 seconds" }
        require(pollSeconds in 1..10) { "Poll interval must be 1–10 seconds" }
        require(requestSeconds in 1..15) { "Request timeout must be 1–15 seconds" }
        require(artworkDimPercent in 20..85) { "Artwork dimming must be 20–85 percent" }
        require(StreamQuality.validResolution(streamResolution)) { "Unsupported stream resolution" }
        require(streamFps in StreamQuality.FRAME_RATES) { "Unsupported stream frame rate" }
        require(StreamQuality.validBitrate(streamBitrateMbps)) { "Unsupported stream bitrate" }
        require(deviceId.isBlank() || Regex("[a-zA-Z0-9_-]{1,80}").matches(deviceId)) { "Invalid UpSnap device ID" }
    }
    fun json() = JSONObject().apply {
        put("demo", demo); put("scenario", scenario.name); put("readinessUrl", readinessUrl)
        put("upsnapUrl", upsnapUrl); put("deviceId", deviceId); put("upsnapVersion", upsnapVersion)
        put("bridgeUrl", bridgeUrl); put("backend", backend.name); put("timeoutSeconds", timeoutSeconds)
        put("pollSeconds", pollSeconds); put("requestSeconds", requestSeconds); put("updateUrl", updateUrl)
        put("location", location.name); put("homeReadinessUrl", homeReadinessUrl); put("homeUpsnapUrl", homeUpsnapUrl)
        put("connectionMode", connectionMode.name); put("theme", theme.name); put("keepAwake", keepAwake)
        put("reducedMotion", reducedMotion); put("checkUpdatesOnStart", checkUpdatesOnStart)
        put("artworkDimPercent", artworkDimPercent)
        put("navigationSounds", navigationSounds)
        put("streamResolution", streamResolution); put("streamFps", streamFps); put("streamBitrateMbps", streamBitrateMbps)
        put("streamCustomResolution", streamCustomResolution); put("streamCustomBitrate", streamCustomBitrate)
        put("streamStats", streamStats); put("streamWithArtemisApp", streamWithArtemisApp)
        put("streamCodec", streamCodec); put("streamHostAudio", streamHostAudio); put("streamFlipButtons", streamFlipButtons); put("streamMenuKey", streamMenuKey)
    }.toString()
    companion object {
        fun fromJson(raw: String?): HubSettings = runCatching {
            if (raw == null) return HubSettings()
            val j = JSONObject(raw)
            HubSettings(j.optBoolean("demo", true), DemoScenario.valueOf(j.optString("scenario", "WAKING")),
                j.optString("readinessUrl"), j.optString("upsnapUrl", "http://100.96.25.125:8091"),
                j.optString("deviceId"), j.optString("upsnapVersion"), j.optString("bridgeUrl"),
                WakeBackend.valueOf(j.optString("backend", "UPSNAP")), j.optInt("timeoutSeconds", 90),
                j.optInt("pollSeconds", 2), j.optInt("requestSeconds", 5), j.optString("updateUrl"),
                PlayLocation.valueOf(j.optString("location", "REMOTE")), j.optString("homeReadinessUrl"), j.optString("homeUpsnapUrl"),
                runCatching { ConnectionMode.valueOf(j.optString("connectionMode", "AUTO")) }.getOrDefault(ConnectionMode.AUTO),
                runCatching { ConsoleTheme.valueOf(j.optString("theme", "MIDNIGHT")) }.getOrDefault(ConsoleTheme.MIDNIGHT),
                j.optBoolean("keepAwake", false), j.optBoolean("reducedMotion", false), j.optBoolean("checkUpdatesOnStart", true),
                j.optInt("artworkDimPercent", 50).coerceIn(20, 85), j.optBoolean("navigationSounds", true),
                j.optString("streamResolution", StreamQuality.DEFAULT_RESOLUTION).takeIf { StreamQuality.validResolution(it) } ?: StreamQuality.DEFAULT_RESOLUTION,
                j.optInt("streamFps", StreamQuality.DEFAULT_FPS).takeIf { it in StreamQuality.FRAME_RATES } ?: StreamQuality.DEFAULT_FPS,
                j.optInt("streamBitrateMbps", 0).takeIf { StreamQuality.validBitrate(it) } ?: 0,
                j.optBoolean("streamStats", false), streamWithArtemisApp = j.optBoolean("streamWithArtemisApp", false),
                streamCodec = j.optString("streamCodec").takeIf { it in StreamQuality.CODECS } ?: "auto",
                streamHostAudio = j.optBoolean("streamHostAudio", false),
                streamFlipButtons = j.optBoolean("streamFlipButtons", false),
                streamMenuKey = j.optInt("streamMenuKey", 0).coerceIn(0, 1_000),
                streamCustomResolution = j.optString("streamCustomResolution").takeIf { it.isNotEmpty() && it != StreamQuality.NATIVE && StreamQuality.validResolution(it) } ?: "",
                streamCustomBitrate = j.optInt("streamCustomBitrate", 0).takeIf { it in 1..500 } ?: 0)
                .let { s ->
                    // Settings saved before the custom choice was kept: the active custom value becomes the saved one.
                    s.copy(streamCustomResolution = s.streamCustomResolution.ifEmpty { s.streamResolution.takeIf { it !in StreamQuality.RESOLUTIONS }.orEmpty() },
                        streamCustomBitrate = if (s.streamCustomBitrate == 0 && s.streamBitrateMbps !in StreamQuality.BITRATES) s.streamBitrateMbps else s.streamCustomBitrate)
                }
        }.getOrDefault(HubSettings())
    }
}
/** The choices the stream Settings rows step through, with the values the built-in client stores. */
object StreamQuality {
    const val NATIVE = "native"
    const val DEFAULT_RESOLUTION = NATIVE
    const val DEFAULT_FPS = 60
    val RESOLUTIONS = listOf(NATIVE, "1280x720", "1920x1080", "2560x1440", "3840x2160")
    /** 0 follows this screen's refresh rate. */
    val FRAME_RATES = listOf(0, 30, 60, 90, 120, 144)
    val BITRATES = listOf(0, 5, 10, 15, 20, 30, 40, 50, 80, 100, 150)
    val CODECS = listOf("auto", "neverh265", "forceh265", "forceav1")
    private val SIZE = Regex("(\\d{3,4})x(\\d{3,4})")

    fun validResolution(value: String) = value == NATIVE || SIZE.matchEntire(value)?.destructured?.let { (w, h) -> w.toInt() in 320..7680 && h.toInt() in 240..4320 } == true
    fun validBitrate(mbps: Int) = mbps in 0..500
    /** Reads what a person typed, such as "2400x1080", "2400 x 1080" or "native". */
    fun parseResolution(text: String): String {
        val clean = text.trim().lowercase().replace(Regex("\\s+"), "").replace('×', 'x').replace('*', 'x')
        if (clean == NATIVE) return NATIVE
        val match = SIZE.matchEntire(clean) ?: throw IllegalArgumentException("Enter width x height, such as 2400x1080")
        val (w, h) = match.destructured.toList().map { it.toInt() }
        require(w in 320..7680 && h in 240..4320) { "Use a width of 320 to 7680 and a height of 240 to 4320" }
        // Video encoders want even sizes.
        return "${w - w % 2}x${h - h % 2}"
    }
    fun parseBitrate(text: String): Int {
        val mbps = text.trim().lowercase().removeSuffix("mbps").trim().toIntOrNull() ?: throw IllegalArgumentException("Enter a whole number of Mbps, such as 35")
        require(mbps in 1..500) { "Use 1 to 500 Mbps" }
        return mbps
    }
    fun resolutionLabel(value: String) = when (value) {
        NATIVE -> "Native"; "1280x720" -> "720p"; "1920x1080" -> "1080p"; "2560x1440" -> "1440p"; "3840x2160" -> "4K"; else -> value
    }
    fun fpsLabel(fps: Int) = if (fps == 0) "Native" else "$fps fps"
    fun bitrateLabel(mbps: Int) = if (mbps == 0) "Auto" else "$mbps Mbps"
    /** A button's name from its Android key code, such as "L2" or "Select". */
    fun keyLabel(code: Int): String {
        if (code == 0) return "Off"
        val name = android.view.KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("BUTTON_")
        return when (name) {
            "MODE" -> "Home / Guide"; "THUMBL" -> "L3"; "THUMBR" -> "R3"; "SELECT" -> "Select"; "START" -> "Start"; "BACK" -> "Back"
            else -> name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }.let { if (it.length <= 3) it.uppercase() else it }
        }
    }
    fun codecLabel(value: String) = when (value) { "neverh265" -> "H.264"; "forceh265" -> "HEVC"; "forceav1" -> "AV1"; else -> "Auto" }
    /** The Resolution row's choices: the presets, then the saved custom size if there is one. */
    fun resolutionChoices(custom: String) = if (custom.isEmpty()) RESOLUTIONS else RESOLUTIONS + custom
    /** The Bitrate row's choices: the presets, then the saved custom bitrate if there is one. */
    fun bitrateChoices(custom: Int) = if (custom == 0 || custom in BITRATES) BITRATES else BITRATES + custom
        /** ◀▶ on a row: a custom value not in [options] steps from the start of the list. */
    fun <T> step(options: List<T>, current: T, by: Int): T {
        val at = options.indexOf(current)
        return if (at < 0) options[if (by > 0) 0 else options.size - 1] else options[Math.floorMod(at + by, options.size)]
    }
}
class SettingsRepository(context: Context) {
    private val store = context.hubStore
    private val configKey = stringPreferencesKey("config")
    private val pinsKey = stringSetPreferencesKey("pins")
    private val recentKey = stringPreferencesKey("recent_apps")
    private val pinOrderKey = stringPreferencesKey("pin_order")
    private val hiddenKey = stringSetPreferencesKey("hidden_apps")
    private val shelfKey = stringPreferencesKey("library_shelf")
    val settings = store.data.map { HubSettings.fromJson(it[configKey]) }
    val favorites = store.data.map { it[pinsKey] ?: emptySet() }
    val recentApps = store.data.map { AppHistory.decode(it[recentKey]) }
    val favoriteOrder = store.data.map { PinnedOrder.decode(it[pinOrderKey]) }
    val hiddenApps = store.data.map { it[hiddenKey] ?: emptySet() }
    val libraryShelf = store.data.map { AppShelf.restore(it[shelfKey]) }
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
        store.edit { prefs -> prefs[recentKey] = org.json.JSONArray(AppHistory.record(AppHistory.decode(prefs[recentKey]), component)).toString() }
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
            prefs[pinOrderKey] = org.json.JSONArray(if (added) order + component else order.filter { it != component }).toString()
        }
    }
    suspend fun moveFavorite(component: String, direction: Int, all: List<String>, hidden: Set<String>) {
        store.edit { prefs -> prefs[pinOrderKey] = org.json.JSONArray(PinnedOrder.moveVisible(prefs[pinsKey] ?: emptySet(), PinnedOrder.decode(prefs[pinOrderKey]), all, hidden, component, direction)).toString() }
    }
    suspend fun resetFavoriteOrder() { store.edit { it.remove(pinOrderKey) } }

    /** Every stored preference (settings, pins, order, hidden and recent apps, shelf) for a settings transfer. */
    suspend fun exportAll(): JSONObject = JSONObject().apply {
        for ((key, value) in store.data.first().asMap()) when (value) {
            is String -> put(key.name, JSONObject().put("s", value))
            is Set<*> -> put(key.name, JSONObject().put("set", JSONArray(value.filterIsInstance<String>())))
        }
    }
    /** Replaces every stored preference with [snapshot] (from [exportAll]). Settings are validated first. */
    suspend fun importAll(snapshot: JSONObject) {
        snapshot.optJSONObject(configKey.name)?.optString("s")?.let { HubSettings.fromJson(it).validate() }
        store.edit { prefs ->
            prefs.clear()
            for (name in snapshot.keys()) {
                val entry = snapshot.optJSONObject(name) ?: continue
                when {
                    entry.has("s") -> prefs[stringPreferencesKey(name)] = entry.getString("s")
                    entry.has("set") -> entry.getJSONArray("set").let { list -> prefs[stringSetPreferencesKey(name)] = (0 until list.length()).map(list::getString).toSet() }
                }
            }
        }
    }
}

/** Tokens are encrypted with an Android Keystore AES key; neither tokens nor passwords enter DataStore. */
class SecretVault(context: Context) {
    private val preferences = context.getSharedPreferences("encrypted_secrets", Context.MODE_PRIVATE)
    private val alias = "pockethub.secrets.v1"
    private fun key(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(alias, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").apply {
            init(KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build())
        }.generateKey()
    }
    fun put(name: String, value: String) {
        if (value.isBlank()) { preferences.edit().remove(name).apply(); return }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        preferences.edit().putString(name, Base64.encodeToString(bytes, Base64.NO_WRAP)).apply()
    }
    fun get(name: String): String = runCatching {
        val saved = preferences.getString(name, null) ?: return ""
        val bytes = Base64.decode(saved, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12))) }
        String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }.getOrDefault("")

    private fun upSnapKey(baseUrl: String): String = "upsnap-" + java.security.MessageDigest.getInstance("SHA-256")
        .digest(baseUrl.trimEnd('/').toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    fun upSnapToken(baseUrl: String): String = get(upSnapKey(baseUrl)).ifBlank {
        if (get("upsnap-origin") == baseUrl.trimEnd('/')) get("upsnap") else ""
    }
    fun putUpSnapToken(baseUrl: String, token: String) = put(upSnapKey(baseUrl), token)
    /** Names of every stored secret, for a settings transfer. */
    fun names(): Set<String> = preferences.all.keys.toSet()
}
