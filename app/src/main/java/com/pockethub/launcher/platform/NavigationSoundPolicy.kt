package com.pockethub.launcher.platform

/** Only changed focus is audible; startup/resume and duplicate focus reports are quiet. */
internal class NavigationSoundPolicy {
    private var previous: Any? = null
    private var lastSound: Long? = null
    private var lastCue: Long? = null
    fun reset() { previous = null; lastSound = null; lastCue = null }
    fun focus(target: Any, now: Long, enabled: Boolean, active: Boolean): Boolean {
        if (!active) { reset(); return false }
        if (previous === target) return false
        val first = previous == null
        previous = target
        if (first || !enabled || lastSound?.let { now - it < 70 } == true) return false
        // Focus that moves because of a press (a page opening, a dialog closing) belongs to that press's cue.
        if (lastCue?.let { now - it < CUE_SHADOW_MS } == true) return false
        lastSound = now
        return true
    }
    /** A press cue (select, back, page). Repeats closer than 45 ms merge into one. */
    fun cue(now: Long, enabled: Boolean, active: Boolean): Boolean {
        if (!active || !enabled) return false
        if (lastCue?.let { now - it < 45 } == true) return false
        lastCue = now
        return true
    }
    companion object { const val CUE_SHADOW_MS = 160L }
}
