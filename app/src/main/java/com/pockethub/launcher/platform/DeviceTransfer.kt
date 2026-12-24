package com.pockethub.launcher.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.StatFs
import androidx.core.content.pm.PackageInfoCompat
import com.pockethub.core.TransferCipher
import com.pockethub.launcher.MainActivity
import com.pockethub.launcher.data.SecretVault
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.Deflater
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** What a transfer says about itself before its files arrive. */
data class TransferManifest(val format: Int, val appVersion: Long, val from: String, val bytes: Long, val files: Int)

/** Shown on the new handheld after a transfer, until the person dismisses the re-allow checklist. */
data class TransferDone(val from: String, val at: Long)

/**
 * Copies PocketHub Stream from one handheld to another as a 1:1 copy: every preference file, DataStore, the stream
 * module's database, pairing certificate and identity, artwork, wallpaper, libraries, downloads and history, plus every
 * secret from [SecretVault]. Secrets leave the old handheld decrypted only inside the code-encrypted transfer, and the
 * new one encrypts them again with its own keystore key (keystore keys never leave a device).
 *
 * Receiving only stages the files. They replace this install's data at the next process start, in
 * [applyPending], before anything has opened a preference file or database; [TransferSwap] undoes that when it fails.
 */
class DeviceTransfer(private val context: Context, private val vault: SecretVault) {
    companion object {
        const val FORMAT = 1
        private val ROOTS = listOf("shared_prefs", "files", "databases")
        private const val DONE_PREFS = "device-transfer"
        /** Per-device state that would be wrong on another handheld, and the secrets file (sent decrypted instead). */
        private val SKIP_PREFS = setOf("encrypted_secrets.xml", "DecoderTombstone.xml", "GlPreferences.xml", "$DONE_PREFS.xml")
        private const val STAGING = "transfer_staging"
        private const val READY = "READY"
        private const val FAILURE = "failure"
        private const val SECRETS = "secrets.json"
        private const val MANIFEST = "manifest.json"

        private fun skipped(root: String, path: String): Boolean {
            val name = path.substringAfterLast('/')
            return when (root) {
                "shared_prefs" -> path in SKIP_PREFS || name.endsWith(".bak")
                "files" -> path == "updates" || path.startsWith("updates/") || name.endsWith(".part") || name.endsWith(".tmp")
                "databases" -> name.endsWith("-journal")
                else -> true
            }
        }

        private fun stagingDir(context: Context) = context.getDir(STAGING, Context.MODE_PRIVATE)

        /**
         * Puts a received transfer in place. Called first thing in [android.app.Application.onCreate]. When that fails,
         * this handheld keeps the data it had and [takeFailure] says why.
         */
        fun applyPending(context: Context) {
            val staging = stagingDir(context)
            val ready = File(staging, READY)
            if (!ready.exists()) { staging.listFiles()?.forEach { it.deleteRecursively() }; return }
            val swap = TransferSwap(context.dataDir, staging, ROOTS, ::skipped)
            val outcome = runCatching {
                if (swap.interruptedUndo) { swap.undo(); throw IOException("It was interrupted") }
                val manifest = JSONObject(ready.readText())
                swap.apply {
                    val secrets = File(staging, SECRETS).takeIf { it.exists() }?.readText()?.let(::JSONObject)
                    if (secrets != null) SecretVault(context).replaceAll(secrets.keys().asSequence().associateWith { secrets.optString(it) })
                    check(context.getSharedPreferences(DONE_PREFS, Context.MODE_PRIVATE).edit()
                        .putString("from", manifest.optString("from")).putLong("at", System.currentTimeMillis()).commit()) { "Couldn't save the result" }
                }
            }
            outcome.onFailure { failure ->
                context.getSharedPreferences(DONE_PREFS, Context.MODE_PRIVATE).edit()
                    .putString(FAILURE, "The copy from your other handheld couldn't be put in place: ${failure.message ?: "storage error"}. " +
                        "This handheld kept its own data and the other one still has everything. Try the transfer again.").commit()
            }
            // Old data that couldn't be put back yet stays aside for the next start.
            if (outcome.isSuccess || swap.restored) {
                // READY goes first: without it a half-deleted staging folder is only leftovers.
                ready.delete()
                staging.deleteRecursively()
            }
        }
    }

    private val data get() = context.dataDir
    private val staging get() = stagingDir(context)

    private fun appVersion(): Long = PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    /** Every file that goes, by its path under the app's data folder. */
    fun files(): List<Pair<String, File>> = ROOTS.flatMap { root ->
        val base = File(data, root)
        base.walkTopDown().filter { it.isFile }.mapNotNull { file ->
            val path = file.relativeTo(base).invariantSeparatorsPath
            if (skipped(root, path)) null else "$root/$path" to file
        }.toList()
    }

    fun size(): Long = files().sumOf { it.second.length() }

    /** Writes the whole install to [target], encrypted with [code]. [progress] gets bytes done and the total. */
    fun write(target: OutputStream, code: String, progress: (Long, Long) -> Unit = { _, _ -> }) {
        val files = files()
        val total = files.sumOf { it.second.length() }
        val manifest = JSONObject().put("format", FORMAT).put("appVersion", appVersion())
            .put("from", "${Build.MANUFACTURER} ${Build.MODEL}".trim()).put("bytes", total).put("files", files.size)
        ZipOutputStream(TransferCipher.encrypt(target.buffered(256 * 1024), code)).use { zip ->
            zip.setLevel(Deflater.BEST_SPEED)
            zip.putNextEntry(ZipEntry(MANIFEST)); zip.write(manifest.toString().toByteArray()); zip.closeEntry()
            zip.putNextEntry(ZipEntry(SECRETS)); zip.write(JSONObject(vault.exportAll()).toString().toByteArray()); zip.closeEntry()
            var done = 0L
            val buffer = ByteArray(64 * 1024)
            files.forEach { (path, file) ->
                // A file that vanished since the list was made (a finished download, a rotated log) is skipped.
                val input = runCatching { file.inputStream() }.getOrNull() ?: return@forEach
                zip.putNextEntry(ZipEntry("data/$path").apply { time = file.lastModified() })
                input.use { stream ->
                    while (true) {
                        val read = stream.read(buffer)
                        if (read < 0) break
                        zip.write(buffer, 0, read); done += read
                        progress(done, total)
                    }
                }
                zip.closeEntry()
            }
        }
    }

    /**
     * Reads a transfer from [source] into staging and marks it ready; [restart] then puts it in place. Fails, leaving this
     * install as it was, on a wrong code, a damaged or incomplete transfer, a newer PocketHub on the other side or too
     * little space.
     */
    fun receive(source: InputStream, code: String, progress: (Long, Long) -> Unit = { _, _ -> }): TransferManifest {
        staging.listFiles()?.forEach { it.deleteRecursively() }
        val stageData = File(staging, "data").canonicalFile
        try {
            val plain = TransferCipher.decrypt(source.buffered(256 * 1024), code)
            var manifest: TransferManifest? = null
            var done = 0L
            var total = 0L
            val buffer = ByteArray(64 * 1024)
            val zip = ZipInputStream(plain)
            while (true) {
                val entry = zip.nextEntry ?: break
                when {
                    entry.name == MANIFEST -> {
                        val json = JSONObject(zip.readBytes().toString(Charsets.UTF_8))
                        val found = TransferManifest(json.optInt("format"), json.optLong("appVersion"), json.optString("from").ifBlank { "your other handheld" },
                            json.optLong("bytes"), json.optInt("files"))
                        if (found.format != FORMAT) throw IOException("The other handheld has a different PocketHub. Update both to the same version.")
                        if (found.appVersion > appVersion()) throw IOException("The other handheld has a newer PocketHub. Update this one first.")
                        val free = StatFs(data.path).availableBytes
                        if (free < found.bytes + 64L * 1024 * 1024) throw IOException("Not enough space here: the copy needs ${found.bytes / (1024 * 1024)} MB")
                        manifest = found; total = found.bytes
                    }
                    manifest == null -> throw IOException("This isn't a PocketHub transfer")
                    entry.name == SECRETS -> File(staging, SECRETS).writeBytes(zip.readBytes())
                    entry.name.startsWith("data/") && !entry.isDirectory -> {
                        val path = entry.name.removePrefix("data/")
                        val root = path.substringBefore('/')
                        if (root !in ROOTS || path.split('/').any { it.isEmpty() || it == "." || it == ".." } || skipped(root, path.substringAfter('/'))) continue
                        val target = File(stageData, path).canonicalFile
                        if (!target.path.startsWith(stageData.path + File.separator)) continue
                        target.parentFile?.mkdirs()
                        target.outputStream().use { out ->
                            while (true) {
                                val read = zip.read(buffer)
                                if (read < 0) break
                                out.write(buffer, 0, read); done += read
                                progress(done, total)
                            }
                        }
                        if (entry.time > 0) target.setLastModified(entry.time)
                    }
                }
            }
            // Read to the sealed last frame, so a transfer cut short never counts as complete.
            while (plain.read(buffer) >= 0) Unit
            val found = manifest ?: throw IOException("This isn't a PocketHub transfer")
            File(staging, READY).writeText(JSONObject().put("from", found.from).put("bytes", found.bytes).toString())
            return found
        } catch (e: Exception) {
            staging.listFiles()?.forEach { it.deleteRecursively() }
            throw e
        }
    }

    /** Restarts PocketHub so a staged transfer is put in place before anything reads the old settings. */
    fun restart() {
        context.startActivity(Intent.makeRestartActivityTask(ComponentName(context, MainActivity::class.java)))
        Runtime.getRuntime().exit(0)
    }

    fun finished(): TransferDone? = context.getSharedPreferences(DONE_PREFS, Context.MODE_PRIVATE).let { prefs ->
        prefs.getString("from", null)?.let { TransferDone(it, prefs.getLong("at", 0)) }
    }

    /** Why the last received copy couldn't be put in place, once; null when nothing went wrong. */
    fun takeFailure(): String? = context.getSharedPreferences(DONE_PREFS, Context.MODE_PRIVATE).let { prefs ->
        prefs.getString(FAILURE, null)?.also { prefs.edit().remove(FAILURE).apply() }
    }

    fun dismissFinished() { context.getSharedPreferences(DONE_PREFS, Context.MODE_PRIVATE).edit().clear().apply() }

    /** Folders chosen on the old handheld whose access Android didn't carry over: (ROM folder, APK folder); null when none was chosen. */
    fun folderGrants(): Pair<Boolean?, Boolean?> {
        val granted = context.contentResolver.persistedUriPermissions.filter { it.isReadPermission }.map { it.uri.toString() }.toSet()
        fun check(prefs: String, vararg keys: String): Boolean? = context.getSharedPreferences(prefs, Context.MODE_PRIVATE)
            .let { p -> keys.firstNotNullOfOrNull { p.getString(it, null) } }?.let { it in granted }
        return check(GbaLibrary.PREFERENCES, GbaLibrary.ROOT_KEY, "tree") to check("device-storage", "apkTree")
    }
}
