package com.pockethub.launcher.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.pockethub.launcher.R
import com.pockethub.launcher.platform.NavigationSoundPolicy

internal class NavigationAudio(context: Context) {
    private val policy = NavigationSoundPolicy()
    private val pool = runCatching { SoundPool.Builder().setMaxStreams(2).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build() }.getOrNull()
    @Volatile private var loaded = false
    private var sound = 0
    private var stream = 0
    var enabled = true
    var active = false
        set(value) { if (field != value) { policy.reset(); if (!value) pool?.stop(stream) }; field = value }
    init {
        pool?.setOnLoadCompleteListener { _, _, status -> loaded = status == 0 }
        sound = runCatching { pool?.load(context, R.raw.navigation_tick, 1) ?: 0 }.getOrDefault(0)
    }
    fun focus(target: Any) {
        if (policy.focus(target, SystemClock.elapsedRealtime(), enabled, active) && loaded)
            stream = pool?.play(sound, 0.35f, 0.35f, 1, 0, 1f) ?: 0
    }
    fun release() { active = false; pool?.release() }
}

private val LocalNavigationAudio = staticCompositionLocalOf<NavigationAudio?> { null }

@Composable
internal fun NavigationSounds(enabled: Boolean, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val audio = remember(context) { NavigationAudio(context) }
    SideEffect { audio.enabled = enabled; audio.active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
    DisposableEffect(audio, lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> audio.active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); audio.release() }
    }
    CompositionLocalProvider(LocalNavigationAudio provides audio, content = content)
}

@Composable
internal fun FocusSound(focused: Boolean) {
    val audio = LocalNavigationAudio.current
    val identity = remember { Any() }
    LaunchedEffect(focused, audio) { if (focused) audio?.focus(identity) }
}
