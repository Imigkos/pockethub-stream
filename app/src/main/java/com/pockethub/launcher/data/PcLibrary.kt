package com.pockethub.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** One app in Apollo's app list on the PC. Apollo's Playnite sync puts every Playnite game there. */
data class PcGame(val id: String, val name: String, val apolloUuid: String?, val cover: String?, val lastPlayed: Long? = null,
    val desktop: Boolean = false)

/** Apollo's built-in Desktop app: streams the whole Windows desktop. Shown on its own until the PC's list has been read once. */
val DesktopApp = PcGame("desktop", "Desktop", null, null, desktop = true)

/** [revision] is the PocketHub PC app's library revision this copy matches; null when it came from Apollo or is incomplete. */
data class PcLibrary(val games: List<PcGame>, val revision: String? = null) {
    val images: Set<String> get() = games.mapNotNull { it.cover }.toSet()
    val lastPlayed: PcGame? get() = games.filter { !it.desktop && it.lastPlayed != null }.maxByOrNull { it.lastPlayed!! }
    /** Games only: Apollo's Desktop app isn't counted. */
    val count: Int get() = games.count { !it.desktop }
}

/** How PC games are ordered. A cycles through them on the Sort control. */
enum class PcSort(val title: String) { RECENT("Recent"), NAME("A–Z"), PLAYTIME("Most played") }

/**
 * The games a search for [query] finds, in [sort] order. Desktop stays first while nothing is searched.
 * [playtime] is how long a game has been played from here, 0 for never.
 */
fun browsePcGames(games: List<PcGame>, query: String, sort: PcSort, playtime: (PcGame) -> Long): List<PcGame> {
    val words = com.pockethub.launcher.platform.searchWords(query)
    val found = if (words.isEmpty()) games else games.filter { game ->
        com.pockethub.launcher.platform.gameSearchText(game.name).let { text -> words.all { it in text } }
    }
    val desktopFirst = compareByDescending<PcGame> { words.isEmpty() && it.desktop }
    return when (sort) {
        PcSort.RECENT -> found
        PcSort.NAME -> found.sortedWith(desktopFirst.thenBy { it.name.lowercase() })
        PcSort.PLAYTIME -> found.sortedWith(desktopFirst.thenByDescending(playtime).thenByDescending { it.lastPlayed ?: Long.MIN_VALUE }
            .thenBy { it.name.lowercase() })
    }
}

/** One entry of Apollo's app list as the stream client reads it, with its box art when it was fetched. */
data class ApolloApp(val uuid: String?, val name: String, val art: ByteArray? = null)

object PcLibraryContract {
    const val MAX_IMAGE = 3 * 1024 * 1024
    private val sha = Regex("[a-f0-9]{64}")

    /** Desktop first, then most recently played from this handheld, then by name. */
    fun sort(games: List<PcGame>): List<PcGame> = games.sortedWith(compareByDescending<PcGame> { it.desktop }
        .thenByDescending { it.lastPlayed ?: Long.MIN_VALUE }.thenBy { it.name.lowercase() })

    fun sha256(bytes: ByteArray): String = MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }

    /** A stable id for an Apollo app: its UUID, or its name for apps without one. */
    fun id(uuid: String?, name: String): String = uuid?.uppercase() ?: "name:${name.lowercase()}"

    fun encode(library: PcLibrary): String = JSONObject().put("schema", 2).put("revision", library.revision ?: JSONObject.NULL)
        .put("games", JSONArray(library.games.map { g ->
        JSONObject().put("id", g.id).put("name", g.name).put("uuid", g.apolloUuid ?: JSONObject.NULL).put("cover", g.cover ?: JSONObject.NULL)
            .put("lastPlayed", g.lastPlayed ?: JSONObject.NULL).put("desktop", g.desktop)
    })).toString()

    fun decode(text: String): PcLibrary {
        val json = JSONObject(text)
        require(json.optInt("schema") == 2) { "Old game list format" }
        val list = json.getJSONArray("games")
        val games = (0 until minOf(list.length(), 5000)).mapNotNull { index ->
            val g = list.optJSONObject(index) ?: return@mapNotNull null
            val name = g.optString("name").takeIf { it.isNotBlank() && it.length <= 200 } ?: return@mapNotNull null
            PcGame(g.optString("id").ifBlank { return@mapNotNull null }, name, g.optString("uuid").takeIf { !g.isNull("uuid") && it.isNotBlank() },
                g.optString("cover").takeIf { !g.isNull("cover") && sha.matches(it) }, if (g.isNull("lastPlayed")) null else g.optLong("lastPlayed"),
                g.optBoolean("desktop"))
        }
        return PcLibrary(sort(games), json.optString("revision").takeIf { !json.isNull("revision") && it.isNotBlank() })
    }
}

/**
 * Keeps the last copy of Apollo's app list and its box art on the handheld, so the games show while the PC
 * sleeps. Artwork files are named by their SHA-256; when the time an app was last started here is kept too.
 */
class PcLibraryStore(private val folder: File) {
    private val manifest get() = File(folder, "apollo-library.json")
    private val images get() = File(folder, "images")

    fun cached(): PcLibrary? = runCatching { PcLibraryContract.decode(manifest.readText()) }.getOrNull()
    fun image(hash: String?): File? = hash?.let { File(images, it) }?.takeIf { it.isFile }

    /** Picks the apps (by UUID and name) whose box art is still needed: new ones, or all of them when [allArt]. */
    fun artNeeded(allArt: Boolean): (String?, String) -> Boolean {
        if (allArt) return { _, _ -> true }
        val have = cached()?.games.orEmpty().filter { image(it.cover) != null }.map { it.id }.toSet()
        return { uuid, name -> PcLibraryContract.id(uuid, name) !in have }
    }

    /** Saves Apollo's current list. Art that wasn't fetched again keeps the saved copy; play times carry over. */
    fun save(apps: List<ApolloApp>): PcLibrary {
        val previous = cached()?.games.orEmpty().associateBy { it.id }
        images.mkdirs()
        val games = apps.distinctBy { PcLibraryContract.id(it.uuid, it.name) }.map { app ->
            val id = PcLibraryContract.id(app.uuid, app.name)
            val old = previous[id]
            val cover = app.art?.takeIf { it.isNotEmpty() && it.size <= PcLibraryContract.MAX_IMAGE }?.let { bytes ->
                PcLibraryContract.sha256(bytes).also { hash ->
                    val file = File(images, hash)
                    if (!file.isFile) { val part = File(images, "$hash.part"); part.writeBytes(bytes); if (!part.renameTo(file)) part.delete() }
                }
            } ?: old?.cover
            PcGame(id, app.name, app.uuid?.uppercase(), cover, old?.lastPlayed, app.name.equals("Desktop", ignoreCase = true))
        }
        return write(PcLibrary(PcLibraryContract.sort(games)))
    }

    /** Saves box art fetched from the PocketHub PC app under its hash, once it matches that hash. */
    fun saveImage(hash: String, bytes: ByteArray) {
        if (bytes.isEmpty() || bytes.size > PcLibraryContract.MAX_IMAGE || PcLibraryContract.sha256(bytes) != hash) throw java.io.IOException("Box art didn't match its hash")
        images.mkdirs()
        val file = File(images, hash)
        if (file.isFile) return
        val part = File(images, "$hash.part")
        part.writeBytes(bytes)
        if (!part.renameTo(file)) { part.delete(); throw java.io.IOException("Could not save box art") }
    }

    /**
     * Saves the PocketHub PC app's list. A cover shows once its image is saved here; [complete] is false when some
     * box art couldn't be fetched, so the revision isn't kept and the next refresh tries again. Play times carry over.
     */
    fun savePcApp(library: PcAppLibrary, complete: Boolean): PcLibrary {
        val previous = cached()?.games.orEmpty().associateBy { it.id }
        val games = library.games.map { game ->
            // Desktop streams the whole Windows desktop and is drawn without box art, as with Apollo's list.
            val cover = game.cover?.takeIf { !game.desktop && image(it) != null }
            PcGame(game.id, game.name, game.uuid?.uppercase(), cover, previous[game.id]?.lastPlayed, game.desktop)
        }
        return write(PcLibrary(PcLibraryContract.sort(games), library.revision.takeIf { complete }))
    }

    /** Remembers that [game] was started now, so Home can offer it again. */
    fun played(game: PcGame, at: Long = System.currentTimeMillis()): PcLibrary? {
        val library = cached() ?: return null
        return write(library.copy(games = PcLibraryContract.sort(library.games.map { if (it.id == game.id) it.copy(lastPlayed = at) else it })))
    }

    private fun write(library: PcLibrary): PcLibrary {
        folder.mkdirs()
        val part = File(folder, "apollo-library.part")
        part.writeText(PcLibraryContract.encode(library))
        if (!part.renameTo(manifest)) throw java.io.IOException("Could not save the game list")
        val wanted = library.images
        images.listFiles()?.forEach { if (it.name !in wanted) it.delete() }
        // The old bridge copy is no longer used.
        File(folder, "library.json").delete()
        return library
    }
}
