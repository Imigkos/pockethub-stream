package com.pockethub.launcher.data

import kotlin.test.*

class WhatsNewTest {
    private val notes = ReleaseNotes(1500, "0.15.15", "- Faster artwork")

    @Test fun roundTripsAndRejectsJunk() {
        assertEquals(notes, WhatsNew.decode(WhatsNew.encode(notes)))
        assertNull(WhatsNew.decode("not json"))
        assertNull(WhatsNew.decode(null))
    }

    @Test fun showsOnlyForTheBuildItWasSavedFor() {
        assertEquals(WhatsNew.Due.NONE, WhatsNew.due(null, 1500))
        assertEquals(WhatsNew.Due.WAIT, WhatsNew.due(notes, 1400))
        assertEquals(WhatsNew.Due.SHOW, WhatsNew.due(notes, 1500))
        assertEquals(WhatsNew.Due.DROP, WhatsNew.due(notes, 1600))
        assertEquals(WhatsNew.Due.DROP, WhatsNew.due(notes.copy(notes = " "), 1500))
    }
}
