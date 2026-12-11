package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.time.Instant

/** One Playnite game, as the gaming PC last synced it to the bridge. */
data class PcGame(val id: String, val name: String, val apolloUuid: String?, val cover: String?, val background: String?,
    val platform: String?, val source: String?, val lastPlayed: Long?, val playtimeMinutes: Long, val favorite: Boolean, val installed: Boolean, val added: Long? = null,
    val desktop: Boolean = false) {
    /** Only games that ApolloSync put into Apollo can be started from the handheld, plus Apollo's own Desktop app. */
    val playable: Boolean get() = apolloUuid != null || desktop
    val playtime: String get() = when {
        playtimeMinutes <= 0 -> "Not played yet"
        playtimeMinutes < 60 -> "$playtimeMinutes min played"
        else -> "${playtimeMinutes / 60} h played"
    }
}

/** Apollo's built-in Desktop app: streams the whole Windows desktop. Not a Playnite game, so it has no artwork or playtime. */
val DesktopApp = PcGame("desktop", "Desktop", null, null, null, "Windows", "Apollo", null, 0, false, true, desktop = true)

data class PcLibrary(val revision: String, val updatedAt: Long?, val games: List<PcGame>) {
    val images: Set<String> get() = games.flatMap { listOfNotNull(it.cover, it.background) }.toSet()
    val lastPlayed: PcGame? get() = games.filter { it.playable && it.lastPlayed != null }.maxByOrNull { it.lastPlayed!! }
}

object PcLibraryContract {
    const val MAX_MANIFEST = 4 * 1024 * 1024
    const val MAX_IMAGE = 3 * 1024 * 1024
    private val guid = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
    private val sha = Regex("[a-f0-9]{64}")

    private fun JSONObject.text(name: String, max: Int): String? = optString(name).takeUnless { isNull(name) || it.isBlank() }
        ?.trim()?.takeIf { it.length <= max && it.none(Char::isISOControl) }
    private fun JSONObject.time(name: String): Long? = text(name, 40)?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }

    /** Validates the bridge's answer. Games that fail validation are left out rather than failing the whole list. */
    fun parse(text: String): PcLibrary {
        val json = JSONObject(text)
        require(json.optInt("schema") == 1) { "The bridge sent a library format this version of PocketHub doesn't know. Update PocketHub." }
        val revision = json.getString("revision")
        require(Regex("[a-f0-9]{16,64}").matches(revision)) { "Invalid library revision" }
        val list = json.getJSONArray("games")
        val games = (0 until minOf(list.length(), 5000)).mapNotNull { index ->
            val g = list.optJSONObject(index) ?: return@mapNotNull null
            val id = g.optString("id").takeIf(guid::matches) ?: return@mapNotNull null
            val name = g.text("name", 200) ?: return@mapNotNull null
            PcGame(id.lowercase(), name, g.optString("apolloUuid").takeIf { !g.isNull("apolloUuid") && guid.matches(it) }?.uppercase(),
                g.optString("cover").takeIf { !g.isNull("cover") && sha.matches(it) }, g.optString("background").takeIf { !g.isNull("background") && sha.matches(it) },
                g.text("platform", 80), g.text("source", 80), g.time("lastPlayed"), g.optLong("playtimeMinutes").coerceIn(0L, 100_000_000L),
                g.optBoolean("favorite"), g.optBoolean("installed"), g.time("added"))
        }.distinctBy { it.id }
        return PcLibrary(revision, json.time("updatedAt"), sort(games))
    }

    /** Most recently played first, then favorites, then by name. */
    fun sort(games: List<PcGame>): List<PcGame> = games.sortedWith(compareByDescending<PcGame> { it.lastPlayed ?: Long.MIN_VALUE }
        .thenByDescending { it.favorite }.thenBy { it.name.lowercase() })

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}

/**
 * Keeps the last synced library and its artwork on the handheld, so the games show while the PC
 * sleeps or the bridge can't be reached. Artwork files are named by their SHA-256 and verified.
 */
class PcLibraryStore(private val folder: File) {
    private val manifest get() = File(folder, "library.json")
    private val images get() = File(folder, "images")

    fun cached(): PcLibrary? = runCatching { PcLibraryContract.parse(manifest.readText()) }.getOrNull()
    fun image(hash: String?): File? = hash?.let { File(images, it) }?.takeIf { it.isFile }

    /**
     * Fetches the library if it changed and any artwork still missing. Returns the current library,
     * or null when the bridge has none (the saved copy is removed too, so Home goes back to the Playnite card).
     */
    suspend fun sync(baseUrl: String, token: String): PcLibrary? = withContext(Dispatchers.IO) {
        PrivateEndpoints.parse(baseUrl)
        require(token.isNotBlank()) { "Enter the home server read token in Settings > Advanced" }
        val base = baseUrl.trim().trimEnd('/')
        val client = PrivateHttp.client(15)
        val previous = cached()
        val request = Request.Builder().url("$base/v1/library").header("Authorization", "Bearer $token")
            .apply { previous?.let { header("If-None-Match", "\"${it.revision}\"") } }.build()
        val library = PrivateHttp.response(client, request).use { response ->
            when {
                response.code == 304 && previous != null -> previous
                response.code == 404 -> null
                response.code in listOf(401, 403) -> throw IOException("The bridge refused the read token. Check Settings > Advanced > Home server.")
                !response.isSuccessful -> throw IOException("The bridge answered HTTP ${response.code}")
                else -> {
                    val bytes = response.body?.byteStream()?.use { it.readBytesBounded(PcLibraryContract.MAX_MANIFEST) } ?: throw IOException("Empty library")
                    val parsed = PcLibraryContract.parse(String(bytes, Charsets.UTF_8))
                    folder.mkdirs()
                    val temporary = File(folder, "library.part")
                    temporary.writeBytes(bytes)
                    if (!temporary.renameTo(manifest)) throw IOException("Could not save the game list")
                    parsed
                }
            }
        }
        if (library == null) { folder.deleteRecursively(); return@withContext null }
        images.mkdirs()
        val wanted = library.images
        images.listFiles()?.forEach { if (it.name !in wanted) it.delete() }
        for (hash in wanted) {
            currentCoroutineContext().ensureActive()
            if (File(images, hash).isFile) continue
            try { download(client, base, token, hash) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { } // Missing artwork is retried on the next sync; the game still shows.
        }
        library
    }

    private suspend fun download(client: okhttp3.OkHttpClient, base: String, token: String, hash: String) {
        val request = Request.Builder().url("$base/v1/library/images/$hash").header("Authorization", "Bearer $token").build()
        val bytes = PrivateHttp.response(client, request).use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            response.body?.byteStream()?.use { it.readBytesBounded(PcLibraryContract.MAX_IMAGE) } ?: throw IOException("Empty image")
        }
        if (PcLibraryContract.sha256(bytes) != hash) throw IOException("Artwork does not match its hash")
        val temporary = File(images, "$hash.part")
        temporary.writeBytes(bytes)
        if (!temporary.renameTo(File(images, hash))) temporary.delete()
    }
}
