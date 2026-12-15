package com.pockethub.launcher

import com.limelight.StreamApplication
import com.pockethub.launcher.platform.DeviceTransfer

/** The stream client's application, with a received transfer put in place first. */
class PocketHubApplication : StreamApplication() {
    override fun onCreate() {
        // Before anything opens a preference file or database: put a copy received from another handheld in place.
        DeviceTransfer.applyPending(this)
        super.onCreate()
    }
}
