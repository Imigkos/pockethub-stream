package com.pockethub.launcher.platform

/*
 * What PocketHub's own system pages show about this handheld: Wi-Fi, Bluetooth, battery, the screen,
 * the one-time Android permissions, notifications and recent apps. Plain data and pure logic only, so
 * the pages that draw it stay renderable on desktop and the rules have unit tests.
 */

data class SystemSnapshot(
    val wifi: WifiStatus = WifiStatus(),
    val bluetooth: BluetoothStatus = BluetoothStatus(),
    val battery: BatteryDetail = BatteryDetail(),
    /** Android's screen-off timeout in milliseconds. */
    val screenTimeoutMs: Int = 60_000,
    val autoBrightness: Boolean = false,
    val airplane: Boolean = false,
    val permissions: SystemPermissions = SystemPermissions(),
)

data class WifiStatus(val enabled: Boolean = false, val connected: Boolean = false, val bars: Int? = null) {
    val label: String get() = when {
        !enabled -> "Off"
        !connected -> "On · not connected"
        bars != null -> "Connected · ${"▮".repeat(bars.coerceIn(0, 4))}${"▯".repeat(4 - bars.coerceIn(0, 4))}"
        else -> "Connected"
    }
}

enum class PairedKind { CONTROLLER, AUDIO, OTHER }

data class PairedDevice(val name: String, val address: String, val kind: PairedKind, val connected: Boolean)

data class BluetoothStatus(val available: Boolean = false, val enabled: Boolean = false, val paired: List<PairedDevice> = emptyList(),
    /** False until Android's "Nearby devices" permission is granted (Android 12 and later). */
    val canList: Boolean = false) {
    val label: String get() = when {
        !available -> "Unavailable"
        !enabled -> "Off"
        else -> paired.count { it.connected }.let { if (it > 0) "On · $it connected" else "On" }
    }
}

data class BatteryDetail(val percent: Int? = null, val charging: Boolean = false, val source: String? = null, val temperatureC: Float? = null,
    val health: String? = null, val voltageMv: Int? = null) {
    val label: String get() = (percent?.let { "$it%" } ?: "Unknown") + if (charging) " · charging" else ""
}

/** The one-time Android grants behind PocketHub's system features. [secureLock] is true when Android has a PIN, pattern or password set. */
data class SystemPermissions(val writeSettings: Boolean = false, val notifications: Boolean = false, val usage: Boolean = false,
    val controls: Boolean = false, val bluetooth: Boolean = true, val secureLock: Boolean = false)

/** A notification as PocketHub's panel shows it. */
data class PocketNotification(val key: String, val packageName: String, val app: String, val title: String, val text: String,
    val postedAt: Long, val clearable: Boolean, val ongoing: Boolean)

/** One app in the recent apps switcher; [lastUsed] is null when only PocketHub's own launch history knows it. */
data class RecentApp(val component: String, val lastUsed: Long?)

object ScreenTimeout {
    val CHOICES = listOf(15_000, 30_000, 60_000, 120_000, 300_000, 600_000, 1_800_000)

    /** Moves one choice from the one closest to [current]; a timeout set elsewhere snaps onto the list. */
    fun step(current: Int, by: Int): Int {
        val nearest = CHOICES.indices.minBy { kotlin.math.abs(CHOICES[it].toLong() - current) }
        return CHOICES[(nearest + by.coerceIn(-1, 1)).coerceIn(0, CHOICES.lastIndex)]
    }

    fun label(ms: Int): String = when {
        ms >= 3_600_000 -> "${ms / 3_600_000} h"
        ms >= 60_000 -> "${ms / 60_000} min"
        else -> "${(ms / 1_000).coerceAtLeast(1)} s"
    }
}

/** "Just now", "5 min ago", "2 h ago", "Yesterday", "3 days ago". */
fun relativeTime(then: Long, now: Long): String {
    val minutes = ((now - then).coerceAtLeast(0) / 60_000).toInt()
    return when {
        minutes < 1 -> "Just now"
        minutes < 60 -> "$minutes min ago"
        minutes < 24 * 60 -> "${minutes / 60} h ago"
        minutes < 48 * 60 -> "Yesterday"
        else -> "${minutes / (24 * 60)} days ago"
    }
}

/** Unread counts per app for badges: dismissable notifications only, so music players and downloads don't badge forever. */
fun notificationBadges(items: List<PocketNotification>): Map<String, Int> =
    items.filter { !it.ongoing }.groupingBy { it.packageName }.eachCount()

/** Apps with their notifications, newest app first, newest notification first within each. */
fun groupNotifications(items: List<PocketNotification>): List<Pair<String, List<PocketNotification>>> =
    items.sortedByDescending { it.postedAt }.groupBy { it.packageName }.map { (pkg, list) -> pkg to list }

/** The package an app entry ("package/activity") belongs to. */
fun packageOf(component: String): String = component.substringBefore('/')

/**
 * Recent apps, newest first: Android's usage history when PocketHub may read it, otherwise apps launched
 * from PocketHub. Only apps in [launchable] appear, once each, and never PocketHub itself.
 */
fun mergeRecentApps(usage: List<Pair<String, Long>>, history: List<String>, launchable: List<String>, self: String, limit: Int = 12): List<RecentApp> {
    val byPackage = launchable.groupBy(::packageOf)
    val fromUsage = usage.sortedByDescending { it.second }.mapNotNull { (pkg, time) -> byPackage[pkg]?.firstOrNull()?.let { RecentApp(it, time) } }
    val fromHistory = history.filter { it in launchable }.map { RecentApp(it, null) }
    return (fromUsage + fromHistory).filter { packageOf(it.component) != self }.distinctBy { packageOf(it.component) }.take(limit)
}

/**
 * A held button combo. [down] reports true when the last key of the combo goes down while the others are
 * held; the caller then waits the hold time and checks [held] before acting, so a quick press in a game
 * that happens to use the same buttons does nothing.
 */
class ComboDetector(var keys: Set<Int>) {
    private val pressed = HashSet<Int>()
    fun down(code: Int): Boolean {
        if (code !in keys) return false
        val wasHeld = held
        pressed += code
        return !wasHeld && held
    }
    fun up(code: Int) { pressed -= code }
    val held: Boolean get() = keys.isNotEmpty() && pressed.containsAll(keys)
    fun reset() = pressed.clear()
}

/** Launcher panels that PocketHub controls can open from any app. */
enum class SystemPanel { QUICK, NOTIFICATIONS, RECENTS, BLUETOOTH, BATTERY }
