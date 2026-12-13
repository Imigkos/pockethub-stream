package com.pockethub.launcher.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import com.pockethub.launcher.platform.UiSound

/** Interface sounds as the screens ask for them. The app plays them through [NavigationAudio]. */
internal interface UiFeedback {
    /** The cursor landed on [target]. */
    fun focus(target: Any)
    fun cue(sound: UiSound)
}

internal val LocalUiFeedback = staticCompositionLocalOf<UiFeedback?> { null }

/** Plays a cue through the app's interface sounds, if they are on. */
@Composable
internal fun rememberUiSounds(): (UiSound) -> Unit {
    val feedback = LocalUiFeedback.current
    return remember(feedback) { { sound: UiSound -> feedback?.cue(sound) } }
}

/** Ticks when [focused] turns on. */
@Composable
internal fun FocusSound(focused: Boolean) {
    val feedback = LocalUiFeedback.current
    val identity = remember { Any() }
    LaunchedEffect(focused, feedback) { if (focused) feedback?.focus(identity) }
}

/** Android's key codes for the shoulder buttons, as HubApp forwards them on its controller events flow. */
internal object PadKey {
    const val L1 = 102
    const val R1 = 103
    const val L2 = 104
    const val R2 = 105
}
