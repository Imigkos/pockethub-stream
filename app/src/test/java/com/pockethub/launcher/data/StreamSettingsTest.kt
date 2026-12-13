package com.pockethub.launcher.data

import com.pockethub.launcher.stream.BuiltInStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StreamSettingsTest {
    @Test fun defaultsSuitTheHandheld() {
        val settings = HubSettings()
        assertEquals("native", settings.streamResolution)
        assertEquals(60, settings.streamFps)
        assertEquals(0, settings.streamBitrateMbps)
    }

    @Test fun streamChoicesSurviveSaving() {
        val chosen = HubSettings(streamResolution = "2400x1080", streamFps = 0, streamBitrateMbps = 35, streamCustomResolution = "2400x1080", streamCustomBitrate = 35, streamStats = true,
            streamCodec = "forceh265", streamHostAudio = true, streamFlipButtons = true, streamMenuKey = 106)
        assertEquals(chosen, HubSettings.fromJson(chosen.json()))
    }

    @Test fun olderSettingsAndUnknownValuesFallBackToDefaults() {
        val old = HubSettings.fromJson("""{"demo":false,"theme":"NEON"}""")
        // Saved before presets: the Remote preset starts as the values in use (here the Home defaults).
        val expected = HubSettings(demo = false, theme = ConsoleTheme.NEON)
        assertEquals(expected.withPreset(PlayLocation.REMOTE, expected.preset(PlayLocation.HOME)), old)
        val odd = HubSettings.fromJson("""{"streamResolution":"99999x1","streamFps":7,"streamBitrateMbps":999,"streamCodec":"vp9"}""")
        assertEquals(HubSettings().streamResolution, odd.streamResolution)
        assertEquals(60, odd.streamFps)
        assertEquals(0, odd.streamBitrateMbps)
        assertEquals("auto", odd.streamCodec)
    }

    @Test fun rowsWrapAround() {
        assertEquals(144, StreamQuality.step(StreamQuality.FRAME_RATES, 120, 1))
        assertEquals(0, StreamQuality.step(StreamQuality.FRAME_RATES, 144, 1))
        assertEquals(150, StreamQuality.step(StreamQuality.BITRATES, 0, -1))
        // A custom value steps onto the presets.
        assertEquals("native", StreamQuality.step(StreamQuality.RESOLUTIONS, "2400x1080", 1))
        assertEquals(150, StreamQuality.step(StreamQuality.BITRATES, 35, -1))
        assertEquals("Auto", StreamQuality.bitrateLabel(0))
    }

    @Test fun customEntriesAreReadLeniently() {
        assertEquals("2400x1080", StreamQuality.parseResolution(" 2400 × 1080 "))
        assertEquals("2400x1080", StreamQuality.parseResolution("2401x1081"))
        assertEquals("native", StreamQuality.parseResolution("Native"))
        assertFailsWith<IllegalArgumentException> { StreamQuality.parseResolution("big") }
        assertFailsWith<IllegalArgumentException> { StreamQuality.parseResolution("100x100") }
        assertEquals(35, StreamQuality.parseBitrate("35 Mbps"))
        assertFailsWith<IllegalArgumentException> { StreamQuality.parseBitrate("0") }
        assertFailsWith<IllegalArgumentException> { StreamQuality.parseBitrate("fast") }
    }

    @Test fun streamsToTheSavedApolloAddress() {
        val tuple = BuiltInStream.hostAddress("http://100.83.184.83:47989/serverinfo")
        assertEquals("100.83.184.83", tuple.address)
        assertEquals(47989, tuple.port)
        assertEquals(47989, BuiltInStream.hostAddress("http://192.168.1.20/serverinfo").port)
        assertFailsWith<IllegalArgumentException> { BuiltInStream.hostAddress("") }
    }
    @Test fun customValuesStayAChoiceAfterCyclingAway() {
        val custom = "2400x1080"
        val choices = StreamQuality.resolutionChoices(custom)
        assertEquals(custom, choices.last())
        val away = StreamQuality.step(choices, custom, 1)
        assertEquals("native", away)
        assertEquals(custom, StreamQuality.step(choices, away, -1))
        assertEquals(35, StreamQuality.bitrateChoices(35).last())
        assertEquals(StreamQuality.BITRATES, StreamQuality.bitrateChoices(40))
        val saved = HubSettings(streamResolution = "1920x1080", streamCustomResolution = custom, streamBitrateMbps = 0, streamCustomBitrate = 35)
        assertEquals(saved, HubSettings.fromJson(saved.json()))
        // Settings from before: the active custom value is kept as the saved one.
        val old = HubSettings.fromJson("""{"streamResolution":"2400x1080","streamBitrateMbps":35}""")
        assertEquals(custom, old.streamCustomResolution)
        assertEquals(35, old.streamCustomBitrate)
    }
}
