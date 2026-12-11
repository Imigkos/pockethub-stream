package com.pockethub.launcher.data

import android.content.Context
import com.limelight.Game
import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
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

    /** Returns how many sessions were sent. Keeps them for next time if hserver can't be reached. */
    suspend fun upload(context: Context, baseUrl: String, token: String): Int = withContext(Dispatchers.IO) {
        if (baseUrl.isBlank() || token.isBlank()) return@withContext 0
        val pending = File(context.filesDir, Game.SESSION_STATS_FILE)
        if (!pending.isFile || pending.length() == 0L) return@withContext 0
        // Move the file aside first, so a stream ending meanwhile starts a fresh one instead of being lost.
        val sending = File(context.filesDir, Game.SESSION_STATS_FILE + ".sending")
        if (!sending.exists() && !pending.renameTo(sending)) return@withContext 0
        val rows = sending.readLines().mapNotNull { line -> runCatching { JSONObject(line) }.getOrNull() }.takeLast(MAX_BATCH)
        if (rows.isEmpty()) { sending.delete(); return@withContext 0 }
        PrivateEndpoints.parse(baseUrl)
        val body = JSONObject().put("sessions", JSONArray(rows)).toString()
        val request = Request.Builder().url(baseUrl.trim().trimEnd('/') + "/v1/stream-stats")
            .header("Authorization", "Bearer $token")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        PrivateHttp.text(PrivateHttp.client(10), request)
        sending.delete()
        rows.size
    }
}
