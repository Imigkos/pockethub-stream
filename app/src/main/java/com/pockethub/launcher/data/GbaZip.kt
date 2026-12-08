package com.pockethub.launcher.data

import java.io.InputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Inspect one GBA without extracting the archive or trusting its declared sizes. */
object GbaZip {
    const val MAX_EXPANDED = 64L * 1024 * 1024
    fun digest(input: InputStream, algorithm: String, checkCancelled: () -> Unit = {}): String {
        var games = 0
        var total = 0L
        var entries = 0
        var result = ""
        ZipInputStream(input.buffered()).use { zip ->
            while (true) {
                checkCancelled()
                val entry = zip.nextEntry ?: break
                check(++entries <= 64) { "Use one game per ZIP, not a collection archive." }
                val name = entry.name
                check(name.length in 1..240 && !name.startsWith('/') && ':' !in name && '#' !in name && '\\' !in name && name.none { it.isISOControl() } && name.trimEnd('/').split('/').none { it.isBlank() || it == "." || it == ".." }) { "ZIP contains an unsupported file path." }
                if (entry.isDirectory) continue
                val game = name.endsWith(".gba", true)
                check(game || name.substringAfterLast('.').lowercase() in setOf("txt", "nfo", "png", "jpg", "jpeg")) { "ZIP must contain one .gba game; nested archives and other formats are unsupported." }
                if (game) check(++games == 1) { "Use one .gba game per ZIP, not a collection archive." }
                val hash = MessageDigest.getInstance(algorithm)
                var bytes = 0L
                val buffer = ByteArray(32_768)
                while (true) {
                    checkCancelled()
                    val n = zip.read(buffer); if (n < 0) break
                    total += n; bytes += n
                    check(total <= MAX_EXPANDED) { "ZIP expands beyond the 64 MB GBA limit." }
                    if (game) hash.update(buffer, 0, n)
                }
                if (game) {
                    check(bytes > 0) { "The GBA inside this ZIP is empty." }
                    result = hash.digest().joinToString("") { "%02x".format(it) }
                }
                zip.closeEntry() // ZipInputStream checks the member CRC after reading it.
            }
        }
        check(games == 1) { "ZIP must contain exactly one .gba game." }
        return result
    }
}
