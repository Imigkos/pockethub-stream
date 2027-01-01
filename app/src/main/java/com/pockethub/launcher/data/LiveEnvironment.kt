package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import com.pockethub.core.Probe
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.ServerInfo
import com.pockethub.core.WakeEnvironment
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException

data class UpSnapDevice(val id: String, val name: String)
class UpSnapApi(private val base: String, private val token: String, timeout: Int = 5) {
    private val client = PrivateHttp.client(timeout)
    private fun endpoint(path: String): String { PrivateEndpoints.parse(base); return base.trimEnd('/') + path }
    suspend fun login(identity: String, password: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().put("identity", identity).put("password", password).toString()
        val raw = PrivateHttp.text(client, Request.Builder().url(endpoint("/api/collections/users/auth-with-password"))
            .post(body.toRequestBody("application/json".toMediaType())).build())
        JSONObject(raw).getString("token").also { require(it.isNotBlank()) { "UpSnap returned an empty token" } }
    }
    /** Swaps a token that still works for a new one with a full lifetime, as UpSnap's own page does each time it opens. */
    suspend fun renew(): String = withContext(Dispatchers.IO) {
        val raw = PrivateHttp.text(client, Request.Builder().url(endpoint("/api/collections/users/auth-refresh"))
            .header("Authorization", "Bearer $token").post(ByteArray(0).toRequestBody()).build())
        JSONObject(raw).getString("token").also { require(it.isNotBlank()) { "UpSnap returned an empty token" } }
    }
    suspend fun devices(): List<UpSnapDevice> = withContext(Dispatchers.IO) {
        val result = mutableListOf<UpSnapDevice>()
        var page = 1
        do {
            val raw = PrivateHttp.text(client, Request.Builder().url(endpoint("/api/collections/devices/records?page=$page&perPage=100"))
                .header("Authorization", "Bearer $token").build(), 262_144)
            val json = JSONObject(raw)
            val items = json.getJSONArray("items")
            repeat(items.length()) { i -> val item = items.getJSONObject(i); result += UpSnapDevice(item.getString("id"), item.optString("name", "PC")) }
            page++
        } while (page <= json.optInt("totalPages", 1) && page <= 10)
        result
    }
    suspend fun wake(device: String) = withContext(Dispatchers.IO) {
        require(Regex("[a-zA-Z0-9_-]{1,80}").matches(device)) { "Select the Apollo device in Settings" }
        require(token.isNotBlank()) { "Sign in to UpSnap in Settings first" }
        // Upstream uses GET for this mutation. Never retry automatically or use it for status checks.
        val request = Request.Builder().url(endpoint("/api/upsnap/wake/$device?async=true"))
            .header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build()
        PrivateHttp.response(client, request).use { response ->
            when {
                response.isSuccessful -> Unit
                response.code == 401 -> throw IOException(SIGN_IN_EXPIRED)
                response.code == 403 -> throw IOException(NO_POWER_PERMISSION)
                else -> throw IOException("UpSnap answered HTTP ${response.code}")
            }
        }
    }
    /** UpSnap reached the PC's Sleep-On-LAN service and it refused, with UpSnap's own message. */
    class Refused(message: String) : IOException(message)

    /**
     * Puts the PC to sleep through UpSnap's Sleep-On-LAN, the same request as UpSnap's own Sleep button. It waits for
     * UpSnap's answer instead of using async=true, which answers OK before Sleep-On-LAN is asked and hides any failure.
     */
    suspend fun sleep(device: String) = withContext(Dispatchers.IO) {
        require(Regex("[a-zA-Z0-9_-]{1,80}").matches(device)) { "Select the Apollo device in Settings" }
        require(token.isNotBlank()) { "Sign in to UpSnap in Settings first" }
        val request = Request.Builder().url(endpoint("/api/upsnap/sleep/$device"))
            .header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build()
        try {
            PrivateHttp.response(client, request).use { response ->
                if (response.isSuccessful) return@use
                val detail = runCatching { JSONObject(response.body?.string().orEmpty()).optString("message") }.getOrNull().orEmpty()
                when (response.code) {
                    400 -> throw Refused("Sleep-On-LAN on your PC didn't answer UpSnap${if (detail.isBlank()) "" else ": $detail"}. Check that it runs on the PC and that UpSnap's Sleep-On-LAN port matches.")
                    401 -> throw IOException(SIGN_IN_EXPIRED)
                    403 -> throw IOException(NO_POWER_PERMISSION)
                    404 -> throw IOException("UpSnap doesn't know this device. Select the PC again in Settings.")
                    else -> throw IOException("UpSnap answered HTTP ${response.code}${if (detail.isBlank()) "" else ": $detail"}")
                }
            }
        } catch (e: java.io.InterruptedIOException) {
            // Sleep-On-LAN can go to sleep before it answers, so UpSnap may still be waiting: the request did go out.
            // A connect timeout means it never left the handheld.
            if (e.message.orEmpty().contains("connect", ignoreCase = true)) throw IOException("Couldn't reach UpSnap at $base")
        }
        Unit
    }
    suspend fun status(device: String): String = withContext(Dispatchers.IO) {
        require(Regex("[a-zA-Z0-9_-]{1,80}").matches(device)) { "Select Apollo in Settings" }
        require(token.isNotBlank()) { "Sign in to this UpSnap address in Settings" }
        val raw = PrivateHttp.text(client, Request.Builder().url(endpoint("/api/collections/devices/records/$device"))
            .header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build(), 262_144)
        JSONObject(raw).optString("status").lowercase(java.util.Locale.ROOT)
    }
    private companion object {
        const val SIGN_IN_EXPIRED = "UpSnap sign-in expired. Sign in again under Settings > Advanced > UpSnap account."
        const val NO_POWER_PERMISSION = "This UpSnap user may not change the PC's power. Give it the Power permission for the PC in UpSnap."
    }
}

/**
 * One route's status: the PocketHub PC app when this handheld is paired with it ([pcAppToken] not blank), then Apollo,
 * then UpSnap. [onUnpaired] runs when the PC app no longer accepts the token.
 */
class LivePcStatus(private val settings: HubSettings, private val token: String, private val expectedUuid: String?,
    private val pcApp: PocketHubPcLink? = null, private val pcAppToken: () -> String = { "" }, private val onUnpaired: () -> Unit = {}) {
    private val environment = LiveEnvironment(settings, "", expectedUuid)
    private val upsnap = UpSnapApi(settings.upsnapUrl, token, settings.requestSeconds)
    private suspend fun appStatus(): PocketHubPcStatus? {
        val key = pcAppToken().takeIf { it.isNotBlank() } ?: return null
        return try { pcApp?.status(key) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: PocketHubPc.Unpaired) { onUnpaired(); null }
        catch (_: Exception) { null }
    }
    suspend fun observe(): PcStatus {
        if (settings.readinessUrl.isBlank()) return PcStatus(PcPower.NOT_CONFIGURED, detail = "Set this play location's Apollo address in Settings")
        val app = appStatus()
        val probe = environment.probe()
        PocketHubPc.pcStatus(probe.ready, app)?.let { return it }
        // A failed stream probe alone cannot distinguish sleep from a network/service failure.
        val power = try { upsnap.status(settings.deviceId) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return PcStatus(PcPower.UNKNOWN, detail = "Cannot reach Apollo or read UpSnap status. Check Tailscale / sign-in.") }
        return when (power) {
            "online" -> PcStatus(PcPower.ON, detail = PocketHubPc.APOLLO_UNREACHABLE)
            "offline" -> PcStatus(PcPower.OFF, detail = "Off or asleep · reported by UpSnap")
            "waking", "pending" -> PcStatus(PcPower.WAKING, detail = "UpSnap reports the PC is starting")
            else -> PcStatus(PcPower.UNKNOWN, detail = "UpSnap has no confirmed power status")
        }
    }
}

class LiveEnvironment(private val settings: HubSettings, private val token: String, private val expectedUuid: String?) : WakeEnvironment {
    private val client = PrivateHttp.client(settings.requestSeconds)
    override suspend fun probe(): Probe = withContext(Dispatchers.IO) {
        require(settings.readinessUrl.isNotBlank()) { "Set Apollo's serverinfo URL in Settings (hserver is a different machine)" }
        PrivateEndpoints.parse(settings.readinessUrl)
        try {
            val body = PrivateHttp.text(client, Request.Builder().url(settings.readinessUrl).header("Cache-Control", "no-store").build())
            ServerInfo.check(body, expectedUuid)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (error: IOException) { Probe(false, error.message ?: "Apollo is unreachable") }
    }
    override suspend fun wake() {
        when (settings.backend) {
            WakeBackend.UPSNAP -> UpSnapApi(settings.upsnapUrl, token, settings.requestSeconds).wake(settings.deviceId)
            WakeBackend.BRIDGE -> withContext(Dispatchers.IO) {
                require(token.isNotBlank()) { "Set the private bridge wake token in Settings" }
                PrivateEndpoints.parse(settings.bridgeUrl)
                PrivateHttp.text(client, Request.Builder().url(settings.bridgeUrl.trimEnd('/') + "/v1/wake")
                    .header("Authorization", "Bearer $token").post(ByteArray(0).toRequestBody()).build())
            }
        }
    }
}
