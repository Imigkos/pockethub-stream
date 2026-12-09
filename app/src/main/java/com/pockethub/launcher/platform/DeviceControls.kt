package com.pockethub.launcher.platform

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.provider.Settings

data class DeviceState(val volume: Int = 0, val maxVolume: Int = 1, val brightness: Int = 50,
    val canChangeBrightness: Boolean = false, val storageFree: Long = 0, val storageTotal: Long = 0,
    val network: String = "Network status unavailable", val vpn: String = "VPN status unavailable", val vpnActive: Boolean? = null)

class DeviceControls(private val context: Context) {
    private val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    fun readLevels(previous: DeviceState): DeviceState = previous.copy(
        volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC),
        maxVolume = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
        brightness = BrightnessScale.percent(Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)),
        canChangeBrightness = Settings.System.canWrite(context))
    fun read(): DeviceState {
        val storage = StatFs(Environment.getDataDirectory().path)
        val network = DeviceNetworkState.read(context)
        return DeviceState(audio.getStreamVolume(AudioManager.STREAM_MUSIC), audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1),
            BrightnessScale.percent(Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)),
            Settings.System.canWrite(context), storage.availableBytes, storage.totalBytes, network.connection, network.vpn, network.vpnActive)
    }
    fun volume(delta: Int) {
        val maximum = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val volume = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
        audio.setStreamVolume(AudioManager.STREAM_MUSIC, (volume + delta.coerceIn(-1, 1)).coerceIn(0, maximum), 0)
    }
    fun brightness(delta: Int) {
        check(Settings.System.canWrite(context)) { "Allow PocketHub to change brightness first" }
        val raw = BrightnessScale.step(Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128), delta)
        check(Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL)) { "Android rejected manual brightness control" }
        check(Settings.System.putInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, raw)) { "Android rejected the brightness change" }
    }
    fun brightnessPermission() = open(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:${context.packageName}"))
    fun wifi() = open(if (Build.VERSION.SDK_INT >= 29) Settings.Panel.ACTION_WIFI else Settings.ACTION_WIFI_SETTINGS, fallback = Settings.ACTION_WIFI_SETTINGS)
    fun bluetooth() = open(Settings.ACTION_BLUETOOTH_SETTINGS)
    fun sound() = open(Settings.ACTION_SOUND_SETTINGS)
    fun display() = open(Settings.ACTION_DISPLAY_SETTINGS)
    fun battery() = open(Settings.ACTION_BATTERY_SAVER_SETTINGS)
    fun storage() = open(Settings.ACTION_INTERNAL_STORAGE_SETTINGS)
    private fun open(action: String, uri: Uri? = null, fallback: String = Settings.ACTION_SETTINGS) {
        try { context.startActivity(Intent(action, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
        catch (_: android.content.ActivityNotFoundException) { context.startActivity(Intent(fallback).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
}
