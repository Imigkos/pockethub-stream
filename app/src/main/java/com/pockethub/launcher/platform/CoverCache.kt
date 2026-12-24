package com.pockethub.launcher.platform

import java.io.File

/** Saved covers, at most [limit] bytes: the ones not looked at for longest make room for new ones. */
internal class CoverCache(private val limit: Long = 128L * 1024 * 1024) {
    /** The saved cover, marked as just used; null when there is none. */
    fun use(file: File): File? = file.takeIf { it.isFile }?.also { it.setLastModified(System.currentTimeMillis()) }

    /** Clears old covers from [folder] once it is over the limit, down to three quarters of it so this stays rare. */
    fun trim(folder: File) {
        val files = folder.listFiles()?.filter { it.isFile }.orEmpty()
        var total = files.sumOf { it.length() }
        if (total <= limit) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (total <= limit / 4 * 3) break
            val size = file.length()
            if (file.delete()) total -= size
        }
    }
}
