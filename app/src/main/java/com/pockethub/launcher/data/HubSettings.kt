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
import kotlinx.coroutines.flow.map
import org.json.JSONObject
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

private val Context.hubStore by preferencesDataStore("pocket_hub")
enum class WakeBackend { UPSNAP, BRIDGE }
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
    val updateUrl: String = ""
) {
    fun validate() {
        listOf(readinessUrl, upsnapUrl, bridgeUrl, updateUrl).filter { it.isNotBlank() }.forEach { PrivateEndpoints.parse(it) }
        require(timeoutSeconds in 5..300) { "Timeout must be 5–300 seconds" }
        require(pollSeconds in 1..10) { "Poll interval must be 1–10 seconds" }
        require(requestSeconds in 1..15) { "Request timeout must be 1–15 seconds" }
        require(deviceId.isBlank() || Regex("[a-zA-Z0-9_-]{1,80}").matches(deviceId)) { "Invalid UpSnap device ID" }
    }
    fun json() = JSONObject().apply {
        put("demo", demo); put("scenario", scenario.name); put("readinessUrl", readinessUrl)
        put("upsnapUrl", upsnapUrl); put("deviceId", deviceId); put("upsnapVersion", upsnapVersion)
        put("bridgeUrl", bridgeUrl); put("backend", backend.name); put("timeoutSeconds", timeoutSeconds)
        put("pollSeconds", pollSeconds); put("requestSeconds", requestSeconds); put("updateUrl", updateUrl)
    }.toString()
    companion object {
        fun fromJson(raw: String?): HubSettings = runCatching {
            if (raw == null) return HubSettings()
            val j = JSONObject(raw)
            HubSettings(j.optBoolean("demo", true), DemoScenario.valueOf(j.optString("scenario", "WAKING")),
                j.optString("readinessUrl"), j.optString("upsnapUrl", "http://100.96.25.125:8091"),
                j.optString("deviceId"), j.optString("upsnapVersion"), j.optString("bridgeUrl"),
                WakeBackend.valueOf(j.optString("backend", "UPSNAP")), j.optInt("timeoutSeconds", 90),
                j.optInt("pollSeconds", 2), j.optInt("requestSeconds", 5), j.optString("updateUrl"))
        }.getOrDefault(HubSettings())
    }
}
class SettingsRepository(context: Context) {
    private val store = context.hubStore
    private val configKey = stringPreferencesKey("config")
    private val pinsKey = stringSetPreferencesKey("pins")
    val settings = store.data.map { HubSettings.fromJson(it[configKey]) }
    val favorites = store.data.map { it[pinsKey] ?: emptySet() }
    suspend fun save(settings: HubSettings) { settings.validate(); store.edit { it[configKey] = settings.json() } }
    suspend fun toggleFavorite(component: String) {
        store.edit { prefs -> val set = (prefs[pinsKey] ?: emptySet()).toMutableSet(); if (!set.add(component)) set.remove(component); prefs[pinsKey] = set }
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
}
