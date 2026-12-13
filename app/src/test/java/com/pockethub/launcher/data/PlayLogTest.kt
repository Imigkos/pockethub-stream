package com.pockethub.launcher.data

import kotlin.test.*

class PlayLogTest {
    private var now = 1_000_000L
    private var saved: String? = null
    private fun log() = PlayLog({ saved }, { saved = it }, { now })

    @Test fun countsTimeAwayFromPocketHubAndSurvivesARestart() {
        val log = log()
        log.start("pc:h")
        now += 30_000; log.left()
        now += 20 * 60_000L; log.returned()
        assertEquals(PlayRecord(1_000_000L, 20 * 60_000L), log.records.value["pc:h"])
        // A new process reads the same history; a session that was in progress when it died still ends.
        log.start("pc:h"); log.left()
        now += 60_000
        val reopened = log()
        reopened.returned()
        assertEquals(21 * 60_000L, reopened.records.value["pc:h"]?.playtime)
        assertEquals(now - 60_000, reopened.records.value["pc:h"]?.lastPlayed)
    }

    @Test fun aPlayThatNeverLeftIsDroppedAndLongSessionsAreCapped() {
        val log = log()
        log.start("rom:gba:1")
        now += PlayLog.ABANDON + 1; log.returned()
        log.left(); now += 60_000; log.returned()
        assertEquals(0, log.records.value["rom:gba:1"]?.playtime)
        log.start("rom:gba:1"); log.left()
        now += PlayLog.MAX_SESSION * 3; log.returned()
        assertEquals(PlayLog.MAX_SESSION, log.records.value["rom:gba:1"]?.playtime)
    }

    @Test fun formatsPlaytime() {
        assertNull(PlayLog.formatPlaytime(0))
        assertEquals("Under a minute", PlayLog.formatPlaytime(30_000))
        assertEquals("45 min", PlayLog.formatPlaytime(45 * 60_000L))
        assertEquals("2 h", PlayLog.formatPlaytime(120 * 60_000L))
        assertEquals("3 h 20 min", PlayLog.formatPlaytime(200 * 60_000L))
    }
    @Test fun exportsAndImportsHistory() {
        val log = log()
        log.start("pc:h"); log.left(); now += 60_000; log.returned()
        val copy = PlayLog({ null }, { }, { now })
        copy.start("pc:other")
        copy.restore(log.export())
        assertEquals(log.records.value, copy.records.value)
    }
}
