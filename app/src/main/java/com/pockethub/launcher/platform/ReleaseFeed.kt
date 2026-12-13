package com.pockethub.launcher.platform

import org.json.JSONObject

/** One published build of PocketHub Stream, as its release.json describes it. */
data class ApkRelease(val versionCode: Long, val versionName: String, val size: Long, val sha256: String, val baseUrl: String, val changelog: String = "")

/**
 * Where updates come from and the checks a GitHub release must pass before anything is downloaded. Network access
 * stays in [ApkUpdates]; everything here is pure, so each rule has a unit test.
 */
object ReleaseFeed {
    /** PocketHub Stream updates come from the public repository's GitHub releases, signed with the permanent key. */
    const val RELEASES_API = "https://api.github.com/repos/Imigkos/pockethub-stream/releases/latest"
    const val DOWNLOAD_PREFIX = "https://github.com/Imigkos/pockethub-stream/releases/download/"
    const val APK_ASSET = "PocketHubStream.apk"
    const val MANIFEST_ASSET = "release.json"
    const val MAX_APK_BYTES = 157_286_400L
    private val SHA256 = Regex("[a-f0-9]{64}")

    fun isGitHubDownload(url: String) = url.startsWith(DOWNLOAD_PREFIX, ignoreCase = true) && url.length <= 2048 && !url.contains("..")
    fun validHash(value: String) = SHA256.matches(value)

    /** The two files a release must carry: the APK (with its size as GitHub reports it) and its manifest. */
    data class Assets(val apkUrl: String, val apkSize: Long, val manifestUrl: String)

    /** Reads GitHub's "latest release" answer. Both files must be downloads from this repository's releases. */
    fun assets(latest: JSONObject): Assets {
        val files = latest.optJSONArray("assets") ?: error("The latest release has no files")
        val entries = (0 until files.length()).map { files.getJSONObject(it) }
        fun asset(name: String) = entries.firstOrNull { it.optString("name") == name }
        val apk = asset(APK_ASSET) ?: error("The latest release has no $APK_ASSET")
        val manifestUrl = asset(MANIFEST_ASSET)?.getString("browser_download_url") ?: error("The latest release has no $MANIFEST_ASSET")
        val apkUrl = apk.getString("browser_download_url")
        require(isGitHubDownload(apkUrl) && isGitHubDownload(manifestUrl)) { "Unexpected download address in the release" }
        return Assets(apkUrl, apk.optLong("size"), manifestUrl)
    }

    /**
     * The update [manifest] offers, or null when it is not newer than [installedVersion]. The manifest must be for
     * [packageName], and its size must match the APK GitHub serves, so a swapped file is refused before download.
     */
    fun release(manifest: JSONObject, assets: Assets, packageName: String, installedVersion: Long): ApkRelease? {
        require(manifest.getString("packageId") == packageName) { "Update is for a different app" }
        val code = manifest.getLong("versionCode")
        require(code > 0) { "Invalid update version" }
        val size = manifest.getLong("size")
        val hash = manifest.getString("sha256")
        require(size in 1..MAX_APK_BYTES && validHash(hash) && assets.apkSize == size) { "Invalid update size or hash" }
        return if (code <= installedVersion) null
        else ApkRelease(code, manifest.getString("versionName").take(80), size, hash, assets.apkUrl, manifest.optString("changelog").take(4_000))
    }
}
