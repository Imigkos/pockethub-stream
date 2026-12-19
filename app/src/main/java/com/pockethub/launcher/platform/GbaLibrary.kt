package com.pockethub.launcher.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import com.pockethub.launcher.data.GbaZip
import java.io.File
import org.json.JSONArray
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class GbaGame(val documentId: String, val title: String, val fileName: String, val path: String, val size: Long = 0, val platformSlug: String = "gba")
data class GbaEmulator(val packageName: String, val corePath: String, val configPath: String? = null,
    val dataDir: String = "", val apkPath: String = "", val storageDir: String = "/storage/emulated/0")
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
        private const val LAST_LAUNCH = "lastLaunch"
        const val RETRO_ACTIVITY = "com.retroarch.browser.retroactivity.RetroActivityFuture"
        private val PACKAGES = RetroArchPaths.packages
        private const val PROVIDER = "com.android.externalstorage.documents"
        /**
         * [fresh] starts RetroArch in a new task, closing a copy that is still open. Handing a new game to a
         * running RetroArch makes it restart itself and exit in the same moment, which can leave a black, frozen screen.
         * Only the game RetroArch already runs is resumed in place.
         */
        internal fun launchIntent(game: GbaGame, emulator: GbaEmulator, inputMethod: String = "", fresh: Boolean = true): Intent {
            require(emulator.packageName in PACKAGES)
            val external = RetroArchPaths.external(emulator.storageDir, emulator.packageName)
            return Intent(Intent.ACTION_MAIN).setComponent(ComponentName(emulator.packageName, RETRO_ACTIVITY))
                .putExtra("ROM", game.path).putExtra("LIBRETRO", emulator.corePath)
                .putExtra("DATADIR", emulator.dataDir.ifBlank { emulator.corePath.substringBeforeLast("/cores/") })
                .putExtra("SDCARD", emulator.storageDir).putExtra("EXTERNAL", external)
                .apply {
                    emulator.configPath?.takeIf { it.isNotBlank() }?.let { require(RetroArchPaths.validConfiguration(it)); putExtra("CONFIGFILE", it) }
                    if (emulator.apkPath.isNotBlank()) putExtra("APK", emulator.apkPath)
                    if (inputMethod.isNotBlank()) putExtra("IME", inputMethod)
                }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or (if (fresh) Intent.FLAG_ACTIVITY_CLEAR_TASK else 0))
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
    fun rememberPlatforms(slugs: List<String>) {
        val previous = preferences.getStringSet("platforms", emptySet()).orEmpty()
        val known = previous + slugs.mapNotNull { runCatching { ConsoleLibrary.slug(it) }.getOrNull() }
        if (previous != known) preferences.edit().putStringSet("platforms", known).apply()
    }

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
        if (activity?.exported == true && activity.enabled && activity.applicationInfo.enabled) {
            val info = activity.applicationInfo
            GbaEmulator(name, "${info.dataDir}/cores/mgba_libretro_android.so", configuration(name).takeIf { it.isNotBlank() },
                info.dataDir, info.sourceDir, Environment.getExternalStorageDirectory().absolutePath)
        }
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
        val knownPlatforms = ConsoleLibrary.localPlatforms + preferences.getStringSet("platforms", emptySet()).orEmpty()
        val consoles = if (legacy) listOf(Document(consoleId, "GBA", true, null)) else children(tree, treeId).filter { it.directory && it.name.lowercase(java.util.Locale.ROOT) in knownPlatforms }
        consoles.forEach { console ->
            val platform = ConsoleLibrary.slug(console.name)
            children(tree, console.id).forEach game@{ document ->
                if (document.directory || !ConsoleLibrary.accepts(platform, document.name) || document.size == 0L) return@game
                val relative = if (legacy) GbaPaths.gameRelative(console.id, document.id) else ConsoleLibrary.relative(treeId, document.id, platform)
                @Suppress("DEPRECATION")
                val path = File(Environment.getExternalStorageDirectory(), relative).absolutePath
                games += GbaGame(document.id, document.name.substringBeforeLast('.').replace('_', ' ').trim(), document.name, path, document.size ?: 0, platform)
            }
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
    fun core(platform: String): String = preferences.getString("core:${ConsoleLibrary.slug(platform)}", null) ?: ConsoleLibrary.core(platform)
    fun chooseCore(platform: String, core: String) {
        require(ConsoleLibrary.validCore(core)) { "Use a RetroArch core name with letters, digits and underscores." }
        preferences.edit().putString("core:${ConsoleLibrary.slug(platform)}", core).apply()
    }
    /** Empty (Automatic) unless chosen: RetroArch then finds its own config, as when it is opened directly. */
    fun configuration(packageName: String): String = preferences.getString("config:$packageName", "").orEmpty()
    fun chooseConfiguration(packageName: String, path: String?) {
        require(packageName in PACKAGES)
        require(path == null || RetroArchPaths.validConfiguration(path)) { "Use an absolute .cfg file path from RetroArch." }
        preferences.edit().apply { if (path == null) remove("config:$packageName") else putString("config:$packageName", path) }.apply()
    }

    suspend fun checkGame(game: GbaGame) = withContext(Dispatchers.IO) {
        val tree = savedTree() ?: error("Choose your main ROM folder first.")
        if (preferences.contains(ROOT_KEY)) ConsoleLibrary.relative(DocumentsContract.getTreeDocumentId(tree), game.documentId, game.platformSlug)
        else GbaPaths.gameRelative(DocumentsContract.getTreeDocumentId(tree), game.documentId)
        val uri = DocumentsContract.buildDocumentUriUsingTree(tree, game.documentId)
        val coroutine = currentCoroutineContext()
        resolver.openInputStream(uri)?.use { if (ConsoleLibrary.extension(game.fileName) == "zip") GbaZip.digest(it, "SHA-1") { coroutine.ensureActive() } else check(it.read() >= 0) { "This ROM is empty. Replace it and refresh." } }
            ?: error("The ROM was moved or folder access was lost. Choose the folder again.")
    }

    fun launch(game: GbaGame, packageName: String) {
        val emulator = emulators().firstOrNull { it.packageName == packageName }
            ?: error("RetroArch is not installed. Open Settings > Emulation first.")
        // Documented RetroArch launcher interface. Its private core is loaded by RetroArch;
        // PocketHub never reads that directory or changes the emulator's configuration/saves.
        val core = core(game.platformSlug)
        check(core.isNotBlank()) { "Choose an emulator core for ${ConsoleLibrary.name(game.platformSlug)} in Settings > Emulation." }
        val inputMethod = android.provider.Settings.Secure.getString(resolver, android.provider.Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        val target = emulator.copy(corePath = emulator.corePath.substringBeforeLast('/') + "/${core}_libretro_android.so")
        val key = "${target.packageName}|${target.corePath}|${game.path}"
        // Picking the game PocketHub last handed to RetroArch resumes it; anything else starts clean.
        val fresh = preferences.getString(LAST_LAUNCH, null) != key
        // A RetroArch left open in the background is closed first, so the game starts in a clean copy.
        if (fresh) runCatching { context.getSystemService(android.app.ActivityManager::class.java)?.killBackgroundProcesses(target.packageName) }
        preferences.edit().putString(LAST_LAUNCH, key).apply()
        context.startActivity(launchIntent(game, target, inputMethod, fresh))
    }

    fun openEmulator(packageName: String) {
        require(packageName in PACKAGES)
        val intent = context.packageManager.getLaunchIntentForPackage(packageName) ?: error("Install RetroArch first.")
        preferences.edit().remove(LAST_LAUNCH).apply()
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    suspend fun hash(game: GbaGame, algorithm: String): String = withContext(Dispatchers.IO) {
        val tree = savedTree() ?: error("Choose the main ROM folder first.")
        val id = DocumentsContract.getTreeDocumentId(tree)
        if (preferences.contains(ROOT_KEY)) ConsoleLibrary.relative(id, game.documentId, game.platformSlug) else GbaPaths.gameRelative(id, game.documentId)
        val hash = java.security.MessageDigest.getInstance(algorithm)
        val coroutine = currentCoroutineContext()
        resolver.openInputStream(DocumentsContract.buildDocumentUriUsingTree(tree, game.documentId))?.use { input ->
            if (ConsoleLibrary.extension(game.fileName) == "zip") return@withContext GbaZip.digest(input, algorithm) { coroutine.ensureActive() }
            val buffer = ByteArray(32768)
            while (true) { currentCoroutineContext().ensureActive(); val n = input.read(buffer); if (n < 0) break; hash.update(buffer, 0, n) }
        } ?: error("The local ROM is no longer readable.")
        hash.digest().joinToString("") { "%02x".format(it) }
    }
    suspend fun install(file: File, localName: String, expected: String, algorithm: String, platform: String = "gba"): GbaGame = withContext(Dispatchers.IO) {
        check(preferences.contains(ROOT_KEY)) { "Choose the main ROM folder again before downloading games." }
        val tree = savedTree() ?: error("Choose the main ROM folder first.")
        val slug = ConsoleLibrary.slug(platform)
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val folder = ConsoleLibrary.folder(slug)
        val consoleId = children(tree, rootId).firstOrNull { it.directory && it.name.equals(folder, true) }?.id ?: run {
            val rootUri = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
            val created = DocumentsContract.createDocument(resolver, rootUri, DocumentsContract.Document.MIME_TYPE_DIR, folder) ?: error("Cannot create $folder folder.")
            DocumentsContract.getDocumentId(created)
        }
        val parent = DocumentsContract.buildDocumentUriUsingTree(tree, consoleId)
        require(Regex("PH-[a-f0-9]{16}-[0-9]+-[a-f0-9]{12}\\.[a-z0-9]{2,4}").matches(localName) && ConsoleLibrary.accepts(slug, localName))
        // A unique staging document has no .gba extension and cannot enter the playable library.
        val stage = DocumentsContract.createDocument(resolver, parent, "application/octet-stream", ".pockethub-${java.util.UUID.randomUUID()}.part") ?: error("Cannot create a download in the console folder.")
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
            val coroutine = currentCoroutineContext()
            val actual = resolver.openInputStream(stage)?.use { input ->
                if (ConsoleLibrary.extension(localName) == "zip") GbaZip.digest(input, algorithm) { coroutine.ensureActive() }
                else { val buffer = ByteArray(32768); while (true) { coroutine.ensureActive(); val n = input.read(buffer); if (n < 0) break; digest.update(buffer, 0, n) }; digest.digest().joinToString("") { "%02x".format(it) } }
            } ?: error("Cannot verify the downloaded ROM.")
            check(actual == expected) { "Copied ROM failed verification." }
            val entries = children(tree, consoleId)
            // Never replace a user's ROM. A collision receives a fresh app-owned name.
            val safeName = if (entries.any { it.name.equals(localName, true) }) localName.substringBeforeLast('.') + "-${java.util.UUID.randomUUID()}." + ConsoleLibrary.extension(localName) else localName
            val installed = DocumentsContract.renameDocument(resolver, stage, safeName) ?: error("Cannot finish installing the ROM.")
            completed = true
            val docId = DocumentsContract.getDocumentId(installed)
            val relative = ConsoleLibrary.relative(rootId, docId, slug)
            @Suppress("DEPRECATION")
            GbaGame(docId, safeName.substringBeforeLast('.'), relative.substringAfterLast('/'), File(Environment.getExternalStorageDirectory(), relative).absolutePath, file.length(), slug)
        } finally { if (!completed) runCatching { DocumentsContract.deleteDocument(resolver, stage) } }
    }
    /** Deletes a ROM file from its console folder, from Settings > Device > Storage. */
    suspend fun delete(game: GbaGame) = withContext(Dispatchers.IO) {
        val tree = savedTree() ?: error("Choose your main ROM folder in Settings > Emulation first.")
        check(DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, game.documentId))) { "Android couldn't delete ${game.fileName}." }
    }
    suspend fun removeOwned(game: GbaGame, expected: String, algorithm: String) = withContext(Dispatchers.IO) {
        check(game.fileName.startsWith("PH-")) { "Only PocketHub downloads can be removed here." }
        check(hash(game, algorithm) == expected) { "This file changed outside PocketHub. It was kept." }
        val tree = savedTree() ?: error("Choose the main ROM folder first.")
        check(DocumentsContract.deleteDocument(resolver, DocumentsContract.buildDocumentUriUsingTree(tree, game.documentId))) { "Android could not remove this downloaded ROM." }
    }
}
