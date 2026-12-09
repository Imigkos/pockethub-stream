package com.pockethub.launcher.platform

import kotlin.test.*

class NavigationSoundPolicyTest {
    @Test fun startupDuplicateFocusAndResumeStayQuiet() {
        val policy = NavigationSoundPolicy(); val first = Any(); val second = Any()
        assertFalse(policy.focus(first, 0, true, true))
        assertFalse(policy.focus(first, 100, true, true))
        assertTrue(policy.focus(second, 110, true, true))
        assertFalse(policy.focus(first, 120, true, true))
        assertTrue(policy.focus(second, 200, true, true))
        assertFalse(policy.focus(first, 300, true, false))
        assertFalse(policy.focus(second, 400, true, true))
        assertTrue(policy.focus(first, 500, true, true))
    }
    @Test fun disablingSoundPreservesFocusTrackingWithoutPlaying() {
        val policy = NavigationSoundPolicy(); val first = Any(); val second = Any()
        assertFalse(policy.focus(first, 0, true, true))
        assertFalse(policy.focus(second, 100, false, true))
        assertFalse(policy.focus(second, 200, true, true))
        assertTrue(policy.focus(first, 300, true, true))
    }
    @Test fun pressCuesQuietTheFocusMoveTheyCauseAndMergeRepeats() {
        val policy = NavigationSoundPolicy(); val first = Any(); val second = Any(); val third = Any()
        assertFalse(policy.focus(first, 0, true, true))
        assertTrue(policy.cue(100, true, true))
        assertFalse(policy.cue(120, true, true))
        assertFalse(policy.focus(second, 150, true, true))
        assertTrue(policy.focus(third, 400, true, true))
        assertFalse(policy.cue(500, false, true))
        assertFalse(policy.cue(600, true, false))
    }
}
