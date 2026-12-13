package com.pockethub.launcher.platform

import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.*

/** The checks a GitHub release must pass before PocketHub downloads anything from it. */
class ReleaseFeedTest {
    private val hash = "a".repeat(64)
    private val apkUrl = ReleaseFeed.DOWNLOAD_PREFIX + "stream-v0.12.60/PocketHubStream.apk"
    private val manifestUrl = ReleaseFeed.DOWNLOAD_PREFIX + "stream-v0.12.60/release.json"
    private fun asset(name: String, url: String, size: Long = 0) = JSONObject().put("name", name).put("browser_download_url", url).put("size", size)
    private fun latest(vararg assets: JSONObject) = JSONObject().put("tag_name", "stream-v0.12.60").put("assets", JSONArray(assets.toList()))
    private fun manifest(code: Long = 1260, size: Long = 42_000_000, sha: String = hash, packageId: String = "com.pockethub.stream") =
        JSONObject().put("packageId", packageId).put("versionCode", code).put("versionName", "0.12.60").put("size", size).put("sha256", sha)
            .put("changelog", "Faster start")
    private val assets = ReleaseFeed.Assets(apkUrl, 42_000_000, manifestUrl)

    @Test fun readsTheApkAndManifestFromTheLatestRelease() {
        val found = ReleaseFeed.assets(latest(asset("release.json", manifestUrl), asset("PocketHubStream.apk", apkUrl, 42_000_000), asset("notes.txt", "x")))
        assertEquals(assets, found)
    }

    @Test fun aReleaseWithoutBothFilesOrWithForeignLinksIsRefused() {
        assertEquals("The latest release has no files", assertFailsWith<IllegalStateException> { ReleaseFeed.assets(JSONObject()) }.message)
        assertEquals("The latest release has no PocketHubStream.apk", assertFailsWith<IllegalStateException> { ReleaseFeed.assets(latest(asset("release.json", manifestUrl))) }.message)
        assertEquals("The latest release has no release.json", assertFailsWith<IllegalStateException> { ReleaseFeed.assets(latest(asset("PocketHubStream.apk", apkUrl))) }.message)
        for (bad in listOf("https://example.com/PocketHubStream.apk", "https://github.com/someone/else/releases/download/v1/PocketHubStream.apk",
            ReleaseFeed.DOWNLOAD_PREFIX + "../../other/PocketHubStream.apk", "http://github.com/Imigkos/pockethub-stream/releases/download/v1/PocketHubStream.apk")) {
            assertFailsWith<IllegalArgumentException>(bad) { ReleaseFeed.assets(latest(asset("PocketHubStream.apk", bad), asset("release.json", manifestUrl))) }
        }
    }

    @Test fun onlyANewerBuildOfThisAppIsOffered() {
        val release = assertNotNull(ReleaseFeed.release(manifest(), assets, "com.pockethub.stream", installedVersion = 1259))
        assertEquals(ApkRelease(1260, "0.12.60", 42_000_000, hash, apkUrl, "Faster start"), release)
        assertNull(ReleaseFeed.release(manifest(), assets, "com.pockethub.stream", installedVersion = 1260))
        assertNull(ReleaseFeed.release(manifest(), assets, "com.pockethub.stream", installedVersion = 1300))
        assertEquals("Update is for a different app", assertFailsWith<IllegalArgumentException> {
            ReleaseFeed.release(manifest(packageId = "com.pockethub.launcher"), assets, "com.pockethub.stream", 1)
        }.message)
    }

    @Test fun aManifestThatDoesNotMatchTheApkIsRefusedBeforeDownload() {
        for (bad in listOf(manifest(size = 41_999_999), manifest(sha = "A".repeat(64)), manifest(sha = "abc"), manifest(size = ReleaseFeed.MAX_APK_BYTES + 1), manifest(size = 0))) {
            val tooBig = bad.getLong("size") > ReleaseFeed.MAX_APK_BYTES
            val sized = if (tooBig) assets.copy(apkSize = bad.getLong("size")) else assets
            assertEquals("Invalid update size or hash", assertFailsWith<IllegalArgumentException> { ReleaseFeed.release(bad, sized, "com.pockethub.stream", 1) }.message)
        }
        assertEquals("Invalid update version", assertFailsWith<IllegalArgumentException> { ReleaseFeed.release(manifest(code = 0), assets, "com.pockethub.stream", 0) }.message)
    }

    @Test fun longNamesAndChangelogsAreCut() {
        val long = manifest().put("versionName", "v".repeat(500)).put("changelog", "c".repeat(10_000))
        val release = assertNotNull(ReleaseFeed.release(long, assets, "com.pockethub.stream", 1))
        assertEquals(80, release.versionName.length)
        assertEquals(4_000, release.changelog.length)
    }

    @Test fun downloadsComeOnlyFromThisRepositorysReleases() {
        assertTrue(ReleaseFeed.isGitHubDownload(apkUrl))
        assertFalse(ReleaseFeed.isGitHubDownload(ReleaseFeed.DOWNLOAD_PREFIX + "x".repeat(2_100)))
        assertFalse(ReleaseFeed.isGitHubDownload("https://github.com/Imigkos/pockethub/releases/download/v1/PocketHub.apk"))
        assertTrue(ReleaseFeed.validHash(hash)); assertFalse(ReleaseFeed.validHash(hash.uppercase())); assertFalse(ReleaseFeed.validHash(""))
    }
}
