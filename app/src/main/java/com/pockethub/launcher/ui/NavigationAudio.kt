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
import com.pockethub.launcher.platform.UiSound
import kotlin.random.Random

/**
 * One small SoundPool for every interface sound: the focus tick plus press cues (select, back, page),
 * the wake-ready chime and the error tone. Sounds load once and only play while the app is resumed.
 */
internal class NavigationAudio(context: Context) {
    private val policy = NavigationSoundPolicy()
    private val pool = runCatching { SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build() }.getOrNull()
    private val ready = HashSet<Int>()
    private val streams = IntArray(4)
    private var next = 0
    var enabled = true
    var active = false
        set(value) { if (field != value) { policy.reset(); if (!value) stopAll() }; field = value }
    private fun load(context: Context, res: Int) = runCatching { pool?.load(context, res, 1) ?: 0 }.getOrDefault(0)
    private val tick: Int
    private val cues: Map<UiSound, Int>
    init {
        pool?.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(ready) { ready += id } }
        tick = load(context, R.raw.navigation_tick)
        cues = mapOf(UiSound.SELECT to load(context, R.raw.ui_select), UiSound.BACK to load(context, R.raw.ui_back),
            UiSound.PAGE to load(context, R.raw.ui_page), UiSound.READY to load(context, R.raw.ui_ready), UiSound.ERROR to load(context, R.raw.ui_error))
    }
    private fun play(id: Int, volume: Float, rate: Float = 1f) {
        if (released || id == 0 || synchronized(ready) { id !in ready }) return
        val stream = pool?.play(id, volume, volume, 1, 0, rate) ?: 0
        if (stream != 0) { streams[next] = stream; next = (next + 1) % streams.size }
    }
    private fun stopAll() { if (released) return; streams.forEach { if (it != 0) pool?.stop(it) }; streams.fill(0) }
    fun focus(target: Any) {
        // A slight pitch drift keeps long scrolls from sounding like a metronome.
        if (policy.focus(target, SystemClock.elapsedRealtime(), enabled, active)) play(tick, 0.32f, 0.97f + Random.nextFloat() * 0.06f)
    }
    fun cue(sound: UiSound) {
        // The ready chime and error tone are not press cues, so they never quiet the next focus tick.
        val press = sound == UiSound.SELECT || sound == UiSound.BACK || sound == UiSound.PAGE
        if (press && !policy.cue(SystemClock.elapsedRealtime(), enabled, active)) return
        if (!press && (!enabled || !active)) return
        play(cues[sound] ?: 0, when (sound) { UiSound.READY -> 0.5f; UiSound.ERROR -> 0.4f; UiSound.PAGE -> 0.3f; else -> 0.34f })
    }
    @Volatile private var released = false
    /**
     * SoundPool.release waits for the pool's loader threads to stop, which can take seconds (or hang) when a
     * sound is still loading. Doing that on the main thread froze the app while it went to the background,
     * so release on a short background thread instead.
     */
    fun release() {
        active = false
        if (released) return
        released = true
        val p = pool ?: return
        Thread({ runCatching { p.release() } }, "NavigationAudio-release").apply { isDaemon = true }.start()
    }
}

private val LocalNavigationAudio = staticCompositionLocalOf<NavigationAudio?> { null }

/** Plays a cue through the app's interface sounds, if they are on. */
@Composable
internal fun rememberUiSounds(): (UiSound) -> Unit {
    val audio = LocalNavigationAudio.current
    return remember(audio) { { sound: UiSound -> audio?.cue(sound) } }
}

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
