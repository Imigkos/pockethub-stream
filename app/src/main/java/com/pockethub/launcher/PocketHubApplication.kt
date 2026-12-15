package com.pockethub.launcher

import android.app.Application
import com.pockethub.launcher.platform.DeviceTransfer

class PocketHubApplication : Application() {
    override fun onCreate() {
        // Before anything opens a preference file or database: put a copy received from another handheld in place.
        DeviceTransfer.applyPending(this)
        super.onCreate()
    }
}
