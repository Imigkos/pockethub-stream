package com.pockethub.launcher.platform

import kotlinx.coroutines.CancellationException
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.MessageDigest
import kotlin.test.*

class PendingUpdateStoreTest {
    @get:Rule val temporary = TemporaryFolder()
    private fun seed(code: Long = 120): SavedUpdate {
        val directory = temporary.root
        val store = PendingUpdateStore(directory)
        val file = store.apk(code).apply { writeBytes("signed-fixture-$code".toByteArray()) }
        val hash = MessageDigest.getInstance("SHA-256").digest(file.readBytes()).joinToString("") { "%02x".format(it) }
        val release = ApkRelease(code, "0.2.$code", file.length(), hash, "http://100.96.25.125:8092", "Recovery test")
        store.save(release, file)
        return SavedUpdate(release, file)
    }
    @Test fun processRestartRehashesAndRevalidatesTheExactPackageVersion() {
        val saved = seed()
        var verified = false
        val restored = PendingUpdateStore(temporary.root).restore(100, { file, version ->
            assertEquals(saved.file.canonicalFile, file.canonicalFile)
            assertEquals(120L, version)
            verified = true
        })
        assertTrue(verified)
        assertEquals(saved.release, restored?.release)
    }
    @Test fun changedBytesAndWrongSignaturesCannotBeRestored() {
        val saved = seed()
        saved.file.writeBytes(saved.file.readBytes().also { it[0] = (it[0].toInt() xor 1).toByte() })
        assertNull(PendingUpdateStore(temporary.root).restore(100, { _, _ -> fail("Corrupt APK reached signature validation") }))
        assertFalse(saved.file.exists())
        seed()
        assertNull(PendingUpdateStore(temporary.root).restore(100, { _, _ -> error("Wrong signing key") }))
        assertFalse(File(temporary.root, "verified.json").exists())
    }
    @Test fun successfulInstallationRemovesTheOldPendingApk() {
        val saved = seed()
        assertNull(PendingUpdateStore(temporary.root).restore(120, { _, _ -> fail("Installed version must not be offered") }))
        assertFalse(saved.file.exists())
    }
    @Test fun interruptedDownloadAndMalformedMetadataAreDiscardedWithoutTouchingOtherFiles() {
        seed()
        File(temporary.root, "download.part").writeText("incomplete")
        File(temporary.root, "verified.next").writeText("unfinished transaction")
        val other = File(temporary.root, "notes.txt").apply { writeText("keep") }
        File(temporary.root, "verified.json").writeText("{broken")
        assertNull(PendingUpdateStore(temporary.root).restore(100, { _, _ -> fail("Malformed record accepted") }))
        assertEquals(listOf("notes.txt"), temporary.root.list()!!.toList())
        assertEquals("keep", other.readText())
    }
    @Test fun savingANewerUpdateRetiresTheOldApkAfterTheNewRecordExists() {
        val old = seed()
        val newer = seed(121)
        assertFalse(old.file.exists())
        assertEquals(newer.release, PendingUpdateStore(temporary.root).restore(100, { _, _ -> })?.release)
    }
    @Test fun cancellationKeepsTheVerifiedDownloadForNextTime() {
        val saved = seed()
        assertFailsWith<CancellationException> { PendingUpdateStore(temporary.root).restore(100, { _, _ -> }, { throw CancellationException() }) }
        assertTrue(saved.file.exists())
        assertNotNull(PendingUpdateStore(temporary.root).restore(100, { _, _ -> }))
    }
    @Test fun credentialsInTheUrlOrOutOfRangeVersionsAreRejected() {
        seed()
        val record = File(temporary.root, "verified.json")
        record.writeText(record.readText().replace(":8092", ":8092?token=must-not-be-saved"))
        assertNull(PendingUpdateStore(temporary.root).restore(100, { _, _ -> fail("Credential URL accepted") }))
        assertFailsWith<IllegalArgumentException> { PendingUpdateStore(temporary.root).apk(Long.MAX_VALUE) }
    }
}
