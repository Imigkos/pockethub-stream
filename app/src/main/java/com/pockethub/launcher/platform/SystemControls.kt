package com.pockethub.launcher.platform

import android.Manifest
import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.AppOpsManager
import android.app.KeyguardManager
import android.app.usage.UsageStatsManager
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.hardware.input.InputManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.BatteryManager
import android.os.Build
import android.os.Process
import android.provider.Settings
import android.view.InputDevice
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

/**
 * Reads and changes what Android lets an app handle itself: Wi-Fi and Bluetooth status, battery details,
 * the screen timeout and auto brightness, recent apps and the one-time permissions. What Android keeps
 * to itself (switching Wi-Fi, pairing, date and time) opens as Android's small pop-up panel where one
 * exists, and as the system page only where nothing smaller is offered.
 */
class SystemControls(private val context: Context) {
    private val resolver = context.contentResolver
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val profiles = HashMap<Int, BluetoothProfile>()

    fun read(): SystemSnapshot = SystemSnapshot(wifi(), bluetooth(), battery(),
        Settings.System.getInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, 60_000),
        Settings.System.getInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) == Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC,
        Settings.Global.getInt(resolver, Settings.Global.AIRPLANE_MODE_ON, 0) == 1,
        permissions())

    fun permissions() = SystemPermissions(Settings.System.canWrite(context), notificationAccess(context), usageAccess(),
        controlsEnabled(context), bluetoothAllowed(), context.getSystemService(KeyguardManager::class.java)?.isKeyguardSecure == true)

    // Screen.
    fun screenTimeout(ms: Int) {
        check(Settings.System.canWrite(context)) { "Allow PocketHub to change system settings first" }
        check(Settings.System.putInt(resolver, Settings.System.SCREEN_OFF_TIMEOUT, ms)) { "Android rejected the screen timeout" }
    }
    fun autoBrightness(on: Boolean) {
        check(Settings.System.canWrite(context)) { "Allow PocketHub to change system settings first" }
        check(Settings.System.putInt(resolver, Settings.System.SCREEN_BRIGHTNESS_MODE,
            if (on) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)) { "Android rejected auto brightness" }
    }

    // Wi-Fi: Android 10 and later only let apps switch it through the pop-up panel.
    @Suppress("DEPRECATION")
    private fun wifi(): WifiStatus = runCatching {
        val enabled = context.applicationContext.getSystemService(WifiManager::class.java)?.isWifiEnabled == true
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val wifi = manager?.allNetworks.orEmpty().mapNotNull { manager?.getNetworkCapabilities(it) }
            .firstOrNull { it.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) }
        val rssi = if (wifi != null && Build.VERSION.SDK_INT >= 29) wifi.signalStrength.takeIf { it != NetworkCapabilities.SIGNAL_STRENGTH_UNSPECIFIED } else null
        WifiStatus(enabled, wifi != null, rssi?.let { WifiManager.calculateSignalLevel(it, 5) })
    }.getOrDefault(WifiStatus())
    fun wifiPanel() = open(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS, fallback = Settings.ACTION_WIFI_SETTINGS)
    fun internetPanel() = open(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_INTERNET_CONNECTIVITY else Settings.ACTION_WIRELESS_SETTINGS,
        fallback = Settings.ACTION_WIRELESS_SETTINGS)

    // Bluetooth: paired devices are listed in PocketHub; pairing a new one is Android's.
    private fun bluetoothAllowed() = Build.VERSION.SDK_INT < 31 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission") // bluetoothAllowed() is checked first; isEnabled needs no runtime grant.
    private fun bluetooth(): BluetoothStatus = runCatching {
        val adapter = bluetoothManager?.adapter ?: return BluetoothStatus(available = false)
        val enabled = adapter.isEnabled
        if (!bluetoothAllowed()) return BluetoothStatus(true, enabled, canList = false)
        if (!enabled) return BluetoothStatus(true, false, canList = true)
        watchProfiles(adapter)
        val connected = synchronized(profiles) { profiles.values.flatMap { p -> runCatching { p.connectedDevices }.getOrDefault(emptyList()) } }
            .map { it.address }.toSet()
        val inputs = connectedInputNames()
        val paired = adapter.bondedDevices.orEmpty().map { device ->
            val name = runCatching { device.name }.getOrNull()?.takeIf { it.isNotBlank() } ?: device.address
            PairedDevice(name, device.address, kind(device), device.address in connected || name in inputs)
        }.sortedWith(compareBy({ !it.connected }, { it.name.lowercase() }))
        BluetoothStatus(true, true, paired, canList = true)
    }.getOrDefault(BluetoothStatus())

    @SuppressLint("MissingPermission")
    private fun kind(device: BluetoothDevice): PairedKind = when (runCatching { device.bluetoothClass?.majorDeviceClass }.getOrNull()) {
        BluetoothClass.Device.Major.AUDIO_VIDEO -> PairedKind.AUDIO
        BluetoothClass.Device.Major.PERIPHERAL -> PairedKind.CONTROLLER
        else -> PairedKind.OTHER
    }

    /** Headphones and speakers report through their audio profiles; asked for once, then kept. */
    private fun watchProfiles(adapter: BluetoothAdapter) {
        for (profile in listOf(BluetoothProfile.A2DP, BluetoothProfile.HEADSET)) {
            if (synchronized(profiles) { profile in profiles }) continue
            adapter.getProfileProxy(context, object : BluetoothProfile.ServiceListener {
                override fun onServiceConnected(type: Int, proxy: BluetoothProfile) { synchronized(profiles) { profiles[type] = proxy } }
                override fun onServiceDisconnected(type: Int) { synchronized(profiles) { profiles.remove(type) } }
            }, profile)
        }
    }

    private fun connectedInputNames(): Set<String> {
        val input = context.getSystemService(InputManager::class.java) ?: return emptySet()
        return input.inputDeviceIds.toList().mapNotNull { input.getInputDevice(it) }
            .filter { !it.isVirtual && (it.supportsSource(InputDevice.SOURCE_GAMEPAD) || it.supportsSource(InputDevice.SOURCE_JOYSTICK)) }
            .map { it.name }.toSet()
    }

    @SuppressLint("MissingPermission")
    fun bluetoothOn() = open(BluetoothAdapter.ACTION_REQUEST_ENABLE, fallback = Settings.ACTION_BLUETOOTH_SETTINGS)
    fun pairNew() = open(Settings.ACTION_BLUETOOTH_SETTINGS)

    // Battery.
    fun battery(): BatteryDetail {
        val intent = ContextCompat.registerReceiver(context, null, IntentFilter(Intent.ACTION_BATTERY_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
            ?: return BatteryDetail()
        val basic = BatteryStatus.from(intent)
        val source = when (intent.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0)) {
            BatteryManager.BATTERY_PLUGGED_AC -> "Charger"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
            8 -> "Dock" // BATTERY_PLUGGED_DOCK, Android 13
            else -> null
        }
        val health = when (intent.getIntExtra(BatteryManager.EXTRA_HEALTH, 0)) {
            BatteryManager.BATTERY_HEALTH_GOOD -> "Good"
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "Too hot"
            BatteryManager.BATTERY_HEALTH_COLD -> "Too cold"
            BatteryManager.BATTERY_HEALTH_DEAD -> "Worn out"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "Over voltage"
            else -> null
        }
        val tenths = intent.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, Int.MIN_VALUE)
        val volts = intent.getIntExtra(BatteryManager.EXTRA_VOLTAGE, 0)
        return BatteryDetail(basic.percent, basic.charging, source, if (tenths == Int.MIN_VALUE) null else tenths / 10f, health, volts.takeIf { it > 0 })
    }
    fun batterySaver() = open(Settings.ACTION_BATTERY_SAVER_SETTINGS)

    // Recent apps: Android's usage history once Usage access is allowed.
    fun usageAccess(): Boolean {
        val ops = context.getSystemService(AppOpsManager::class.java) ?: return false
        @Suppress("DEPRECATION")
        val mode = if (Build.VERSION.SDK_INT >= 29) ops.unsafeCheckOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
            else ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.packageName)
        return mode == AppOpsManager.MODE_ALLOWED
    }
    /** Packages last in the foreground in the past three days, with when. Empty without Usage access. */
    fun recentPackages(): List<Pair<String, Long>> {
        if (!usageAccess()) return emptyList()
        val usage = context.getSystemService(UsageStatsManager::class.java) ?: return emptyList()
        val now = System.currentTimeMillis()
        return runCatching { usage.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, now - 3 * 24 * 3_600_000L, now) }.getOrNull().orEmpty()
            .filter { it.lastTimeUsed > 0 }.groupBy { it.packageName }.map { (pkg, stats) -> pkg to stats.maxOf { it.lastTimeUsed } }
    }
    /** Closes an app that is in the background. Android only allows this for apps not on screen. */
    fun close(packageName: String) {
        context.getSystemService(ActivityManager::class.java)?.killBackgroundProcesses(packageName)
    }

    // One-time permissions and the system pages Android keeps to itself.
    fun allowWriteSettings() = open(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
    fun allowNotifications() {
        val listener = ComponentName(context, PocketNotificationListener::class.java)
        if (Build.VERSION.SDK_INT >= 30) open(Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS, fallback = NOTIFICATION_ACCESS) {
            putExtra(Settings.EXTRA_NOTIFICATION_LISTENER_COMPONENT_NAME, listener.flattenToString())
        } else open(NOTIFICATION_ACCESS)
    }
    fun allowUsage() = open(Settings.ACTION_USAGE_ACCESS_SETTINGS, Uri.parse("package:${context.packageName}"), fallback = Settings.ACTION_USAGE_ACCESS_SETTINGS)
    fun allowControls() = open(ACCESSIBILITY_DETAILS, fallback = Settings.ACTION_ACCESSIBILITY_SETTINGS) {
        putExtra(Intent.EXTRA_COMPONENT_NAME, ComponentName(context, SystemControlsService::class.java).flattenToString())
    }
    fun dateTime() = open(Settings.ACTION_DATE_SETTINGS)
    fun screenLock() = open(Settings.ACTION_SECURITY_SETTINGS)

    private fun open(action: String, uri: Uri? = null, fallback: String = Settings.ACTION_SETTINGS, extras: Intent.() -> Unit = {}) {
        try { context.startActivity(Intent(action, uri).apply(extras).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: android.content.ActivityNotFoundException) { context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: SecurityException) { context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }

    companion object {
        private const val NOTIFICATION_ACCESS = "android.settings.ACTION_NOTIFICATION_LISTENER_SETTINGS"
        private const val ACCESSIBILITY_DETAILS = "android.settings.ACCESSIBILITY_DETAILS_SETTINGS"
        fun notificationAccess(context: Context) = context.packageName in NotificationManagerCompat.getEnabledListenerPackages(context)
        /** True when PocketHub controls is switched on in Android's accessibility settings. */
        fun controlsEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
            val mine = ComponentName(context, SystemControlsService::class.java)
            return enabled.split(':').any { ComponentName.unflattenFromString(it) == mine }
        }
    }
}
