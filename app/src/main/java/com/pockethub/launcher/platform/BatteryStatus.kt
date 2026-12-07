package com.pockethub.launcher.platform

import android.content.Intent
import android.os.BatteryManager

data class BatteryStatus(val percent: Int? = null, val charging: Boolean = false) {
    companion object {
        fun from(intent: Intent?): BatteryStatus {
            val level = intent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = intent?.getIntExtra(BatteryManager.EXTRA_SCALE, -1) ?: -1
            val status = intent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            return BatteryStatus(if (level >= 0 && scale > 0) ((level.toLong() * 100) / scale).toInt().coerceIn(0, 100) else null,
                status == BatteryManager.BATTERY_STATUS_CHARGING || status == BatteryManager.BATTERY_STATUS_FULL)
        }
    }
}
