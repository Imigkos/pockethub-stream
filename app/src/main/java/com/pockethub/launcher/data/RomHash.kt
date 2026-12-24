package com.pockethub.launcher.data

import java.io.InputStream
import java.security.MessageDigest

/** Checks a ROM against the hash RomM keeps for it. */
object RomHash {
    /** MAME CHD v5: the header holds the SHA-1 of the disc inside, which scanners may record in place of the file's own. */
    private const val CHD_HEADER = 124
    private val CHD_HASHES = listOf(64, 84)

    /** The hash of [input] as RomM counts it: a ZIP's game rather than the ZIP, anything else byte for byte. */
    fun digest(input: InputStream, fileName: String, algorithm: String, checkCancelled: () -> Unit = {}): String =
        read(input, fileName, algorithm, checkCancelled).first

    /** True when [input], a file called [fileName], is the ROM with the hash [expected]. */
    fun matches(input: InputStream, fileName: String, algorithm: String, expected: String, checkCancelled: () -> Unit = {}): Boolean {
        val (own, header) = read(input, fileName, algorithm, checkCancelled)
        return own == expected || (algorithm == "SHA-1" && expected in chdHashes(header))
    }

    private fun read(input: InputStream, fileName: String, algorithm: String, checkCancelled: () -> Unit): Pair<String, ByteArray> {
        if (fileName.endsWith(".zip", ignoreCase = true)) return GbaZip.digest(input, algorithm, checkCancelled) to ByteArray(0)
        val hash = MessageDigest.getInstance(algorithm)
        val header = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(256 * 1024)
        while (true) {
            checkCancelled()
            val count = input.read(buffer)
            if (count < 0) break
            hash.update(buffer, 0, count)
            if (header.size() < CHD_HEADER) header.write(buffer, 0, minOf(count, CHD_HEADER - header.size()))
        }
        return hex(hash.digest()) to header.toByteArray()
    }

    private fun chdHashes(header: ByteArray): List<String> {
        val version5 = header.size == CHD_HEADER && String(header, 0, 8, Charsets.US_ASCII) == "MComprHD" && header[15].toInt() == 5
        return if (version5) CHD_HASHES.map { hex(header.copyOfRange(it, it + 20)) } else emptyList()
    }
    private fun hex(bytes: ByteArray) = bytes.joinToString("") { "%02x".format(it) }
}
