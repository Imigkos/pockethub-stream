package com.pockethub.launcher.data

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Tokens are encrypted with an Android Keystore AES key; neither tokens nor passwords enter DataStore. */
class SecretVault(context: Context) : Credentials {
    companion object {
        const val BRIDGE = "bridge"
        const val UPDATES = "updates"
        /** One PC: its home and remote addresses reach the same PocketHub PC app, so the token isn't per route. */
        private const val PC_APP_TOKEN = "pockethub-pc-token"
        private const val PC_APP_NAME = "pockethub-pc-name"
    }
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
        preferences.edit().putString(name, encrypt(value)).apply()
    }
    private fun encrypt(value: String): String {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key()) }
        val bytes = cipher.iv + cipher.doFinal(value.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(bytes, Base64.NO_WRAP)
    }
    fun get(name: String): String = runCatching {
        val saved = preferences.getString(name, null) ?: return ""
        val bytes = Base64.decode(saved, Base64.NO_WRAP)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.DECRYPT_MODE, key(), GCMParameterSpec(128, bytes.copyOfRange(0, 12))) }
        String(cipher.doFinal(bytes.copyOfRange(12, bytes.size)), Charsets.UTF_8)
    }.getOrDefault("")

    private fun upSnapKey(baseUrl: String): String = "upsnap-" + java.security.MessageDigest.getInstance("SHA-256")
        .digest(baseUrl.trimEnd('/').toByteArray(Charsets.UTF_8)).joinToString("") { "%02x".format(it) }
    override fun bridgeToken(): String = get(BRIDGE)
    override fun updateToken(): String = get(UPDATES)
    override fun upSnapToken(baseUrl: String): String = get(upSnapKey(baseUrl)).ifBlank {
        if (get("upsnap-origin") == baseUrl.trimEnd('/')) get("upsnap") else ""
    }
    override fun pocketHubPc(): PcAppPairing? = get(PC_APP_TOKEN).takeIf { it.isNotBlank() }?.let { PcAppPairing(it, get(PC_APP_NAME).ifBlank { "Your PC" }) }
    override fun savePocketHubPc(pairing: PcAppPairing?) {
        put(PC_APP_TOKEN, pairing?.token.orEmpty()); put(PC_APP_NAME, pairing?.pcName.orEmpty())
    }
    fun putUpSnapToken(baseUrl: String, token: String) = put(upSnapKey(baseUrl), token)

    /** Every secret by name, readable here, for a transfer to a new handheld; the new one encrypts them again with its own key. */
    fun exportAll(): Map<String, String> = preferences.all.keys.associateWith(::get).filterValues { it.isNotBlank() }

    /** Replaces every secret with [secrets], encrypted with this handheld's keystore key. */
    fun replaceAll(secrets: Map<String, String>) {
        // Encrypted before anything is cleared, and saved in one step: a failure keeps the old sign-ins.
        val encrypted = secrets.filterValues { it.isNotBlank() }.mapValues { encrypt(it.value) }
        val edit = preferences.edit().clear()
        encrypted.forEach { (name, value) -> edit.putString(name, value) }
        check(edit.commit()) { "Couldn't save the sign-ins" }
    }
}
