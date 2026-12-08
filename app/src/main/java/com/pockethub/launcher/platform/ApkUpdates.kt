package com.pockethub.launcher.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.pockethub.core.PrivateEndpoints
import com.pockethub.launcher.data.PrivateHttp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

data class ApkRelease(val versionCode: Long, val versionName: String, val size: Long, val sha256: String, val baseUrl: String, val changelog: String = "")
data class PublishingInfo(val enabled: Boolean, val error: String?, val lastChecked: String?)

class ApkUpdates(private val context: Context) {
    private val saved = PendingUpdateStore(File(context.filesDir, "updates"))
    suspend fun restore(): SavedUpdate? = withContext(Dispatchers.IO) {
        val coroutine = currentCoroutineContext()
        saved.restore(installedVersion(), ::validateSignature) { coroutine.ensureActive() }
    }
    suspend fun discard() = withContext(Dispatchers.IO) { saved.clear() }
    suspend fun publishingInfo(baseUrl: String, token: String): PublishingInfo? = withContext(Dispatchers.IO) {
        try {
            val raw = PrivateHttp.text(PrivateHttp.client(5), Request.Builder().url(baseUrl.trimEnd('/') + "/v1/publishing").header("Authorization", "Bearer $token").build(), 8192)
            val json = JSONObject(raw)
            PublishingInfo(json.optBoolean("enabled"), json.optString("error").takeIf { it.isNotBlank() && it != "null" }?.take(256), json.optString("lastChecked").takeIf { it.isNotBlank() && it != "null" })
        } catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null } // Older update services do not expose this optional endpoint.
    }
    suspend fun check(baseUrl: String, token: String): ApkRelease? = withContext(Dispatchers.IO) {
        PrivateEndpoints.parse(baseUrl)
        require(token.isNotBlank()) { "Enter the private update read token" }
        val raw = PrivateHttp.text(PrivateHttp.client(10), Request.Builder().url(baseUrl.trimEnd('/') + "/v1/update")
            .header("Authorization", "Bearer $token").build())
        val json = JSONObject(raw)
        require(json.getString("packageId") == context.packageName) { "Update is for a different app" }
        val code = json.getLong("versionCode")
        require(code > 0) { "Invalid update version" }
        require(json.getString("apkPath") == "/v1/apk/latest.apk") { "Unsupported update download path" }
        val size = json.getLong("size")
        val hash = json.getString("sha256")
        require(size in 1..157_286_400 && Regex("[a-f0-9]{64}").matches(hash)) { "Invalid update size or hash" }
        if (code <= installedVersion()) null else ApkRelease(code, json.getString("versionName"), size, hash, baseUrl, json.optString("changelog").take(4_000))
    }
    @Suppress("DEPRECATION")
    fun installedVersion(): Long = PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    suspend fun download(release: ApkRelease, token: String, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val folder = File(context.filesDir, "updates").apply { mkdirs() }
        val temporary = File(folder, "download.part")
        val destination = saved.apk(release.versionCode)
        try {
            val request = Request.Builder().url(release.baseUrl.trimEnd('/') + "/v1/apk/latest.apk")
                .header("Authorization", "Bearer $token").header("If-Match", "\"${release.sha256}\"").build()
            PrivateHttp.response(PrivateHttp.client(120), request).use { response ->
                check(response.isSuccessful) { "APK download returned HTTP ${response.code}; check for updates again" }
                val body = response.body ?: error("Empty APK download")
                val length = body.contentLength()
                check(length == -1L || length == release.size) { "APK size changed; check for updates again" }
                val digest = MessageDigest.getInstance("SHA-256")
                var total = 0L
                body.byteStream().use { input -> temporary.outputStream().use { output ->
                    val buffer = ByteArray(32_768)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        total += read
                        check(total <= release.size) { "APK exceeds the advertised size" }
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        progress((total * 100 / release.size).toInt())
                    }
                } }
                check(total == release.size) { "APK download was incomplete" }
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                check(actual == release.sha256) { "APK integrity check failed" }
            }
            currentCoroutineContext().ensureActive()
            validateSignature(temporary, release.versionCode)
            check(temporary.renameTo(destination)) { "Could not save the verified APK" }
            saved.save(release, destination)
            destination
        } finally { temporary.delete() }
    }
    @Suppress("DEPRECATION")
    private fun validateSignature(file: File, expectedCode: Long) {
        val pm = context.packageManager
        val archive = pm.getPackageArchiveInfo(file.absolutePath, PackageManager.GET_SIGNATURES)
            ?: error("Downloaded file is not a valid APK")
        require(archive.packageName == context.packageName) { "Downloaded APK is for a different app" }
        require(PackageInfoCompat.getLongVersionCode(archive) == expectedCode && expectedCode > installedVersion()) { "APK version does not match the offered update" }
        val installed = pm.getPackageInfo(context.packageName, PackageManager.GET_SIGNATURES)
        fun signatures(info: android.content.pm.PackageInfo) = info.signatures?.map { sig ->
            MessageDigest.getInstance("SHA-256").digest(sig.toByteArray()).joinToString("") { "%02x".format(it) }
        }?.toSet().orEmpty()
        val expected = signatures(installed)
        require(expected.isNotEmpty() && expected == signatures(archive)) { "APK was signed with a different key. Publish a build signed with the original key." }
    }
    fun install(file: File): Boolean {
        if (!context.packageManager.canRequestPackageInstalls()) {
            context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            return false
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        context.startActivity(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
        return true
    }
}
