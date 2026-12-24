package com.pockethub.launcher.platform

import java.io.File
import java.io.IOException
import kotlin.test.*

class TransferSwapTest {
    private val base = java.nio.file.Files.createTempDirectory("swap").toFile()
    private val data = File(base, "app").apply { mkdirs() }
    private val staging = File(data, "staging").apply { mkdirs() }
    private fun swap() = TransferSwap(data, staging, listOf("prefs", "files")) { root, name -> root == "prefs" && name == "secrets.xml" }
    private fun write(folder: File, path: String, text: String) = File(folder, path).apply { parentFile!!.mkdirs(); writeText(text) }
    private fun installed() = listOf("prefs", "files").flatMap { root -> File(data, root).walkTopDown().filter { it.isFile }.map { it.relativeTo(data).path to it.readText() }.toList() }.toMap()
    private val before = mapOf("prefs/a.xml" to "old", "prefs/secrets.xml" to "mine", "files/art/x" to "old art")

    @BeforeTest fun fill() {
        before.forEach { (path, text) -> write(data, path, text) }
        write(staging, "data/prefs/a.xml", "new"); write(staging, "data/files/art/y", "new art")
    }
    @AfterTest fun clear() { base.deleteRecursively() }

    @Test fun theCopyReplacesEverythingButTheSkippedFiles() {
        swap().apply { }
        assertEquals(mapOf("prefs/a.xml" to "new", "prefs/secrets.xml" to "mine", "files/art/y" to "new art"), installed())
    }
    @Test fun aFailedLastStepPutsTheOldDataBack() {
        val swap = swap()
        assertFailsWith<IOException> { swap.apply { throw IOException("keystore") } }
        assertTrue(swap.restored)
        assertEquals(before, installed())
    }
    @Test fun aCrashOnTheWayInFinishesAtTheNextStart() {
        // The process died (an Error isn't undone) after the old data was moved aside.
        assertFailsWith<Error> { swap().apply { throw Error("killed") } }
        assertFalse(swap().interruptedUndo)
        swap().apply { }
        assertEquals("new", installed()["prefs/a.xml"])
    }
    @Test fun aCrashWhilePuttingBackFinishesAtTheNextStart() {
        assertFailsWith<Error> { swap().apply { throw Error("killed") } }
        File(staging, "UNDOING").createNewFile(); File(staging, "UNDONE").createNewFile()
        File(data, "prefs/a.xml").delete(); File(data, "files/art").deleteRecursively()
        File(staging, "old/prefs/a.xml").renameTo(File(data, "prefs/a.xml"))
        val next = swap()
        assertTrue(next.interruptedUndo && !next.restored)
        next.undo()
        assertTrue(next.restored)
        assertEquals(before, installed())
    }
}
