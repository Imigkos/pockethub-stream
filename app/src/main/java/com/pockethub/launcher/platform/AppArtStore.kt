package com.pockethub.launcher.platform

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Artwork chosen for apps in the library, kept in PocketHub's own storage as square PNGs. The picture is copied, so
 * it stays when the original is moved or deleted.
 */
class AppArtStore(private val context: Context) {
    companion object {
        const val SIZE = 256
        private const val MAX_SOURCE_BYTES = 40L * 1024 * 1024
    }
    private val folder get() = File(context.filesDir, "app-art")
    private fun file(component: String): File {
        val digest = MessageDigest.getInstance("SHA-256").digest(component.toByteArray()).joinToString("") { "%02x".format(it) }
        return File(folder, "${digest.take(40)}.png")
    }

    /** The saved artwork of each of [components] that has some. */
    suspend fun load(components: List<String>): Map<String, ImageBitmap> = withContext(Dispatchers.IO) {
        if (!folder.isDirectory) return@withContext emptyMap()
        components.mapNotNull { component ->
            val saved = file(component)
            if (!saved.isFile) null else BitmapFactory.decodeFile(saved.path)?.let { component to it.asImageBitmap() }
        }.toMap()
    }

    /** Crops the picture at [uri] to a centred square, saves it for [component] and returns it. */
    suspend fun save(component: String, uri: Uri): ImageBitmap = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) } ?: error("Couldn't open that picture")
        check(bounds.outWidth > 0 && bounds.outHeight > 0) { "That file isn't a picture PocketHub can read" }
        resolver.openFileDescriptor(uri, "r")?.use { check(it.statSize <= 0 || it.statSize <= MAX_SOURCE_BYTES) { "That picture is too large" } }
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample }) }
            ?: error("Couldn't read that picture")
        val side = minOf(decoded.width, decoded.height)
        val square = Bitmap.createBitmap(decoded, (decoded.width - side) / 2, (decoded.height - side) / 2, side, side)
        val scaled = if (side == SIZE) square else Bitmap.createScaledBitmap(square, SIZE, SIZE, true)
        folder.mkdirs()
        val target = file(component)
        val temporary = File(folder, "${target.name}.tmp")
        temporary.outputStream().use { check(scaled.compress(Bitmap.CompressFormat.PNG, 100, it)) { "Couldn't save the artwork" } }
        check(temporary.renameTo(target)) { "Couldn't save the artwork" }
        scaled.asImageBitmap()
    }

    suspend fun clear(component: String) = withContext(Dispatchers.IO) { file(component).delete(); Unit }
}
