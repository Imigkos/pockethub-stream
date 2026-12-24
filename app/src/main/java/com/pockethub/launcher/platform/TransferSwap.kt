package com.pockethub.launcher.platform

import java.io.File
import java.io.IOException

/**
 * Puts a received copy in place of this install's data, or leaves the data as it was. The old data is moved aside
 * first and only deleted once everything new is in. Every step leaves a marker, so a run cut short by a crash or a
 * dead battery picks up where it was.
 *
 * [data] and [staging] are on the same storage, [roots] are the folders to replace in [data], and [skipped] names
 * the files that stay.
 */
internal class TransferSwap(private val data: File, private val staging: File, private val roots: List<String>, private val skipped: (root: String, name: String) -> Boolean) {
    private val old = File(staging, "old")
    /** All old data is aside; what is in place now is new. */
    private val aside = File(staging, "CLEARED")
    private val undoing = File(staging, "UNDOING")
    /** Undoing: the new data is gone, so what is in place now is old. */
    private val undone = File(staging, "UNDONE")

    /** True when a previous run was putting the old data back and has to finish that. */
    val interruptedUndo: Boolean get() = undoing.exists()

    /** The old data is back in full. */
    val restored: Boolean get() = undone.exists() && roots.all { File(old, it).listFiles().isNullOrEmpty() }

    /** Swaps the data and runs [finish]. When either fails, everything is put back and the failure is thrown. */
    fun apply(finish: () -> Unit) {
        try {
            if (!aside.exists()) {
                roots.forEach { root -> replaceable(root).forEach { move(it, File(old, "$root/${it.name}")) } }
                mark(aside)
            }
            roots.forEach { root -> File(staging, "data/$root").listFiles()?.forEach { move(it, File(data, "$root/${it.name}")) } }
            finish()
        } catch (failure: Exception) {
            mark(undoing)
            undo()
            throw failure
        }
    }

    /** Puts the old data back. */
    fun undo() {
        if (aside.exists() && !undone.exists()) {
            roots.forEach { root -> replaceable(root).forEach { if (!it.deleteRecursively()) throw IOException("Couldn't clear ${it.name}") } }
        }
        mark(undone)
        roots.forEach { root -> File(old, root).listFiles()?.forEach { move(it, File(data, "$root/${it.name}")) } }
    }

    private fun replaceable(root: String): List<File> = File(data, root).listFiles().orEmpty().filterNot { skipped(root, it.name) }
    private fun mark(marker: File) { if (!marker.exists() && !marker.createNewFile()) throw IOException("Couldn't write to storage") }
    private fun move(from: File, to: File) {
        to.parentFile?.mkdirs()
        if (to.exists() && !to.deleteRecursively()) throw IOException("Couldn't replace ${to.name}")
        if (from.renameTo(to)) return
        if (!from.copyRecursively(to, overwrite = true)) throw IOException("Couldn't move ${from.name}")
        from.deleteRecursively()
    }
}
