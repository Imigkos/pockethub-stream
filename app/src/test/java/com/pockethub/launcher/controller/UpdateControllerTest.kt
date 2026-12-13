@file:OptIn(ExperimentalCoroutinesApi::class)

package com.pockethub.launcher.controller

import com.pockethub.launcher.UpdateState
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.platform.ApkRelease
import com.pockethub.launcher.platform.SavedUpdate
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import java.io.File
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.nio.file.Files
import kotlin.test.*

class UpdateControllerTest {
    private fun release(code: Long = 1260, name: String = "0.12.60") = ApkRelease(code, name, 42, "a".repeat(64), "https://github.com/Imigkos/pockethub-stream/releases/download/x/PocketHubStream.apk")
    private fun apk(): File = Files.createTempFile("update", ".apk").toFile()

    private class FakeSource : UpdateSource {
        var saved: SavedUpdate? = null
        var restoreFailure: Exception? = null
        var latest: ApkRelease? = null
        var latestFailure: Exception? = null
        var downloadGate: CompletableDeferred<Unit>? = null
        var downloadFailure: Exception? = null
        var file: File = File("unused")
        var installAllowed = true
        var checks = 0
        var discards = 0
        val installed = mutableListOf<File>()
        override suspend fun restore(): SavedUpdate? { restoreFailure?.let { throw it }; return saved }
        override suspend fun latest(): ApkRelease? { checks++; latestFailure?.let { throw it }; return latest }
        override suspend fun download(release: ApkRelease, progress: (Int) -> Unit): File {
            progress(50)
            downloadGate?.await()
            downloadFailure?.let { throw it }
            progress(100)
            return file
        }
        override suspend fun discard() { discards++ }
        override fun install(file: File): Boolean = installAllowed.also { if (it) installed += file }
    }

    private class Fixture(scope: TestScope, val source: FakeSource = FakeSource()) {
        var now = 0L
        val notices = UserNotices()
        val controller = UpdateController(scope.backgroundScope, source, notices) { now }
    }

    @Test fun aVerifiedDownloadFromAnEarlierSessionIsOfferedOnStart() = runTest {
        val file = apk()
        val fixture = Fixture(this, FakeSource().apply { saved = SavedUpdate(release(), file) })
        runCurrent()
        assertEquals(UpdateState(message = "Version 0.12.60 is ready to install", release = release(), apk = file), fixture.controller.state.value)
    }

    @Test fun aFailedRestoreOffersNothingAndChecksStillWork() = runTest {
        val fixture = Fixture(this, FakeSource().apply { restoreFailure = IllegalStateException("corrupt record") })
        runCurrent()
        assertEquals(UpdateState(), fixture.controller.state.value)
        fixture.controller.check()
        runCurrent()
        assertEquals("You're up to date", fixture.controller.state.value.message)
        assertNull(fixture.notices.message.value)
    }

    @Test fun checkSaysUpToDateOrOffersTheNewVersion() = runTest {
        val fixture = Fixture(this)
        runCurrent()
        fixture.controller.check()
        assertTrue(fixture.controller.state.value.busy)
        assertEquals("Checking for updates…", fixture.controller.state.value.message)
        runCurrent()
        assertEquals(UpdateState(message = "You're up to date"), fixture.controller.state.value)
        fixture.source.latest = release()
        fixture.controller.check()
        runCurrent()
        assertEquals(UpdateState(message = "Version 0.12.60 is available", release = release()), fixture.controller.state.value)
    }

    @Test fun aFailedCheckIsWordedForAPersonAndKeepsTheDownloadedUpdate() = runTest {
        val file = apk()
        val fixture = Fixture(this, FakeSource().apply { saved = SavedUpdate(release(), file); latestFailure = ConnectException("Failed to connect to /140.82.121.6:443") })
        runCurrent()
        fixture.controller.check()
        runCurrent()
        val state = fixture.controller.state.value
        assertEquals("Update check failed: the server didn't answer. Check Wi-Fi or Tailscale, and that the server is running. Downloaded update is still ready to install.", state.message)
        assertEquals(file, state.apk)
        assertFalse(state.busy)
    }

    @Test fun aDownloadedUpdateStaysReadyWhenItIsAlreadyTheNewest() = runTest {
        val file = apk()
        val fixture = Fixture(this, FakeSource().apply { saved = SavedUpdate(release(), file); latest = release() })
        runCurrent()
        fixture.controller.check()
        runCurrent()
        assertEquals(UpdateState(message = "Version 0.12.60 is ready to install", release = release(), apk = file), fixture.controller.state.value)
    }

    @Test fun aNewerReleaseReplacesAnOlderDownload() = runTest {
        val fixture = Fixture(this, FakeSource().apply { saved = SavedUpdate(release(), apk()); latest = release(1261, "0.12.61") })
        runCurrent()
        fixture.controller.check()
        runCurrent()
        assertEquals(UpdateState(message = "Version 0.12.61 is available", release = release(1261, "0.12.61")), fixture.controller.state.value)
    }

    @Test fun downloadShowsProgressThenTheVerifiedFile() = runTest {
        val file = apk()
        val fixture = Fixture(this, FakeSource().apply { latest = release(); this.file = file; downloadGate = CompletableDeferred() })
        runCurrent()
        fixture.controller.check(); runCurrent()
        fixture.controller.download(); runCurrent()
        assertEquals(UpdateState(true, "Downloading · 50%", release()), fixture.controller.state.value)
        fixture.controller.check() // one job at a time
        assertEquals(1, fixture.source.checks)
        fixture.source.downloadGate!!.complete(Unit); runCurrent()
        assertEquals(UpdateState(message = "APK verified · ready to install", release = release(), apk = file), fixture.controller.state.value)
    }

    @Test fun aFailedDownloadKeepsTheReleaseToTryAgain() = runTest {
        val fixture = Fixture(this, FakeSource().apply { latest = release(); downloadFailure = SocketTimeoutException("timeout") })
        runCurrent()
        fixture.controller.check(); runCurrent()
        fixture.controller.download(); runCurrent()
        assertEquals(UpdateState(message = "Download failed: the server took too long to answer. Check Wi-Fi or Tailscale.", release = release()), fixture.controller.state.value)
    }

    @Test fun cancelStopsTheDownloadForGood() = runTest {
        val fixture = Fixture(this, FakeSource().apply { latest = release(); file = apk(); downloadGate = CompletableDeferred() })
        runCurrent()
        fixture.controller.check(); runCurrent()
        fixture.controller.download(); runCurrent()
        fixture.controller.cancel()
        fixture.source.downloadGate!!.complete(Unit); runCurrent()
        val state = fixture.controller.state.value
        assertEquals("Update cancelled", state.message)
        assertFalse(state.busy)
        assertNull(state.apk)
    }

    @Test fun discardRemovesTheDownload() = runTest {
        val fixture = Fixture(this, FakeSource().apply { saved = SavedUpdate(release(), apk()) })
        runCurrent()
        fixture.controller.discard(); runCurrent()
        assertEquals(1, fixture.source.discards)
        assertNull(fixture.controller.state.value.apk)
        assertEquals("Downloaded update removed", fixture.controller.state.value.message)
    }

    @Test fun installOpensAndroidsInstallerOrAsksForPermission() = runTest {
        val file = apk()
        val fixture = Fixture(this, FakeSource().apply { saved = SavedUpdate(release(), file); installAllowed = false })
        runCurrent()
        fixture.controller.install()
        assertEquals("Allow PocketHub to install updates, then return and press Install again", fixture.notices.message.value)
        fixture.source.installAllowed = true
        fixture.controller.install()
        assertEquals(listOf(file), fixture.source.installed)
    }

    @Test fun automaticChecksWaitForANetworkAndRunAtMostEveryThirtyMinutes() = runTest {
        val fixture = Fixture(this)
        val settings = MutableStateFlow(HubSettings(demo = false, checkUpdatesOnStart = true))
        val foreground = MutableStateFlow(true)
        val online = MutableStateFlow(false)
        fixture.controller.watch(settings, foreground, online)
        runCurrent()
        assertEquals(0, fixture.source.checks, "offline: nothing is sent")
        online.value = true; runCurrent()
        assertEquals(1, fixture.source.checks, "back online: checks at once")
        foreground.value = false; runCurrent(); foreground.value = true; runCurrent()
        assertEquals(1, fixture.source.checks, "a return within 30 minutes doesn't check again")
        fixture.now = 31 * 60_000L
        foreground.value = false; runCurrent(); foreground.value = true; runCurrent()
        assertEquals(2, fixture.source.checks)
        settings.value = settings.value.copy(checkUpdatesOnStart = false)
        fixture.now = 70 * 60_000L
        foreground.value = false; runCurrent(); foreground.value = true; runCurrent()
        assertEquals(2, fixture.source.checks, "turned off in Settings")
    }

    @Test fun demoModeNeverChecksAutomatically() = runTest {
        val fixture = Fixture(this)
        fixture.controller.watch(MutableStateFlow(HubSettings(demo = true)), MutableStateFlow(true), MutableStateFlow(true))
        runCurrent()
        assertEquals(0, fixture.source.checks)
    }
}
