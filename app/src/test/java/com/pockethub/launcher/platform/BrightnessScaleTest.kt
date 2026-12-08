package com.pockethub.launcher.platform

import org.junit.Test
import kotlin.test.*

class BrightnessScaleTest {
    @Test fun controllerStepsDoNotLoseAPercentAtEachRoundTrip() {
        var current = BrightnessScale.raw(50)
        for (expected in 55..100 step 5) {
            current = BrightnessScale.step(current, 1)
            assertEquals(expected, BrightnessScale.percent(current))
        }
        for (expected in 95 downTo 5 step 5) {
            current = BrightnessScale.step(current, -1)
            assertEquals(expected, BrightnessScale.percent(current))
        }
    }
    @Test fun extremesRemainSafeAndUnexpectedValuesCannotOverflow() {
        assertEquals(5, BrightnessScale.percent(BrightnessScale.step(0, -1)))
        assertEquals(100, BrightnessScale.percent(BrightnessScale.step(255, 1)))
        assertEquals(1, BrightnessScale.percent(Int.MIN_VALUE))
        assertEquals(100, BrightnessScale.percent(Int.MAX_VALUE))
        assertEquals(13, BrightnessScale.raw(Int.MIN_VALUE))
        assertEquals(255, BrightnessScale.raw(Int.MAX_VALUE))
        assertEquals(55, BrightnessScale.percent(BrightnessScale.step(BrightnessScale.raw(50), Int.MAX_VALUE)))
    }
}
