package com.pockethub.launcher

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Process
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.ActivityResult
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import com.pockethub.launcher.data.SettingsTransfer
import com.pockethub.launcher.data.readBytesBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

/**
 * PocketHub Stream side of the settings transfer: asks the installed PocketHub for its settings
 * (PocketHub shows the confirmation), applies them, and restarts so every screen reloads.
 * Offered once by itself on first start; Settings › Advanced › Demo & troubleshooting can repeat it.
 */
class SettingsImport(private val activity: ComponentActivity) {
    private val state = activity.getSharedPreferences("settings-transfer", Context.MODE_PRIVATE)
    private val launcher: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult(), ::onResult)

    val sourceInstalled: Boolean get() = runCatching {
        activity.packageManager.getPackageInfo(SettingsTransfer.SOURCE_PACKAGE, 0); true
    }.getOrDefault(false)

    /** On the very first start of PocketHub Stream, offers to copy everything from PocketHub. */
    fun offerOnFirstStart() {
        if (state.getBoolean("offered", false)) return
        state.edit().putBoolean("offered", true).apply()
        if (sourceInstalled) request()
    }

    fun request() {
        if (!sourceInstalled) { toast("PocketHub isn't installed on this handheld"); return }
        val intent = Intent(SettingsTransfer.ACTION_EXPORT).setComponent(
            ComponentName(SettingsTransfer.SOURCE_PACKAGE, "com.pockethub.launcher.SettingsExportActivity"))
        runCatching { launcher.launch(intent) }.onFailure { toast("Update PocketHub first: this version can't share its settings") }
    }

    private fun onResult(result: ActivityResult) {
        val snapshot = result.data?.getStringExtra(SettingsTransfer.EXTRA_SNAPSHOT)
        if (result.resultCode != Activity.RESULT_OK || snapshot == null) return
        val wallpaper = result.data?.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
        activity.lifecycleScope.launch {
            runCatching {
                val summary = SettingsTransfer.apply(activity, snapshot)
                if (wallpaper != null) withContext(Dispatchers.IO) {
                    val bytes = activity.contentResolver.openInputStream(wallpaper)?.use { it.readBytesBounded(8 * 1024 * 1024) }
                    if (bytes != null) {
                        val file = File(activity.filesDir, "wallpaper/background").apply { parentFile?.mkdirs() }
                        val temporary = File(file.parentFile, "transfer.tmp").apply { writeBytes(bytes) }
                        check(temporary.renameTo(file)) { "Could not save the background image" }
                    }
                }
                summary
            }.onSuccess { summary ->
                toast("Copied ${summary.preferences} settings and ${summary.secrets} saved sign-ins from PocketHub" +
                    (if (summary.launcher) ", with the Playnite launcher" else "") + ". Restarting…")
                restart()
            }.onFailure { toast("Couldn't copy settings: ${it.message}") }
        }
    }

    /** Settings are read once at start-up in several places, so start fresh rather than patching each one. */
    private fun restart() {
        val intent = activity.packageManager.getLaunchIntentForPackage(activity.packageName)
            ?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) ?: return
        activity.window.decorView.postDelayed({
            activity.startActivity(intent)
            Process.killProcess(Process.myPid())
        }, 1_500)
    }

    private fun toast(text: String) = Toast.makeText(activity, text, Toast.LENGTH_LONG).show()
}
