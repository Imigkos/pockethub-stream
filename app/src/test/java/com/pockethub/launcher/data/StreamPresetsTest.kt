package com.pockethub.launcher.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class StreamPresetsTest {
    @Test fun freshInstallHasALighterRemotePreset() {
        val s = HubSettings()
        assertEquals(StreamPreset("native", 60, 0), s.preset(PlayLocation.HOME))
        assertEquals(StreamPreset("1280x720", 60, 10), s.preset(PlayLocation.REMOTE))
    }

    @Test fun settingsFromBeforePresetsKeepTheirValuesOnBothRoutes() {
        val old = HubSettings.fromJson("""{"streamResolution":"1920x1080","streamFps":90,"streamBitrateMbps":40}""")
        assertEquals(StreamPreset("1920x1080", 90, 40), old.preset(PlayLocation.REMOTE))
        assertEquals(StreamPresetMode.AUTO, old.streamPresetMode)
    }

    @Test fun presetsSurviveSaving() {
        val s = HubSettings().withPreset(PlayLocation.REMOTE, StreamPreset("2560x1440", 30, 15)).copy(streamPresetMode = StreamPresetMode.REMOTE)
        val back = HubSettings.fromJson(s.json())
        assertEquals(StreamPreset("2560x1440", 30, 15), back.preset(PlayLocation.REMOTE))
        assertEquals(StreamPresetMode.REMOTE, back.streamPresetMode)
        val broken = HubSettings.fromJson(s.json().replace("2560x1440", "1x1"))
        assertEquals(HubSettings().preset(PlayLocation.REMOTE), broken.preset(PlayLocation.REMOTE))
    }

    @Test fun autoFollowsTheRouteTheFixedModesDoNot() {
        val s = HubSettings(location = PlayLocation.REMOTE)
        assertEquals(PlayLocation.HOME, s.presetLocation(PlayLocation.HOME))
        assertEquals(PlayLocation.REMOTE, s.presetLocation(null))
        assertEquals(PlayLocation.HOME, s.copy(streamPresetMode = StreamPresetMode.HOME).presetLocation(PlayLocation.REMOTE))
        assertEquals(PlayLocation.REMOTE, s.copy(streamPresetMode = StreamPresetMode.REMOTE).presetLocation(PlayLocation.HOME))
    }

    @Test fun gameProfilesRoundTripAndDropBadEntries() {
        val key = StreamProfiles.key(PlayLocation.REMOTE, StreamProfiles.gameKey("ABC-1", "Hades"))
        assertEquals("REMOTE|abc-1", key)
        assertEquals("desktop", StreamProfiles.gameKey(null, "Desktop"))
        val map = mapOf(key to StreamPreset("1280x720", 30, 8))
        assertEquals(map, StreamProfiles.decode(StreamProfiles.encode(map)))
        val bad = StreamProfiles.decode("""{"a":{"r":"1x1","f":60,"b":10},"b":{"r":"native","f":7,"b":10},"c":{"r":"native","f":60,"b":10}}""")
        assertEquals(setOf("c"), bad.keys)
        assertTrue(StreamProfiles.decode("not json").isEmpty())
    }

    @Test fun gameButtonSwapsShareTheProfilesJson() {
        val preset = mapOf(StreamProfiles.key(PlayLocation.HOME, "hades") to StreamPreset("1280x720", 60, 20))
        val flips = mapOf(StreamProfiles.flipKey("mario") to true, StreamProfiles.flipKey("hades") to false)
        val raw = StreamProfiles.encode(preset, flips)
        assertEquals(preset, StreamProfiles.decode(raw))
        assertEquals(flips, StreamProfiles.decodeFlips(raw))
        assertTrue(StreamProfiles.decodeFlips(StreamProfiles.encode(preset)).isEmpty())
        assertTrue(StreamProfiles.decodeFlips("not json").isEmpty())
    }

    @Test fun quickStepsUseTheSettingsChoices() {
        val s = HubSettings(streamCustomBitrate = 35)
        val p = StreamPreset("native", 60, 150)
        assertEquals("1280x720", StreamProfiles.step(p, StreamField.RESOLUTION, 1, s).resolution)
        assertEquals(90, StreamProfiles.step(p, StreamField.FPS, 1, s).fps)
        assertEquals(35, StreamProfiles.step(p, StreamField.BITRATE, 1, s).bitrateMbps)
        assertEquals("720p · 60 fps · 10 Mbps", StreamPreset("1280x720", 60, 10).label())
    }

    @Test fun upscaleLocksTheStreamAt720pAndIsKept() {
        val s = HubSettings()
        val p = StreamProfiles.step(StreamPreset("native", 120, 40), StreamField.UPSCALE, 1, s)
        assertEquals(Upscaler.SGSR, p.upscaler)
        assertTrue(p.upscale)
        assertEquals("1280x720", p.streamResolution())
        val p540 = StreamProfiles.step(p, StreamField.RESOLUTION, 1, s)
        assertEquals("960x540", p540.streamResolution())
        assertEquals("540p · SGSR", p540.resolutionLabel())
        assertEquals("640x360", StreamProfiles.step(p540, StreamField.RESOLUTION, 1, s).streamResolution())
        assertEquals("native", p540.resolution)
        val key360 = StreamProfiles.key(PlayLocation.HOME, "low")
        val p360 = p.copy(upscaleSource = "640x360")
        assertEquals(mapOf(key360 to p360), StreamProfiles.decode(StreamProfiles.encode(mapOf(key360 to p360))))
        assertEquals("640x360", HubSettings.fromJson(s.withPreset(PlayLocation.HOME, p360).json().toString()).preset(PlayLocation.HOME).streamResolution())
        assertEquals("1280x720", HubSettings.fromJson("""{"streamUpscaleSource":"100x100"}""").streamUpscaleSource)
        assertEquals(144, StreamProfiles.step(p, StreamField.FPS, 1, s).fps)
        assertEquals("720p · SGSR · 120 fps · 40 Mbps", p.label())
        val fsr = StreamProfiles.step(p, StreamField.UPSCALE, 1, s)
        assertEquals(Upscaler.FSR, fsr.upscaler)
        assertEquals("1280x720", fsr.streamResolution())
        assertEquals("native", StreamProfiles.step(fsr, StreamField.UPSCALE, 1, s).streamResolution())
        val key = StreamProfiles.key(PlayLocation.HOME, "game")
        assertEquals(mapOf(key to p), StreamProfiles.decode(StreamProfiles.encode(mapOf(key to p))))
        assertEquals(mapOf(key to fsr), StreamProfiles.decode(StreamProfiles.encode(mapOf(key to fsr))))
        val saved = HubSettings.fromJson(s.withPreset(PlayLocation.REMOTE, s.preset(PlayLocation.REMOTE).copy(upscaler = Upscaler.SGSR))
            .copy(streamUpscaler = Upscaler.FSR, streamSharpness = 3).json().toString())
        assertEquals(Upscaler.FSR, saved.preset(PlayLocation.HOME).upscaler)
        assertEquals(Upscaler.SGSR, saved.preset(PlayLocation.REMOTE).upscaler)
        assertEquals(3, saved.streamSharpness)
        assertEquals(Upscaler.OFF, HubSettings().streamUpscaler)
        assertEquals(Sharpness.DEFAULT, HubSettings().streamSharpness)
    }

    @Test fun upscaleSavedBeforeFsrReadsAsSgsr() {
        val old = HubSettings.fromJson("""{"streamUpscale":true,"remoteUpscale":false,"remoteResolution":"1280x720","remoteFps":60,"remoteBitrateMbps":10}""")
        assertEquals(Upscaler.SGSR, old.streamUpscaler)
        assertEquals(Upscaler.OFF, old.remoteUpscaler)
        assertEquals(Upscaler.SGSR, StreamProfiles.decode("""{"HOME|game":{"r":"native","f":60,"b":20,"u":true}}""").values.single().upscaler)
    }
}
