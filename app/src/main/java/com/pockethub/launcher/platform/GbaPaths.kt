package com.pockethub.launcher.platform

/** Only shared internal-storage documents have a supported RetroArch path in v1. */
internal object GbaPaths {
    fun relative(documentId: String): String {
        require(documentId.startsWith("primary:")) { "Choose a main folder in internal storage, such as ROMs. SD cards and cloud providers are not supported yet." }
        val path = documentId.removePrefix("primary:")
        val parts = path.split('/')
        require(path.isNotBlank() && parts.none { it.isBlank() || it == "." || it == ".." || it.contains('\\') || it.any { c -> c.isISOControl() } }) { "Choose a normal subfolder in internal storage." }
        require(!parts.first().equals("Android", ignoreCase = true)) { "Use a ROMs folder outside the Android folder." }
        return path
    }
    fun gameRelative(folderId: String, documentId: String): String {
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
