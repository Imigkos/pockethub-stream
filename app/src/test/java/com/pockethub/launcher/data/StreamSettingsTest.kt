package com.pockethub.launcher.data

import com.pockethub.launcher.stream.BuiltInStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class StreamSettingsTest {
    @Test fun defaultsSuitTheHandheldAndStreamInsidePocketHub() {
        val settings = HubSettings()
        assertEquals("1920x1080", settings.streamResolution)
        assertEquals(60, settings.streamFps)
        assertEquals(0, settings.streamBitrateMbps)
        assertEquals(false, settings.streamWithArtemisApp)
    }

    @Test fun streamChoicesSurviveSaving() {
        val chosen = HubSettings(streamResolution = "1280x720", streamFps = 120, streamBitrateMbps = 30, streamStats = true, streamWithArtemisApp = true)
        assertEquals(chosen, HubSettings.fromJson(chosen.json()))
    }

    @Test fun olderSettingsAndUnknownValuesFallBackToDefaults() {
        val old = HubSettings.fromJson("""{"demo":false,"theme":"NEON"}""")
        assertEquals(HubSettings(demo = false, theme = ConsoleTheme.NEON), old)
        val odd = HubSettings.fromJson("""{"streamResolution":"7680x4320","streamFps":7,"streamBitrateMbps":999}""")
        assertEquals(HubSettings().streamResolution, odd.streamResolution)
        assertEquals(60, odd.streamFps)
        assertEquals(0, odd.streamBitrateMbps)
    }

    @Test fun rowsWrapAround() {
        assertEquals(30, StreamQuality.step(StreamQuality.FRAME_RATES, 120, 1))
        assertEquals(50, StreamQuality.step(StreamQuality.BITRATES, 0, -1))
        assertEquals("Auto", StreamQuality.bitrateLabel(0))
    }

    @Test fun streamsToTheSavedApolloAddress() {
        val tuple = BuiltInStream.hostAddress("http://100.83.184.83:47989/serverinfo")
        assertEquals("100.83.184.83", tuple.address)
        assertEquals(47989, tuple.port)
        assertEquals(47989, BuiltInStream.hostAddress("http://192.168.1.20/serverinfo").port)
        assertFailsWith<IllegalArgumentException> { BuiltInStream.hostAddress("") }
    }
}
