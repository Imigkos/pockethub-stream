package com.pockethub.launcher.stream

import android.app.Activity
import android.app.Application
import android.os.Build
import android.os.Bundle
import android.view.ViewGroup
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.platform.ComposeView
import com.limelight.Game
import com.pockethub.launcher.LaunchCard
import com.pockethub.launcher.R
import com.pockethub.launcher.data.ConsoleTheme
import com.pockethub.launcher.platform.ArtworkMemory
import com.pockethub.launcher.platform.UiSound
import com.pockethub.launcher.ui.ConsoleTheme as ConsoleThemeScope
import com.pockethub.launcher.ui.Curtain
import com.pockethub.launcher.ui.CurtainHint
import com.pockethub.launcher.ui.NavigationAudio
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Dresses the stream screen (the stream client's Game activity) as part of PocketHub:
 * its dialogs and in-stream menu in the current theme, PocketHub's launch curtain while it connects
 * (instead of the client's progress dialog), PocketHub's ready sound, and a fade back to PocketHub.
 */
object StreamSkin : Application.ActivityLifecycleCallbacks {
    /** The game being started, set by PocketHub just before it opens the stream screen. */
    data class Session(val card: LaunchCard, val theme: ConsoleTheme, val reducedMotion: Boolean, val sounds: Boolean, val artwork: ArtworkMemory, val soundVolume: Int = 100,
        /** The card's artwork, already decoded: the curtain here takes over from the one on Home without a blink. */
        val art: ImageBitmap? = null,
        /** Returns when the game is on the PC's screen or that can't be told; null when there is nothing to wait for. */
        val onScreen: (suspend () -> Unit)? = null)

    @Volatile var session: Session? = null
    private var installed = false

    fun install(application: Application) {
        if (installed) return
        installed = true
        application.registerActivityLifecycleCallbacks(this)
    }

    // Before Game's own onCreate, so every dialog it builds already has the theme.
    override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is Game) activity.setTheme(themeStyle(session?.theme ?: ConsoleTheme.MIDNIGHT))
    }
    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        // Android 9 and older have no pre-create callback; this is still before any dialog is shown.
        if (activity is Game && Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) activity.setTheme(themeStyle(session?.theme ?: ConsoleTheme.MIDNIGHT))
    }
    override fun onActivityStarted(activity: Activity) {
        if (activity !is Game) return
        val current = session ?: return
        if (activity.window.decorView.findViewWithTag<ComposeView>(CURTAIN_TAG) != null || activity.connected) return
        val view = ComposeView(activity).apply { tag = CURTAIN_TAG; isFocusable = false; isFocusableInTouchMode = false }
        view.setContent { ConnectingCurtain(activity, current) { (view.parent as? ViewGroup)?.removeView(view) } }
        activity.addContentView(view, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
    }
    override fun onActivityPaused(activity: Activity) {
        // Ending the stream fades back to PocketHub, as starting it faded in.
        if (activity is Game && activity.isFinishing && session?.reducedMotion == false) {
            @Suppress("DEPRECATION") activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        }
    }
    override fun onActivityResumed(activity: Activity) {}
    override fun onActivityStopped(activity: Activity) {}
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
    override fun onActivityDestroyed(activity: Activity) {}

    private const val CURTAIN_TAG = "pockethub-stream-curtain"

    fun themeStyle(theme: ConsoleTheme): Int = when (theme) {
        ConsoleTheme.MIDNIGHT -> R.style.PocketHubStream_MIDNIGHT
        ConsoleTheme.GLACIER -> R.style.PocketHubStream_GLACIER
        ConsoleTheme.EMBER -> R.style.PocketHubStream_EMBER
        ConsoleTheme.AMOLED -> R.style.PocketHubStream_AMOLED
        ConsoleTheme.NEON -> R.style.PocketHubStream_NEON
        ConsoleTheme.PHOSPHOR -> R.style.PocketHubStream_PHOSPHOR
        ConsoleTheme.DOT_MATRIX -> R.style.PocketHubStream_DOT_MATRIX
        ConsoleTheme.PAPER -> R.style.PocketHubStream_PAPER
        ConsoleTheme.SAKURA -> R.style.PocketHubStream_SAKURA
        ConsoleTheme.MOSS -> R.style.PocketHubStream_MOSS
        ConsoleTheme.ABYSS -> R.style.PocketHubStream_ABYSS
        ConsoleTheme.SUNSET -> R.style.PocketHubStream_SUNSET
        ConsoleTheme.CRIMSON -> R.style.PocketHubStream_CRIMSON
        ConsoleTheme.GRAPE -> R.style.PocketHubStream_GRAPE
        ConsoleTheme.MOCHA -> R.style.PocketHubStream_MOCHA
        ConsoleTheme.VOLT -> R.style.PocketHubStream_VOLT
        ConsoleTheme.PRISM -> R.style.PocketHubStream_PRISM
        ConsoleTheme.BLUEPRINT -> R.style.PocketHubStream_BLUEPRINT
        ConsoleTheme.CARTRIDGE -> R.style.PocketHubStream_CARTRIDGE
        ConsoleTheme.AURORA -> R.style.PocketHubStream_AURORA
        ConsoleTheme.WOLF_SCHOOL -> R.style.PocketHubStream_WOLF_SCHOOL
        ConsoleTheme.SEASIDE_TOWN -> R.style.PocketHubStream_SEASIDE_TOWN
        ConsoleTheme.NIGHT_CITY -> R.style.PocketHubStream_NIGHT_CITY
        ConsoleTheme.ONE_RING -> R.style.PocketHubStream_ONE_RING
        ConsoleTheme.HALLOWNEST -> R.style.PocketHubStream_HALLOWNEST
    }
}

/** PocketHub's launch curtain over the stream until the game itself is in the picture, then a fade to it. */
@androidx.compose.runtime.Composable
private fun ConnectingCurtain(game: Game, session: StreamSkin.Session, remove: () -> Unit) {
    var visible by remember { mutableStateOf(true) }
    var line by remember { mutableStateOf("Connecting to your PC…") }
    // A lifts the curtain early, offered once the wait has become noticeable.
    var skipped by remember { mutableStateOf(false) }
    var offerSkip by remember { mutableStateOf(false) }
    LaunchedEffect(game) {
        // Loaded now so the ready chime can play the moment the stream connects.
        val audio = if (session.sounds) NavigationAudio(game, com.pockethub.launcher.ui.look(session.theme).sounds).apply { active = true; volume = session.soundVolume / 100f } else null
        try {
            game.curtainSkip = Runnable { skipped = true }
            var onScreen = session.onScreen == null
            val watch = session.onScreen?.let { wait -> launch { wait(); onScreen = true } }
            var connectedFor = 0L
            while (!game.isFinishing) {
                // No picture long after connecting: stop covering it, so what is wrong can be seen.
                val picture = game.hasPicture() || connectedFor >= NO_PICTURE_MS
                if (game.connected && ((picture && onScreen) || skipped || connectedFor >= MAX_COVER_MS)) break
                line = if (game.connected) "Loading ${session.card.title}…" else "Connecting to your PC…"
                offerSkip = connectedFor >= OFFER_SKIP_MS
                if (game.connected) connectedFor += POLL_MS
                delay(POLL_MS)
            }
            watch?.cancel()
            game.curtainSkip = null
            if (game.connected) audio?.cue(UiSound.READY)
            visible = false
            // Long enough for the fade and the chime, then the curtain leaves the view tree.
            delay(1_200)
        } finally { game.curtainSkip = null; audio?.release() }
        remove()
    }
    ConsoleThemeScope(session.theme, session.reducedMotion, navigationSounds = false) {
        AnimatedVisibility(visible, Modifier.fillMaxSize(), enter = EnterTransition.None,
            exit = if (session.reducedMotion) androidx.compose.animation.ExitTransition.None else fadeOut(tween(600))) {
            Curtain(session.card, demo = false, artwork = session.artwork::load, line = line, ready = session.art,
                hint = if (offerSkip) CurtainHint("A", "Show the PC now") { skipped = true } else null)
        }
    }
}

private const val POLL_MS = 100L
private const val NO_PICTURE_MS = 5_000L
private const val OFFER_SKIP_MS = 8_000L
/** Whatever PocketHub PC says, the stream is never covered for longer than this. */
private const val MAX_COVER_MS = 75_000L
