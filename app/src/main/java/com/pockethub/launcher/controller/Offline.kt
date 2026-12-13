package com.pockethub.launcher.controller

import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus

/** What PocketHub says while the handheld has no network at all. Nothing is sent until a network is back. */
object Offline {
    const val ACTION = "No network connection. Connect to Wi-Fi, then try again."
    const val PC_LIST = "No network connection. Your saved game list is shown until you're back online."
    const val CHECK = "No network connection. Connect to Wi-Fi, then run the check again."
    val STATUS = PcStatus(PcPower.UNKNOWN, detail = "No network · PocketHub checks your PC again as soon as you're back online")
}
