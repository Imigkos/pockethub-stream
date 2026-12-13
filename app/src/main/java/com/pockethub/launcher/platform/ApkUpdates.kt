package com.pockethub.launcher.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import androidx.core.content.pm.PackageInfoCompat
import com.pockethub.launcher.controller.UpdateSource
import com.pockethub.launcher.data.PrivateHttp
import com.pockethub.launcher.data.ReleaseNotes
import com.pockethub.launcher.data.WhatsNew
import com.pockethub.launcher.data.readBytesBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/** Checks, downloads, verifies and installs PocketHub Stream's GitHub releases. The rules live in [ReleaseFeed]. */
class ApkUpdates(private val context: Context) : UpdateSource {
    private companion object {
        val public: OkHttpClient by lazy {
            OkHttpClient.Builder().connectTimeout(15, TimeUnit.SECONDS).readTimeout(60, TimeUnit.SECONDS).followRedirects(true).followSslRedirects(true).build()
        }
    }
    private val saved = PendingUpdateStore(File(context.filesDir, "updates"))
    override suspend fun restore(): SavedUpdate? = withContext(Dispatchers.IO) {
        val coroutine = currentCoroutineContext()
        saved.restore(installedVersion(), ::validateSignature) { coroutine.ensureActive() }
    }
    override suspend fun discard() = withContext(Dispatchers.IO) { saved.clear() }
    /** The newest GitHub release of PocketHub Stream, or null when this build is already the newest. */
    override suspend fun latest(): ApkRelease? = withContext(Dispatchers.IO) {
        val latest = PrivateHttp.response(public, Request.Builder().url(ReleaseFeed.RELEASES_API).header("Accept", "application/vnd.github+json").build()).use { response ->
            if (response.code == 404) return@withContext null // nothing published yet
            check(response.isSuccessful) { "GitHub answered HTTP ${response.code}; try again later" }
            JSONObject(response.body?.byteStream()?.use { String(it.readBytesBounded(262_144)) } ?: error("Empty answer from GitHub"))
        }
        val assets = ReleaseFeed.assets(latest)
        val manifest = PrivateHttp.response(public, Request.Builder().url(assets.manifestUrl).build()).use { response ->
            check(response.isSuccessful) { "Release notes download returned HTTP ${response.code}" }
            JSONObject(response.body?.byteStream()?.use { String(it.readBytesBounded(65_536)) } ?: error("Empty release manifest"))
        }
        ReleaseFeed.release(manifest, assets, context.packageName, installedVersion())
    }
    @Suppress("DEPRECATION")
    fun installedVersion(): Long = PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))

    override suspend fun download(release: ApkRelease, progress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val folder = File(context.filesDir, "updates").apply { mkdirs() }
        val temporary = File(folder, "download.part")
        val destination = saved.apk(release.versionCode)
        try {
            require(ReleaseFeed.isGitHubDownload(release.baseUrl)) { "Unexpected download address" }
            PrivateHttp.response(public, Request.Builder().url(release.baseUrl).build()).use { response ->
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
    private val notesPreferences get() = context.getSharedPreferences("whats-new", Context.MODE_PRIVATE)
    override fun rememberNotes(release: ApkRelease) {
        notesPreferences.edit().putString("notes", WhatsNew.encode(ReleaseNotes(release.versionCode, release.versionName, release.changelog))).apply()
    }
    /** The notes of the update that just installed, once; null otherwise. */
    fun dueNotes(): ReleaseNotes? {
        val saved = WhatsNew.decode(notesPreferences.getString("notes", null))
        return when (WhatsNew.due(saved, runCatching { installedVersion() }.getOrDefault(0))) {
            WhatsNew.Due.SHOW -> saved
            WhatsNew.Due.DROP -> { clearNotes(); null }
            else -> null
        }
    }
    fun clearNotes() { notesPreferences.edit().remove("notes").apply() }
    override fun install(file: File): Boolean {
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
