package com.pockethub.launcher.platform

/** Only shared internal-storage documents have a supported RetroArch path in v1. */
internal object GbaPaths {
    fun relative(documentId: String): String {
        require(documentId.startsWith("primary:")) { "Choose a folder in internal storage, such as ROMs/GBA. SD cards and cloud providers are not supported yet." }
        val path = documentId.removePrefix("primary:")
        val parts = path.split('/')
        require(path.isNotBlank() && parts.none { it.isBlank() || it == "." || it == ".." || it.contains('\\') || it.any { c -> c.isISOControl() } }) { "Choose a normal subfolder in internal storage." }
        require(!parts.first().equals("Android", ignoreCase = true)) { "Use ROMs/GBA outside the Android folder." }
        return path
    }
    fun gameRelative(folderId: String, documentId: String): String {
        val folder = relative(folderId)
        val game = relative(documentId)
        require(game.startsWith("$folder/") && '/' !in game.removePrefix("$folder/")) { "The game must be directly inside the selected GBA folder." }
        require(game.endsWith(".gba", ignoreCase = true)) { "Only extracted .gba files are supported in this first version." }
        return game
    }
    fun title(name: String): String = name.dropLast(4).replace('_', ' ').trim().ifBlank { "GBA game" }
}
