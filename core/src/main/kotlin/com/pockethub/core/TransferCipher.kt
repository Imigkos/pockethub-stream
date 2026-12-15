package com.pockethub.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/** The code typed on the new handheld doesn't open this transfer. */
class WrongTransferCodeException : IOException("That code doesn't match. Check the code on the other handheld.")

/**
 * The one-time code that protects a handheld-to-handheld transfer: 8 letters and digits, with look-alikes
 * (0/O, 1/I/L) left out so it can be read off one screen and typed on another with a controller.
 */
object TransferCode {
    private const val ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    const val LENGTH = 8

    fun generate(random: SecureRandom = SecureRandom()): String = String(CharArray(LENGTH) { ALPHABET[random.nextInt(ALPHABET.length)] })

    /** Uppercase, with spaces and dashes dropped. */
    fun normalize(typed: String): String = typed.uppercase().filter { it in 'A'..'Z' || it in '0'..'9' }

    fun valid(typed: String): Boolean = normalize(typed).let { code -> code.length == LENGTH && code.all(ALPHABET::contains) }

    /** "K7QF-9XMR": easier to read aloud and copy. */
    fun display(code: String): String = if (code.length == LENGTH) code.substring(0, 4) + "-" + code.substring(4) else code
}

/**
 * Streams a transfer through AES-256-GCM in 64 KiB frames, keyed from the transfer code with PBKDF2. Each frame
 * has its own nonce (random prefix and frame counter) and authenticates the header and whether it is the last
 * frame, so a transfer cut short or reordered fails instead of restoring half a handheld.
 *
 * Layout: "PHXF" 1 · iterations (4) · salt (16) · nonce prefix (8), then frames of: length (4, top bit = last) · ciphertext.
 */
object TransferCipher {
    private val MAGIC = byteArrayOf('P'.code.toByte(), 'H'.code.toByte(), 'X'.code.toByte(), 'F'.code.toByte(), 1)
    const val ITERATIONS = 210_000
    const val CHUNK = 64 * 1024
    private const val HEADER = 5 + 4 + 16 + 8
    private const val TAG_BITS = 128
    private const val LAST = Int.MIN_VALUE

    private fun key(code: String, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(TransferCode.normalize(code).toCharArray(), salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally { spec.clearPassword() }
    }

    private fun nonce(prefix: ByteArray, counter: Int) = prefix + byteArrayOf((counter ushr 24).toByte(), (counter ushr 16).toByte(), (counter ushr 8).toByte(), counter.toByte())

    private fun intBytes(value: Int) = byteArrayOf((value ushr 24).toByte(), (value ushr 16).toByte(), (value ushr 8).toByte(), value.toByte())

    /** Everything written to the returned stream reaches [target] encrypted; closing it seals the last frame and closes [target]. */
    fun encrypt(target: OutputStream, code: String, random: SecureRandom = SecureRandom(), iterations: Int = ITERATIONS): OutputStream {
        val salt = ByteArray(16).also(random::nextBytes)
        val prefix = ByteArray(8).also(random::nextBytes)
        val header = MAGIC + intBytes(iterations) + salt + prefix
        val key = key(code, salt, iterations)
        target.write(header)
        return object : OutputStream() {
            private val buffer = ByteArrayOutputStream(CHUNK)
            private var counter = 0
            private var closed = false
            private fun frame(last: Boolean) {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, counter++)))
                cipher.updateAAD(header + byteArrayOf(if (last) 1 else 0))
                val sealed = cipher.doFinal(buffer.toByteArray())
                buffer.reset()
                target.write(intBytes(sealed.size or if (last) LAST else 0))
                target.write(sealed)
            }
            override fun write(b: Int) { write(byteArrayOf(b.toByte()), 0, 1) }
            override fun write(b: ByteArray, off: Int, len: Int) {
                check(!closed) { "Transfer already sealed" }
                var at = off; var left = len
                while (left > 0) {
                    val take = minOf(left, CHUNK - buffer.size())
                    buffer.write(b, at, take); at += take; left -= take
                    if (buffer.size() == CHUNK) frame(last = false)
                }
            }
            override fun flush() = target.flush()
            override fun close() {
                if (closed) return
                closed = true
                target.use { frame(last = true); it.flush() }
            }
        }
    }

    /**
     * Reads what [encrypt] wrote. A wrong code fails on the first frame with [WrongTransferCodeException]; a damaged or
     * cut-short transfer fails with an [IOException], never with partial data passed off as the end.
     */
    fun decrypt(source: InputStream, code: String): InputStream {
        val input = DataInputStream(source)
        val header = ByteArray(HEADER)
        try { input.readFully(header) } catch (e: EOFException) { throw IOException("This isn't a PocketHub transfer", e) }
        if (!header.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)) throw IOException("This isn't a PocketHub transfer, or it's from a newer PocketHub")
        val iterations = ((header[5].toInt() and 0xff) shl 24) or ((header[6].toInt() and 0xff) shl 16) or ((header[7].toInt() and 0xff) shl 8) or (header[8].toInt() and 0xff)
        if (iterations !in 10_000..5_000_000) throw IOException("This isn't a PocketHub transfer")
        val salt = header.copyOfRange(9, 25)
        val prefix = header.copyOfRange(25, 33)
        val key = key(code, salt, iterations)
        return object : InputStream() {
            private var plain = ByteArray(0)
            private var at = 0
            private var counter = 0
            private var finished = false
            private fun next(): Boolean {
                if (finished) return false
                val word = try { input.readInt() } catch (e: EOFException) { throw IOException("The transfer stopped before it finished", e) }
                val last = word and LAST != 0
                val size = word and LAST.inv()
                if (size < TAG_BITS / 8 || size > CHUNK + TAG_BITS / 8) throw IOException("The transfer is damaged")
                val sealed = ByteArray(size)
                try { input.readFully(sealed) } catch (e: EOFException) { throw IOException("The transfer stopped before it finished", e) }
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, nonce(prefix, counter)))
                cipher.updateAAD(header + byteArrayOf(if (last) 1 else 0))
                plain = try { cipher.doFinal(sealed) } catch (e: AEADBadTagException) {
                    if (counter == 0) throw WrongTransferCodeException() else throw IOException("The transfer is damaged", e)
                } catch (e: GeneralSecurityException) { throw IOException("The transfer is damaged", e) }
                counter++; at = 0; finished = last
                return true
            }
            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) == -1) -1 else one[0].toInt() and 0xff
            }
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                while (at >= plain.size) if (!next()) return -1
                val take = minOf(len, plain.size - at)
                System.arraycopy(plain, at, b, off, take); at += take
                return take
            }
            override fun close() = source.close()
        }
    }
}
