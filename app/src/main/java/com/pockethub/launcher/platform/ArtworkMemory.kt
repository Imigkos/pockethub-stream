package com.pockethub.launcher.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Shared across tiles and previews; evictions never recycle images still being drawn.
 * [budgetBytes] caps the decoded pixels kept for instant reuse while scrolling back.
 */
class ArtworkMemory(budgetBytes: Int = 8 * 1024 * 1024) {
    private val cache = object : LruCache<String, Bitmap>(budgetBytes) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.allocationByteCount
    }
    // A few decodes run side by side so a grid of covers fills quickly; one key is never decoded twice at once.
    private val decoding = Semaphore(3)
    private val keyLocks = HashMap<String, Mutex>()
    private fun lockFor(key: String): Mutex = synchronized(keyLocks) { keyLocks.getOrPut(key) { Mutex() } }
    private var generation = 0L
    fun clear() = synchronized(cache) { generation++; cache.evictAll() }
    fun bytes(): Int = cache.size()
    suspend fun load(file: File, maxEdge: Int): ImageBitmap? = withContext(Dispatchers.IO) {
        val started = synchronized(cache) { generation }
        val key = "${file.path}:${file.lastModified()}:${file.length()}:$maxEdge"
        // Cached artwork never waits behind another image's decode.
        cache.get(key)?.let { return@withContext it.asImageBitmap() }
        val lock = lockFor(key)
        try { lock.withLock { decoding.withPermit {
            cache.get(key)?.let { return@withPermit it.asImageBitmap() }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.path, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0 || bounds.outWidth.toLong() * bounds.outHeight > 16_000_000) return@withPermit null
            // Subsample only while the longest edge stays at or above the target, then filter down to it exactly:
            // a power-of-two step alone can land at half the needed size and look blocky once stretched.
            val longest = maxOf(bounds.outWidth, bounds.outHeight)
            val options = BitmapFactory.Options().apply {
                inSampleSize = 1
                while (longest / (inSampleSize * 2) >= maxEdge) inSampleSize *= 2
            }
            BitmapFactory.decodeFile(file.path, options)?.let { fitTo(it, maxEdge) }?.let { image ->
                synchronized(cache) { if (started == generation) cache.put(key, image) }
                image.asImageBitmap()
            }
        } } } finally { synchronized(keyLocks) { if (!lock.isLocked) keyLocks.remove(key) } }
    }

    private fun fitTo(image: Bitmap, maxEdge: Int): Bitmap {
        val longest = maxOf(image.width, image.height)
        if (longest <= maxEdge) return image
        val scale = maxEdge.toFloat() / longest
        val scaled = Bitmap.createScaledBitmap(image, maxOf(1, Math.round(image.width * scale)), maxOf(1, Math.round(image.height * scale)), true)
        if (scaled !== image) image.recycle()
        return scaled
    }
}
