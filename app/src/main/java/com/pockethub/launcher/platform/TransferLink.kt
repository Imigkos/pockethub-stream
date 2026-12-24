package com.pockethub.launcher.platform

import android.content.Context
import android.net.Uri
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Build
import com.pockethub.core.PrivateEndpoints
import com.pockethub.core.TransferCode
import com.pockethub.core.WrongTransferCodeException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import kotlin.coroutines.resume

/** Another handheld offering its PocketHub on this network. */
data class TransferPeer(val name: String, val host: String, val port: Int) {
    val address: String get() = if (port == DeviceTransferLink.PORT) host else "$host:$port"
}

/** Everything the Transfer page shows. [progress] is 0..1 while bytes move. */
data class TransferState(
    val sending: Boolean = false, val code: String = "", val addresses: List<String> = emptyList(), val port: Int = 0, val bytes: Long = 0,
    val receiving: Boolean = false, val progress: Float? = null, val status: String? = null, val failed: Boolean = false,
    val peers: List<TransferPeer> = emptyList(), val done: TransferDone? = null,
)

/**
 * The network side of moving to a new handheld. The old one listens on [PORT] and advertises itself on the local
 * network; the new one finds it (or takes a typed address, over Tailscale too), connects and pulls the whole
 * install, encrypted with the code shown on the old one. The code never crosses the network.
 */
class DeviceTransferLink(private val context: Context, private val transfer: DeviceTransfer, private val scope: CoroutineScope) {
    companion object {
        const val PORT = 47890
        private const val SERVICE_TYPE = "_pockethubxfer._tcp."
        private const val REQUEST = "PHXF-GET"
    }
    private val mutable = MutableStateFlow(TransferState(done = transfer.finished()))
    val state: StateFlow<TransferState> = mutable.asStateFlow()
    private val nsd get() = context.getSystemService(NsdManager::class.java)
    private var server: ServerSocket? = null
    private var serverJob: Job? = null
    private var registration: NsdManager.RegistrationListener? = null
    private var discovery: NsdManager.DiscoveryListener? = null
    private var discoveryJob: Job? = null
    private var receiveJob: Job? = null

    private fun status(text: String?, failed: Boolean = false) = mutable.update { it.copy(status = text, failed = failed) }

    // Old handheld.

    fun startSending() {
        if (mutable.value.sending) return
        val code = TransferCode.generate()
        mutable.update { it.copy(sending = true, code = code, progress = null, status = "Getting everything ready…", failed = false) }
        serverJob = scope.launch(Dispatchers.IO) {
            val socket = runCatching { ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(PORT)) } }
                .getOrElse { ServerSocket(0) }
            server = socket
            val bytes = runCatching { transfer.size() }.getOrDefault(0)
            mutable.update { it.copy(port = socket.localPort, addresses = localAddresses(), bytes = bytes, status = "Waiting for the new handheld") }
            advertise(socket.localPort)
            while (isActive && !socket.isClosed) {
                val client = runCatching { socket.accept() }.getOrNull() ?: break
                client.use { serve(it, code) }
            }
        }
    }

    private fun serve(client: Socket, code: String) {
        runCatching {
            client.soTimeout = 15_000
            val peer = client.inetAddress
            if (!PrivateEndpoints.isPrivate(peer)) return
            val line = client.getInputStream().bufferedReader().readLine()
            if (line != REQUEST) return
            client.soTimeout = 120_000
            status("Sending to ${peer.hostAddress}…")
            transfer.write(client.getOutputStream(), code) { done, total -> mutable.update { it.copy(progress = if (total > 0) done.toFloat() / total else null) } }
            mutable.update { it.copy(progress = 1f) }
            status("Sent. The new handheld restarts with everything once it has checked the copy.")
        }.onFailure { status("The new handheld stopped receiving: ${it.message ?: "connection lost"}. It can try again.", failed = true) }
    }

    /** Writes the same encrypted copy to a file, for when the two handhelds can't reach each other. */
    fun saveFile(uri: Uri) {
        val code = mutable.value.code.takeIf { mutable.value.sending } ?: return
        scope.launch(Dispatchers.IO) {
            status("Saving the file…")
            runCatching {
                context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    transfer.write(out, code) { done, total -> mutable.update { it.copy(progress = if (total > 0) done.toFloat() / total else null) } }
                } ?: throw IOException("Couldn't write the file")
            }.onSuccess { status("File saved. Open it on the new handheld with the code ${TransferCode.display(code)}.") }
                .onFailure { status("Couldn't save the file: ${it.message}", failed = true) }
        }
    }

    fun stopSending() {
        serverJob?.cancel(); serverJob = null
        runCatching { server?.close() }; server = null
        registration?.let { runCatching { nsd?.unregisterService(it) } }; registration = null
        mutable.update { it.copy(sending = false, code = "", progress = null, status = null, failed = false) }
    }

    private fun advertise(port: Int) {
        val info = NsdServiceInfo().apply { serviceName = "PocketHub ${Build.MODEL}".take(60); serviceType = SERVICE_TYPE; this.port = port }
        val listener = object : NsdManager.RegistrationListener {
            override fun onServiceRegistered(info: NsdServiceInfo) = Unit
            override fun onRegistrationFailed(info: NsdServiceInfo, error: Int) = Unit
            override fun onServiceUnregistered(info: NsdServiceInfo) = Unit
            override fun onUnregistrationFailed(info: NsdServiceInfo, error: Int) = Unit
        }
        runCatching { nsd?.registerService(info, NsdManager.PROTOCOL_DNS_SD, listener); registration = listener }
    }

    private fun localAddresses(): List<String> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback }
            .flatMap { it.inetAddresses.toList() }.filterIsInstance<Inet4Address>().filter(PrivateEndpoints::isPrivate)
            // Wi-Fi first, Tailscale (100.64/10) after.
            .sortedBy { if ((it.address[0].toInt() and 255) == 100) 1 else 0 }.mapNotNull { it.hostAddress }.distinct()
    }.getOrDefault(emptyList())

    // New handheld.

    fun startDiscovery() {
        if (discovery != null) return
        val manager = nsd ?: return
        val found = Channel<NsdServiceInfo>(Channel.UNLIMITED)
        val listener = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(type: String) = Unit
            override fun onDiscoveryStopped(type: String) = Unit
            override fun onStartDiscoveryFailed(type: String, error: Int) = Unit
            override fun onStopDiscoveryFailed(type: String, error: Int) = Unit
            override fun onServiceFound(info: NsdServiceInfo) { found.trySend(info) }
            override fun onServiceLost(info: NsdServiceInfo) {
                mutable.update { s -> s.copy(peers = s.peers.filterNot { it.name == info.serviceName }) }
            }
        }
        discovery = listener
        runCatching { manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener) }.onFailure { discovery = null; return }
        // NsdManager resolves one service at a time, so found services queue here.
        discoveryJob = scope.launch(Dispatchers.IO) {
            for (info in found) {
                val resolved = resolve(manager, info) ?: continue
                @Suppress("DEPRECATION") val host = resolved.host?.takeIf { PrivateEndpoints.isPrivate(it) }?.hostAddress ?: continue
                if (host in localAddresses()) continue
                val peer = TransferPeer(info.serviceName.removePrefix("PocketHub ").ifBlank { "Handheld" }, host, resolved.port)
                mutable.update { s -> s.copy(peers = (s.peers.filterNot { it.name == peer.name } + peer)) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private suspend fun resolve(manager: NsdManager, info: NsdServiceInfo): NsdServiceInfo? {
        repeat(3) {
            val result = suspendCancellableCoroutine<Pair<NsdServiceInfo?, Int>> { done ->
                runCatching {
                    manager.resolveService(info, object : NsdManager.ResolveListener {
                        override fun onResolveFailed(info: NsdServiceInfo, error: Int) { if (done.isActive) done.resume(null to error) }
                        override fun onServiceResolved(info: NsdServiceInfo) { if (done.isActive) done.resume(info to 0) }
                    })
                }.onFailure { if (done.isActive) done.resume(null to -1) }
            }
            if (result.first != null) return result.first
            if (result.second != NsdManager.FAILURE_ALREADY_ACTIVE) return null
            delay(400)
        }
        return null
    }

    fun stopDiscovery() {
        discovery?.let { runCatching { nsd?.stopServiceDiscovery(it) } }; discovery = null
        discoveryJob?.cancel(); discoveryJob = null
    }

    /** Pulls everything from [address] (an IP, optionally :port), checks it, then restarts PocketHub as the copy. */
    fun receive(address: String, code: String) = pull(code) {
        val trimmed = address.trim().removePrefix("http://").removeSuffix("/")
        val host = trimmed.substringBeforeLast(':').takeIf { trimmed.count { c -> c == ':' } == 1 } ?: trimmed
        val port = if (host == trimmed) PORT else trimmed.substringAfterLast(':').toIntOrNull()?.takeIf { it in 1..65535 } ?: throw IOException("Check the port")
        val target = InetAddress.getByName(host.ifBlank { throw IOException("Enter the old handheld's address") })
        if (!PrivateEndpoints.isPrivate(target)) throw IOException("Use the address shown on the old handheld: home Wi-Fi or Tailscale")
        Socket().use { socket ->
            socket.connect(InetSocketAddress(target, port), 8_000)
            socket.soTimeout = 120_000
            socket.getOutputStream().apply { write("$REQUEST\n".toByteArray()); flush() }
            transfer.receive(socket.getInputStream(), code, ::progress)
        }
    }

    /** The same as [receive], from a file saved on the old handheld. */
    fun receiveFile(uri: Uri, code: String) = pull(code) {
        context.contentResolver.openInputStream(uri)?.use { transfer.receive(it, code, ::progress) } ?: throw IOException("Couldn't open the file")
    }

    private fun progress(done: Long, total: Long) = mutable.update { it.copy(progress = if (total > 0) done.toFloat() / total else null) }

    private fun pull(code: String, read: suspend () -> TransferManifest) {
        if (receiveJob?.isActive == true) return
        if (!TransferCode.valid(code)) { status("Type the 8-character code shown on the old handheld", failed = true); return }
        mutable.update { it.copy(receiving = true, progress = 0f, status = "Copying…", failed = false) }
        receiveJob = scope.launch {
            runCatching { withContext(Dispatchers.IO) { read() } }
                .onSuccess { manifest ->
                    status("Copied everything from ${manifest.from}. Restarting…")
                    delay(1_500)
                    transfer.restart()
                }
                .onFailure { e ->
                    val text = when (e) {
                        is WrongTransferCodeException -> e.message
                        is java.net.ConnectException, is java.net.SocketTimeoutException -> "Couldn't reach the old handheld. Keep its Transfer page open on the same Wi-Fi or Tailscale."
                        else -> e.message ?: "The copy failed"
                    }
                    mutable.update { it.copy(receiving = false, progress = null, status = text, failed = true) }
                }
        }
    }

    fun folderGrants() = transfer.folderGrants()

    fun takeFailure(): String? = transfer.takeFailure()
    fun dismissDone() { transfer.dismissFinished(); mutable.update { it.copy(done = null) } }

    fun close() { stopSending(); stopDiscovery() }
}
