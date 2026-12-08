package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest

data class ServerGame(val id: Long, val fileId: Long, val title: String, val fileName: String, val size: Long,
    val sha1: String, val md5: String, val summary: String, val genres: String, val cover: String) {
    val hash: String get() = sha1.ifBlank { md5 }
    val algorithm: String get() = if (sha1.isNotBlank()) "SHA-1" else "MD5"
    val key: String get() = "$id-$hash"
    val canDownload: Boolean get() = hash.isNotBlank()
    fun json() = JSONObject().put("id", id).put("fileId", fileId).put("title", title).put("fileName", fileName)
        .put("size", size).put("sha1", sha1).put("md5", md5).put("summary", summary).put("genres", genres).put("cover", cover)
    companion object {
        fun cached(j: JSONObject) = ServerGame(j.getLong("id"), j.getLong("fileId"), j.getString("title"), j.getString("fileName"),
            j.getLong("size"), j.getString("sha1"), j.getString("md5"), j.getString("summary"), j.getString("genres"), j.getString("cover"))
    }
}

object RommContract {
    const val MAX_ROM = 64L * 1024 * 1024
    fun base(value: String): HttpUrl {
        val uri = PrivateEndpoints.parse(value)
        require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") { "Use the RomM server address without a subpath." }
        return value.trim().trimEnd('/').toHttpUrl()
    }
    fun source(base: HttpUrl): String = digest("SHA-256", base.toString().toByteArray()).take(16)
    fun credential(value: String): Boolean = Regex("rmm_[a-fA-F0-9]{64}").matches(value)
    fun cover(base: HttpUrl, path: String): HttpUrl? {
        if (path.length > 1024) return null
        val url = base.resolve(path) ?: return null
        return url.takeIf { it.scheme == base.scheme && it.host == base.host && it.port == base.port &&
            it.username.isEmpty() && it.password.isEmpty() && it.fragment == null && it.encodedPath.startsWith("/assets/romm/resources/") }
    }
    fun download(base: HttpUrl, game: ServerGame): HttpUrl = base.newBuilder().addPathSegments("api/roms").addPathSegment(game.id.toString())
        .addPathSegment("content").addPathSegment(game.fileName).addQueryParameter("file_ids", game.fileId.toString()).build()
    fun parse(j: JSONObject): ServerGame? {
        if (j.optString("platform_slug") != "gba" || j.optBoolean("has_multiple_files") || j.optBoolean("missing_from_fs")) return null
        val files = j.optJSONArray("files") ?: return null
        val candidates = (0 until files.length()).mapNotNull { files.optJSONObject(it) }.filter {
            it.optString("file_name").endsWith(".gba", true) && !it.optBoolean("missing_from_fs") && it.optString("category", "game") in listOf("game", "null", "")
        }
        if (candidates.size != 1) return null
        val f = candidates.single()
        val name = f.optString("file_name")
        val size = f.optLong("file_size_bytes")
        if (name.length !in 5..200 || name.any { it == '/' || it == '\\' || it.isISOControl() } || name in listOf(".", "..") || size !in 1..MAX_ROM) return null
        val id = j.optLong("id"); val fileId = f.optLong("id")
        if (id <= 0 || fileId <= 0) return null
        fun hash(field: String, length: Int): String {
            val own = f.optString(field).lowercase(java.util.Locale.ROOT)
            val fallback = j.optString(field).lowercase(java.util.Locale.ROOT)
            return listOf(own, fallback).firstOrNull { Regex("[a-f0-9]{$length}").matches(it) }.orEmpty()
        }
        val title = j.optString("name").takeUnless { it.isBlank() || it == "null" } ?: name.dropLast(4)
        val genres = j.optJSONObject("metadatum")?.optJSONArray("genres")
        return ServerGame(id, fileId, title.take(200), name, size, hash("sha1_hash", 40), hash("md5_hash", 32),
            j.optString("summary").takeUnless { it == "null" }.orEmpty().take(4000),
            genres?.let { a -> (0 until minOf(a.length(), 12)).map { a.optString(it).take(60) }.joinToString(" / ") }.orEmpty(),
            j.optString("path_cover_small").takeUnless { it.isBlank() || it == "null" }
                ?: j.optString("path_cover_large").takeUnless { it == "null" }.orEmpty()).let { game -> game.copy(cover = game.cover.takeIf { it.length <= 1024 }.orEmpty()) }
    }
    fun digest(algorithm: String, bytes: ByteArray): String = MessageDigest.getInstance(algorithm).digest(bytes).joinToString("") { "%02x".format(it) }
}

class RommClient(private val client: OkHttpClient = PrivateHttp.client(20)) {
    @Volatile private var activeDownload: okhttp3.Response? = null
    fun cancelDownload() { activeDownload?.close() }
    private fun request(url: HttpUrl, token: String) = Request.Builder().url(url).header("Authorization", "Bearer $token").build()
    suspend fun exchange(base: HttpUrl, code: String): String = withContext(Dispatchers.IO) {
        val normalized = code.replace("-", "").replace(" ", "").uppercase(java.util.Locale.ROOT)
        require(Regex("[A-Z0-9]{8}").matches(normalized)) { "Enter the 8-character RomM pairing code or its rmm_ API token." }
        val body = JSONObject().put("code", normalized).toString().toRequestBody("application/json".toMediaType())
        val raw = PrivateHttp.text(client, Request.Builder().url(base.newBuilder().addPathSegments("api/client-tokens/exchange").build()).post(body).build(), 16_384)
        JSONObject(raw).getString("raw_token").also { check(RommContract.credential(it)) { "RomM returned an unsupported token." } }
    }
    suspend fun catalog(base: HttpUrl, token: String): List<ServerGame> = withContext(Dispatchers.IO) {
        val platforms = JSONArray(PrivateHttp.text(client, request(base.newBuilder().addPathSegment("api").addPathSegment("platforms").build(), token), 1_048_576))
        val platform = (0 until platforms.length()).map { platforms.getJSONObject(it) }.firstOrNull { it.optString("slug") == "gba" } ?: return@withContext emptyList()
        val result = linkedMapOf<Long, ServerGame>()
        var offset = 0
        repeat(50) {
            val url = base.newBuilder().addPathSegments("api/roms").addQueryParameter("platform_ids", platform.getLong("id").toString())
                .addQueryParameter("limit", "100").addQueryParameter("offset", offset.toString()).addQueryParameter("with_files", "true")
                .addQueryParameter("with_provider_metadata", "false").addQueryParameter("with_char_index", "false").addQueryParameter("with_rom_id_index", "false").build()
            val response = JSONObject(PrivateHttp.text(client, request(url, token), 4 * 1024 * 1024))
            val page = response.getJSONArray("items")
            for (i in 0 until page.length()) RommContract.parse(page.getJSONObject(i))?.let { game -> result[game.id] = game }
            val total = response.optLong("total", -1)
            if (page.length() < 100 || (total >= 0 && offset + page.length() >= total)) return@withContext result.values.toList()
            offset += page.length()
        }
        error("The GBA catalogue exceeds 5,000 entries. Narrow the server library first.")
    }
    suspend fun download(base: HttpUrl, token: String, game: ServerGame, destination: File, progress: (Long) -> Unit): File = withContext(Dispatchers.IO) {
        require(game.canDownload) { "Run a RomM scan with hash calculation before downloading this game." }
        val hash = MessageDigest.getInstance(game.algorithm)
        var count = 0L
        // A private .part file is never handed to the emulator or added to the GBA folder.
        try {
            PrivateHttp.response(client.newBuilder().callTimeout(5, java.util.concurrent.TimeUnit.MINUTES).readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build(), request(RommContract.download(base, game), token)).also { activeDownload = it }.use { response ->
                check(response.code == 200) { "Download returned HTTP ${response.code}. Check RomM and its read permissions." }
                val body = response.body ?: error("Empty download response.")
                check(body.contentLength() == -1L || body.contentLength() == game.size) { "ROM size changed on the server. Refresh the catalogue." }
                body.byteStream().use { input -> destination.outputStream().use { output ->
                    val buffer = ByteArray(32_768)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer); if (read < 0) break
                        count += read
                        check(count <= game.size && count <= RommContract.MAX_ROM) { "Download exceeded its expected size." }
                        output.write(buffer, 0, read); hash.update(buffer, 0, read); progress(count)
                    }
                    output.fd.sync()
                } }
            }
            check(count == game.size) { "Download was interrupted. Retry when connected." }
            val actual = hash.digest().joinToString("") { "%02x".format(it) }
            check(actual == game.hash) { "ROM checksum failed. No game was installed; refresh and retry." }
            destination
        } catch (e: Exception) { destination.delete(); throw e } finally { activeDownload = null }
    }
    suspend fun cover(base: HttpUrl, token: String, game: ServerGame, destination: File): File? = withContext(Dispatchers.IO) {
        val url = RommContract.cover(base, game.cover) ?: return@withContext null
        val temp = File(destination.parentFile, "${destination.name}.part")
        try {
            PrivateHttp.response(client, request(url, token)).use { response ->
                if (!response.isSuccessful) return@withContext null
                val input = response.body?.byteStream() ?: return@withContext null
                temp.writeBytes(input.use { it.readBytesBounded(2 * 1024 * 1024) })
            }
            check(temp.renameTo(destination))
            destination
        } finally { temp.delete() }
    }
}
