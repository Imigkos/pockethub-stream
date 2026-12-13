package com.pockethub.launcher.platform

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import com.pockethub.launcher.MainActivity
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.SettingsRepository
import com.pockethub.launcher.ui.SystemOverlays
import com.pockethub.launcher.ui.SystemTile
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * "PocketHub controls", switched on once in Android's accessibility settings. It lets PocketHub act as
 * the handheld's system UI outside its own screen: the held button combo opens the quick panel over any
 * app, the recent apps key opens PocketHub's switcher, Sleep turns the screen off, and PocketHub's lock
 * screen appears when the screen goes off. It reads key presses only to spot the combo and while its own
 * panels are open; it reads no window content and stores nothing.
 */
class SystemControlsService : AccessibilityService() {
    private val scope = MainScope()
    private val handler = Handler(Looper.getMainLooper())
    private val combo = ComboDetector(emptySet())
    /** Combo keys whose release must not reach the app below, once the combo acted on their press. */
    private val swallow = HashSet<Int>()
    private var prefs = HubSettings()
    private lateinit var overlays: SystemOverlays

    private val trigger = Runnable {
        if (!combo.held) return@Runnable
        swallow += combo.keys
        combo.reset()
        if (overlays.panelOpen) overlays.hidePanel() else overlays.showPanel()
    }

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                handler.removeCallbacks(trigger); combo.reset(); swallow.clear()
                overlays.hidePanel()
                if (prefs.lockScreen) overlays.showLock()
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        overlays = SystemOverlays(this, ::onTile)
        instance = this
        ContextCompat.registerReceiver(this, screen, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        scope.launch {
            SettingsRepository(applicationContext).settings.collect { settings ->
                prefs = settings
                combo.keys = settings.systemCombo.keys
                overlays.prefs = settings
            }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) = Unit
    override fun onInterrupt() = Unit

    override fun onDestroy() {
        if (instance === this) instance = null
        handler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(screen) }
        if (::overlays.isInitialized) overlays.release()
        scope.cancel()
        super.onDestroy()
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {
        if (!::overlays.isInitialized) return false
        val code = event.keyCode
        val down = event.action == KeyEvent.ACTION_DOWN
        // The lock screen takes every button but volume, so nothing reaches the game behind it.
        if (overlays.locked) return overlays.lockKey(event)
        if (!down && swallow.remove(code)) { combo.up(code); return true }
        if (down) {
            if (event.repeatCount == 0 && combo.down(code)) { handler.removeCallbacks(trigger); handler.postDelayed(trigger, HOLD_MS) }
        } else {
            combo.up(code)
            if (!combo.held) handler.removeCallbacks(trigger)
        }
        if (overlays.panelOpen) return overlays.panelKey(event)
        if (code == KeyEvent.KEYCODE_APP_SWITCH && prefs.replaceRecents) {
            if (!down && !event.isCanceled) openLauncher(SystemPanel.RECENTS)
            return true
        }
        return false
    }

    private fun onTile(tile: SystemTile) {
        overlays.hidePanel()
        when (tile) {
            SystemTile.WIFI -> runCatching { SystemControls(this).wifiPanel() }
            SystemTile.BLUETOOTH -> openLauncher(SystemPanel.BLUETOOTH)
            SystemTile.NOTIFICATIONS -> openLauncher(SystemPanel.NOTIFICATIONS)
            SystemTile.RECENTS -> openLauncher(SystemPanel.RECENTS)
            SystemTile.BATTERY -> openLauncher(SystemPanel.BATTERY)
            SystemTile.SLEEP -> lockNow()
            // Wait for the panel to leave the screen so it isn't in the capture.
            SystemTile.SCREENSHOT -> handler.postDelayed({ capture() }, 350)
            SystemTile.HOME -> openLauncher(null)
        }
    }

    private fun openLauncher(panel: SystemPanel?) {
        overlays.hidePanel()
        val intent = Intent(this, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
        panel?.let { intent.putExtra(MainActivity.EXTRA_PANEL, it.name) }
        runCatching { startActivity(intent) }
    }

    private fun lockNow(): Boolean = Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
    private fun capture(): Boolean = Build.VERSION.SDK_INT >= 28 && performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT)

    companion object {
        /** How long the combo must be held, so a quick press of the same buttons in a game does nothing. */
        const val HOLD_MS = 500L
        @Volatile private var instance: SystemControlsService? = null
        val running: Boolean get() = instance != null
        /** Turns the screen off and locks. False when PocketHub controls is off or Android is older than 9. */
        fun sleep(): Boolean = instance?.lockNow() == true
        fun screenshot(): Boolean = instance?.capture() == true
    }
}
