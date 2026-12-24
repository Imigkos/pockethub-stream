package com.pockethub.launcher.platform

/** Folders on internal storage or an SD card, whose document ids map to a path RetroArch can open. */
internal object GbaPaths {
    private const val INTERNAL = "primary"
    /** An SD card's or USB drive's volume id: 1234-ABCD for FAT and exFAT, a longer UUID for others. */
    private val card = Regex("[0-9A-Fa-f]{4}-[0-9A-Fa-f]{4}|[0-9A-Fa-f-]{16,36}")

    private fun volume(documentId: String): String = documentId.substringBefore(':', "").also {
        require(it == INTERNAL || card.matches(it)) { "Choose a main folder in internal storage or on the SD card, such as ROMs. Cloud folders aren't supported." }
    }
    fun onCard(documentId: String): Boolean = volume(documentId) != INTERNAL
    /** Where the volume of [documentId] is mounted; [internal] is the internal storage's folder. */
    fun mount(documentId: String, internal: String): String = volume(documentId).let { if (it == INTERNAL) internal.trimEnd('/') else "/storage/$it" }
    fun absolute(documentId: String, internal: String): String = "${mount(documentId, internal)}/${relative(documentId)}"
    fun sameVolume(first: String, second: String) = require(volume(first) == volume(second)) { "The game must be on the same storage as the main ROM folder." }

    /** The path inside its volume. */
    fun relative(documentId: String): String {
        volume(documentId)
        val path = documentId.substringAfter(':')
        val parts = path.split('/')
        require(path.isNotBlank() && parts.none { it.isBlank() || it == "." || it == ".." || it.contains('\\') || it.any { c -> c.isISOControl() } }) { "Choose a normal folder, such as ROMs, not the whole storage." }
        require(!parts.first().equals("Android", ignoreCase = true)) { "Use a ROMs folder outside the Android folder." }
        return path
    }
    fun gameRelative(folderId: String, documentId: String): String {
        sameVolume(folderId, documentId)
        val folder = relative(folderId)
        val game = relative(documentId)
        require(game.startsWith("$folder/") && '/' !in game.removePrefix("$folder/")) { "The game must be directly inside the selected GBA folder." }
        require(game.endsWith(".gba", ignoreCase = true) || game.endsWith(".zip", ignoreCase = true)) { "Use .gba files or a ZIP containing one GBA game." }
        return game
    }
    fun mainFolder(documentId: String): String = relative(documentId).also {
        require(!it.substringAfterLast('/').equals("GBA", true)) { "Choose the main ROM folder (for example ROMs), not its GBA subfolder." }
    }
    fun consoleRelative(rootId: String, documentId: String): String {
        sameVolume(rootId, documentId)
        val root = mainFolder(rootId)
        val console = relative(documentId)
        require(console.startsWith("$root/") && console.removePrefix("$root/").equals("GBA", true)) { "The GBA folder must be directly inside the main ROM folder." }
        return console
    }
    fun rootGameRelative(rootId: String, documentId: String): String {
        val folderId = documentId.substringBeforeLast('/')
        consoleRelative(rootId, folderId)
        return gameRelative(folderId, documentId)
    }
    fun title(name: String): String = name.dropLast(4).replace('_', ' ').trim().ifBlank { "GBA game" }
}

internal object GbaHistory {
    fun record(previous: List<String>, documentId: String): List<String> = (listOf(documentId) + previous).distinct().take(12)
    fun visible(games: List<GbaGame>, ids: List<String>): List<GbaGame> {
        val available = games.associateBy { it.documentId }
        return ids.distinct().mapNotNull { available[it] }.take(12)
    }
}
