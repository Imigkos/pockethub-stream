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

/**
 * The custom background, plus artwork kept per theme ("wallpaper/themes/<THEME>") so a theme built around a
 * picture brings it back whenever it is chosen. Theme artwork wins over the custom background.
 */
class WallpaperStore(private val context: Context) {
    private val file get() = File(context.filesDir, "wallpaper/background")
    private fun themeFile(theme: String) = File(context.filesDir, "wallpaper/themes/${theme.filter { it.isLetterOrDigit() || it == '_' }}")
    suspend fun load(): ImageBitmap? = load(file)
    suspend fun loadTheme(theme: String): ImageBitmap? = load(themeFile(theme))
    suspend fun importTheme(theme: String, uri: Uri): ImageBitmap = import(uri, themeFile(theme))
    /** Keeps [bytes] (an already checked picture) as [theme]'s artwork, replacing any it had. */
    fun saveTheme(theme: String, bytes: ByteArray) {
        val target = themeFile(theme)
        target.parentFile?.mkdirs()
        val temp = File(target.parentFile, "${target.name}.part")
        temp.writeBytes(bytes)
        check(temp.renameTo(target)) { "Could not save the theme artwork" }
    }
    fun clearTheme(theme: String) {
        val target = themeFile(theme)
        check(!target.exists() || target.delete()) { "Could not remove the theme artwork" }
    }
    private suspend fun load(file: File): ImageBitmap? = withContext(Dispatchers.IO) {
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
    suspend fun import(uri: Uri): ImageBitmap = import(uri, file)
    private suspend fun import(uri: Uri, file: File): ImageBitmap = withContext(Dispatchers.IO) {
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
