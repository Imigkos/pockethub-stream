package com.pockethub.launcher.controller

import com.pockethub.launcher.Toast
import java.net.ConnectException
import kotlin.test.*

class UserNoticesTest {
    @Test fun failuresAreWordedForAPersonAndWaitToBeDismissed() {
        val notices = UserNotices()
        notices.fail(ConnectException("Failed to connect to /100.96.25.125:8091"), "Couldn't wake your PC")
        assertEquals("Couldn't wake your PC: the server didn't answer. Check Wi-Fi or Tailscale, and that the server is running.", notices.message.value)
        notices.fail(IllegalStateException("Sign in to UpSnap in Settings first"), "Couldn't put your PC to sleep")
        assertEquals("Sign in to UpSnap in Settings first", notices.message.value)
        notices.dismissMessage()
        assertNull(notices.message.value)
    }

    @Test fun eachToastIsNewAndOnlyItsOwnTimerDismissesIt() {
        val notices = UserNotices()
        notices.inform("Settings saved")
        val first = notices.toast.value!!
        notices.inform("Settings saved")
        assertEquals(Toast("Settings saved", first.id + 1), notices.toast.value)
        notices.dismissToast(first.id) // the first toast's timer ends after the second one appeared
        assertNotNull(notices.toast.value)
        notices.dismissToast(first.id + 1)
        assertNull(notices.toast.value)
    }
}
