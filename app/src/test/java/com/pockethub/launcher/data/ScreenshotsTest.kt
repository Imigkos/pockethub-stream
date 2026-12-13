package com.pockethub.launcher.data

import kotlin.test.Test
import kotlin.test.assertEquals

class ScreenshotsTest {
    private fun shot(id: Long, name: String, at: Long, folder: String = "Pictures/Screenshots/") = Screenshot(id, name, at, folder)

    @Test fun capturesGoToTheGamePlayedWhenTheyWereTaken() {
        val sessions = listOf(PlaySession("pc:7", 1_000, 5_000), PlaySession("rom:gba:primary:ROMs/GBA/Emerald.gba", 10_000, 20_000))
        val groups = ScreenshotGrouping.group(listOf(
            shot(1, "Screenshot_20261213-101010_PocketHub Stream.png", 2_000),
            shot(2, "Screenshot_20261213-101011.png", 12_000),
            // Saved just after PocketHub came back: still the ROM.
            shot(3, "Screenshot_20261213-101012.png", 20_000 + ScreenshotGrouping.SESSION_GRACE),
            shot(4, "Screenshot_20261213-101013.png", 30_000)), sessions) { key -> if (key == "pc:7") "Elden Ring" else null }
        assertEquals(listOf("rom:gba:primary:ROMs/GBA/Emerald.gba", "pc:7", "other"), groups.map { it.key })
        assertEquals("Emerald", groups[0].title)
        assertEquals(listOf(3L, 2L), groups[0].shots.map { it.id })
        assertEquals("Elden Ring", groups[1].title)
        assertEquals(ShotSource.PC, groups[1].source)
        assertEquals(listOf(4L), groups.last().shots.map { it.id })
    }

    @Test fun withoutASessionTheFileNameNamesTheGame() {
        val groups = ScreenshotGrouping.group(listOf(
            shot(1, "Screenshot_20261213-101010_Genshin_Impact.jpg", 100),
            shot(2, "Screenshot_20261213-101011_Genshin Impact.png", 200),
            shot(3, "Chrono Trigger-261213-101010.png", 300, "RetroArch/screenshots/"),
            // RetroArch's pattern outside RetroArch's folder isn't trusted.
            shot(4, "Holiday-261213-101010.png", 50, "DCIM/Camera/")), emptyList()) { null }
        val byKey = groups.associateBy { it.key }
        assertEquals(listOf(2L, 1L), byKey.getValue("label:Genshin Impact").shots.map { it.id })
        assertEquals("Chrono Trigger", byKey.getValue("retroarch:Chrono Trigger").title)
        assertEquals(ShotSource.EMULATION, byKey.getValue("retroarch:Chrono Trigger").source)
        assertEquals(listOf(4L), byKey.getValue("other").shots.map { it.id })
        assertEquals("other", groups.last().key)
    }

    @Test fun fallbackTitlesAreReadable() {
        assertEquals("Retroarch", ScreenshotGrouping.fallbackTitle("app:com.retroarch/com.retroarch.MainMenuActivity"))
        assertEquals("Super Mario World", ScreenshotGrouping.fallbackTitle("rom:snes:primary:ROMs/SNES/Super_Mario_World.sfc"))
        assertEquals("PC game", ScreenshotGrouping.fallbackTitle("pc:abc"))
    }

    @Test fun bytesReadLikeAndroidStorage() {
        assertEquals("812 B", Bytes.format(812))
        assertEquals("3.4 MB", Bytes.format(3_400_000))
        assertEquals("42 GB", Bytes.format(41_500_000_000))
        assertEquals("1.0 TB", Bytes.format(999_600_000_000))
    }

    @Test fun drivesReportTheirUsedShare() {
        val drive = DriveSpace("primary", "Internal", false, 200, 50)
        assertEquals(150, drive.used)
        assertEquals(75, drive.percentUsed)
        assertEquals(0, DriveSpace("x", "Empty", true, 0, 0).percentUsed)
    }

    @Test fun playLogKeepsSessionsForTheGallery() {
        var saved: String? = null
        var now = 1_000L
        val log = PlayLog({ saved }, { saved = it }) { now }
        log.start("pc:7"); now = 2_000; log.left(); now = 9_000; log.returned()
        assertEquals(listOf(PlaySession("pc:7", 2_000, 9_000)), log.sessions())
        // Sessions survive a restart and a backup.
        assertEquals(log.sessions(), PlayLog({ saved }, { }).sessions())
        val copy = PlayLog({ null }, { })
        copy.restore(log.export())
        assertEquals(log.sessions(), copy.sessions())
        now = 10_000; log.start("app:com.x/.Main")
        assertEquals("app:com.x/.Main", log.lastPlayed())
        assertEquals("pc:7", log.lastPlayed { !it.startsWith("app:") })
    }

    @Test fun startupPageIsSavedAndUnknownNamesOpenHome() {
        val saved = HubSettings(startupPage = StartupPage.LAST_GAME)
        assertEquals(StartupPage.LAST_GAME, HubSettings.fromJson(saved.json()).startupPage)
        assertEquals(StartupPage.HOME, HubSettings.fromJson(saved.json().replace("LAST_GAME", "SOMEWHERE")).startupPage)
        assertEquals(StartupPage.LAST_GAME, saved.withDefaultPreferences().startupPage)
        assertEquals(StartupPage.HOME, StartupPage.LAST_GAME.step(1))
    }
}
