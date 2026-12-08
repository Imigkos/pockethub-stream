package com.pockethub.launcher

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.pockethub.launcher.platform.ArtworkMemory
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ArtworkMemoryTest {
    @Test fun rapidArtworkBrowsingStaysBoundedAndSharesDecodes() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.cacheDir, "artwork-budget-test").apply { mkdirs() }
        val memory = ArtworkMemory()
        val source = Bitmap.createBitmap(1600, 1200, Bitmap.Config.ARGB_8888)
        try {
            repeat(30) { n ->
                val file = File(folder, "$n.png")
                source.eraseColor(android.graphics.Color.rgb(n * 7, 80, 120))
                file.outputStream().use { source.compress(Bitmap.CompressFormat.PNG, 100, it) }
                val first = requireNotNull(memory.load(file, 768))
                assertTrue(first.width <= 768 && first.height <= 768)
                assertSame(first.asAndroidBitmap(), requireNotNull(memory.load(file, 768)).asAndroidBitmap())
                assertTrue("Decoded artwork cache exceeds 8 MiB", memory.bytes() <= 8 * 1024 * 1024)
                assertTrue(requireNotNull(memory.load(file, 256)).width <= 256)
            }
            memory.clear()
            assertEquals(0, memory.bytes())
        } finally { memory.clear(); source.recycle(); folder.listFiles()?.forEach { it.delete() }; folder.delete() }
    }
}
