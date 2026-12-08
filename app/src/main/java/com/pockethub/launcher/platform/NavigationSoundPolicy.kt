package com.pockethub.launcher.platform

/** Only changed focus is audible; startup/resume and duplicate focus reports are quiet. */
internal class NavigationSoundPolicy {
    private var previous: Any? = null
    private var lastSound: Long? = null
    fun reset() { previous = null; lastSound = null }
    fun focus(target: Any, now: Long, enabled: Boolean, active: Boolean): Boolean {
        if (!active) { reset(); return false }
        if (previous === target) return false
        val first = previous == null
        previous = target
        if (first || !enabled || lastSound?.let { now - it < 70 } == true) return false
        lastSound = now
        return true
    }
}
