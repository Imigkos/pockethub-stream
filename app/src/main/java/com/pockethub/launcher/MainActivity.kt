package com.pockethub.launcher

import android.annotation.SuppressLint
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.lifecycle.Lifecycle
import androidx.core.view.WindowCompat
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.pockethub.launcher.ui.HubApp
import com.pockethub.launcher.platform.ComboDetector
import com.pockethub.launcher.platform.ShelfTriggers
import com.pockethub.launcher.platform.SystemControlsService
import com.pockethub.launcher.platform.SystemPanel
import com.pockethub.launcher.platform.UiSound
import kotlin.math.abs

class MainActivity : ComponentActivity() {
    private val model: HubViewModel by viewModels()
    private val packageChanges = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) { model.refreshApps(invalidate = true) }
    }
    private val axisHandler = Handler(Looper.getMainLooper())
    private var axisKey = 0
    private val shelfTriggers = mutableMapOf<Int, ShelfTriggers>()
    // The quick panel combo inside PocketHub when PocketHub controls is off (with it on, the service handles it everywhere).
    private val combo = ComboDetector(emptySet())
    private val swallow = HashSet<Int>()
    private val comboHeld = Runnable {
        if (combo.held) { swallow += combo.keys; combo.reset(); model.sound(UiSound.SELECT); model.requestPanel(SystemPanel.QUICK) }
    }
    private val repeatAxis = object : Runnable {
        override fun run() {
            if (axisKey != 0 && hasWindowFocus()) {
                sendDirection(axisKey)
                axisHandler.postDelayed(this, 130)
            }
        }
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        com.pockethub.launcher.stream.StreamSkin.install(application)
        ContextCompat.registerReceiver(this, packageChanges, IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED); addAction(Intent.ACTION_PACKAGE_REMOVED); addAction(Intent.ACTION_PACKAGE_CHANGED); addDataScheme("package")
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            val state by lifecycle.currentStateFlow.collectAsState()
            val savedScreens = rememberSaveableStateHolder()
            // Release compositions and their image/graphics references while playing.
            // Saveable navigation and selection are restored when returning home.
            if (state.isAtLeast(Lifecycle.State.STARTED)) savedScreens.SaveableStateProvider("hub") { HubApp(model) }
        }
        openPanel(intent)
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); setIntent(intent); openPanel(intent) }
    /** PocketHub controls opens the switcher, notifications and other panels here. */
    private fun openPanel(intent: Intent?) {
        val request = intent ?: return
        val name = request.getStringExtra(EXTRA_PANEL) ?: return
        val panel = SystemPanel.entries.firstOrNull { it.name == name } ?: return
        request.removeExtra(EXTRA_PANEL)
        model.requestPanel(panel)
    }
    override fun onResume() { super.onResume(); com.pockethub.launcher.platform.PlayStats.get(this).returned(); model.onForeground() }
    override fun onDestroy() { unregisterReceiver(packageChanges); super.onDestroy() }
    override fun onPause() {
        model.onBackground(); stopAxis(); shelfTriggers.clear()
        axisHandler.removeCallbacks(comboHeld); combo.reset(); swallow.clear()
        super.onPause()
    }
    override fun onStop() {
        if (!isChangingConfigurations) { com.pockethub.launcher.platform.PlayStats.get(this).left(); model.wake.cancel(); model.releaseArtwork() }
        super.onStop()
    }
    // AndroidX core's compatibility superclass is library-restricted, including its
    // public override of Activity.dispatchKeyEvent. These two super calls preserve
    // Android's normal dispatch; no restricted helper or system input API is used.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) model.onInput()
        // A release Android cancelled (another window took focus while the button was held) is not a press.
        if (event.action == KeyEvent.ACTION_UP && event.isCanceled) { combo.up(event.keyCode); return true }
        if (quickCombo(event)) return true
        // The launch screen hides the menus, so nothing may be pressed in them; B still cancels the launch.
        if (event.keyCode in launchBlockedKeys && model.launchScreenUp) return true
        if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R2) {
            if (event.repeatCount == 0) {
                val direction = if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L2) -1 else 1
                val step = shelfTriggers.getOrPut(event.deviceId) { ShelfTriggers() }.button(direction, event.action == KeyEvent.ACTION_DOWN)
                if (step != 0) { model.sound(UiSound.PAGE); model.controllerShortcut(if (step < 0) KeyEvent.KEYCODE_BUTTON_L2 else KeyEvent.KEYCODE_BUTTON_R2) }
            }
            return true
        }
        if (event.keyCode in focusKeys) window.decorView.requestFocusFromTouch()
        when (event.keyCode) {
            // The only route for these shortcuts: screens collect them from HubViewModel.controllerEvents.
            in shortcutKeys -> {
                if (event.action == KeyEvent.ACTION_UP) {
                    model.sound(if (event.keyCode == KeyEvent.KEYCODE_BUTTON_L1 || event.keyCode == KeyEvent.KEYCODE_BUTTON_R1) UiSound.PAGE else UiSound.SELECT)
                    model.controllerShortcut(event.keyCode)
                }
                return true
            }
            KeyEvent.KEYCODE_BUTTON_A -> {
                if (event.repeatCount > 0) return true
                if (event.action == KeyEvent.ACTION_DOWN) model.sound(UiSound.SELECT)
                return super.dispatchKeyEvent(KeyEvent(event.downTime, event.eventTime, event.action,
                    KeyEvent.KEYCODE_DPAD_CENTER, 0, event.metaState, event.deviceId, event.scanCode, event.flags, event.source))
            }
            KeyEvent.KEYCODE_BUTTON_B -> {
                if (event.action == KeyEvent.ACTION_UP) {
                    if (ViewCompat.getRootWindowInsets(window.decorView)?.isVisible(WindowInsetsCompat.Type.ime()) == true)
                        WindowInsetsControllerCompat(window, window.decorView).hide(WindowInsetsCompat.Type.ime())
                    else {
                        // Only a back that goes somewhere is audible; Home's B does nothing and stays quiet.
                        if (onBackPressedDispatcher.hasEnabledCallbacks()) model.sound(UiSound.BACK)
                        onBackPressedDispatcher.onBackPressed()
                    }
                }
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }
    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean {
        if (!event.isFromSource(InputDevice.SOURCE_JOYSTICK) || event.action != MotionEvent.ACTION_MOVE) return super.dispatchGenericMotionEvent(event)
        if (model.launchScreenUp) { stopAxis(); return true }
        val step = shelfTriggers.getOrPut(event.deviceId) { ShelfTriggers() }.update(
            maxOf(event.getAxisValue(MotionEvent.AXIS_LTRIGGER), event.getAxisValue(MotionEvent.AXIS_BRAKE)),
            maxOf(event.getAxisValue(MotionEvent.AXIS_RTRIGGER), event.getAxisValue(MotionEvent.AXIS_GAS)))
        if (step != 0) { model.sound(UiSound.PAGE); model.controllerShortcut(if (step < 0) KeyEvent.KEYCODE_BUTTON_L2 else KeyEvent.KEYCODE_BUTTON_R2) }
        fun axis(primary: Int, hat: Int): Float {
            val h = event.getAxisValue(hat)
            return if (abs(h) > 0.55f) h else event.getAxisValue(primary)
        }
        val x = axis(MotionEvent.AXIS_X, MotionEvent.AXIS_HAT_X)
        val y = axis(MotionEvent.AXIS_Y, MotionEvent.AXIS_HAT_Y)
        val next = when {
            abs(x) < 0.55f && abs(y) < 0.55f -> 0
            abs(x) > abs(y) -> if (x > 0) KeyEvent.KEYCODE_DPAD_RIGHT else KeyEvent.KEYCODE_DPAD_LEFT
            else -> if (y > 0) KeyEvent.KEYCODE_DPAD_DOWN else KeyEvent.KEYCODE_DPAD_UP
        }
        if (next != axisKey) {
            stopAxis()
            axisKey = next
            if (next != 0) { sendDirection(next); axisHandler.postDelayed(repeatAxis, 350) }
        }
        return true
    }
    companion object {
        const val EXTRA_PANEL = "com.pockethub.launcher.PANEL"
        private val shortcutKeys = setOf(KeyEvent.KEYCODE_BUTTON_START, KeyEvent.KEYCODE_BUTTON_Y, KeyEvent.KEYCODE_BUTTON_L1, KeyEvent.KEYCODE_BUTTON_R1)
        private val launchBlockedKeys = shortcutKeys + setOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_X, KeyEvent.KEYCODE_BUTTON_L2,
            KeyEvent.KEYCODE_BUTTON_R2, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_MENU, KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER,
            KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT)
        private val focusKeys = shortcutKeys + setOf(KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_B, KeyEvent.KEYCODE_BUTTON_SELECT, KeyEvent.KEYCODE_MENU)
    }
    private fun sendDirection(key: Int) {
        // Generated stick navigation belongs only to this Activity's own view tree.
        model.onInput()
        window.decorView.requestFocusFromTouch()
        window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, key))
        window.decorView.dispatchKeyEvent(KeyEvent(KeyEvent.ACTION_UP, key))
    }
    private fun stopAxis() { axisKey = 0; axisHandler.removeCallbacks(repeatAxis) }
    /** Spots the held quick panel combo; true when the event belonged to a combo that already acted. */
    private fun quickCombo(event: KeyEvent): Boolean {
        val code = event.keyCode
        if (event.action == KeyEvent.ACTION_UP) {
            combo.up(code)
            if (!combo.held) axisHandler.removeCallbacks(comboHeld)
            return swallow.remove(code)
        }
        if (SystemControlsService.running) return false
        combo.keys = model.settings.value.systemCombo.keys
        if (event.repeatCount == 0 && combo.down(code)) { axisHandler.removeCallbacks(comboHeld); axisHandler.postDelayed(comboHeld, SystemControlsService.HOLD_MS) }
        return code in swallow
    }
}
