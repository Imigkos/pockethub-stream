package com.pockethub.launcher.platform

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

/**
 * The handheld's connectivity as PocketHub needs it. Any network counts as [online], Wi-Fi without internet included,
 * because the PC can be on the same LAN. [changes] counts switches of Android's default network (Wi-Fi coming back
 * after sleep, home Wi-Fi to mobile data), so PC checks can start again at once instead of waiting for their next poll.
 */
data class NetworkState(val online: Boolean = true, val changes: Int = 0)

class NetworkMonitor(private val context: Context) {
    /** Follows Android's default network while collected. */
    fun states(): Flow<NetworkState> = callbackFlow {
        val manager = context.getSystemService(ConnectivityManager::class.java)
        if (manager == null) {
            // No connectivity service: assume online, as PocketHub did before it watched the network.
            trySend(NetworkState())
            awaitClose()
            return@callbackFlow
        }
        // Callbacks arrive on one ConnectivityManager thread, so this needs no further locking.
        var current: Network? = manager.activeNetwork
        var changes = 0
        fun publish() { trySend(NetworkState(current != null, changes)) }
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                // Registering reports the current network once more; only a different one is a change.
                if (network != current) { current = network; changes++ }
                publish()
            }
            override fun onLost(network: Network) {
                if (network == current) current = manager.activeNetwork?.takeIf { it != network }
                publish()
            }
        }
        publish()
        val registered = runCatching { manager.registerDefaultNetworkCallback(callback) }.isSuccess
        // Without callbacks this state would never change again, so assume online, as before the network was watched.
        if (!registered) trySend(NetworkState())
        awaitClose { if (registered) runCatching { manager.unregisterNetworkCallback(callback) } }
    }.distinctUntilChanged()
}
