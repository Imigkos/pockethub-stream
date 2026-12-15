package com.pockethub.core

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.security.SecureRandom
import kotlin.test.*

class TransferCipherTest {
    private fun seal(data: ByteArray, code: String): ByteArray {
        val out = ByteArrayOutputStream()
        TransferCipher.encrypt(out, code, iterations = 10_000).use { it.write(data) }
        return out.toByteArray()
    }

    @Test fun roundTripsAcrossFrames() {
        val data = ByteArray(TransferCipher.CHUNK * 3 + 123).also { SecureRandom().nextBytes(it) }
        val sealed = seal(data, "ABCD2345")
        assertContentEquals(data, TransferCipher.decrypt(ByteArrayInputStream(sealed), "abcd-2345").readBytes())
    }

    @Test fun emptyAndExactChunk() {
        assertContentEquals(ByteArray(0), TransferCipher.decrypt(ByteArrayInputStream(seal(ByteArray(0), "ABCD2345")), "ABCD2345").readBytes())
        val exact = ByteArray(TransferCipher.CHUNK) { it.toByte() }
        assertContentEquals(exact, TransferCipher.decrypt(ByteArrayInputStream(seal(exact, "ABCD2345")), "ABCD2345").readBytes())
    }

    @Test fun wrongCodeIsReported() {
        val sealed = seal("hello".toByteArray(), "ABCD2345")
        assertFailsWith<WrongTransferCodeException> { TransferCipher.decrypt(ByteArrayInputStream(sealed), "ABCD2346").readBytes() }
    }

    @Test fun truncatedOrTamperedFails() {
        val sealed = seal(ByteArray(TransferCipher.CHUNK * 2) { 7 }, "ABCD2345")
        // Dropping the last frame must not read as a clean end.
        val cut = sealed.copyOf(sealed.size - 40)
        assertFailsWith<IOException> { TransferCipher.decrypt(ByteArrayInputStream(cut), "ABCD2345").readBytes() }
        val flipped = sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1].toInt() xor 1).toByte() }
        assertFailsWith<IOException> { TransferCipher.decrypt(ByteArrayInputStream(flipped), "ABCD2345").readBytes() }
        assertFailsWith<IOException> { TransferCipher.decrypt(ByteArrayInputStream("nope".toByteArray()), "ABCD2345").readBytes() }
    }

    @Test fun codes() {
        val code = TransferCode.generate()
        assertEquals(TransferCode.LENGTH, code.length)
        assertTrue(TransferCode.valid(code))
        assertTrue(TransferCode.valid(TransferCode.display(code).lowercase()))
        assertFalse(TransferCode.valid("ABCD234"))
        assertFalse(TransferCode.valid("ABCD2340"))
        assertEquals("ABCD-2345", TransferCode.display("ABCD2345"))
    }
}
