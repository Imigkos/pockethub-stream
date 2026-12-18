@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.SystemClock
import android.view.Gravity
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.platform.BatteryDetail
import com.pockethub.launcher.platform.DeviceControls
import com.pockethub.launcher.platform.DeviceState
import com.pockethub.launcher.platform.NotificationFeed
import com.pockethub.launcher.platform.SystemControls
import com.pockethub.launcher.platform.SystemSnapshot
import com.pockethub.launcher.platform.WallpaperStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.withContext
import kotlin.math.abs

/**
 * The windows PocketHub controls draws over other apps: the quick panel and the lock screen. Each is an
 * accessibility overlay holding a Compose view in the current theme. The panel takes input focus, so the
 * app below pauses and gets a cancelled release for any button still held; its own buttons are mapped like
 * the launcher's (A selects, sticks and the hat move the cursor), and the service closes it with B.
 */
internal class SystemOverlays(private val context: Context, private val onTile: (SystemTile) -> Unit) {
    private val windows = context.getSystemService(WindowManager::class.java)
    private val controls = SystemControls(context)
    private val device = DeviceControls(context)
    private var panel: Overlay? = null
    private var lock: Overlay? = null
    private val look = mutableStateOf(HubSettings())

    var prefs: HubSettings
        get() = look.value
        set(value) { look.value = value }
    val panelOpen: Boolean get() = panel != null
    val locked: Boolean get() = lock != null

    fun showPanel() {
        if (panel != null || lock != null) return
        panel = Overlay(dim = false) { first -> PanelContent(first) }.also { it.attach() }
    }
    fun hidePanel() { panel?.detach(); panel = null }

    fun showLock() {
        if (lock != null) return
        lock = Overlay(dim = false) { LockContent() }.also { it.attach() }
    }
    fun unlock() { lock?.detach(); lock = null }

    fun release() { hidePanel(); unlock() }

    /** While the panel is open: B and Back close it, volume keys pass, and the rest go to the panel. */
    fun panelKey(event: KeyEvent): Boolean {
        val view = panel?.root ?: return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BACK -> { if (event.action == KeyEvent.ACTION_UP) hidePanel(); return true }
            KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> return false
            KeyEvent.KEYCODE_HOME -> { hidePanel(); return false }
        }
        // Normally the panel's window has focus and Android delivers the key to it; if another window kept
        // focus, hand the key to the panel directly so the cursor still moves.
        if (view.hasWindowFocus()) return false
        view.dispatchKeyEvent(event)
        return true
    }

    /** While locked: A (or Enter) unlocks, volume keys pass, everything else is held back from the app below. */
    fun lockKey(event: KeyEvent): Boolean = when (event.keyCode) {
        KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN, KeyEvent.KEYCODE_VOLUME_MUTE -> false
        KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> {
            if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) unlock(); true
        }
        else -> true
    }

    @Composable
    private fun Themed(content: @Composable () -> Unit) {
        val settings by look
        ConsoleTheme(settings.theme, settings.reducedMotion, settings.navigationSounds, settings.uiSoundVolume, content)
    }

    @Composable
    private fun PanelContent(first: FocusRequester) {
        var system by remember { mutableStateOf(SystemSnapshot()) }
        var levels by remember { mutableStateOf(DeviceState()) }
        val notes by NotificationFeed.items.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            while (true) {
                withContext(Dispatchers.IO) { system = controls.read(); levels = device.readLevels(levels) }
                delay(3_000)
            }
        }
        suspend fun change(block: () -> Unit) = withContext(Dispatchers.IO) { runCatching(block); levels = device.readLevels(levels) }
        val scope = rememberCoroutineScope()
        Themed {
            val inputMode = LocalInputModeManager.current
            LaunchedEffect(Unit) {
                // The window gets focus a frame or two after it is added; then the cursor starts on volume.
                repeat(20) { withFrameNanos { } }
                inputMode.requestInputMode(InputMode.Keyboard)
                runCatching { first.requestFocus() }
            }
            QuickPanel(SystemTileState(system, notes.count { !it.ongoing }), levels.volume * 100 / levels.maxVolume,
                if (levels.canChangeBrightness) levels.brightness else null, { ConsoleClock() }, { BatteryIndicator() },
                onVolume = { by -> scope.launch { change { device.volume(by) } } },
                onBrightness = { by -> scope.launch { change { device.brightness(by) } } },
                onTile = onTile, onClose = ::hidePanel, first = first)
        }
    }

    @Composable
    private fun LockContent() {
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var battery by remember { mutableStateOf(BatteryDetail()) }
        val notes by NotificationFeed.items.collectAsStateWithLifecycle()
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                battery = withContext(Dispatchers.IO) { runCatching { controls.battery() }.getOrDefault(BatteryDetail()) }
                delay(60_000 - now % 60_000 + 20)
            }
        }
        val time = remember(now) { android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(now)) }
        val date = remember(now) {
            val pattern = android.text.format.DateFormat.getBestDateTimePattern(java.util.Locale.getDefault(), "EEEEdMMMM")
            java.text.SimpleDateFormat(pattern, java.util.Locale.getDefault()).format(java.util.Date(now))
        }
        // The same picture Home shows: a game theme's downloaded picture, else the custom background for built-in themes.
        val theme = look.value.theme
        var art by remember { mutableStateOf<ImageBitmap?>(null) }
        LaunchedEffect(theme) {
            val store = WallpaperStore(context)
            art = runCatching { if (theme in StoreThemes) store.loadTheme(theme.name) else store.load() }.getOrNull()
        }
        Themed { LockScreen(time, date, battery, notes, ::icon, ::unlock, art) }
    }

    /** One overlay window with its own lifecycle, so Compose runs in it outside an activity. */
    private inner class Overlay(private val dim: Boolean, private val content: @Composable (FocusRequester) -> Unit) : LifecycleOwner, SavedStateRegistryOwner {
        private val registry = LifecycleRegistry(this)
        private val saved = SavedStateRegistryController.create(this)
        override val lifecycle: Lifecycle get() = registry
        override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
        val root = PadRoot(context)
        private var attached = false

        fun attach() {
            saved.performRestore(null)
            registry.currentState = Lifecycle.State.RESUMED
            val first = FocusRequester()
            val compose = ComposeView(context).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
                setContent { content(first) }
            }
            root.setViewTreeLifecycleOwner(this)
            root.setViewTreeSavedStateRegistryOwner(this)
            root.addView(compose, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
            val params = WindowManager.LayoutParams(WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                    (if (dim) WindowManager.LayoutParams.FLAG_DIM_BEHIND else 0),
                PixelFormat.TRANSLUCENT).apply {
                gravity = Gravity.TOP or Gravity.START
                if (Build.VERSION.SDK_INT >= 28) layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            runCatching { windows?.addView(root, params); attached = true }
        }

        fun detach() {
            registry.currentState = Lifecycle.State.DESTROYED
            if (attached) runCatching { windows?.removeViewImmediate(root) }
            attached = false
        }
    }

    /** Maps the handheld's buttons like the launcher does: A presses, the stick and hat move the cursor. */
    private class PadRoot(context: Context) : FrameLayout(context) {
        private var axisKey = 0
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BUTTON_A) {
                if (event.repeatCount > 0) return true
                return super.dispatchKeyEvent(KeyEvent(event.downTime, event.eventTime, event.action, KeyEvent.KEYCODE_DPAD_CENTER, 0,
                    event.metaState, event.deviceId, event.scanCode, event.flags, event.source))
            }
            return super.dispatchKeyEvent(event)
        }
        override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
            if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
            fun axis(primary: Int, hat: Int): Float = event.getAxisValue(hat).let { if (abs(it) > 0.55f) it else event.getAxisValue(primary) }
            val x = axis(MotionEvent.AXIS_X, MotionEvent.AXIS_HAT_X)
            val y = axis(MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_Y)
            val next = when {
                abs(x) < 0.55f && abs(y) < 0.55f -> 0
                abs(x) > abs(y) -> if (x > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
                else -> if (y > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
            }
            if (next != axisKey) {
                axisKey = next
                if (next != 0) {
                    val time = SystemClock.uptimeMillis()
                    super.dispatchKeyEvent(KeyEvent(time, time, KeyEvent.ACTION_DOWN, next, 0))
                    super.dispatchKeyEvent(KeyEvent(time, time, KeyEvent.ACTION_UP, next, 0))
                }
            }
            return true
        }
    }

    private val icons = HashMap<String, ImageBitmap?>()
    private fun icon(pkg: String): ImageBitmap? = icons.getOrPut(pkg) {
        runCatching { context.packageManager.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()
    }
}
