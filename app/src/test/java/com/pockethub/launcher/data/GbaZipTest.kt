package com.pockethub.launcher.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import kotlin.test.*

class GbaZipTest {
    private val payload = ByteArray(128) { it.toByte() }
    private fun archive(vararg entries: Pair<String, ByteArray>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip -> entries.forEach { (name, bytes) -> zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() } }
    }.toByteArray()
    @Test fun oneGameZipHashesTheGameAndAllowsSmallReadmeFiles() {
        val zip = archive("Folder/Test.gba" to payload, "readme.txt" to "fixture".toByteArray())
        assertEquals(RommContract.digest("SHA-1", payload), GbaZip.digest(ByteArrayInputStream(zip), "SHA-1"))
        assertEquals(RommContract.digest("MD5", payload), GbaZip.digest(ByteArrayInputStream(zip), "MD5"))
    }
    @Test fun collectionsTraversalNestedArchivesEmptyAndOversizedContentAreRejected() {
        listOf(archive("First.gba" to payload, "Second.gba" to payload), archive("../Test.gba" to payload), archive("/Test.gba" to payload),
            archive("Folder\\Test.gba" to payload), archive("nested.zip" to payload), archive("Empty.gba" to byteArrayOf()), byteArrayOf(1, 2, 3)).forEach {
            assertFails { GbaZip.digest(ByteArrayInputStream(it), "SHA-1") }
        }
        val huge = archive("TooLarge.gba" to ByteArray((GbaZip.MAX_EXPANDED + 1).toInt()))
        assertFails { GbaZip.digest(ByteArrayInputStream(huge), "SHA-1") }
    }
    @Test fun zipDownloadVerifiesInnerChecksumAndKeepsCompressedBytes() = runTest {
        MockWebServer().use { server ->
            val bytes = archive("Test.gba" to payload)
            val game = ServerGame(2, 3, "Test", "Test.zip", bytes.size.toLong(), RommContract.digest("SHA-1", payload), "", "", "", "")
            val file = File.createTempFile("pockethub-zip", ".part")
            try {
                server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
                RommClient().download(server.url("/"), "fixture", game, file) {}
                assertContentEquals(bytes, file.readBytes())
                server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
                assertFails { RommClient().download(server.url("/"), "fixture", game.copy(sha1 = "0".repeat(40)), file) {} }
                assertFalse(file.exists())
            } finally { file.delete() }
        }
    }
    @Test fun inspectionCanBeCancelledWithoutFinishingAnArchive() {
        assertFailsWith<kotlinx.coroutines.CancellationException> {
            GbaZip.digest(ByteArrayInputStream(archive("Test.gba" to payload)), "SHA-1") { throw kotlinx.coroutines.CancellationException("cancel") }
        }
    }
}
