package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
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
import java.io.FileOutputStream
import java.io.IOException
import java.security.MessageDigest
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.DiscSet

/**
 * A console on the RomM server. [romCount] and [updatedAt] come from RomM's platform list, so comparing two lists
 * tells whether the catalogue changed (games added, removed or rescanned) without reading every game.
 */
data class ServerPlatform(val id: Long, val slug: String, val name: String, val romCount: Int = -1, val updatedAt: String = "") {
    fun json() = JSONObject().put("id", id).put("slug", slug).put("name", name).put("romCount", romCount).put("updatedAt", updatedAt)
    companion object {
        fun parse(j: JSONObject): ServerPlatform? = runCatching {
            val slug = ConsoleLibrary.slug(j.getString("slug"))
            ServerPlatform(j.getLong("id"), slug, j.optString("name").takeUnless { it.isBlank() || it == "null" }?.take(100) ?: ConsoleLibrary.name(slug),
                j.optInt("rom_count", j.optInt("romCount", -1)), j.optString("updated_at", j.optString("updatedAt", "")).takeUnless { it == "null" }.orEmpty().take(40))
        }.getOrNull()?.takeIf { it.id > 0 }
    }
}
data class ServerCatalog(val platforms: List<ServerPlatform>, val games: List<ServerGame>)

/** One file of a game on the RomM server. */
data class ServerFile(val id: Long, val name: String, val size: Long, val sha1: String, val md5: String) {
    val hash: String get() = sha1.ifBlank { md5 }
    val algorithm: String get() = if (sha1.isNotBlank()) "SHA-1" else "MD5"
    fun json() = JSONObject().put("id", id).put("name", name).put("size", size).put("sha1", sha1).put("md5", md5)
    companion object {
        fun cached(j: JSONObject) = ServerFile(j.getLong("id"), j.getString("name"), j.getLong("size"), j.getString("sha1"), j.getString("md5"))
    }
}

/** [files] is filled only for a game made of several files; [size] is then their total and [sha1] stands for all of them. */
data class ServerGame(val id: Long, val fileId: Long, val title: String, val fileName: String, val size: Long,
    val sha1: String, val md5: String, val summary: String, val genres: String, val cover: String,
    val platformSlug: String = "gba", val platformName: String = "Game Boy Advance", val screenshot: String = "", val year: String = "", val transferSupported: Boolean = true,
    val files: List<ServerFile> = emptyList()) {
    val hash: String get() = sha1.ifBlank { md5 }
    val algorithm: String get() = if (sha1.isNotBlank()) "SHA-1" else "MD5"
    val key: String get() = "$id-$hash"
    val canDownload: Boolean get() = hash.isNotBlank() && transferSupported && fileId > 0 && size in 1..RommContract.MAX_ROM
    /** What to download: the game's one file, or each of its [files]. */
    val downloads: List<ServerFile> get() = files.ifEmpty { listOf(ServerFile(fileId, fileName, size, sha1, md5)) }
    fun json() = JSONObject().put("id", id).put("fileId", fileId).put("title", title).put("fileName", fileName)
        .put("size", size).put("sha1", sha1).put("md5", md5).put("summary", summary).put("genres", genres).put("cover", cover)
        .put("platformSlug", platformSlug).put("platformName", platformName).put("screenshot", screenshot).put("year", year).put("transferSupported", transferSupported)
        .apply { if (files.isNotEmpty()) put("files", JSONArray(files.map { it.json() })) }
    companion object {
        fun cached(j: JSONObject) = ServerGame(j.getLong("id"), j.getLong("fileId"), j.getString("title"), j.getString("fileName"),
            j.getLong("size"), j.getString("sha1"), j.getString("md5"), j.getString("summary"), j.getString("genres"), j.getString("cover"),
            ConsoleLibrary.slug(j.optString("platformSlug", "gba")), j.optString("platformName", "Game Boy Advance"), j.optString("screenshot"), j.optString("year"), j.optBoolean("transferSupported", true),
            j.optJSONArray("files")?.let { a -> (0 until a.length()).map { ServerFile.cached(a.getJSONObject(it)) } }.orEmpty())
    }
}

object RommContract {
    /** Larger than any disc; free space is checked before a download. */
    const val MAX_ROM = 64L * 1024 * 1024 * 1024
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
    fun download(base: HttpUrl, game: ServerGame, file: ServerFile = game.downloads.first()): HttpUrl = base.newBuilder().addPathSegments("api/roms").addPathSegment(game.id.toString())
        .addPathSegment("content").addPathSegment(file.name).addQueryParameter("file_ids", file.id.toString()).build()
    private fun safeName(name: String) = name.length in 1..200 && name.none { it == '/' || it == '\\' || it.isISOControl() } && name !in listOf(".", "..")
    private fun hash(j: JSONObject, field: String, length: Int): String =
        j.optString(field).lowercase(java.util.Locale.ROOT).takeIf { Regex("[a-f0-9]{$length}").matches(it) }.orEmpty()

    /** The files of a multi-file game when it can be downloaded as one: hashed, side by side and with one way to open it. */
    private fun discFiles(slug: String, title: String, candidates: List<JSONObject>): List<ServerFile> {
        if (candidates.size !in 2..DiscSet.MAX_FILES || !ConsoleLibrary.takesFolders(slug)) return emptyList()
        val files = candidates.map { ServerFile(it.optLong("id"), it.optString("file_name"), it.optLong("file_size_bytes"), hash(it, "sha1_hash", 40), hash(it, "md5_hash", 32)) }
        val usable = files.all { safeName(it.name) && it.id > 0 && it.size > 0 && it.hash.isNotBlank() } &&
            files.distinctBy { it.name.lowercase(java.util.Locale.ROOT) }.size == files.size &&
            candidates.distinctBy { it.optString("file_path") }.size == 1
        return if (usable && DiscSet.of(files.map { it.name }, title) != null) files else emptyList()
    }
    fun parse(j: JSONObject): ServerGame? {
        val slug = runCatching { ConsoleLibrary.slug(j.getString("platform_slug")) }.getOrNull() ?: return null
        if (j.optBoolean("missing_from_fs")) return null
        val files = j.optJSONArray("files") ?: JSONArray()
        val candidates = (0 until files.length()).mapNotNull { files.optJSONObject(it) }.filter {
            !it.optBoolean("missing_from_fs") && it.optString("category", "game") in listOf("game", "null", "")
        }
        // Consoles with one kind of ROM file: a manual or patch next to the game doesn't make it a multi-file game.
        val only = candidates.singleOrNull()?.takeIf { !j.optBoolean("has_multiple_files") }
            ?: candidates.takeIf { it.size > 1 && !ConsoleLibrary.takesFolders(slug) }?.singleOrNull { ConsoleLibrary.accepts(slug, it.optString("file_name")) }
        val f = only ?: candidates.firstOrNull() ?: JSONObject()
        val name = f.optString("file_name", j.optString("fs_name"))
        val size = f.optLong("file_size_bytes", j.optLong("fs_size_bytes"))
        if (!safeName(name)) return null
        val id = j.optLong("id"); val fileId = f.optLong("id")
        if (id <= 0) return null
        // The game's own hash covers all its files, so it only stands in for a single one.
        fun hash(field: String, length: Int): String = hash(f, field, length).ifBlank { if (candidates.size > 1) "" else hash(j, field, length) }
        val title = j.optString("name").takeUnless { it.isBlank() || it == "null" } ?: name.substringBeforeLast('.')
        val metadata = j.optJSONObject("metadatum")
        val genres = metadata?.optJSONArray("genres")
        val year = metadata?.optLong("first_release_date", 0)?.takeIf { it > 0 }?.let { millis ->
            runCatching { java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneOffset.UTC).year.toString() }.getOrDefault("")
        }.orEmpty()
        return ServerGame(id, fileId, title.take(200), name, size, hash("sha1_hash", 40), hash("md5_hash", 32),
            j.optString("summary").takeUnless { it == "null" }.orEmpty().take(4000),
            genres?.let { a -> (0 until minOf(a.length(), 12)).map { a.optString(it).take(60) }.joinToString(" / ") }.orEmpty(),
            j.optString("path_cover_small").takeUnless { it.isBlank() || it == "null" }
                ?: j.optString("path_cover_large").takeUnless { it == "null" }.orEmpty(),
            platformSlug = slug, platformName = ConsoleLibrary.name(slug),
            screenshot = j.optJSONArray("merged_screenshots")?.optString(0)?.takeIf { it != "null" && it.length <= 1024 }.orEmpty(), year = year,
            transferSupported = only != null && ConsoleLibrary.accepts(slug, name)
        ).let { game -> game.copy(cover = game.cover.takeIf { it.length <= 1024 }.orEmpty()) }.let { game ->
            val folder = j.optString("fs_name").takeIf { it != "null" && safeName(it) } ?: "game-$id"
            val files = if (only == null) discFiles(slug, folder, candidates) else emptyList()
            if (files.isEmpty()) game else game.copy(fileName = folder, size = files.sumOf { it.size }, transferSupported = true, files = files, md5 = "",
                sha1 = digest("SHA-1", files.sortedBy { it.name }.joinToString("\n") { "${it.name}:${it.hash}" }.toByteArray()))
        }
    }
    fun digest(algorithm: String, bytes: ByteArray): String = MessageDigest.getInstance(algorithm).digest(bytes).joinToString("") { "%02x".format(it) }
}

class RommClient(private val client: OkHttpClient = PrivateHttp.client(20)) {
    private companion object {
        const val PAGE = 200
        const val PARALLEL_PAGES = 4
        const val MAX_GAMES = 5_000
        const val MAX_STALLS = 6
        const val RETRY_MS = 1_500L
    }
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
    suspend fun platforms(base: HttpUrl, token: String): List<ServerPlatform> = withContext(Dispatchers.IO) {
        val probeClient = client.newBuilder().callTimeout(5, java.util.concurrent.TimeUnit.SECONDS).build()
        val array = JSONArray(PrivateHttp.text(probeClient, request(base.newBuilder().addPathSegments("api/platforms").build(), token), 1_048_576))
        (0 until minOf(array.length(), 1000)).mapNotNull { ServerPlatform.parse(array.getJSONObject(it)) }.distinctBy { it.slug }
    }
    suspend fun catalog(base: HttpUrl, token: String): List<ServerGame> = library(base, token).games
    suspend fun library(base: HttpUrl, token: String): ServerCatalog = withContext(Dispatchers.IO) {
        val platforms = platforms(base, token)
        val names = platforms.associate { it.slug to it.name }
        suspend fun page(offset: Int): JSONObject {
            val url = base.newBuilder().addPathSegments("api/roms")
                .addQueryParameter("limit", PAGE.toString()).addQueryParameter("offset", offset.toString()).addQueryParameter("with_files", "true")
                .addQueryParameter("with_provider_metadata", "false").addQueryParameter("with_char_index", "false").addQueryParameter("with_rom_id_index", "false").build()
            return JSONObject(PrivateHttp.text(client, request(url, token), 8 * 1024 * 1024))
        }
        fun games(response: JSONObject): List<ServerGame> {
            val items = response.getJSONArray("items")
            return (0 until items.length()).mapNotNull { i -> RommContract.parse(items.getJSONObject(i)) }
                .map { game -> game.copy(platformName = names[game.platformSlug] ?: game.platformName) }
        }
        // The first page says how many there are; the rest are read a few at a time instead of one after another.
        val first = page(0)
        val total = first.optLong("total", -1)
        if (total > MAX_GAMES) error("The catalogue exceeds 5,000 entries. Narrow the server library first.")
        val firstGames = games(first)
        val rest = if (total < 0) {
            // An older RomM without a total: page on until a short page.
            val more = mutableListOf<ServerGame>()
            var offset = first.getJSONArray("items").length()
            var last = offset
            while (last == PAGE) {
                check(offset < MAX_GAMES) { "The catalogue exceeds 5,000 entries. Narrow the server library first." }
                val response = page(offset); last = response.getJSONArray("items").length()
                more += games(response); offset += last
            }
            more
        } else {
            val gate = kotlinx.coroutines.sync.Semaphore(PARALLEL_PAGES)
            kotlinx.coroutines.coroutineScope {
                (PAGE until total.toInt() step PAGE).map { offset -> async { gate.withPermit { games(page(offset)) } } }.awaitAll().flatten()
            }
        }
        val result = linkedMapOf<Long, ServerGame>()
        (firstGames + rest).forEach { result[it.id] = it }
        ServerCatalog(platforms, result.values.toList())
    }
    /**
     * Downloads [file] of [game] into [destination] and checks it. A dropped connection continues where it stopped,
     * and gives up after [MAX_STALLS] tries in a row without a new byte. What arrived so far is then kept, so the
     * next call continues from there; a cancelled or wrong file is deleted.
     */
    suspend fun download(base: HttpUrl, token: String, game: ServerGame, destination: File, file: ServerFile = game.downloads.first(), progress: (Long) -> Unit): File = withContext(Dispatchers.IO) {
        require(game.canDownload) { "Run a RomM scan with hash calculation before downloading this game." }
        // After a drop OkHttp tries the server's other addresses first, and only with retries on does it come back to the good one.
        val patient = client.newBuilder().retryOnConnectionFailure(true).callTimeout(0, java.util.concurrent.TimeUnit.SECONDS).readTimeout(30, java.util.concurrent.TimeUnit.SECONDS).build()
        var keep = false
        try {
            var best = destination.length()
            var stalls = 0
            while (destination.length() != file.size) {
                try { fetch(patient, base, token, game, file, destination, progress) } catch (dropped: IOException) {
                    currentCoroutineContext().ensureActive()
                    if (destination.length() > best) { best = destination.length(); stalls = 0 }
                    if (++stalls >= MAX_STALLS) { keep = true; throw IOException("Download was interrupted. Retry when connected; it continues where it stopped.", dropped) }
                    delay(RETRY_MS * stalls)
                }
            }
            val coroutine = currentCoroutineContext()
            check(destination.inputStream().use { RomHash.matches(it, file.name, file.algorithm, file.hash) { coroutine.ensureActive() } }) {
                "ROM checksum failed. No game was installed; refresh and retry."
            }
            keep = true
            destination
        } finally { activeDownload = null; if (!keep) destination.delete() }
    }

    /** One request for what [destination] is still missing. */
    private suspend fun fetch(client: OkHttpClient, base: HttpUrl, token: String, game: ServerGame, file: ServerFile, destination: File, progress: (Long) -> Unit) {
        if (destination.length() > file.size) destination.delete()
        val start = destination.length()
        val request = request(RommContract.download(base, game, file), token).newBuilder().apply { if (start > 0) header("Range", "bytes=$start-") }.build()
        PrivateHttp.response(client, request).also { activeDownload = it }.use { response ->
            // The proxy in front of RomM answers these while RomM restarts.
            if (response.code in 502..504) throw IOException("HTTP ${response.code}")
            val resumed = response.code == 206 && response.header("Content-Range").orEmpty().startsWith("bytes $start-")
            check(response.code == 200 || resumed) { "Download returned HTTP ${response.code}. Check RomM and its read permissions." }
            val body = response.body ?: throw IOException("Empty download response.")
            // A server that can't continue sends the whole file again.
            var count = if (resumed) start else 0L
            check(body.contentLength() == -1L || body.contentLength() == file.size - count) { "ROM size changed on the server. Refresh the catalogue." }
            body.byteStream().use { input -> FileOutputStream(destination, resumed).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    count += read
                    check(count <= file.size) { "Download exceeded its expected size." }
                    output.write(buffer, 0, read); progress(count)
                }
                output.fd.sync()
            } }
            if (count < file.size) throw IOException("The connection closed early.")
        }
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
