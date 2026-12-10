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
        PrivateHttp.text(client, Request.Builder().url(endpoint("/api/upsnap/wake/$device?async=true"))
            .header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build(), 262_144)
        Unit
    }
    /** Sleeps, restarts or shuts down the PC through UpSnap ("sleep", "reboot" or "shutdown"). */
    suspend fun power(device: String, action: String) = withContext(Dispatchers.IO) {
        require(action in setOf("sleep", "reboot", "shutdown"))
        require(Regex("[a-zA-Z0-9_-]{1,80}").matches(device)) { "Select the Apollo device in Settings" }
        require(token.isNotBlank()) { "Sign in to UpSnap in Settings first" }
        // A mutation like wake: sent once, never retried. UpSnap runs it in the background and answers at once.
        PrivateHttp.text(client, Request.Builder().url(endpoint("/api/upsnap/$action/$device?async=true"))
            .header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build(), 262_144)
        Unit
    }
    suspend fun status(device: String): String = withContext(Dispatchers.IO) {
        require(Regex("[a-zA-Z0-9_-]{1,80}").matches(device)) { "Select Apollo in Settings" }
        require(token.isNotBlank()) { "Sign in to this UpSnap address in Settings" }
        val raw = PrivateHttp.text(client, Request.Builder().url(endpoint("/api/collections/devices/records/$device"))
            .header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build(), 262_144)
        JSONObject(raw).optString("status").lowercase(java.util.Locale.ROOT)
    }
}

class LivePcStatus(private val settings: HubSettings, private val token: String, private val expectedUuid: String?) {
    private val environment = LiveEnvironment(settings, "", expectedUuid)
    private val upsnap = UpSnapApi(settings.upsnapUrl, token, settings.requestSeconds)
    suspend fun observe(): PcStatus {
        if (settings.readinessUrl.isBlank()) return PcStatus(PcPower.NOT_CONFIGURED, detail = "Set this play location's Apollo address in Settings")
        val probe = environment.probe()
        if (probe.ready) return PcStatus(PcPower.ON, true, "Apollo is ready to stream")
        // A failed stream probe alone cannot distinguish sleep from a network/service failure.
        val power = try { upsnap.status(settings.deviceId) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { return PcStatus(PcPower.UNKNOWN, detail = "Cannot reach Apollo or read UpSnap status. Check Tailscale / sign-in.") }
        return when (power) {
            "online" -> PcStatus(PcPower.ON, detail = "PC is on. Streaming service is not reachable on this route.")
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
