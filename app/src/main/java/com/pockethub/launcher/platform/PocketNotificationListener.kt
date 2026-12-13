package com.pockethub.launcher.platform

import android.app.ActivityOptions
import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Reads notifications for PocketHub's own panel, app badges and lock screen once Notification access is
 * allowed, so Android's shade never has to be pulled down. Nothing is stored: the list lives in memory
 * while Android keeps the listener connected.
 */
class PocketNotificationListener : NotificationListenerService() {
    override fun onListenerConnected() { NotificationFeed.attach(this); publish() }
    override fun onListenerDisconnected() { NotificationFeed.detach(this) }
    override fun onNotificationPosted(sbn: StatusBarNotification?) = publish()
    override fun onNotificationRemoved(sbn: StatusBarNotification?) = publish()
    override fun onDestroy() { NotificationFeed.detach(this); super.onDestroy() }

    private val labels = HashMap<String, String>()
    private fun label(pkg: String): String = labels.getOrPut(pkg) {
        runCatching { packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString() }.getOrDefault(pkg)
    }

    private fun publish() {
        val active = runCatching { activeNotifications }.getOrNull().orEmpty().filter { it.packageName != packageName }
        // A group's summary repeats its children; show it only when it stands alone.
        val groupsWithChildren = active.filter { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) == 0 }.mapNotNull { it.groupKey }.toSet()
        val shown = active.filterNot { (it.notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0 && it.groupKey in groupsWithChildren }
        val items = shown.mapNotNull { sbn ->
            val extras = sbn.notification.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
            val text = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty().trim()
            if (title.isEmpty() && text.isEmpty()) return@mapNotNull null
            PocketNotification(sbn.key, sbn.packageName, label(sbn.packageName), title.ifEmpty { label(sbn.packageName) }, text,
                sbn.postTime, sbn.isClearable, sbn.isOngoing)
        }
        NotificationFeed.publish(items, shown.associate { it.key to Action(it.notification.contentIntent, (it.notification.flags and Notification.FLAG_AUTO_CANCEL) != 0) })
    }

    internal class Action(val intent: PendingIntent?, val autoCancel: Boolean)
}

/** The live notification list, shared by the launcher and PocketHub controls. */
object NotificationFeed {
    private val mutableItems = MutableStateFlow<List<PocketNotification>>(emptyList())
    val items: StateFlow<List<PocketNotification>> = mutableItems.asStateFlow()
    private val mutableConnected = MutableStateFlow(false)
    val connected: StateFlow<Boolean> = mutableConnected.asStateFlow()
    @Volatile private var listener: PocketNotificationListener? = null
    @Volatile private var actions: Map<String, PocketNotificationListener.Action> = emptyMap()

    internal fun attach(service: PocketNotificationListener) { listener = service; mutableConnected.value = true }
    internal fun detach(service: PocketNotificationListener) {
        if (listener !== service) return
        listener = null; actions = emptyMap(); mutableItems.value = emptyList(); mutableConnected.value = false
    }
    internal fun publish(items: List<PocketNotification>, byKey: Map<String, PocketNotificationListener.Action>) {
        actions = byKey; mutableItems.value = items
    }

    /** Opens what the notification points at. False when it has nothing to open. */
    fun open(context: Context, key: String): Boolean {
        val action = actions[key] ?: return false
        val intent = action.intent ?: return false
        // PocketHub is on screen when you open one, so it lends the app its right to start an activity (Android 14).
        val options = if (Build.VERSION.SDK_INT >= 34) ActivityOptions.makeBasic().apply {
            @Suppress("DEPRECATION")
            setPendingIntentBackgroundActivityStartMode(ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }.toBundle() else null
        runCatching { intent.send(context, 0, null, null, null, null, options) }.getOrElse { return false }
        if (action.autoCancel) dismiss(key)
        return true
    }

    fun dismiss(key: String) { runCatching { listener?.cancelNotification(key) } }
    fun clearAll() { runCatching { listener?.cancelAllNotifications() } }
}
