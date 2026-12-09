package com.pockethub.launcher.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

internal data class DeviceNetworkState(val connection: String = "Network status unavailable", val vpn: String = "VPN status unavailable",
    val vpnActive: Boolean? = null) {
    companion object {
        @Suppress("DEPRECATION")
        fun read(context: Context): DeviceNetworkState = try {
            val manager = requireNotNull(context.getSystemService(ConnectivityManager::class.java))
            val active = manager.activeNetwork
            val capabilities = active?.let(manager::getNetworkCapabilities)
            val connection = when {
                active == null -> "No active network"
                capabilities == null -> "Connected network"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "Mobile data"
                capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) -> "VPN network"
                else -> "Connected network"
            }
            val vpn = manager.allNetworks.any { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
            DeviceNetworkState(connection, if (vpn) "Android VPN detected" else "No Android VPN detected", vpn)
        } catch (_: Exception) { DeviceNetworkState() }
    }
}
