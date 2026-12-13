package com.pockethub.launcher.controller

import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PlayLocation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * The play location (home or remote) the PC was last found on. The status check, Wake & Play and Wake PC set it;
 * everything that talks to the PC afterwards uses the same route. Null until a check has picked one.
 */
class ActiveRoute {
    private val mutable = MutableStateFlow<PlayLocation?>(null)
    val location: StateFlow<PlayLocation?> = mutable.asStateFlow()

    fun set(value: PlayLocation?) { mutable.value = value }

    /** The settings for the route in use: the one last found, else the saved play location. */
    fun profile(config: HubSettings): HubSettings = config.activeProfile(mutable.value ?: config.location)
}
