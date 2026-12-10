package com.pockethub.launcher

import android.app.AlertDialog
import android.content.ClipData
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.core.content.FileProvider
import androidx.lifecycle.lifecycleScope
import com.pockethub.launcher.data.SettingsTransfer
import kotlinx.coroutines.launch
import java.io.File

/**
 * Answers "copy your settings" from PocketHub Stream. Only an allowed app may ask, it must ask
 * with startActivityForResult (so Android names the caller), and the person confirms every time.
 * The settings, tokens included, go back only in the result to that caller.
 */
class SettingsExportActivity : ComponentActivity() {
    private var dialog: AlertDialog? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val caller = callingActivity?.packageName
        if (intent?.action != SettingsTransfer.ACTION_EXPORT || caller == null || caller !in SettingsTransfer.ALLOWED_RECEIVERS) {
            setResult(RESULT_CANCELED); finish(); return
        }
        val callerName = runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(caller, 0)).toString() }.getOrDefault(caller)
        dialog = AlertDialog.Builder(this, android.R.style.Theme_Material_Dialog_Alert)
            .setTitle("Copy settings to $callerName?")
            .setMessage("$callerName will get a copy of your PocketHub setup: PC and server addresses, wake service, " +
                "saved tokens and sign-ins, theme and sounds, pinned and hidden apps, the Playnite launcher, the RomM server and the background image.\n\n" +
                "Nothing leaves this handheld. You'll need to pick your ROM folder again there.")
            .setPositiveButton("Copy") { _, _ -> export() }
            .setNegativeButton("Cancel") { _, _ -> cancel() }
            .setOnCancelListener { cancel() }
            // Controller: A presses the focused button, B cancels.
            .setOnKeyListener { shown, keyCode, event ->
                when (keyCode) {
                    KeyEvent.KEYCODE_BUTTON_A -> { if (event.action == KeyEvent.ACTION_UP) (shown as AlertDialog).currentFocus?.performClick(); true }
                    KeyEvent.KEYCODE_BUTTON_B -> { if (event.action == KeyEvent.ACTION_UP) shown.cancel(); true }
                    else -> false
                }
            }
            .show()
            .also { it.getButton(AlertDialog.BUTTON_POSITIVE)?.requestFocus() }
    }

    private fun cancel() { setResult(RESULT_CANCELED); finish() }

    private fun export() {
        lifecycleScope.launch {
            runCatching {
                val snapshot = SettingsTransfer.collect(this@SettingsExportActivity)
                Intent().putExtra(SettingsTransfer.EXTRA_SNAPSHOT, snapshot).apply {
                    val wallpaper = File(filesDir, "wallpaper/background")
                    if (wallpaper.isFile) {
                        clipData = ClipData.newRawUri("background", FileProvider.getUriForFile(this@SettingsExportActivity, "$packageName.files", wallpaper))
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                }
            }.onSuccess { setResult(RESULT_OK, it) }.onFailure { setResult(RESULT_CANCELED) }
            finish()
        }
    }

    override fun onDestroy() { dialog?.dismiss(); super.onDestroy() }
}
