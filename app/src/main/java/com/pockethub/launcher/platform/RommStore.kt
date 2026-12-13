package com.pockethub.launcher.platform

import android.content.Context
import android.os.StatFs
import android.util.AtomicFile
import com.pockethub.launcher.data.RommClient
import com.pockethub.launcher.data.RommContract
import com.pockethub.launcher.data.SecretVault
import com.pockethub.launcher.data.ServerGame
import com.pockethub.launcher.data.ServerPlatform
import com.pockethub.launcher.data.ServerCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import com.pockethub.launcher.data.readBytesBounded
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import okhttp3.HttpUrl

data class GameEntry(val key: String, val title: String, val local: GbaGame?, val remote: ServerGame?, val owned: Boolean, val favorite: Boolean) {
    val platformSlug: String get() = remote?.platformSlug ?: local?.platformSlug ?: "gba"
}
/** Local mode never exposes a remote-only game, including during an outage. */
fun libraryEntries(state: RommState, local: Boolean): List<GameEntry> = state.entries.filter { if (local) it.local != null else it.remote != null }
data class RommState(val address: String = "", val games: List<ServerGame> = emptyList(), val entries: List<GameEntry> = emptyList(),
    val lastSync: Long = 0, val online: Boolean = false, val note: String = "Local library", val freeBytes: Long = 0, val platforms: List<ServerPlatform> = emptyList())
data class RomTransfer(val key: String = "", val bytes: Long = 0, val total: Long = 0, val phase: String = "")

class RommStore(private val context: Context, private val library: GbaLibrary, private val client: RommClient = RommClient()) {
    private val preferences = context.getSharedPreferences("emulation-server", Context.MODE_PRIVATE)
    private val vault = SecretVault(context)
    // Recreated on use: the store can outlive its folder (cleared storage, or created before a reset).
    private val root get() = File(context.filesDir, "emulation-server").apply { mkdirs() }
    private val covers get() = File(root, "covers").apply { mkdirs() }
    init { File(root, "download.part").delete() }
    private val coverMutex = Mutex()
    private var catalogSnapshot: RommState? = null
    private val cache get() = AtomicFile(File(root, "catalog.json"))
    val address: String get() = preferences.getString("address", "").orEmpty()
    private fun credentialKey(base: HttpUrl) = "romm-library:${RommContract.source(base)}"
    private fun token(base: HttpUrl) = vault.get(credentialKey(base))
    private fun records() = runCatching { JSONObject(preferences.getString("installed", "{}").orEmpty()) }.getOrDefault(JSONObject())
    private fun favorites() = preferences.getStringSet("favorites", emptySet()).orEmpty()
    fun source(): String = RommContract.source(RommContract.base(address))
    fun key(game: ServerGame): String = "server:${source()}:${game.key}"
    fun record(key: String) = records().optJSONObject(key)
    private fun putRecord(key: String, game: GbaGame, remote: ServerGame, owned: Boolean) {
        val records = records().put(key, JSONObject().put("documentId", game.documentId).put("title", remote.title).put("owned", owned).put("hash", remote.hash).put("algorithm", remote.algorithm))
        preferences.edit().putString("installed", records.toString()).apply()
    }
    suspend fun cached(): RommState = withContext(Dispatchers.IO) {
        if (address.isBlank()) return@withContext RommState(freeBytes = StatFs(context.filesDir.path).availableBytes)
        catalogSnapshot?.takeIf { it.address == address }?.let { return@withContext it }
        val j = runCatching { JSONObject(cache.openRead().use { it.readBytesBounded(32 * 1024 * 1024).toString(Charsets.UTF_8) }) }.getOrNull()
        val entries = j?.takeIf { it.optString("source") == source() }?.optJSONArray("games")
        val games = runCatching { entries?.let { a -> (0 until minOf(a.length(), 5000)).map { ServerGame.cached(a.getJSONObject(it)) } }.orEmpty() }.getOrDefault(emptyList())
        val platforms = j?.optJSONArray("platforms")?.let { a -> (0 until minOf(a.length(), 1000)).mapNotNull { ServerPlatform.parse(a.getJSONObject(it)) } }.orEmpty()
        RommState(address, games, lastSync = j?.optLong("synced") ?: 0, note = if (games.isEmpty()) "Connect and sync RomM" else "Offline", freeBytes = StatFs(context.filesDir.path).availableBytes, platforms = platforms).also { catalogSnapshot = it }
    }
    private fun saveCatalog(catalog: ServerCatalog) {
        library.rememberPlatforms(catalog.platforms.map { it.slug } + catalog.games.map { it.platformSlug })
        val synced = System.currentTimeMillis()
        val output = cache.startWrite()
        try {
            // Write one game at a time instead of materialising another whole catalogue.
            val writer = output.bufferedWriter(Charsets.UTF_8)
            writer.write("{\"source\":${JSONObject.quote(source())},\"synced\":$synced,\"games\":[")
            catalog.games.forEachIndexed { index, game -> if (index > 0) writer.write(","); writer.write(game.json().toString()) }
            writer.write("],\"platforms\":[")
            catalog.platforms.forEachIndexed { index, platform -> if (index > 0) writer.write(","); writer.write(platform.json().toString()) }
            writer.write("]}"); writer.flush(); cache.finishWrite(output)
            catalogSnapshot = RommState(address, catalog.games, lastSync = synced, note = "Offline", platforms = catalog.platforms)
        } catch (e: Exception) { cache.failWrite(output); throw e }
    }
    suspend fun connect(rawAddress: String, rawCredential: String): RommState {
        val base = RommContract.base(rawAddress)
        val credential = if (RommContract.credential(rawCredential.trim())) rawCredential.trim() else client.exchange(base, rawCredential.trim())
        val games = client.library(base, credential)
        withContext(Dispatchers.IO) {
            val previous = address.takeIf { it.isNotBlank() }?.let(RommContract::base)
            if (address != base.toString() || token(base) != credential) { cache.delete(); covers.listFiles()?.forEach { it.delete() } }
            vault.put(credentialKey(base), credential)
            check(preferences.edit().putString("address", base.toString()).commit()) { "Could not save server settings." }
            if (previous != null && previous != base) vault.put(credentialKey(previous), "")
            vault.put("romm-library", "")
            saveCatalog(games)
        }
        return cached().copy(online = true, note = "Server catalogue synced")
    }
    suspend fun sync(): RommState {
        check(address.isNotBlank()) { "Connect RomM in Library setup first." }
        val base = RommContract.base(address)
        val games = client.library(base, token(base))
        withContext(Dispatchers.IO) { saveCatalog(games) }
        return cached().copy(online = true, note = "Server catalogue synced")
    }
    suspend fun disconnect() = withContext(Dispatchers.IO) {
        address.takeIf { it.isNotBlank() }?.let { vault.put(credentialKey(RommContract.base(it)), "") }
        vault.put("romm-library", ""); preferences.edit().remove("address").apply(); catalogSnapshot = null; cache.delete(); covers.listFiles()?.forEach { it.delete() }
    }
    suspend fun probe(): List<ServerPlatform> {
        check(address.isNotBlank())
        val base = RommContract.base(address)
        return client.platforms(base, token(base))
    }
    suspend fun merge(local: List<GbaGame>, server: RommState): RommState = withContext(Dispatchers.IO) {
        val remaining = local.associateBy { it.documentId }.toMutableMap()
        val candidates = local.groupBy { Triple(it.platformSlug, it.fileName, it.size) }
        val prefix = if (server.games.isNotEmpty()) "server:${source()}:" else ""
        val serverKeys = server.games.mapTo(HashSet()) { "$prefix${it.key}" }
        val pinned = favorites()
        val ownedRecords = records()
        val differs = preferences.getStringSet("differs", emptySet()).orEmpty().toMutableSet()
        val knownDiffers = differs.size
        val entries = server.games.map { remote ->
            val key = "$prefix${remote.key}"
            val record = ownedRecords.optJSONObject(key)
            var installed = record?.optString("documentId")?.let(remaining::get)?.takeIf { candidate ->
                candidate.platformSlug == remote.platformSlug &&
                    (candidate.size == remote.size || try { remote.hash.isNotBlank() && library.hash(candidate, remote.algorithm) == remote.hash }
                    catch (e: Exception) { if (e is CancellationException) throw e; false })
            }
            if (installed == null && remote.canDownload) {
                installed = candidates[Triple(remote.platformSlug, remote.fileName, remote.size)].orEmpty().firstOrNull { candidate ->
                    // A file already found to differ isn't hashed again on every sync (large ROMs take seconds each).
                    val checked = "${candidate.documentId}:${candidate.size}:${remote.hash}"
                    candidate.documentId in remaining && checked !in differs && try {
                        (library.hash(candidate, remote.algorithm) == remote.hash).also { same -> if (!same) differs += checked }
                    } catch (e: Exception) { if (e is CancellationException) throw e; false }
                }
                if (installed != null) putRecord(key, installed, remote, false)
            }
            installed?.let { remaining.remove(it.documentId) }
            GameEntry(key, remote.title, installed, remote, record?.optBoolean("owned") == true, key in pinned || installed?.documentId in pinned)
        } + run {
            // Disconnecting a server must not strand local downloads or lose their display titles.
            val known = ownedRecords.keys().asSequence().mapNotNull { key -> ownedRecords.optJSONObject(key)?.let { key to it } }
                .associateBy { it.second.optString("documentId") }
            remaining.values.map { game ->
                val record = known[game.documentId]
                // A changed file may share a server identity but must have its own UI key.
                // Keep it protected if the recorded copy could not be verified above.
                val owned = record?.second?.optBoolean("owned") == true && record.first !in serverKeys
                val key = if (owned) record!!.first else "local:${game.documentId}"
                val title = record?.second?.optString("title")?.takeIf { it.isNotBlank() } ?: game.title
                GameEntry(key, title, game, null, owned, game.documentId in pinned || key in pinned)
            }
        }
        if (differs.size != knownDiffers) preferences.edit().putStringSet("differs", differs.toList().takeLast(2_000).toSet()).apply()
        server.copy(entries = entries.sortedBy { it.title.lowercase(java.util.Locale.ROOT) }, freeBytes = StatFs(context.filesDir.path).availableBytes)
    }
    fun favorite(entry: GameEntry) {
        val values = favorites().toMutableSet()
        val keys = listOfNotNull(entry.key, entry.local?.documentId)
        if (entry.favorite) values.removeAll(keys.toSet()) else values.addAll(keys)
        preferences.edit().putStringSet("favorites", values).apply()
    }
    suspend fun download(game: ServerGame, progress: (Long, String) -> Unit): GbaGame {
        val base = RommContract.base(address)
        check(StatFs(context.filesDir.path).availableBytes >= game.size * 3 + 16 * 1024 * 1024) { "Not enough free storage for download and verification." }
        val stage = File(root, "download.part")
        try {
            client.download(base, token(base), game, stage) { progress(it, "Downloading") }
            progress(game.size, "Installing verified ROM")
            val localName = "PH-${source()}-${game.id}-${game.hash.take(12)}.${ConsoleLibrary.extension(game.fileName)}"
            val installed = library.install(stage, localName, game.hash, game.algorithm, game.platformSlug)
            putRecord(key(game), installed, game, true)
            if (key(game) in favorites()) preferences.edit().putStringSet("favorites", favorites() + installed.documentId).apply()
            return installed
        } finally { stage.delete() }
    }
    suspend fun remove(entry: GameEntry) {
        check(entry.owned && entry.local != null) { "Only ROMs downloaded by PocketHub can be removed here." }
        val record = record(entry.key) ?: error("Download ownership is missing; the file was kept.")
        check(record.getString("documentId") == entry.local.documentId && record.optBoolean("owned"))
        library.removeOwned(entry.local, record.getString("hash"), record.getString("algorithm"))
        preferences.edit().putString("installed", records().apply { remove(entry.key) }.toString()).apply()
    }
    suspend fun verify(entry: GameEntry) {
        val local = entry.local ?: error("Download the game first.")
        entry.remote?.takeIf { it.canDownload }?.let { check(library.hash(local, it.algorithm) == it.hash) { "This ROM changed locally. Refresh or download a new copy." } }
    }
    suspend fun cover(game: ServerGame, allowNetwork: Boolean, screenshot: Boolean = false): File? = coverMutex.withLock {
        withContext(Dispatchers.IO) {
            val path = if (screenshot) game.screenshot else game.cover
            if (address.isBlank() || path.isBlank()) return@withContext null
            val base = RommContract.base(address)
            val name = RommContract.digest("SHA-256", (RommContract.source(base) + path).toByteArray())
            val file = File(covers, name)
            if (file.isFile) return@withContext file
            if (!allowNetwork || (covers.listFiles()?.sumOf { it.length() } ?: 0) > 64L * 1024 * 1024) return@withContext null
            client.cover(base, token(base), game.copy(cover = path), file)
        }
    }
    fun cancelDownload() = client.cancelDownload()
}
