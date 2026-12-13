package com.pockethub.launcher.platform

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import kotlin.math.abs

/**
 * Tells PocketHub's first start after the handheld boots from later ones, so "Resume last game" runs once per boot
 * and never again when Android restarts PocketHub mid-session.
 */
class StartupGate(private val context: Context) {
    private val preferences = context.getSharedPreferences("startup", Context.MODE_PRIVATE)

    /** True the first time this is called after a boot; records the boot either way. */
    fun firstSinceBoot(): Boolean {
        val count = runCatching { Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, -1) }.getOrDefault(-1)
        val bootedAt = System.currentTimeMillis() - SystemClock.elapsedRealtime()
        val lastCount = preferences.getInt("bootCount", -2)
        val lastBootedAt = preferences.getLong("bootedAt", 0)
        preferences.edit().putInt("bootCount", count).putLong("bootedAt", bootedAt).apply()
        // The boot count is exact where Android reports it; otherwise the boot time, allowing for clock adjustments.
        return if (count >= 0 && lastCount >= 0) count != lastCount else abs(bootedAt - lastBootedAt) > 60_000
    }
}
