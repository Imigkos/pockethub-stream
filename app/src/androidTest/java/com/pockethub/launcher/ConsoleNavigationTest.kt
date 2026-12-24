package com.pockethub.launcher

import android.graphics.Bitmap
import android.os.Bundle
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ViewConfiguration
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.ViewModelProvider
import com.pockethub.launcher.data.ConsoleTheme
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.SettingsRepository
import com.pockethub.launcher.platform.AppCatalog
import com.pockethub.launcher.platform.AppShelf
import com.pockethub.launcher.platform.orderedPinnedApps
import com.pockethub.launcher.platform.WallpaperStore
import android.net.Uri
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class ConsoleNavigationTest {
    @get:Rule val rule = createAndroidComposeRule<MainActivity>()
    @Before fun reset() {
        rule.activity.getSharedPreferences(com.pockethub.launcher.platform.GbaLibrary.PREFERENCES, android.content.Context.MODE_PRIVATE).edit().clear().commit()
        rule.activity.getSharedPreferences("emulation-server", android.content.Context.MODE_PRIVATE).edit().clear().commit()
        com.pockethub.launcher.data.SecretVault(rule.activity).put("romm-library", "")
        val secrets = rule.activity.getSharedPreferences("encrypted_secrets", android.content.Context.MODE_PRIVATE)
        secrets.edit().apply { secrets.all.keys.filter { it.startsWith("romm-library:") }.forEach { remove(it) } }.commit()
        File(rule.activity.filesDir, "emulation-server").deleteRecursively()
        val requiredPins = runBlocking {
            val repository = SettingsRepository(rule.activity)
            repository.save(HubSettings(reducedMotion = true))
            repository.clearRecentApps()
            repository.restoreHiddenApps()
            repository.setLibraryShelf(AppShelf.ALL)
            val pinned = repository.favorites.first()
            val candidates = AppCatalog(rule.activity).load().take(4)
            candidates.filter { it.component !in pinned }.forEach { repository.toggleFavorite(it.component) }
            repository.resetFavoriteOrder()
            candidates.map { it.component }.toSet()
        }
        rule.waitForIdle()
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        rule.waitUntil(5_000) { model.settings.value == HubSettings(reducedMotion = true) }
        rule.waitUntil(5_000) { model.favorites.value.containsAll(requiredPins) && model.favoriteOrder.value.isEmpty() && model.apps.value.map { it.component }.containsAll(requiredPins) }
        rule.waitUntil(5_000) { model.hiddenApps.value.isEmpty() && model.libraryShelf.value == AppShelf.ALL }
        rule.runOnIdle { model.clearWallpaper() }
        rule.waitUntil(5_000) { !model.wallpaperBusy.value }
        screenshot("initial-home")
    }
    private fun savedTheme(expected: ConsoleTheme) {
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        rule.waitUntil(5_000) { model.settings.value.theme == expected }
        val persisted = runBlocking { withTimeout(5_000) { SettingsRepository(rule.activity).settings.first() } }
        check(persisted.theme == expected) { "Theme did not persist" }
    }
    private fun key(code: Int) {
        rule.waitForIdle()
        rule.waitUntil(5_000) { rule.activity.hasWindowFocus() || rule.onAllNodes(isDialog()).fetchSemanticsNodes().isNotEmpty() }
        if (code == KeyEvent.KEYCODE_BUTTON_B) {
            val ime = ViewCompat.getRootWindowInsets(rule.activity.window.decorView)?.isVisible(WindowInsetsCompat.Type.ime())
            InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString("stream", "\nPOCKETHUB_BACK ime=$ime\n") })
        }
        InstrumentationRegistry.getInstrumentation().sendKeyDownUpSync(code)
        rule.waitForIdle()
    }
    private fun visible(text: String) { rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() } }
    private fun openEmulation() = touch(rule.onNodeWithTag("home-emulation"), 50)
    private fun openApps() = touch(rule.onNodeWithTag("home-apps"), 50)
    private fun openConsole(slug: String) {
        if (rule.onAllNodesWithTag("console-picker").fetchSemanticsNodes().isEmpty()) key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithTag("console-rail").performScrollToKey(slug)
        rule.onNodeWithTag("console:$slug").performScrollTo()
        touch(rule.onNodeWithTag("console:$slug"), 50)
    }
    private fun shelf(value: AppShelf) {
        tap(value.title)
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        rule.waitUntil(5_000) { model.libraryShelf.value == value }
        rule.waitForIdle()
    }
    // Use the Android input dispatcher for touch as well as controller keys. Mixing
    // native keys with Compose's local event clock can leave taps in the past.
    private fun tap(text: String) = touch(rule.onNodeWithText(text), 50)
    private fun dialogTap(text: String) {
        // A dialog has its own native window. UiAutomator supplies screen coordinates.
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text(text)), 5_000)?.click()
            ?: error("Dialog button not found: $text")
        rule.waitForIdle()
    }
    private fun hold(tag: String) = touch(rule.onNodeWithTag(tag), android.view.ViewConfiguration.getLongPressTimeout().toLong() + 150)
    private fun touch(node: SemanticsNodeInteraction, durationMs: Long) {
        rule.waitForIdle()
        val point = node.fetchSemanticsNode().boundsInRoot.center
        val location = IntArray(2)
        rule.activity.window.decorView.getLocationOnScreen(location)
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val downTime = SystemClock.uptimeMillis()
        fun send(action: Int) {
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, point.x + location[0], point.y + location[1], 0)
            event.source = InputDevice.SOURCE_TOUCHSCREEN
            try { instrumentation.sendPointerSync(event) } finally { event.recycle() }
        }
        send(MotionEvent.ACTION_DOWN)
        if (durationMs > ViewConfiguration.getLongPressTimeout()) {
            // combinedClickable's hold timer runs on Compose's test clock.
            // Keep the native pointer down while that timer advances.
            rule.waitForIdle()
            rule.mainClock.advanceTimeBy(durationMs)
            rule.waitForIdle()
        } else SystemClock.sleep(durationMs)
        send(MotionEvent.ACTION_UP)
        rule.waitForIdle()
    }
    private fun evidence(name: String, block: () -> Unit) {
        try { block() } catch (error: Throwable) {
            screenshot("failure-$name")
            val tree = runCatching { val roots = rule.onAllNodes(isRoot()); roots.fetchSemanticsNodes().indices.joinToString("\n") { roots[it].printToString() } }.getOrDefault("Semantics unavailable")
            val bundle = Bundle().apply { putString("stream", "\nPOCKETHUB_FAILURE_TREE\n" + tree + "\n") }
            InstrumentationRegistry.getInstrumentation().sendStatus(0, bundle)
            throw error
        }
    }
    private fun screenshot(name: String) {
        rule.waitForIdle()
        SystemClock.sleep(100) // Allow the native compositor to present the settled frame.
        val directory = File(rule.activity.filesDir, "screenshots").apply { mkdirs() }
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        val file = File(directory, "$name.png")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        // Release packages disallow run-as; publish test evidence from instrumentation.
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putString("stream", "\nPOCKETHUB_SCREENSHOT_$name=" + android.util.Base64.encodeToString(file.readBytes(), android.util.Base64.NO_WRAP) + "\n")
        })
        bitmap.recycle()
    }
    @Test fun backgroundingReleasesArtworkAndRestoresNavigation() = evidence("background") {
        rule.onNodeWithTag("home-apps").assertExists()
        rule.onNodeWithTag("home-emulation").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_R1)
        rule.onNodeWithTag("home-emulation").assertExists()
        openApps()
        visible("All apps")
        key(KeyEvent.KEYCODE_BUTTON_R1)
        rule.onNodeWithTag("home-emulation").assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_B)
        openEmulation()
        rule.onNodeWithTag("console-picker").assertExists()
        rule.onNodeWithTag("game-rail").assertDoesNotExist()
        openConsole("recent")
        visible("No recent games")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithTag("console-picker").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithTag("home-emulation").assertExists()
        openEmulation()
        screenshot("console-picker-empty")
        rule.onNodeWithTag("emulation-browser").assertExists()
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        val apps = model.apps.value
        val image = Bitmap.createBitmap(800, 600, Bitmap.Config.ARGB_8888)
        val file = File(rule.activity.cacheDir, "background-cycle.png")
        file.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }; image.recycle()
        try {
            rule.runOnIdle { model.importWallpaper(Uri.fromFile(file)) }
            rule.waitUntil(5_000) { !model.wallpaperBusy.value && model.wallpaper.value != null }
            rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
            val until = SystemClock.elapsedRealtime() + 5_000
            while (model.wallpaper.value != null && SystemClock.elapsedRealtime() < until) SystemClock.sleep(50)
            check(model.wallpaper.value == null) { "Background wallpaper reference was retained" }
            rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
            rule.waitUntil(5_000) { !model.wallpaperBusy.value && model.wallpaper.value != null }
            rule.onNodeWithTag("emulation-browser").assertExists()
            check(model.apps.value === apps) { "App icons were reallocated on return" }
        } finally { file.delete(); rule.runOnIdle { model.clearWallpaper() } }
    }
    @Test fun controllerCanEnterAdjustAndLeaveSettings() = evidence("controller") {
        key(KeyEvent.KEYCODE_BUTTON_START)
        visible("Media volume")
        rule.onNodeWithText("Media volume").assertExists()
        rule.onNodeWithText("Home server read token").assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.onNodeWithText("Media volume").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithText("Media volume").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("Brightness").assertIsFocused()
        screenshot("settings-device")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Playnite").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_Y)
        rule.onNodeWithText("Quick menu").assertExists()
        screenshot("quick-menu")
        rule.onNodeWithText("Media volume").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A) // levels adjust inline: A opens nothing
        rule.onNodeWithText("Media volume").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithText("Media volume").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Playnite").assertExists()
    }
    @Test fun settingsRememberTheRowPerSectionAndStartCloses() = evidence("settings-sections") {
        key(KeyEvent.KEYCODE_BUTTON_START)
        visible("Media volume")
        rule.onNodeWithText("Media volume").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("Brightness").assertIsFocused()
        rule.onNodeWithTag("settings-pane").assert(hasContentDescription("Brightness", substring = true))
        key(KeyEvent.KEYCODE_BUTTON_R1)
        rule.onNodeWithText("Choose theme").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_L1)
        rule.onNodeWithText("Brightness").assertIsFocused()
        screenshot("settings-sections")
        key(KeyEvent.KEYCODE_BUTTON_START)
        visible("Playnite")
        rule.onNodeWithText("Media volume").assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_START)
        visible("Media volume")
    }
    @Test fun gbaTabAndSetupSupportControllerAndBack() = evidence("gba") {
        openEmulation()
        openConsole("recent")
        visible("No recent games")
        rule.onNodeWithTag("emulation-browser").assertExists()
        rule.onNodeWithText("A  Select / Play     B  Back").assertDoesNotExist()
        rule.onNodeWithText("Choose main folder").assertDoesNotExist()
        screenshot("emulation-overview")
        tap("Emulation settings")
        visible("Choose main folder")
        rule.onNodeWithText("RomM connection").assertExists()
        rule.onNodeWithTag("emulation-browser").assertDoesNotExist()
        screenshot("gba-setup")
        key(KeyEvent.KEYCODE_BUTTON_B)
        visible("No recent games")
        screenshot("gba-empty")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithTag("console-picker").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        visible("Playnite")
    }
    @Test fun gbaHandoffUsesTheDocumentedRetroArchContract() {
        val game = com.pockethub.launcher.platform.GbaGame("primary:ROMs/GBA/Test Game.gba", "Test Game", "Test Game.gba", "/storage/emulated/0/ROMs/GBA/Test Game.gba")
        for (pkg in listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32")) {
            val data = "/data/user/10/$pkg"
            val storage = "/storage/emulated/10"
            val config = "$storage/Android/data/$pkg/files/retroarch.cfg"
            val apk = "/data/app/$pkg/base.apk"
            val emulator = com.pockethub.launcher.platform.GbaEmulator(pkg, "$data/cores/mgba_libretro_android.so", config, data, apk, storage)
            val intent = com.pockethub.launcher.platform.GbaLibrary.launchIntent(game, emulator, "test.keyboard/.Keyboard")
            check(intent.component?.packageName == pkg)
            check(intent.component?.className == com.pockethub.launcher.platform.GbaLibrary.RETRO_ACTIVITY)
            check(intent.getStringExtra("ROM") == game.path)
            check(intent.getStringExtra("LIBRETRO") == emulator.corePath)
            check(intent.getStringExtra("CONFIGFILE") == config)
            check(intent.getStringExtra("DATADIR") == data && intent.getStringExtra("APK") == apk)
            check(intent.getStringExtra("SDCARD") == storage && intent.getStringExtra("EXTERNAL") == "$storage/Android/data/$pkg/files")
            check(intent.getStringExtra("IME") == "test.keyboard/.Keyboard")
            check(!intent.hasExtra("QUITFOCUS") && !intent.hasExtra("VULKAN_DRIVER"))
            check(intent.flags and android.content.Intent.FLAG_ACTIVITY_NEW_TASK != 0)
            check(intent.flags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK != 0)
            check(com.pockethub.launcher.platform.GbaLibrary.launchIntent(game, emulator, fresh = false).flags and android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK == 0)
            check(!com.pockethub.launcher.platform.GbaLibrary.launchIntent(game, emulator.copy(configPath = null)).hasExtra("CONFIGFILE"))
            val custom = com.pockethub.launcher.platform.GbaLibrary.launchIntent(game, emulator.copy(configPath = "/storage/emulated/10/RetroArch/Custom.cfg"))
            check(custom.getStringExtra("CONFIGFILE") == "/storage/emulated/10/RetroArch/Custom.cfg")
        }
    }
    @Test fun gbaFolderGrantScansPersistsAndMissingEmulatorIsRecoverable() = evidence("gba-folder") {
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val fixture = "/sdcard/ROMs/GBA/PocketHub-test.gba"
        device.executeShellCommand("mkdir -p /sdcard/ROMs")
        try {
            openEmulation()
            chooseMainFolderUi()
            check(device.executeShellCommand("stat -c %F /sdcard/ROMs/GBA").trim() == "directory")
            device.executeShellCommand("dd if=/dev/zero of=$fixture bs=32 count=1")
            rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java].refreshLibrary() }
            val model = rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java] }
            rule.waitUntil(5_000) { !model.state.value.busy && model.state.value.games.size == 1 }
            openConsole("gba")
            val tag = "gba:primary:ROMs/GBA/PocketHub-test.gba"
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 }
            screenshot("gba-library")
            key(KeyEvent.KEYCODE_BUTTON_A)
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("gba-error").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("gba-error").assertTextContains("Install RetroArch", substring = true)
            check(model.state.value.recent.isEmpty())
            val prefs = rule.activity.getSharedPreferences(com.pockethub.launcher.platform.GbaLibrary.PREFERENCES, 0)
            val saved = Uri.parse(prefs.getString(com.pockethub.launcher.platform.GbaLibrary.ROOT_KEY, null)!!)
            check(rule.activity.contentResolver.persistedUriPermissions.any { it.uri == saved && it.isReadPermission && it.isWritePermission })
            com.pockethub.launcher.platform.GbaLibrary(rule.activity).recordLaunch(model.state.value.games.single())
            rule.runOnIdle { model.refresh() }
            rule.waitUntil(5_000) { !model.state.value.busy && model.state.value.recent.size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_B)
            visible("Recently played")
            tap("Recently played")
            screenshot("emulation-recent")
            rule.activityRule.scenario.recreate()
            // Recreation keeps you inside the console, whose back button reads "‹  Recently played".
            rule.waitUntil(5_000) { rule.onAllNodesWithText("Recently played", substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(5_000) { rule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty() }
            device.executeShellCommand("rm $fixture")
            rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java].refreshLibrary() }
            visible("No recent games") // still inside Recently played, now empty
            rule.onNodeWithTag(tag).assertDoesNotExist()
        } finally { device.executeShellCommand("rm -f $fixture") }
    }
    @Test fun serverGbaDownloadCachesMetadataAndRemovalKeepsOriginalsAndSaves() = evidence("romm-library") {
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val server = okhttp3.mockwebserver.MockWebServer()
        val data = ByteArray(32)
        val digest = com.pockethub.launcher.data.RommContract.digest("SHA-1", data)
        val zipBytes = java.io.ByteArrayOutputStream().also { out -> java.util.zip.ZipOutputStream(out).use { zip -> zip.putNextEntry(java.util.zip.ZipEntry("Adventure.gba")); zip.write(data); zip.closeEntry() } }.toByteArray()
        val token = "rmm_" + "a".repeat(64)
        val art = Bitmap.createBitmap(240, 160, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(54, 91, 135)) }
        android.graphics.Canvas(art).drawText("TEST ADVENTURE", 12f, 85f, android.graphics.Paint().apply { color = android.graphics.Color.YELLOW; textSize = 23f })
        val coverBytes = java.io.ByteArrayOutputStream().also { art.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        art.recycle()
        val methods = java.util.concurrent.CopyOnWriteArrayList<String>()
        val available = java.util.concurrent.atomic.AtomicBoolean(true)
        server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
            override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): okhttp3.mockwebserver.MockResponse {
                methods += request.method.orEmpty()
                if (!available.get()) return okhttp3.mockwebserver.MockResponse().setResponseCode(503)
                if (request.getHeader("Authorization") != "Bearer $token") return okhttp3.mockwebserver.MockResponse().setResponseCode(401)
                return when (request.requestUrl!!.encodedPath) {
                    "/api/platforms" -> okhttp3.mockwebserver.MockResponse().setBody("""[{"id":2,"slug":"gba","name":"Game Boy Advance"},{"id":3,"slug":"snes","name":"Super Nintendo"},{"id":4,"slug":"ps2","name":"PlayStation 2"}]""")
                    "/api/roms" -> okhttp3.mockwebserver.MockResponse().setBody("""{"items":[{"id":7,"platform_slug":"gba","name":"Server Adventure","summary":"Test catalogue description","path_cover_small":"/assets/romm/resources/7/cover.png","merged_screenshots":["/assets/romm/resources/7/screen.png"],"files":[{"id":9,"file_name":"Server Adventure.zip","file_size_bytes":${zipBytes.size},"sha1_hash":"$digest","category":"game"}]},{"id":8,"platform_slug":"snes","name":"Super Adventure","summary":"A second console from RomM","path_cover_small":"/assets/romm/resources/7/cover.png","merged_screenshots":["/assets/romm/resources/7/screen.png"],"files":[{"id":10,"file_name":"Super.sfc","file_size_bytes":32,"sha1_hash":"$digest","category":"game"}]},{"id":9,"platform_slug":"ps2","name":"Disc Adventure","files":[{"id":11,"file_name":"Disc.chd","file_size_bytes":900000000,"sha1_hash":"$digest","category":"game"}]}]}""")
                    "/api/roms/7/content/Server%20Adventure.zip" -> okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(zipBytes))
                    "/api/roms/8/content/Super.sfc" -> okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(data))
                    "/assets/romm/resources/7/cover.png", "/assets/romm/resources/7/screen.png" -> okhttp3.mockwebserver.MockResponse().setHeader("Content-Type", "image/png").setBody(okio.Buffer().write(coverBytes))
                    else -> okhttp3.mockwebserver.MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        val serverAddress = server.url("/").toString()
        device.executeShellCommand("mkdir -p /sdcard/ROMs")
        val downloads = mutableListOf<com.pockethub.launcher.platform.GbaGame>()
        try {
            openEmulation()
            chooseMainFolderUi()
            device.executeShellCommand("dd if=/dev/zero of=/sdcard/ROMs/GBA/Original.gba bs=16 count=1")
            device.executeShellCommand("dd if=/dev/zero of=/sdcard/ROMs/GBA/Save.srm bs=8 count=1")
            var model = rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java] }
            rule.runOnIdle { model.connect(serverAddress, token) }
            rule.waitUntil(10_000) { !model.state.value.busy && model.server.value.entries.size == 4 }
            check(model.state.value.error == null) { model.state.value.error.orEmpty() }
            rule.onNodeWithTag("gba:primary:ROMs/GBA/Original.gba").assertDoesNotExist()
            rule.onNodeWithTag("console-rail").performScrollToKey("snes")
            rule.onNodeWithTag("console:snes").assertExists()
            rule.onNodeWithTag("console-rail").performScrollToKey("ps2")
            rule.onNodeWithTag("console:ps2").assertExists()
            screenshot("console-picker-server")
            tap("Local")
            rule.onNodeWithTag("game-rail").assertDoesNotExist()
            rule.onNodeWithTag("console:snes").assertDoesNotExist()
            openConsole("gba")
            rule.onNodeWithTag("gba:primary:ROMs/GBA/Original.gba").assertExists()
            key(KeyEvent.KEYCODE_BUTTON_B)
            tap("Server")
            openConsole("gba")
            val serverTag = model.server.value.entries.first { it.remote?.id == 7L }.key
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(serverTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_X)
            rule.waitUntil(5_000) { !model.state.value.busy && model.server.value.entries.first { it.remote?.id == 7L }.favorite }
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(serverTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            tap("Downloaded")
            visible("No matching games")
            rule.onNodeWithTag(serverTag).assertDoesNotExist()
            tap("Favorites")
            rule.onNodeWithTag(serverTag).assertExists()
            tap("All")
            openConsole("gba")
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(serverTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            rule.onNodeWithText("Test catalogue description").assertExists()
            rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Game screenshot").fetchSemanticsNodes().isNotEmpty() }
            screenshot("romm-details")
            key(KeyEvent.KEYCODE_BUTTON_SELECT)
            dialogTap("Game details")
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("full-game-details").fetchSemanticsNodes().isNotEmpty() }
            rule.waitUntil(5_000) { rule.onAllNodes(hasText("Close") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            screenshot("romm-full-details")
            key(KeyEvent.KEYCODE_BUTTON_B)
            rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(serverTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_SELECT)
            rule.waitUntil(5_000) { rule.onAllNodes(hasText("Close") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_B)
            rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            key(KeyEvent.KEYCODE_BUTTON_SELECT)
            dialogTap("Download only")
            rule.waitUntil(10_000) { !model.state.value.busy && model.server.value.entries.any { it.remote?.id == 7L && it.owned && it.local != null } }
            check(model.state.value.error == null) { model.state.value.error.orEmpty() }
            val downloaded = model.server.value.entries.first { it.remote?.id == 7L }.local!!
            downloads += downloaded
            check(downloaded.fileName.endsWith(".zip"))
            check(runBlocking { com.pockethub.launcher.platform.GbaLibrary(rule.activity).matches(downloaded, "SHA-1", digest) })
            // Recompressing a server ZIP changes transfer size, not the inner ROM identity.
            val retained = runBlocking {
                val localLibrary = com.pockethub.launcher.platform.GbaLibrary(rule.activity)
                com.pockethub.launcher.platform.RommStore(rule.activity, localLibrary).merge(localLibrary.read().games,
                    model.server.value.copy(games = model.server.value.games.map { if (it.id == 7L) it.copy(size = it.size + 1) else it }))
            }
            check(retained.entries.first { it.remote?.id == 7L }.local?.documentId == downloaded.documentId)
            check(retained.entries.map { it.key }.distinct().size == retained.entries.size)
            rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:${downloaded.documentId}") and isFocused()).fetchSemanticsNodes().size == 1 }
            screenshot("romm-library")
            openConsole("snes")
            val snesTag = model.server.value.entries.first { it.remote?.id == 8L }.key
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(snesTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            visible("A second console from RomM")
            screenshot("emulation-landscape")
            key(KeyEvent.KEYCODE_BUTTON_SELECT); dialogTap("Download only")
            rule.waitUntil(10_000) { !model.state.value.busy && model.server.value.entries.any { it.platformSlug == "snes" && it.owned && it.local != null } }
            val snes = model.server.value.entries.first { it.platformSlug == "snes" }.local!!
            downloads += snes
            check(snes.documentId.startsWith("primary:ROMs/SNES/"))
            check(snes.size == 32L) { "SNES document size differs from the verified download." }
            check(runBlocking { com.pockethub.launcher.platform.GbaLibrary(rule.activity).matches(snes, "SHA-1", digest) }) { "SNES document checksum differs from the server fixture." }
            rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
            val snesLocalTag = "snes:${snes.documentId}"
            key(KeyEvent.KEYCODE_BUTTON_L2)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:${downloaded.documentId}") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_R2)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(snesLocalTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_START)
            visible("Media volume")
            key(KeyEvent.KEYCODE_BUTTON_B)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(snesLocalTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            tap("Local")
            key(KeyEvent.KEYCODE_BUTTON_L2)
            openConsole("gba")
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:primary:ROMs/GBA/Original.gba") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:${downloaded.documentId}") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_R2); key(KeyEvent.KEYCODE_BUTTON_L2)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:${downloaded.documentId}") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_START); visible("Media volume"); key(KeyEvent.KEYCODE_BUTTON_B)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:${downloaded.documentId}") and isFocused()).fetchSemanticsNodes().size == 1 }
            tap("Server"); key(KeyEvent.KEYCODE_BUTTON_R2); openConsole("snes")
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(snesLocalTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            touch(rule.onNodeWithTag("game-search"), 50)
            rule.onNodeWithTag("game-search-input").performTextReplacement("nothing matches")
            dialogTap("Search")
            visible("No matching games")
            tap("Reset filters")
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(snesLocalTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            touch(rule.onNodeWithTag("game-search"), 50)
            rule.onNodeWithTag("game-search-input").performTextReplacement("Super.sfc")
            dialogTap("Search")
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(snesLocalTag) and isFocused()).fetchSemanticsNodes().size == 1 }
            screenshot("emulation-search")
            touch(rule.onNodeWithTag("game-search"), 50)
            dialogTap("Clear")
            tap("Downloaded")
            rule.onNodeWithTag(snesLocalTag).assertExists()
            tap("All")
            available.set(false)
            rule.runOnIdle { model.refreshLibrary() }
            rule.waitUntil(10_000) { !model.state.value.busy && !model.server.value.online }
            rule.onNodeWithTag("console:ps2").assertDoesNotExist()
            screenshot("emulation-offline")
            rule.activityRule.scenario.recreate()
            model = rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java] }
            rule.waitUntil(10_000) { !model.state.value.busy && model.server.value.entries.any { it.title == "Server Adventure" && it.owned && it.favorite } }
            check(!model.server.value.online)
            openConsole("gba")
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:${downloaded.documentId}") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_DPAD_UP)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:primary:ROMs/GBA/Original.gba") and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_DPAD_DOWN)
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("gba:${downloaded.documentId}") and isFocused()).fetchSemanticsNodes().size == 1 }
            visible("Test catalogue description")
            rule.runOnIdle { model.disconnectServer() }
            rule.waitUntil(5_000) { !model.state.value.busy && model.server.value.address.isBlank() }
            check(model.server.value.entries.any { it.title == "Server Adventure" && it.owned && it.local != null })
            hold("gba:${downloaded.documentId}")
            dialogTap("Remove download")
            visible("Remove downloaded ROM?")
            rule.waitUntil(5_000) { rule.onAllNodes(hasText("Keep game") and isFocused()).fetchSemanticsNodes().size == 1 }
            dialogTap("Remove ROM")
            rule.waitUntil(10_000) { !model.state.value.busy && model.server.value.entries.none { it.local?.documentId == downloaded.documentId } }
            check(device.executeShellCommand("stat -c %s /sdcard/ROMs/GBA/Original.gba").trim() == "16")
            check(device.executeShellCommand("stat -c %s /sdcard/ROMs/GBA/Save.srm").trim() == "8")
            check(methods.all { it == "GET" })
        } finally {
            runCatching { server.shutdown() }
            val prefs = rule.activity.getSharedPreferences(com.pockethub.launcher.platform.GbaLibrary.PREFERENCES, 0)
            prefs.getString(com.pockethub.launcher.platform.GbaLibrary.ROOT_KEY, null)?.let { tree -> downloads.forEach { game ->
                runCatching { android.provider.DocumentsContract.deleteDocument(rule.activity.contentResolver, android.provider.DocumentsContract.buildDocumentUriUsingTree(Uri.parse(tree), game.documentId)) }
            } }
            device.executeShellCommand("rm -f /sdcard/ROMs/GBA/Original.gba /sdcard/ROMs/GBA/Save.srm")
        }
    }
    @Test fun unverifiedServerDownloadNeverEntersThePlayableFolder() = evidence("romm-checksum") {
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        device.executeShellCommand("mkdir -p /sdcard/ROMs")
        openEmulation()
        chooseMainFolderUi()
        // This isolated Store test owns its queued HTTP fixture; no UI probes may consume it.
        rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java].stopConnectionChecks() }
        okhttp3.mockwebserver.MockWebServer().use { server ->
            val game = com.pockethub.launcher.data.ServerGame(8, 10, "Bad hash", "Bad.gba", 32, "0".repeat(40), "", "", "", "")
            server.enqueue(okhttp3.mockwebserver.MockResponse().setBody("""[{"id":2,"slug":"gba"}]"""))
            server.enqueue(okhttp3.mockwebserver.MockResponse().setBody("""{"items":[]}"""))
            val library = com.pockethub.launcher.platform.GbaLibrary(rule.activity)
            val store = com.pockethub.launcher.platform.RommStore(rule.activity, library)
            val before = runBlocking { library.read().games.map { it.documentId } }
            runBlocking { store.connect(server.url("/").toString(), "rmm_" + "a".repeat(64)) }
            server.enqueue(okhttp3.mockwebserver.MockResponse().setBody(okio.Buffer().write(ByteArray(32))))
            val failure = runCatching { runBlocking { store.download(game) { _, _ -> } } }.exceptionOrNull()
            check(failure?.message?.contains("checksum") == true)
            check(runBlocking { library.read().games.map { it.documentId } } == before)
            check(File(rule.activity.filesDir, "emulation-server").list().orEmpty().none { it.endsWith(".part") })
        }
    }
    private fun chooseMainFolderUi() {
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java] }
        rule.waitUntil(5_000) { !model.state.value.busy }
        if (rule.onAllNodesWithTag("console-picker").fetchSemanticsNodes().isNotEmpty()) openConsole("recent")
        tap("Emulation settings")
        rule.onNodeWithText("Choose main folder").performScrollTo()
        rule.waitUntil(5_000) { !model.state.value.busy }
        tap("Choose main folder")
        device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text(java.util.regex.Pattern.compile("Use this folder", java.util.regex.Pattern.CASE_INSENSITIVE))), 10_000)
            ?.click() ?: error("Android folder-picker confirmation was not shown")
        device.wait(androidx.test.uiautomator.Until.findObject(androidx.test.uiautomator.By.text(java.util.regex.Pattern.compile("Allow", java.util.regex.Pattern.CASE_INSENSITIVE))), 5_000)?.click()
        rule.waitUntil(5_000) { !model.state.value.busy && (model.state.value.folder != null || model.state.value.error != null) }
        check(model.state.value.error == null) { model.state.value.error.orEmpty() }
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("emulation-browser").fetchSemanticsNodes().isNotEmpty() && !model.state.value.busy }
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithTag("console-picker").assertExists()
    }
    @Test fun previousReadOnlyGbaFolderRemainsReadable() = evidence("gba-legacy") {
        val device = androidx.test.uiautomator.UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
        val fixture = "/sdcard/ROMs/PocketHub-legacy.gba"
        device.executeShellCommand("mkdir -p /sdcard/ROMs")
        try {
            openEmulation()
            chooseMainFolderUi()
            val prefs = rule.activity.getSharedPreferences(com.pockethub.launcher.platform.GbaLibrary.PREFERENCES, android.content.Context.MODE_PRIVATE)
            val uri = Uri.parse(prefs.getString(com.pockethub.launcher.platform.GbaLibrary.ROOT_KEY, null)!!)
            rule.activity.contentResolver.releasePersistableUriPermission(uri, android.content.Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            prefs.edit().remove(com.pockethub.launcher.platform.GbaLibrary.ROOT_KEY).putString("tree", uri.toString()).commit()
            device.executeShellCommand("rmdir /sdcard/ROMs/GBA")
            device.executeShellCommand("dd if=/dev/zero of=$fixture bs=32 count=1")
            val legacy = runBlocking { com.pockethub.launcher.platform.GbaLibrary(rule.activity).read() }
            check(legacy.legacyFolder && legacy.games.single().title == "PocketHub-legacy")
            check(!device.executeShellCommand("stat -c %F /sdcard/ROMs/GBA").trim().equals("directory"))
            rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java].refreshLibrary() }
            val model = rule.runOnIdle { ViewModelProvider(rule.activity)[GbaViewModel::class.java] }
            rule.waitUntil(5_000) { !model.state.value.busy && model.state.value.legacyFolder && model.state.value.games.size == 1 }
            openConsole("gba")
            visible("PocketHub-legacy")
            screenshot("gba-legacy")
        } finally {
            device.executeShellCommand("rm -f $fixture")
            val prefs = rule.activity.getSharedPreferences(com.pockethub.launcher.platform.GbaLibrary.PREFERENCES, android.content.Context.MODE_PRIVATE)
            prefs.getString("tree", null)?.let { runCatching { rule.activity.contentResolver.releasePersistableUriPermission(Uri.parse(it), android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
            prefs.edit().clear().commit()
        }
    }
    @Test fun themesPersistAndTechnicalFieldsStayBehindAdvanced() = evidence("themes") {
        screenshot("home-midnight")
        key(KeyEvent.KEYCODE_BUTTON_START)
        visible("Media volume")
        key(KeyEvent.KEYCODE_BUTTON_R1)
        visible("Choose theme")
        rule.onNodeWithText("Choose theme").assertIsFocused()
        // The theme store is the one place to pick a theme: A opens it on the applied theme. A on a card only previews it
        // and moves to the preview's Apply, which applies it.
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("theme-card:MIDNIGHT").fetchSemanticsNodes().isNotEmpty() }
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("theme-card:MIDNIGHT").assertIsFocused() }.isSuccess }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.onNodeWithTag("theme-card:GLACIER").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("theme-apply:GLACIER").assertIsFocused() }.isSuccess }
        savedTheme(ConsoleTheme.MIDNIGHT)
        key(KeyEvent.KEYCODE_BUTTON_A)
        savedTheme(ConsoleTheme.GLACIER)
        screenshot("theme-store-glacier")
        key(KeyEvent.KEYCODE_BUTTON_B)
        visible("Navigation sounds")
        rule.onNodeWithText("Navigation sounds").performScrollTo()
        tap("Navigation sounds")
        val soundModel = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        rule.waitUntil(5_000) { !soundModel.settings.value.navigationSounds }
        check(!runBlocking { SettingsRepository(rule.activity).settings.first() }.navigationSounds)
        tap("Navigation sounds")
        rule.waitUntil(5_000) { soundModel.settings.value.navigationSounds }
        screenshot("settings-glacier")
        key(KeyEvent.KEYCODE_BUTTON_B); screenshot("home-glacier")
        rule.onNodeWithText("Playnite").assertExists()
        // A light theme and a monospace one, picked by touch; both must still navigate. A game theme with no
        // picture (no hserver here) must not apply.
        for ((tag, theme) in listOf("PAPER" to ConsoleTheme.PAPER, "PHOSPHOR" to ConsoleTheme.PHOSPHOR, "NIGHT_CITY" to ConsoleTheme.PHOSPHOR)) {
            key(KeyEvent.KEYCODE_BUTTON_START)
            tap("Appearance")
            tap("Choose theme")
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("theme-card:$tag").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("theme-card:$tag").performScrollTo()
            touch(rule.onNodeWithTag("theme-card:$tag"), 50)
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("theme-apply:$tag").fetchSemanticsNodes().isNotEmpty() }
            touch(rule.onNodeWithTag("theme-apply:$tag"), 50)
            savedTheme(theme)
            screenshot("store-${tag.lowercase()}")
            key(KeyEvent.KEYCODE_BUTTON_B)
            key(KeyEvent.KEYCODE_BUTTON_B); screenshot("home-${tag.lowercase()}")
            rule.onNodeWithText("Playnite").assertExists()
        }
        key(KeyEvent.KEYCODE_BUTTON_START)
        tap("Advanced")
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        screenshot("settings-advanced")
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.onNodeWithText("Home PC IP / serverinfo URL").assertIsFocused()
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.onAllNodes(hasSetTextAction()).assertCountEquals(1)
        screenshot("address-editor")
    }
    @Test fun recentAndPinnedShelvesKeepOrderAndSupportControllerPinning() = evidence("library") {
        val installed = runBlocking { AppCatalog(rule.activity).load() }
        check(installed.size >= 2)
        val first = installed[0]; val last = installed[1]
        runBlocking {
            val repository = SettingsRepository(rule.activity)
            repository.recordLaunch(first.component); repository.recordLaunch(last.component)
        }
        openApps()
        shelf(AppShelf.RECENT)
        val tag = "app:${last.component}"
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 }
        rule.onNodeWithTag(tag).assertIsFocused()
        val leading = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
        val following = rule.onNodeWithTag("app:${first.component}").fetchSemanticsNode().boundsInRoot
        check(leading.left < following.left || leading.top < following.top) { "Recent app order was lost" }
        screenshot("apps-recent")
        key(KeyEvent.KEYCODE_BUTTON_X)
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        rule.waitUntil(5_000) { last.component !in model.favorites.value }
        check(runBlocking { SettingsRepository(rule.activity).favorites.first() }.contains(last.component).not())
        shelf(AppShelf.PINNED)
        rule.onNodeWithTag(tag).assertDoesNotExist()
        rule.onNodeWithTag("app:${first.component}").assertExists()
        screenshot("apps-pinned")
        shelf(AppShelf.RECENT); tap("Clear recent")
        rule.waitUntil(5_000) { model.recentApps.value.isEmpty() }
        visible("Your next launch starts here")
        rule.onNodeWithText("Your next launch starts here").assertExists()
        rule.onNodeWithTag(tag).assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Playnite").assertExists()
    }
    @Test fun connectionChecksStayReadOnlyAndCanBeDismissedWithController() = evidence("diagnostics") {
        key(KeyEvent.KEYCODE_BUTTON_START)
        key(KeyEvent.KEYCODE_BUTTON_R1); key(KeyEvent.KEYCODE_BUTTON_R1)
        tap("Run connection check")
        visible("Demo route · read-only checks")
        rule.onNodeWithText("Demo mode: no PC request sent").assertExists()
        rule.onNodeWithText("Demo mode: no wake request sent").assertExists()
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Close") and isFocused()).fetchSemanticsNodes().size == 1 }
        screenshot("connection-check")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithText("Connection check").assertDoesNotExist()
        rule.onNodeWithText("Play location").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Playnite").assertExists()
    }
    @Test fun backgroundArtworkCanBeDimmedAndAClearWinsAgainstAnImport() = evidence("artwork") {
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        val image = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply { eraseColor(android.graphics.Color.rgb(50, 90, 150)) }
        val source = File(rule.activity.cacheDir, "wallpaper-fixture.png")
        source.outputStream().use { image.compress(Bitmap.CompressFormat.PNG, 100, it) }
        image.recycle()
        try {
            rule.runOnIdle { model.importWallpaper(Uri.fromFile(source)); model.clearWallpaper() }
            rule.waitUntil(5_000) { !model.wallpaperBusy.value }
            check(model.wallpaper.value == null) { "An earlier import restored a cleared background" }
            check(runBlocking { WallpaperStore(rule.activity).load() } == null) { "Cleared artwork remained on disk" }
            rule.runOnIdle { model.importWallpaper(Uri.fromFile(source)) }
            rule.waitUntil(5_000) { !model.wallpaperBusy.value && model.wallpaper.value != null }
            key(KeyEvent.KEYCODE_BUTTON_START); key(KeyEvent.KEYCODE_BUTTON_R1)
            repeat(4) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
            rule.onNodeWithText("Artwork dimming").assertIsFocused()
            key(KeyEvent.KEYCODE_DPAD_RIGHT)
            rule.waitUntil(5_000) { model.settings.value.artworkDimPercent == 55 }
            check(runBlocking { SettingsRepository(rule.activity).settings.first() }.artworkDimPercent == 55)
            screenshot("artwork-controls")
            key(KeyEvent.KEYCODE_BUTTON_B); screenshot("home-artwork")
            rule.onNodeWithText("Playnite").assertExists()
        } finally { source.delete() }
    }
    @Test fun pinnedOrderPersistsAndKeepsControllerFocusOnTheMovedApp() = evidence("pin-order") {
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        val installed = runBlocking { AppCatalog(rule.activity).load() }
        val first = installed[0]; val second = installed[1]
        key(KeyEvent.KEYCODE_BUTTON_START); key(KeyEvent.KEYCODE_BUTTON_R1)
        tap("Arrange pinned apps")
        val tag = "pin-order:${first.component}"
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 }
        key(KeyEvent.KEYCODE_DPAD_RIGHT)
        rule.waitUntil(5_000) { model.favoriteOrder.value.take(2) == listOf(second.component, first.component) }
        rule.onNodeWithTag(tag).assertIsFocused()
        check(runBlocking { SettingsRepository(rule.activity).favoriteOrder.first() }.take(2) == listOf(second.component, first.component))
        screenshot("arrange-pins")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        key(KeyEvent.KEYCODE_BUTTON_B)
        openApps(); shelf(AppShelf.PINNED)
        val shelfLeading = rule.onNodeWithTag("app:${second.component}").fetchSemanticsNode().boundsInRoot
        val shelfFollowing = rule.onNodeWithTag("app:${first.component}").fetchSemanticsNode().boundsInRoot
        check(shelfLeading.left < shelfFollowing.left || shelfLeading.top < shelfFollowing.top)
    }
    @Test fun curatedLibrarySearchHideRestoreAndShelfShortcutsPersist() = evidence("curated-library") {
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        val installed = runBlocking { AppCatalog(rule.activity).load() }
        val target = installed.first()
        val other = installed.first { it.component.substringBefore('/') != target.component.substringBefore('/') }
        val tag = "app:${target.component}"
        val savedOrder = model.favoriteOrder.value
        val resolvedOrder = orderedPinnedApps(installed, model.favorites.value, savedOrder).map { it.component }
        openApps()
        key(KeyEvent.KEYCODE_BUTTON_R2)
        rule.waitUntil(5_000) { model.libraryShelf.value == AppShelf.PINNED }
        rule.onNodeWithText("Pinned").assertIsSelected()
        rule.onNodeWithText("All apps").assertIsNotSelected()
        key(KeyEvent.KEYCODE_BUTTON_R2)
        rule.waitUntil(5_000) { model.libraryShelf.value == AppShelf.RECENT }
        rule.onNodeWithText("Your next launch starts here").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_L2); key(KeyEvent.KEYCODE_BUTTON_L2)
        rule.waitUntil(5_000) { model.libraryShelf.value == AppShelf.ALL }
        touch(rule.onNodeWithTag("library-search-button"), 50)
        rule.waitUntil(5_000) { rule.onAllNodes(hasSetTextAction() and isFocused()).fetchSemanticsNodes().size == 1 }
        rule.onNode(hasSetTextAction()).performTextInput(target.component.substringBefore('/'))
        rule.onNode(hasSetTextAction()).performImeAction()
        rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        rule.onNodeWithTag(tag).assertExists()
        rule.onNodeWithTag("app:${other.component}").assertDoesNotExist()
        screenshot("library-search")
        key(KeyEvent.KEYCODE_BUTTON_SELECT)
        repeat(4) { key(KeyEvent.KEYCODE_DPAD_DOWN) }
        rule.onNodeWithText("Hide from PocketHub").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { target.component in model.hiddenApps.value }
        rule.onNodeWithTag(tag).assertDoesNotExist()
        check(target.component in model.favorites.value)
        check(model.favoriteOrder.value == savedOrder)
        check(target.component in runBlocking { SettingsRepository(rule.activity).hiddenApps.first() })
        // The first visible pin cannot move earlier through a hidden pin.
        rule.runOnIdle { model.moveFavorite(other.component, -1) }
        rule.waitUntil(5_000) { model.favoriteOrder.value == resolvedOrder }
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithTag(tag).assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_START); key(KeyEvent.KEYCODE_BUTTON_R1)
        rule.onNodeWithText("Hidden apps").performScrollTo()
        tap("Hidden apps")
        rule.onNodeWithText(target.label).performClick()
        rule.waitUntil(5_000) { model.hiddenApps.value.isEmpty() }
        screenshot("hidden-apps-restored")
        key(KeyEvent.KEYCODE_BUTTON_B); key(KeyEvent.KEYCODE_BUTTON_B)
        // Home no longer shows pinned apps: check the restored app in Browse apps, then step to its Pinned shelf.
        openApps()
        rule.onNodeWithTag(tag).assertExists()
        key(KeyEvent.KEYCODE_BUTTON_R2)
        rule.waitUntil(5_000) { model.libraryShelf.value == AppShelf.PINNED }
        check(runBlocking { SettingsRepository(rule.activity).libraryShelf.first() } == AppShelf.PINNED)
        rule.activityRule.scenario.recreate()
        val restored = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        rule.waitUntil(5_000) { restored.libraryShelf.value == AppShelf.PINNED && restored.apps.value.isNotEmpty() && target.component in restored.favorites.value }
        val unpinned = installed.first { it.component !in restored.favorites.value }
        rule.onNodeWithTag("app:${unpinned.component}").assertDoesNotExist()
        rule.onNodeWithTag(tag).assertExists()
    }
    @Test fun restoringANonFirstHiddenAppKeepsControllerFocusAndRestoreAllPreservesPins() = evidence("hidden-focus") {
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        val installed = runBlocking { AppCatalog(rule.activity).load() }.take(2)
        rule.runOnIdle { installed.forEach { model.hideApp(it.component) } }
        rule.waitUntil(5_000) { installed.all { it.component in model.hiddenApps.value } }
        key(KeyEvent.KEYCODE_BUTTON_START); key(KeyEvent.KEYCODE_BUTTON_R1)
        rule.onNodeWithText("Hidden apps").performScrollTo()
        tap("Hidden apps")
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(installed[0].label) and isFocused()).fetchSemanticsNodes().size == 1 }
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText(installed[1].label).assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { installed[1].component !in model.hiddenApps.value }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText(installed[0].label) and isFocused()).fetchSemanticsNodes().size == 1 }
        screenshot("hidden-apps-focus")
        rule.onNodeWithText("Restore all").performClick()
        rule.waitUntil(5_000) { model.hiddenApps.value.isEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodes(hasText("Close") and isFocused()).fetchSemanticsNodes().size == 1 }
        check(installed.all { it.component in model.favorites.value })
        key(KeyEvent.KEYCODE_BUTTON_B); key(KeyEvent.KEYCODE_BUTTON_B)
        openApps(); shelf(AppShelf.PINNED)
        installed.forEach { rule.onNodeWithTag("app:${it.component}").assertExists() }
    }
    @Test fun controllerGuideScrollsAndReturnsToItsParentMenu() = evidence("guide") {
        key(KeyEvent.KEYCODE_BUTTON_START)
        rule.onNodeWithText("Controller guide").performScrollTo()
        tap("Controller guide")
        visible("Controls & controllers")
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("controller-guide") and isFocused()).fetchSemanticsNodes().size == 1 }
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        screenshot("controller-guide")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Controls & controllers").assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_B)
        key(KeyEvent.KEYCODE_BUTTON_Y)
        rule.onNodeWithText("Controller guide").performScrollTo()
        rule.onNodeWithText("Controller guide").performClick()
        visible("Controls & controllers")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Quick menu").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Playnite").assertExists()
    }
    @Test fun appActionsWorkWithSelectAndHoldAndRestoreFocusAfterPinning() = evidence("app-actions") {
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        val app = runBlocking { AppCatalog(rule.activity).load() }.first()
        val tag = "app:${app.component}"
        openApps()
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 }
        key(KeyEvent.KEYCODE_BUTTON_SELECT)
        visible("Open app")
        rule.onNodeWithText("Unpin").assertExists()
        rule.onNodeWithText("Android app settings").assertExists()
        screenshot("app-actions")
        key(KeyEvent.KEYCODE_DPAD_DOWN); key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { app.component !in model.favorites.value && rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 }
        key(KeyEvent.KEYCODE_BUTTON_SELECT)
        rule.onNodeWithText("Pin").assertExists()
        key(KeyEvent.KEYCODE_DPAD_DOWN); key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { app.component in model.favorites.value && model.favoriteOrder.value.lastOrNull() == app.component }
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 }
        key(KeyEvent.KEYCODE_BUTTON_SELECT)
        key(KeyEvent.KEYCODE_DPAD_DOWN); key(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("Pinned position").assertIsFocused()
        val target = model.favoriteOrder.value.lastIndex - 1
        key(KeyEvent.KEYCODE_DPAD_LEFT)
        rule.waitUntil(5_000) { model.favoriteOrder.value.indexOf(app.component) == target }
        key(KeyEvent.KEYCODE_BUTTON_A)
        val arrangeTag = "pin-order:${app.component}"
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(arrangeTag) and isFocused()).fetchSemanticsNodes().size == 1 }
        screenshot("arrange-from-actions")
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.onNodeWithText("Playnite").assertExists()
        openApps()
        hold(tag)
        visible("Open app")
        rule.onNodeWithText("Android app settings").assertExists()
        key(KeyEvent.KEYCODE_BUTTON_B)
        rule.waitUntil(5_000) { rule.onAllNodes(isDialog()).fetchSemanticsNodes().isEmpty() }
    }
    @Test fun appsCanBeRenamedFromTheirActionsAndGoBackToAndroidsName() = evidence("app-rename") {
        val model = rule.runOnIdle { ViewModelProvider(rule.activity)[HubViewModel::class.java] }
        val app = runBlocking { AppCatalog(rule.activity).load() }.first()
        val tag = "app:${app.component}"
        try {
            openApps()
            rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag(tag) and isFocused()).fetchSemanticsNodes().size == 1 }
            key(KeyEvent.KEYCODE_BUTTON_SELECT)
            visible("Open app")
            rule.onNodeWithText("Uninstall").assertExists()
            rule.onNodeWithText("Rename").performScrollTo().performClick()
            rule.waitUntil(5_000) { rule.onAllNodesWithTag("rename-app-input").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithTag("rename-app-input").performTextReplacement("Aaa Renamed")
            rule.onNodeWithText("Save").performClick()
            rule.waitUntil(5_000) { model.appNames.value[app.component] == "Aaa Renamed" }
            rule.waitUntil(5_000) { model.apps.value.firstOrNull { it.component == app.component }?.label == "Aaa Renamed" }
            rule.waitUntil(5_000) { rule.onAllNodesWithText("Aaa Renamed").fetchSemanticsNodes().isNotEmpty() }
            screenshot("app-renamed")
            check(model.apps.value.first { it.component == app.component }.systemLabel == app.label) { "Android's name was lost" }
        } finally {
            rule.runOnIdle { model.renameApp(app.component, "") }
            rule.waitUntil(5_000) { app.component !in model.appNames.value }
        }
        rule.waitUntil(5_000) { model.apps.value.first { it.component == app.component }.label == app.label }
    }
    @Test fun storageAndScreenshotsOpenFromDeviceSettingsAndReturnToTheirRow() = evidence("device-pages") {
        key(KeyEvent.KEYCODE_BUTTON_START)
        visible("Media volume")
        repeat(16) { if (rule.onAllNodes(hasText("Storage") and isFocused()).fetchSemanticsNodes().isEmpty()) key(KeyEvent.KEYCODE_DPAD_DOWN) }
        rule.onNodeWithText("Storage").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { rule.onAllNodesWithTag("storage-shelf:ROMS").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Media volume").assertDoesNotExist()
        key(KeyEvent.KEYCODE_BUTTON_R2)
        rule.waitUntil(5_000) { rule.onAllNodes(hasTestTag("storage-shelf:APKS") and isSelected()).fetchSemanticsNodes().size == 1 }
        screenshot("storage")
        key(KeyEvent.KEYCODE_BUTTON_B)
        visible("Media volume")
        rule.onNodeWithText("Storage").assertIsFocused()
        key(KeyEvent.KEYCODE_DPAD_DOWN)
        rule.onNodeWithText("Screenshots").assertIsFocused()
        key(KeyEvent.KEYCODE_BUTTON_A)
        rule.waitUntil(5_000) { rule.onAllNodesWithText("Needs access to your pictures").fetchSemanticsNodes().isNotEmpty() ||
            rule.onAllNodesWithTag("screenshots-refresh").fetchSemanticsNodes().isNotEmpty() }
        screenshot("screenshots")
        key(KeyEvent.KEYCODE_BUTTON_B)
        visible("Media volume")
        rule.onNodeWithText("Screenshots").assertIsFocused()
    }
}
