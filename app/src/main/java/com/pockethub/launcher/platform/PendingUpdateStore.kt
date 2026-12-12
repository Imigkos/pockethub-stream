package com.pockethub.launcher.platform

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.CancellationException
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.FileAlreadyExistsException

data class SavedUpdate(val release: ApkRelease, val file: File)

/** Private on-device recovery record. No credentials enter this file. */
internal class PendingUpdateStore(private val directory: File) {
    private val record get() = File(directory, "verified.json")
    fun apk(code: Long): File {
        require(code in 1..2_100_000_000L)
        return File(directory, "pocket-hub-$code.apk")
    }
    fun save(release: ApkRelease, file: File) {
        require(file.canonicalFile == apk(release.versionCode).canonicalFile && file.isFile)
        directory.mkdirs()
        val next = File(directory, "verified.next")
        try {
            next.writeText(JSONObject().apply {
                put("versionCode", release.versionCode); put("versionName", release.versionName)
                put("size", release.size); put("sha256", release.sha256); put("baseUrl", release.baseUrl)
                put("changelog", release.changelog.take(4_000))
            }.toString())
            try {
                Files.move(next.toPath(), record.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(next.toPath(), record.toPath(), StandardCopyOption.REPLACE_EXISTING)
            } catch (_: FileAlreadyExistsException) {
                Files.move(next.toPath(), record.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            directory.listFiles()?.filter { it != file && ownedApk(it) }?.forEach { it.delete() }
        } finally { next.delete() }
    }
    fun restore(installedVersion: Long, verifySignature: (File, Long) -> Unit, checkActive: () -> Unit = {}): SavedUpdate? {
        File(directory, "download.part").delete()
        File(directory, "verified.next").delete()
        if (!record.exists()) return null
        return try {
            require(record.length() in 1..32_768)
            val json = JSONObject(record.readText())
            val code = json.getLong("versionCode")
            require(code > installedVersion)
            val release = ApkRelease(code, json.getString("versionName").take(80), json.getLong("size"),
                json.getString("sha256"), json.getString("baseUrl"), json.optString("changelog").take(4_000))
            require(release.size in 1..ReleaseFeed.MAX_APK_BYTES && ReleaseFeed.validHash(release.sha256))
            require(release.baseUrl.length <= 2048)
            if (!ReleaseFeed.isGitHubDownload(release.baseUrl)) PrivateEndpoints.parse(release.baseUrl)
            val file = apk(code)
            require(file.isFile && file.length() == release.size)
            val hash = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(32_768)
                while (true) {
                    checkActive()
                    val count = input.read(buffer)
                    if (count < 0) break
                    hash.update(buffer, 0, count)
                }
            }
            require(hash.digest().joinToString("") { "%02x".format(it) } == release.sha256)
            checkActive()
            verifySignature(file, code)
            SavedUpdate(release, file)
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { clear(); null }
    }
    fun clear() {
        record.delete()
        File(directory, "verified.next").delete()
        File(directory, "download.part").delete()
        directory.listFiles()?.filter(::ownedApk)?.forEach { it.delete() }
    }
    private fun ownedApk(file: File) = file.isFile && Regex("pocket-hub-[0-9]+\\.apk").matches(file.name)
}
