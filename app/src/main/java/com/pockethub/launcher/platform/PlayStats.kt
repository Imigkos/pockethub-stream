package com.pockethub.launcher.platform

import android.content.Context
import com.pockethub.launcher.data.PlayLog

/** The one play history for the app, shared by PC games and Emulation. */
object PlayStats {
    @Volatile private var log: PlayLog? = null
    fun get(context: Context): PlayLog = log ?: synchronized(this) {
        log ?: run {
            val preferences = context.applicationContext.getSharedPreferences("play-stats", Context.MODE_PRIVATE)
            PlayLog({ preferences.getString("log", null) }, { preferences.edit().putString("log", it).apply() })
        }.also { log = it }
    }
}
