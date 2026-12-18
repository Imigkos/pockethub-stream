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
internal class NavigationAudio(context: Context, set: SoundSet = SoundSet.STANDARD) : UiFeedback {
    private val policy = NavigationSoundPolicy()
    private val pool = runCatching { SoundPool.Builder().setMaxStreams(4).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build() }.getOrNull()
    private val ready = HashSet<Int>()
    private val streams = IntArray(4)
    private var next = 0
    var enabled = true
    /** The interface sound volume from Settings, 0.1 to 1. */
    var volume = 1f
    var active = false
        set(value) { if (field != value) { policy.reset(); if (!value) stopAll() }; field = value }
    private fun load(context: Context, res: Int) = runCatching { pool?.load(context, res, 1) ?: 0 }.getOrDefault(0)
    private val tick: Int
    private val cues: Map<UiSound, Int>
    init {
        pool?.setOnLoadCompleteListener { _, id, status -> if (status == 0) synchronized(ready) { ready += id } }
        val pack = soundPack(set)
        tick = load(context, pack[0])
        cues = mapOf(UiSound.SELECT to load(context, pack[1]), UiSound.BACK to load(context, pack[2]),
            UiSound.PAGE to load(context, pack[3]), UiSound.READY to load(context, pack[4]), UiSound.ERROR to load(context, pack[5]))
    }
    private fun play(id: Int, volume: Float, rate: Float = 1f) {
        if (released || id == 0 || synchronized(ready) { id !in ready }) return
        val v = (volume * this.volume).coerceIn(0f, 1f)
        val stream = pool?.play(id, v, v, 1, 0, rate) ?: 0
        if (stream != 0) { streams[next] = stream; next = (next + 1) % streams.size }
    }
    private fun stopAll() { if (released) return; streams.forEach { if (it != 0) pool?.stop(it) }; streams.fill(0) }
    override fun focus(target: Any) {
        // A slight pitch drift keeps long scrolls from sounding like a metronome.
        if (policy.focus(target, SystemClock.elapsedRealtime(), enabled, active)) play(tick, 0.32f, 0.97f + Random.nextFloat() * 0.06f)
    }
    override fun cue(sound: UiSound) {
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

/** A theme's sounds in order: focus tick, select, back, page, ready, error. */
private fun soundPack(set: SoundSet): IntArray = when (set) {
    SoundSet.STANDARD -> intArrayOf(R.raw.navigation_tick, R.raw.ui_select, R.raw.ui_back, R.raw.ui_page, R.raw.ui_ready, R.raw.ui_error)
    SoundSet.STEEL -> intArrayOf(R.raw.wolf_tick, R.raw.wolf_select, R.raw.wolf_back, R.raw.wolf_page, R.raw.wolf_ready, R.raw.wolf_error)
    SoundSet.SEASIDE -> intArrayOf(R.raw.seaside_tick, R.raw.seaside_select, R.raw.seaside_back, R.raw.seaside_page, R.raw.seaside_ready, R.raw.seaside_error)
    SoundSet.NIGHT_CITY -> intArrayOf(R.raw.nightcity_tick, R.raw.nightcity_select, R.raw.nightcity_back, R.raw.nightcity_page,
        R.raw.nightcity_ready, R.raw.nightcity_error)
    SoundSet.RING -> intArrayOf(R.raw.ring_tick, R.raw.ring_select, R.raw.ring_back, R.raw.ring_page, R.raw.ring_ready, R.raw.ring_error)
    SoundSet.HALLOWNEST -> intArrayOf(R.raw.hallow_tick, R.raw.hallow_select, R.raw.hallow_back, R.raw.hallow_page, R.raw.hallow_ready, R.raw.hallow_error)
}

@Composable
internal fun NavigationSounds(enabled: Boolean, set: SoundSet = SoundSet.STANDARD, volume: Float = 1f, content: @Composable () -> Unit) {
    val context = LocalContext.current.applicationContext
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    // A new theme's sounds load into a fresh pool; the old one is released by the effect below.
    val audio = remember(context, set) { NavigationAudio(context, set) }
    SideEffect { audio.enabled = enabled; audio.volume = volume; audio.active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
    DisposableEffect(audio, lifecycle) {
        val observer = LifecycleEventObserver { _, _ -> audio.active = lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED) }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); audio.release() }
    }
    CompositionLocalProvider(LocalUiFeedback provides audio, content = content)
}
