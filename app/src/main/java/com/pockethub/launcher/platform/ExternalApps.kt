package com.pockethub.launcher.platform

import android.content.ClipData
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.core.content.FileProvider
import com.pockethub.core.ArtEntry
import com.pockethub.launcher.data.readBytesBounded
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class ExternalApps(private val context: Context) {
    companion object {
        const val ARTEMIS_PACKAGE = "com.limelight.noir"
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
    /** Hands the imported .art to Artemis, or [target] (another app on the same host, such as one Playnite game). */
    fun launchGame(target: ArtEntry? = null): String {
        check(importedGame() != null) { "Import a real Apollo/Artemis .art export in Settings" }
        val file = if (target == null) artFile else File(context.filesDir, "game/launch.art").also { launch ->
            val temporary = File(launch.parentFile, "launch.tmp")
            temporary.writeText(target.toArt())
            check(temporary.renameTo(launch)) { "Could not prepare the game for Artemis" }
        }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        // Verified exported upstream activity: reads ACTION_VIEW's content URI directly, no invented extras.
        val intent = Intent(Intent.ACTION_VIEW).apply {
            component = ComponentName(ARTEMIS_PACKAGE, "com.limelight.ShortcutTrampoline")
            setDataAndType(uri, "application/octet-stream")
            clipData = ClipData.newRawUri("Artemis game", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val activity = context.packageManager.resolveActivity(intent, 0)?.activityInfo
        check(activity != null && activity.exported) { "Installed Artemis has no supported .art launcher. Use Open Artemis." }
        try { context.startActivity(intent) }
        catch (_: Exception) { error("Android could not open this .art file in Artemis. Use Open Artemis.") }
        return "Sent to Artemis · stream success must be checked there"
    }
    fun openPackage(packageName: String) {
        val intent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: error("${if (packageName == ARTEMIS_PACKAGE) "Artemis" else "Tailscale"} is not installed")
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
