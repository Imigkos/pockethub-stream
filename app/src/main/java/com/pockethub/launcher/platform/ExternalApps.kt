package com.pockethub.launcher.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import com.pockethub.core.ArtEntry
import com.pockethub.launcher.data.readBytesBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ExternalApps(private val context: Context) {
    companion object {
        const val TAILSCALE_PACKAGE = "com.tailscale.ipn"
    }
    private val artFile get() = File(context.filesDir, "game/selected.art")
    fun importedGame(): ArtEntry? = runCatching { ArtEntry.parse(artFile.readText()) }.getOrNull()
    suspend fun importGame(uri: Uri): ArtEntry = withContext(Dispatchers.IO) {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytesBounded(ArtEntry.MAX_BYTES) }
            ?: error("Could not read the selected .art file")
        val entry = ArtEntry.parse(String(bytes, Charsets.UTF_8))
        val destination = artFile
        destination.parentFile?.mkdirs()
        val temporary = File(destination.parentFile, "import.tmp")
        temporary.writeBytes(bytes)
        check(temporary.renameTo(destination)) { "Could not save imported game" }
        entry
    }
    fun removeGame() { artFile.delete() }
    fun openPackage(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: error("${if (packageName == TAILSCALE_PACKAGE) "Tailscale" else "That app"} is not installed")
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    @Suppress("DEPRECATION")
    fun tailscale(connect: Boolean): String {
        val action = "com.tailscale.ipn.${if (connect) "CONNECT_VPN" else "DISCONNECT_VPN"}"
        val activityIntent = Intent(action).setPackage(TAILSCALE_PACKAGE).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val activity = context.packageManager.resolveActivity(activityIntent, 0)?.activityInfo
        if (activity != null && activity.exported) {
            context.startActivity(activityIntent)
            return "Tailscale ${if (connect) "connect" else "disconnect"} requested · confirm in Tailscale"
        }
        // Older supported versions export IPNReceiver instead of AutomationActivity.
        val broadcast = Intent(action).setComponent(ComponentName(TAILSCALE_PACKAGE, "com.tailscale.ipn.IPNReceiver"))
        val receiver = runCatching { context.packageManager.getReceiverInfo(broadcast.component!!, 0) }.getOrNull()
        if (receiver != null && receiver.exported) {
            context.sendBroadcast(broadcast)
            return "Tailscale request sent · this version gives no success callback; use Open Tailscale to check"
        }
        openPackage(TAILSCALE_PACKAGE)
        return "This Tailscale version has no supported automation entry; use its connection switch"
    }
    fun androidSettings() { context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun appInfo(component: String) {
        val name = ComponentName.unflattenFromString(component) ?: error("Invalid app entry")
        context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", name.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
    fun homeSettings() { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    fun openUrl(url: String) { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}
