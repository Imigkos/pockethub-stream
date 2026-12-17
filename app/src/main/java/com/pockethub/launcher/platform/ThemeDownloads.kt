package com.pockethub.launcher.platform

import android.content.Context
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import com.pockethub.core.PrivateEndpoints
import com.pockethub.launcher.data.PrivateHttp
import com.pockethub.launcher.data.StoreTheme
import com.pockethub.launcher.data.ThemeCatalog
import com.pockethub.launcher.data.readBytesBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.IOException

/**
 * The theme store's client: lists image themes on hserver's home service, caches their small previews, and downloads a
 * theme's full picture into [WallpaperStore]'s per-theme artwork, where the theme picks it up like any theme artwork.
 */
class ThemeDownloads(private val context: Context, private val wallpapers: WallpaperStore) {
    private val versionsFile get() = File(context.filesDir, "wallpaper/store-versions.json")
    private val previewDir get() = File(context.cacheDir, "theme-previews")

    private fun url(baseUrl: String, path: String): String {
        require(baseUrl.isNotBlank()) { "Set the home server in Settings > Advanced > Home server first" }
        PrivateEndpoints.parse(baseUrl)
        return baseUrl.trim().trimEnd('/') + path
    }
    private suspend fun get(baseUrl: String, token: String, path: String, limit: Int, timeoutSeconds: Int): ByteArray {
        require(token.isNotBlank()) { "Add the home server's read token in Settings > Advanced > Home server" }
        val request = Request.Builder().url(url(baseUrl, path)).header("Authorization", "Bearer $token").build()
        return PrivateHttp.response(PrivateHttp.client(timeoutSeconds), request).use { response ->
            if (!response.isSuccessful) throw IOException(when (response.code) {
                401, 403 -> "hserver refused the read token. Check it in Settings > Advanced > Home server."
                404 -> "hserver has no theme store yet. Update the home service on hserver."
                else -> "hserver answered HTTP ${response.code}"
            })
            withContext(Dispatchers.IO) { (response.body ?: throw IOException("Empty response")).byteStream().use { it.readBytesBounded(limit) } }
        }
    }

    suspend fun catalog(baseUrl: String, token: String): List<StoreTheme> =
        ThemeCatalog.parse(String(get(baseUrl, token, "/v1/themes", 256 * 1024, 8), Charsets.UTF_8))

    /** Downloaded themes: name to the version that was downloaded from the store. */
    suspend fun installed(): Map<String, Int> = withContext(Dispatchers.IO) {
        val versions = runCatching { ThemeCatalog.parseVersions(versionsFile.readText()) }.getOrDefault(emptyMap())
        val files = artwork().filter { it.length() > 0 }
        val downloaded = ThemeCatalog.downloaded(files.map { it.name }, versions)
        // Pictures the store didn't download (hand-picked theme artwork from 0.20 to 0.22) are stale: one was how
        // Wolf School's picture ended up under Seaside Town. Delete them so each theme only ever shows its own.
        files.filter { it.name !in downloaded }.forEach { it.delete() }
        downloaded
    }
    suspend fun installedBytes(): Map<String, Long> = withContext(Dispatchers.IO) {
        artwork().associate { it.name to it.length() }
    }
    /** Per-theme artwork files, without the temporary files beside them. */
    private fun artwork(): List<File> = File(context.filesDir, "wallpaper/themes").listFiles()
        ?.filter { it.isFile && THEME_FILE.matches(it.name) }.orEmpty()
    private companion object { val THEME_FILE = Regex("^[A-Z][A-Z0-9_]{0,39}$") }

    /** The theme's small preview, from the cache when this version was fetched before. */
    suspend fun preview(baseUrl: String, token: String, theme: StoreTheme): ImageBitmap? {
        val file = File(previewDir, "${theme.id}-v${theme.version}.jpg")
        val bytes = withContext(Dispatchers.IO) { if (file.isFile) runCatching { file.readBytes() }.getOrNull() else null }
            ?: get(baseUrl, token, "/v1/themes/${theme.id}/preview.jpg", 2 * 1024 * 1024, 15).also { fetched ->
                withContext(Dispatchers.IO) {
                    previewDir.mkdirs()
                    previewDir.listFiles()?.filter { it.name.startsWith("${theme.id}-v") }?.forEach { it.delete() }
                    file.writeBytes(fetched)
                }
            }
        return withContext(Dispatchers.Default) { decode(bytes, 720)?.asImageBitmap() }
    }

    /** Downloads the full picture and keeps it as the theme's artwork. Returns it, decoded for the screen. */
    suspend fun install(baseUrl: String, token: String, theme: StoreTheme): ImageBitmap {
        val bytes = get(baseUrl, token, "/v1/themes/${theme.id}/backdrop.jpg", 12 * 1024 * 1024, 60)
        val image = withContext(Dispatchers.Default) { decode(bytes, 1920) } ?: throw IOException("hserver sent a picture that could not be read")
        withContext(Dispatchers.IO) {
            wallpapers.saveTheme(theme.id, bytes)
            val versions = runCatching { ThemeCatalog.parseVersions(versionsFile.readText()) }.getOrDefault(emptyMap()) + (theme.id to theme.version)
            versionsFile.parentFile?.mkdirs()
            versionsFile.writeText(ThemeCatalog.versionsJson(versions))
        }
        return image.asImageBitmap()
    }

    /** Deletes the downloaded picture; the theme falls back to its drawn backdrop. */
    suspend fun remove(id: String) = withContext(Dispatchers.IO) {
        wallpapers.clearTheme(id)
        val versions = runCatching { ThemeCatalog.parseVersions(versionsFile.readText()) }.getOrDefault(emptyMap()) - id
        if (versionsFile.exists()) versionsFile.writeText(ThemeCatalog.versionsJson(versions))
    }

    private fun decode(bytes: ByteArray, longest: Int) = run {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@run null
        var sample = 1
        while (bounds.outWidth / sample > longest || bounds.outHeight / sample > longest) sample *= 2
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }
}
