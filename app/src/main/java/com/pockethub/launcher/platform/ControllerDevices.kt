package com.pockethub.launcher.platform

import android.content.Context
import android.hardware.input.InputManager
import android.os.Handler
import android.os.Looper
import android.os.Build
import android.view.InputDevice
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate

data class ControllerDevice(val id: Int, val name: String, val analog: Boolean, val external: Boolean)

/** Observed only while the guide is visible. No input events or device identifiers are saved. */
class ControllerDevices(context: Context) {
    private val manager = context.getSystemService(Context.INPUT_SERVICE) as InputManager
    private fun snapshot(): List<ControllerDevice> = manager.inputDeviceIds.map { manager.getInputDevice(it) }.filterNotNull()
        .filter { !it.isVirtual && (it.supportsSource(InputDevice.SOURCE_GAMEPAD) || it.supportsSource(InputDevice.SOURCE_JOYSTICK)) }
        .map { ControllerDevice(it.id, it.name.take(100), it.supportsSource(InputDevice.SOURCE_JOYSTICK), Build.VERSION.SDK_INT >= 29 && it.isExternal) }
        .sortedWith(compareBy({ it.name }, { it.id }))

    val devices = callbackFlow<List<ControllerDevice>> {
        val listener = object : InputManager.InputDeviceListener {
            override fun onInputDeviceAdded(deviceId: Int) { trySend(snapshot()) }
            override fun onInputDeviceRemoved(deviceId: Int) { trySend(snapshot()) }
            override fun onInputDeviceChanged(deviceId: Int) { trySend(snapshot()) }
        }
        manager.registerInputDeviceListener(listener, Handler(Looper.getMainLooper()))
        trySend(snapshot())
        awaitClose { manager.unregisterInputDeviceListener(listener) }
    }.conflate()
}
