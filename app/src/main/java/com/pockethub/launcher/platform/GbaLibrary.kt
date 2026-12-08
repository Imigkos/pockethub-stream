package com.pockethub.launcher.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class GbaGame(val documentId: String, val title: String, val fileName: String, val path: String, val size: Long = 0)
data class GbaEmulator(val packageName: String, val corePath: String)
data class GbaLibraryState(
    val busy: Boolean = false,
    val folder: String? = null,
    val games: List<GbaGame> = emptyList(),
    val recent: List<GbaGame> = emptyList(),
    val legacyFolder: Boolean = false,
    val gameFolder: String? = null,
    val emulators: List<GbaEmulator> = emptyList(),
    val emulatorPackage: String? = null,
    val error: String? = null
)

class GbaLibrary(private val context: Context) {
    companion object {
        const val PREFERENCES = "gba-library"
        const val ROOT_KEY = "rootTree"
        const val RETRO_ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture"
        private val PACKAGES = listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32")
        private const val PROVIDER = "com.android.externalstorage.documents"
        internal fun launchIntent(game: GbaGame, emulator: GbaEmulator): Intent {
            require(emulator.packageName in PACKAGES)
            return Intent(Intent.ACTION_MAIN).setComponent(ComponentName(emulator.packageName, RETRO_ACTIVITY))
                .putExtra("ROM", game.path).putExtra("LIBRETRO", emulator.corePath)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver
    private fun savedTree(): Uri? = (preferences.getString(ROOT_KEY, null) ?: preferences.getString("tree", null))?.let(Uri::parse)
    private fun history(): List<String> = runCatching {
        val array = JSONArray(preferences.getString("recent", "[]"))
        (0 until minOf(array.length(), 12)).mapNotNull { array.optString(it).takeIf(String::isNotBlank) }
    }.getOrDefault(emptyList())
    internal fun recordLaunch(game: GbaGame) {
        preferences.edit().putString("recent", JSONArray(GbaHistory.record(history(), game.documentId)).toString()).apply()
    }
    fun clearRecent() { preferences.edit().remove("recent").apply() }

    private data class Document(val id: String, val name: String, val directory: Boolean, val size: Long?)
    private suspend fun children(tree: Uri, id: String): List<Document> {
        val uri = DocumentsContract.buildChildDocumentsUriUsingTree(tree, id)
        val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE)
        val result = mutableListOf<Document>()
        val cursor = resolver.query(uri, columns, null, null, null) ?: error("Could not read the ROM folder. Choose it again.")
        cursor.use {
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                check(result.size < 5_000) { "Choose a smaller ROM folder (up to 5,000 entries)." }
                val documentId = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                result += Document(documentId, name, it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR, if (it.isNull(3)) null else it.getLong(3))
            }
        }
        return result
    }

    @Suppress("DEPRECATION")
    private fun emulators(): List<GbaEmulator> = PACKAGES.mapNotNull { name ->
        val intent = Intent(Intent.ACTION_MAIN).setComponent(ComponentName(name, RETRO_ACTIVITY))
        val activity = context.packageManager.resolveActivity(intent, 0)?.activityInfo
        if (activity?.exported == true && activity.enabled && activity.applicationInfo.enabled)
            GbaEmulator(name, "${activity.applicationInfo.dataDir}/cores/mgba_libretro_android.so")
        else null
    }

    suspend fun read(tree: Uri? = savedTree(), legacy: Boolean = !preferences.contains(ROOT_KEY)): GbaLibraryState = withContext(Dispatchers.IO) {
        val installed = emulators()
        val chosen = preferences.getString("emulator", null)?.takeIf { value -> installed.any { it.packageName == value } }
            ?: installed.firstOrNull()?.packageName
        if (tree == null) return@withContext GbaLibraryState(emulators = installed, emulatorPackage = chosen)
        require(tree.scheme == "content" && tree.authority == PROVIDER) { "Choose your main ROMs folder from internal storage, not a cloud or file-manager provider." }
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val folder = if (legacy) GbaPaths.relative(treeId) else GbaPaths.mainFolder(treeId)
        val consoleId = if (legacy) treeId else {
            val entries = children(tree, treeId)
            val existing = entries.firstOrNull { it.directory && it.name == "GBA" }
                ?: entries.firstOrNull { it.directory && it.name.equals("GBA", true) }
            if (existing != null) { GbaPaths.consoleRelative(treeId, existing.id); existing.id }
            else {
                check(entries.none { it.name.equals("GBA", true) }) { "A file named GBA blocks the console folder. Rename that file, then refresh." }
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, treeId)
                val created = DocumentsContract.createDocument(resolver, parent, DocumentsContract.Document.MIME_TYPE_DIR, "GBA")
                    ?: error("Could not create the GBA subfolder. Choose the main ROM folder again and allow folder access.")
                DocumentsContract.getDocumentId(created).also { GbaPaths.consoleRelative(treeId, it) }
            }
        }
        val games = mutableListOf<GbaGame>()
        children(tree, consoleId).forEach { document ->
            if (document.directory || !document.name.endsWith(".gba", true) || document.size == 0L) return@forEach
            val relative = GbaPaths.gameRelative(consoleId, document.id)
            @Suppress("DEPRECATION")
            val path = File(Environment.getExternalStorageDirectory(), relative).absolutePath
            games += GbaGame(document.id, GbaPaths.title(document.name), document.name, path, document.size ?: 0)
        }
        val sorted = games.distinctBy { it.documentId }.sortedBy { it.title.lowercase(java.util.Locale.ROOT) }
        GbaLibraryState(folder = folder, games = sorted, recent = GbaHistory.visible(sorted, history()), legacyFolder = legacy, gameFolder = GbaPaths.relative(consoleId),
            emulators = installed, emulatorPackage = chosen)
    }

    suspend fun chooseFolder(tree: Uri): GbaLibraryState {
        require(tree.scheme == "content" && tree.authority == PROVIDER) { "Choose your main ROMs folder from internal storage." }
        GbaPaths.mainFolder(DocumentsContract.getTreeDocumentId(tree))
        val old = savedTree()
        val alreadyGranted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(tree, flags)
        try {
            val result = read(tree, legacy = false)
            withContext(Dispatchers.IO) {
                check(preferences.edit().putString(ROOT_KEY, tree.toString()).remove("tree").commit()) { "Could not remember the main ROM folder." }
            }
            if (old != null && old != tree) resolver.persistedUriPermissions.firstOrNull { it.uri == old }?.let { grant ->
                val oldFlags = (if (grant.isReadPermission) Intent.FLAG_GRANT_READ_URI_PERMISSION else 0) or (if (grant.isWritePermission) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
                runCatching { resolver.releasePersistableUriPermission(old, oldFlags) }
            }
            return result
        } catch (e: Exception) {
            if (!alreadyGranted) runCatching { resolver.releasePersistableUriPermission(tree, flags) }
            throw e
        }
    }

    fun chooseEmulator(packageName: String) {
        require(packageName in PACKAGES)
        preferences.edit().putString("emulator", packageName).apply()
    }

    suspend fun checkGame(game: GbaGame) = withContext(Dispatchers.IO) {
        val tree = savedTree() ?: error("Choose your main ROM folder first.")
        if (preferences.contains(ROOT_KEY)) GbaPaths.rootGameRelative(DocumentsContract.getTreeDocumentId(tree), game.documentId)
        else GbaPaths.gameRelative(DocumentsContract.getTreeDocumentId(tree), game.documentId)
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, game.documentId)
        resolver.openInputStream(uri)?.use { check(it.read() >= 0) { "This ROM is empty. Replace it and refresh." } }
            ?: error("The ROM was moved or folder access was lost. Choose the folder again.")
    }

    fun launch(game: GbaGame, packageName: String) {
        val emulator = emulators().firstOrNull { it.packageName == packageName }
            ?: error("RetroArch is not installed. Open GBA setup first.")
        // Documented RetroArch launcher interface. Its private core is loaded by RetroArch;
        // PocketHub never reads that directory or changes the emulator's configuration/saves.
        context.startActivity(launchIntent(game, emulator))
    }

    fun openEmulator(packageName: String) {
        require(packageName in PACKAGES)
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: error("Install RetroArch first.")
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    suspend fun hash(game: GbaGame, algorithm: String): String = withContext(Dispatchers.IO) {
        val tree = savedTree() ?: error("Choose the main ROM folder first.")
        val id = DocumentsContract.getTreeDocumentId(tree)
        if (preferences.contains(ROOT_KEY)) GbaPaths.rootGameRelative(id, game.documentId) else GbaPaths.gameRelative(id, game.documentId)
        val hash = java.security.MessageDigest.getInstance(algorithm)
        resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, game.documentId))?.use { input ->
            val buffer = ByteArray(32768)
            while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; hash.update(buffer, 0, n) }
        } ?: error("The local ROM is no longer readable.")
        hash.digest().joinToString("") { "%02x".format(it) }
    }
    suspend fun install(file: File, localName: String, expected: String, algorithm: String): GbaGame = withContext(Dispatchers.IO) {
        check(preferences.contains(ROOT_KEY)) { "Choose the main ROM folder again before downloading games." }
        val tree = savedTree() ?: error("Choose the main ROM folder first.")
        val snapshot = read()
        val consoleId = "primary:${snapshot.gameFolder ?: error("GBA folder is not ready.") }"
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, consoleId)
        require(Regex("PH-[a-f0-9]{16}-[0-9]+-[a-f0-9]{12}(?:-[a-f0-9-]{36})?\\.gba").matches(localName))
        // A unique staging document has no .gba extension and cannot enter the playable library.
        val stage = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", ".pockethub-${java.util.UUID.randomUUID()}.part") ?: error("Cannot create a download in the GBA folder.")
        var completed = false
        try {
            val descriptor = resolver.openFileDescriptor(stage, "w") ?: error("Cannot write the downloaded ROM.")
            android.os.ParcelFileDescriptor.AutoCloseOutputStream(descriptor).use { output ->
                file.inputStream().use { input ->
                    val buffer = ByteArray(32768)
                    while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; output.write(buffer, 0, n) }
                }
                output.fd.sync()
            }
            // Recheck the staged copy before it receives a playable extension.
            val digest = java.security.MessageDigest.getInstance(algorithm)
            resolver.openInputStream(stage)?.use { input -> val buffer = ByteArray(32768); while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) } }
                ?: error("Cannot verify the downloaded ROM.")
            check(digest.digest().joinToString("") { "%02x".format(it) } == expected) { "Copied ROM failed verification." }
            val entries = children(tree, consoleId)
            // Never replace a user's ROM. A collision receives a fresh app-owned name.
            val safeName = if (entries.any { it.name.equals(localName, true) }) localName.dropLast(4) + "-${java.util.UUID.randomUUID()}.gba" else localName
            val installed = DocumentsContract.renameDocument(resolver, stage, safeName) ?: error("Cannot finish installing the ROM.")
            completed = true
            val docId = DocumentsContract.getDocumentId(installed)
            val relative = GbaPaths.rootGameRelative(DocumentsContract.getTreeDocumentId(tree), docId)
            @Suppress("DEPRECATION")
            GbaGame(docId, GbaPaths.title(safeName), relative.substringAfterLast('/'), File(Environment.getExternalStorageDirectory(), relative).absolutePath, file.length())
        } finally { if (!completed) runCatching { DocumentsContract.deleteDocument(resolver, stage) } }
    }
    suspend fun removeOwned(game: GbaGame, expected: String, algorithm: String) = withContext(Dispatchers.IO) {
        check(game.fileName.startsWith("PH-")) { "Only PocketHub downloads can be removed here." }
        check(hash(game, algorithm) == expected) { "This file changed outside PocketHub. It was kept." }
        val tree = savedTree() ?: error("Choose the main ROM folder first.")
        check(DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, game.documentId))) { "Android could not remove this downloaded ROM." }
    }
}
