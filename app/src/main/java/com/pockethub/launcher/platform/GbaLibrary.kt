package com.pockethub.launcher.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class GbaGame(val documentId: String, val title: String, val fileName: String, val path: String)
data class GbaEmulator(val packageName: String, val corePath: String)
data class GbaLibraryState(
    val busy: Boolean = false,
    val folder: String? = null,
    val games: List<GbaGame> = emptyList(),
    val emulators: List<GbaEmulator> = emptyList(),
    val emulatorPackage: String? = null,
    val error: String? = null
)

class GbaLibrary(private val context: Context) {
    companion object {
        const val PREFERENCES = "gba-library"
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
    private fun savedTree(): Uri? = preferences.getString("tree", null)?.let(Uri::parse)

    @Suppress("DEPRECATION")
    private fun emulators(): List<GbaEmulator> = PACKAGES.mapNotNull { name ->
        val intent = Intent(Intent.ACTION_MAIN).setComponent(ComponentName(name, RETRO_ACTIVITY))
        val activity = context.packageManager.resolveActivity(intent, 0)?.activityInfo
        if (activity?.exported == true && activity.enabled && activity.applicationInfo.enabled)
            GbaEmulator(name, "${activity.applicationInfo.dataDir}/cores/mgba_libretro_android.so")
        else null
    }

    suspend fun read(tree: Uri? = savedTree()): GbaLibraryState = withContext(Dispatchers.IO) {
        val installed = emulators()
        val chosen = preferences.getString("emulator", null)?.takeIf { value -> installed.any { it.packageName == value } }
            ?: installed.firstOrNull()?.packageName
        if (tree == null) return@withContext GbaLibraryState(emulators = installed, emulatorPackage = chosen)
        require(tree.scheme == "content" && tree.authority == PROVIDER) { "Choose ROMs/GBA from internal storage, not a cloud or file-manager provider." }
        val treeId = DocumentsContract.getTreeDocumentId(tree)
        val folder = GbaPaths.relative(treeId)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, treeId)
        val projection = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE)
        val games = mutableListOf<GbaGame>()
        val cursor = resolver.query(children, projection, null, null, null) ?: error("Could not read the GBA folder. Choose it again.")
        cursor.use {
            var count = 0
            while (it.moveToNext()) {
                currentCoroutineContext().ensureActive()
                check(++count <= 5_000) { "Choose a smaller GBA folder (up to 5,000 entries)." }
                val id = it.getString(0) ?: continue
                val name = it.getString(1) ?: continue
                if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR || !name.endsWith(".gba", true)) continue
                if (!it.isNull(3) && it.getLong(3) == 0L) continue
                val relative = GbaPaths.gameRelative(treeId, id)
                @Suppress("DEPRECATION")
                val path = File(Environment.getExternalStorageDirectory(), relative).absolutePath
                games += GbaGame(id, GbaPaths.title(name), name, path)
            }
        }
        GbaLibraryState(folder = folder, games = games.distinctBy { it.documentId }.sortedBy { it.title.lowercase(java.util.Locale.ROOT) },
            emulators = installed, emulatorPackage = chosen)
    }

    suspend fun chooseFolder(tree: Uri): GbaLibraryState {
        val old = savedTree()
        val alreadyGranted = resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission }
        resolver.takePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        try {
            val result = read(tree)
            withContext(Dispatchers.IO) {
                check(preferences.edit().putString("tree", tree.toString()).commit()) { "Could not remember the GBA folder." }
            }
            if (old != null && old != tree) runCatching { resolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            return result
        } catch (e: Exception) {
            if (!alreadyGranted) runCatching { resolver.releasePersistableUriPermission(tree, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            throw e
        }
    }

    fun chooseEmulator(packageName: String) {
        require(packageName in PACKAGES)
        preferences.edit().putString("emulator", packageName).apply()
    }

    suspend fun checkGame(game: GbaGame) = withContext(Dispatchers.IO) {
        val tree = savedTree() ?: error("Choose your GBA folder first.")
        GbaPaths.gameRelative(DocumentsContract.getTreeDocumentId(tree), game.documentId)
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
}
