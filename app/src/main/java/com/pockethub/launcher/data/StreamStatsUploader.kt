package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Sends the stream screen's finished-session stats to hserver (POST /v1/stream-stats), for tuning stream settings later.
 * Sessions wait in a file until hserver takes them, so a stream played away from hserver is sent next time.
 */
object StreamStatsUploader {
    private const val MAX_BATCH = 200

    /**
     * Sends the sessions the stream screen appended to [pending] (one JSON object per line). Returns how many were sent;
     * they stay on the handheld for next time if hserver can't be reached.
     */
    suspend fun upload(pending: File, baseUrl: String, token: String, client: OkHttpClient = PrivateHttp.client(10)): Int = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank() || token.isBlank()) return@withContext 0
        // A batch that failed last time is sent before newer sessions.
        val sending = File(pending.parentFile, pending.name + ".sending")
        if (!sending.exists()) {
            if (!pending.isFile || pending.length() == 0L) return@withContext 0
            // Move the file aside first, so a stream ending meanwhile starts a fresh one instead of being lost.
            if (!pending.renameTo(sending)) return@withContext 0
        }
        val rows = sending.readLines().mapNotNull { line -> runCatching { JSONObject(line) }.getOrNull() }.takeLast(MAX_BATCH)
        if (rows.isEmpty()) { sending.delete(); return@withContext 0 }
        PrivateEndpoints.parse(baseUrl)
        val body = JSONObject().put("sessions", JSONArray(rows)).toString()
        val request = Request.Builder().url(baseUrl.trim().trimEnd('/') + "/v1/stream-stats")
            .header("Authorization", "Bearer $token")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        PrivateHttp.text(client, request)
        sending.delete()
        rows.size
    }
}
