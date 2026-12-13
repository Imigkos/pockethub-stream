package com.pockethub.launcher.platform

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ContentUris
import android.content.Context
import android.content.IntentSender
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import com.pockethub.launcher.data.Screenshot
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Pictures on the handheld through Android's media store: screenshots for the gallery, and any picture for app
 * artwork. Reading needs Android's photos permission, asked once.
 */
class MediaImages(private val context: Context) {
    companion object {
        /** The permission to ask for: photos on Android 13 and later, storage before. */
        val permission: String = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_IMAGES else Manifest.permission.READ_EXTERNAL_STORAGE
        private const val LIMIT = 4_000
    }
    private val collection: Uri = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL) else MediaStore.Images.Media.EXTERNAL_CONTENT_URI

    /** True when PocketHub may read pictures. On Android 14 a partial grant (chosen photos only) counts too. */
    fun granted(): Boolean = ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED ||
        (Build.VERSION.SDK_INT >= 34 && ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED)

    fun uri(id: Long): Uri = ContentUris.withAppendedId(collection, id)

    /** Captures in any Screenshots folder (Android's, RetroArch's and other apps'), newest first. */
    suspend fun screenshots(): List<Screenshot> = query(screenshotsOnly = true)

    /** Every picture, newest first, for choosing app artwork. */
    suspend fun pictures(limit: Int = 400): List<Screenshot> = query(screenshotsOnly = false).take(limit)

    @Suppress("DEPRECATION")
    private suspend fun query(screenshotsOnly: Boolean): List<Screenshot> = withContext(Dispatchers.IO) {
        if (!granted()) return@withContext emptyList()
        val folderColumn = if (Build.VERSION.SDK_INT >= 29) MediaStore.Images.Media.RELATIVE_PATH else MediaStore.Images.Media.DATA
        val columns = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DISPLAY_NAME, MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED, MediaStore.Images.Media.SIZE, MediaStore.Images.Media.WIDTH, MediaStore.Images.Media.HEIGHT, folderColumn)
        val selection = if (screenshotsOnly) "($folderColumn LIKE ? OR ${MediaStore.Images.Media.DISPLAY_NAME} LIKE ?)" else null
        val arguments = if (screenshotsOnly) arrayOf("%screenshot%", "screenshot%") else null
        val found = mutableListOf<Screenshot>()
        context.contentResolver.query(collection, columns, selection, arguments, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { cursor ->
            while (cursor.moveToNext() && found.size < LIMIT) {
                val taken = if (cursor.isNull(2)) 0L else cursor.getLong(2)
                val added = if (cursor.isNull(3)) 0L else cursor.getLong(3) * 1000
                val folder = cursor.getString(7).orEmpty().let { if (Build.VERSION.SDK_INT >= 29) it else it.substringBeforeLast('/') }
                found += Screenshot(cursor.getLong(0), cursor.getString(1).orEmpty(), if (taken > 0) taken else added, folder,
                    if (cursor.isNull(4)) 0 else cursor.getLong(4), if (cursor.isNull(5)) 0 else cursor.getInt(5), if (cursor.isNull(6)) 0 else cursor.getInt(6))
            }
        }
        found.sortedByDescending { it.takenAt }
    }

    /** A small version of picture [id], about [size] pixels on its long side. */
    @Suppress("DEPRECATION")
    suspend fun thumbnail(id: Long, size: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            if (Build.VERSION.SDK_INT >= 29) context.contentResolver.loadThumbnail(uri(id), Size(size, size), null).asImageBitmap()
            else MediaStore.Images.Thumbnails.getThumbnail(context.contentResolver, id, MediaStore.Images.Thumbnails.MINI_KIND, null)?.asImageBitmap()
        }.getOrNull()
    }

    /** Picture [id] decoded to fit [maxSide] pixels, for the full-screen viewer. */
    suspend fun picture(id: Long, maxSide: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri(id))?.use { BitmapFactory.decodeStream(it, null, bounds) }
            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSide) sample *= 2
            resolver.openInputStream(uri(id))?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }?.asImageBitmap()
        }.getOrNull()
    }

    /**
     * Deletes [ids]. Pictures another app saved (Android's own screenshots included) need Android's confirmation:
     * then this returns the request to show, and nothing is deleted until it is accepted.
     */
    suspend fun delete(ids: List<Long>): IntentSender? = withContext(Dispatchers.IO) {
        val uris = ids.map(::uri)
        if (Build.VERSION.SDK_INT >= 30) return@withContext MediaStore.createDeleteRequest(context.contentResolver, uris).intentSender
        uris.forEach { uri ->
            val refused = try { context.contentResolver.delete(uri, null, null); null } catch (e: SecurityException) { e }
            if (refused != null) {
                // Android 10 asks the person to allow deleting another app's picture.
                if (Build.VERSION.SDK_INT >= 29) (refused as? RecoverableSecurityException)?.let { return@withContext it.userAction.actionIntent.intentSender }
                throw IllegalStateException("Android doesn't let PocketHub delete this picture", refused)
            }
        }
        null
    }
}
