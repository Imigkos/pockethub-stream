package com.pockethub.launcher.platform

internal object BrightnessScale {
    fun percent(raw: Int) = ((raw.coerceIn(0, 255) * 100 + 127) / 255).coerceIn(1, 100)
    fun raw(percent: Int) = (percent.coerceIn(5, 100) * 255 + 50) / 100
    fun step(currentRaw: Int, direction: Int) = raw((percent(currentRaw) + direction.coerceIn(-1, 1) * 5).coerceIn(5, 100))
}
