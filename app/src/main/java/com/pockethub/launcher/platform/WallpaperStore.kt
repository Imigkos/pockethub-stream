package com.pockethub.launcher.platform

import android.content.Context
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.pockethub.launcher.data.readBytesBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class WallpaperStore(private val context: Context) {
    private val file get() = File(context.filesDir, "wallpaper/background")
    suspend fun load(): ImageBitmap? = withContext(Dispatchers.IO) {
        runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            require(bounds.outWidth > 0 && bounds.outHeight > 0)
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (bounds.outWidth / inSampleSize > 1920 || bounds.outHeight / inSampleSize > 1920) inSampleSize *= 2
            }
            BitmapFactory.decodeFile(file.path, options)?.asImageBitmap()
        }.getOrNull()
    }
    suspend fun import(uri: Uri): ImageBitmap = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytesBounded(8 * 1024 * 1024) } ?: error("Could not read the background image")
        val image = decode(bytes)
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "import.tmp")
        temp.writeBytes(bytes)
        check(temp.renameTo(file)) { "Could not save background" }
        image
    }
    fun clear() {
        check(!file.exists() || file.delete()) { "Could not remove the background image" }
        File(file.parentFile, "import.tmp").delete()
    }
    private fun decode(bytes: ByteArray): ImageBitmap {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        require(bounds.outWidth > 0 && bounds.outHeight > 0 && bounds.outMimeType in setOf("image/jpeg", "image/png", "image/webp")) { "Choose a JPEG, PNG or WebP image" }
        var sample = 1
        while (bounds.outWidth / sample > 1920 || bounds.outHeight / sample > 1920) sample *= 2
        return (BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: error("Could not decode background image")).asImageBitmap()
    }
}
