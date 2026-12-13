package com.pockethub.launcher.platform

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.provider.DocumentsContract
import android.provider.Settings
import com.pockethub.launcher.data.DriveSpace
import com.pockethub.launcher.data.FileKind
import com.pockethub.launcher.data.StoredFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The handheld's storage for the Storage page: free space on each drive, and the APK files in a folder chosen once
 * (usually Download), which can be installed or deleted from PocketHub.
 */
class DeviceStorage(private val context: Context) {
    companion object {
        private const val PREFERENCES = "device-storage"
        private const val APK_TREE = "apkTree"
        private const val MAX_FILES = 2_000
    }
    private val preferences = context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE)
    private val resolver get() = context.contentResolver

    /** Internal storage first, then each mounted SD card or USB drive. */
    fun drives(): List<DriveSpace> {
        val manager = context.getSystemService(StorageManager::class.java) ?: return listOfNotNull(internal())
        val found = manager.storageVolumes.filter { it.state == Environment.MEDIA_MOUNTED || it.state == Environment.MEDIA_MOUNTED_READ_ONLY }.mapNotNull { volume ->
            val directory = directory(volume) ?: return@mapNotNull null
            runCatching {
                val stat = StatFs(directory.path)
                DriveSpace(volume.uuid ?: "primary", volume.getDescription(context), volume.isRemovable, stat.totalBytes, stat.availableBytes)
            }.getOrNull()
        }.filter { it.total > 0 }
        return found.ifEmpty { listOfNotNull(internal()) }.sortedBy { it.removable }
    }

    private fun internal(): DriveSpace? = runCatching {
        val stat = StatFs(Environment.getDataDirectory().path)
        DriveSpace("primary", "Internal storage", false, stat.totalBytes, stat.availableBytes)
    }.getOrNull()

    private fun directory(volume: android.os.storage.StorageVolume): File? {
        if (Build.VERSION.SDK_INT >= 30) return volume.directory
        @Suppress("DEPRECATION")
        if (volume.isPrimary) return Environment.getExternalStorageDirectory()
        // Before Android 11 a volume's path isn't public: find it from this app's folder on that drive.
        val uuid = volume.uuid ?: return null
        return context.getExternalFilesDirs(null).filterNotNull().firstOrNull { it.path.contains("/$uuid/") }
            ?.let { File(it.path.substringBefore("/Android/")) }
    }

    private fun savedTree(): Uri? = preferences.getString(APK_TREE, null)?.let(Uri::parse)
        ?.takeIf { tree -> resolver.persistedUriPermissions.any { it.uri == tree && it.isReadPermission } }

    /** The chosen APK folder's name, or null before one is chosen (or after access was taken back). */
    fun apkFolder(): String? = savedTree()?.let { tree ->
        val id = DocumentsContract.getTreeDocumentId(tree)
        id.substringAfter(':').ifBlank { if (id.startsWith("primary")) "Internal storage" else id.substringBefore(':') }
    }

    /** Remembers [tree] as the APK folder, keeping read and write access to it. */
    fun chooseApkFolder(tree: Uri) {
        val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        resolver.takePersistableUriPermission(tree, flags)
        savedTree()?.takeIf { it != tree }?.let { old -> runCatching { resolver.releasePersistableUriPermission(old, flags) } }
        preferences.edit().putString(APK_TREE, tree.toString()).apply()
    }

    /** APK files in the chosen folder and the folders inside it, newest first. */
    suspend fun apks(): List<StoredFile> = withContext(Dispatchers.IO) {
        val tree = savedTree() ?: return@withContext emptyList()
        val found = mutableListOf<StoredFile>()
        fun walk(parent: String, depth: Int, path: String) {
            val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, parent)
            val columns = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED)
            val folders = mutableListOf<Pair<String, String>>()
            resolver.query(children, columns, null, null, null)?.use { cursor ->
                while (cursor.moveToNext() && found.size < MAX_FILES) {
                    val id = cursor.getString(0) ?: continue
                    val name = cursor.getString(1).orEmpty()
                    if (cursor.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) { if (!name.startsWith(".")) folders += id to name; continue }
                    if (!name.endsWith(".apk", ignoreCase = true)) continue
                    found += StoredFile(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), name, name.substringBeforeLast('.').replace('_', ' '),
                        if (cursor.isNull(3)) 0 else cursor.getLong(3), FileKind.APK, "APK", if (cursor.isNull(4)) 0 else cursor.getLong(4), path)
                }
            }
            if (depth < 2) folders.forEach { (id, name) -> walk(id, depth + 1, if (path.isEmpty()) name else "$path/$name") }
        }
        walk(DocumentsContract.getTreeDocumentId(tree), 0, "")
        found.sortedByDescending { it.modified }
    }

    /** Deletes an APK found by [apks]. */
    suspend fun delete(file: StoredFile) = withContext(Dispatchers.IO) {
        check(DocumentsContract.deleteDocument(resolver, Uri.parse(file.id))) { "Android couldn't delete ${file.name}" }
    }

    /**
     * Opens Android's installer for an APK found by [apks]. The first time, Android asks to allow installs from
     * PocketHub instead: returns false then.
     */
    fun install(file: StoredFile): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(Uri.parse(file.id), "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
