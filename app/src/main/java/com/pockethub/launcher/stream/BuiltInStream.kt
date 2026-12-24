package com.pockethub.launcher.stream

import android.content.Context
import android.content.Intent
import com.limelight.Game
import com.limelight.binding.crypto.AndroidCryptoProvider
import com.limelight.computers.ComputerDatabaseManager
import com.limelight.computers.IdentityManager
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.NvApp
import com.limelight.nvstream.http.NvHTTP
import com.limelight.nvstream.http.PairingManager
import com.pockethub.launcher.controller.LaunchQuestions
import com.pockethub.launcher.controller.OtherGameRunning
import com.pockethub.launcher.controller.PcHost
import com.pockethub.launcher.controller.RunningApp
import com.pockethub.launcher.controller.blocks
import com.pockethub.launcher.data.ApolloApp
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcLibraryContract
import com.pockethub.launcher.data.StreamPreset
import com.pockethub.launcher.data.StreamQuality
import com.pockethub.launcher.data.readBytesBounded
import android.hardware.display.DisplayManager
import android.view.Display
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import java.io.IOException
import java.io.InterruptedIOException
import java.net.SocketTimeoutException
import java.net.URI
import java.security.cert.X509Certificate

/**
 * Streams a PC game inside PocketHub with the built-in stream client.
 *
 * There is one PC: the address comes from the Apollo address PocketHub already uses to check that the PC is
 * awake. The first time, PocketHub pairs with it and shows the PIN on the launch screen; the pairing is kept in
 * the stream client's own store.
 */
class BuiltInStream(private val context: Context) : PcHost {
    /** Apollo's answers from the last background check, so Play can skip the handshake while they are fresh. */
    private class Warm(val readinessUrl: String, val at: Long, val pc: ComputerDetails, val apps: List<NvApp>, val cert: X509Certificate)
    @Volatile private var warm: Warm? = null

    /** Forgets the warm state: the app went to the background or the PC stopped answering. */
    override fun dropWarm() { warm = null }

    /** What to start on the PC: Apollo's app UUID when PocketHub knows it, else the app's name (such as Desktop). */
    data class Target(val appUuid: String?, val appName: String)

    /**
     * Pairs if needed, finds [target] on the PC and returns the intent that opens the stream screen.
     * [progress] updates the launch screen's line, including the one-time PIN, and [pairing] says when a PIN is
     * waiting to be entered (null once it isn't). Fails with [OtherGameRunning] instead of closing another game,
     * unless [replace] says that is fine.
     */
    suspend fun prepare(profile: HubSettings, target: Target, replace: Boolean = false, pairing: (LaunchQuestions.Pairing?) -> Unit = {},
        progress: (String) -> Unit): Intent = runInterruptible(Dispatchers.IO) {
        val address = hostAddress(profile.readinessUrl)
        val uniqueId = IdentityManager(context).uniqueId
        // Instant start: Home checked Apollo in the last few seconds, so go straight to the stream.
        warm?.takeIf { it.readinessUrl == profile.readinessUrl && System.currentTimeMillis() - it.at < WARM_MS }?.let { w ->
            val app = runCatching { findApp(w.apps, target) }.getOrNull()
            if (app != null && (w.pc.runningGameId == 0 || w.pc.runningGameId == app.appId)) {
                warm = null // one use: the next Play re-checks
                return@runInterruptible streamIntent(address, w.pc, app, uniqueId, w.cert)
            }
        }
        val crypto = AndroidCryptoProvider(context)
        val database = ComputerDatabaseManager(context)
        try {
            // The certificate saved at pairing time; Apollo's identity comes from its own answer, not from the address.
            val unpinned = NvHTTP(address, 0, uniqueId, null, crypto)
            val info = unpinned.getServerInfo(true)
            val answered = unpinned.getComputerDetails(info)
            var saved = answered.uuid?.let { database.getComputerByUUID(it) }
            var http = NvHTTP(address, answered.httpsPort, uniqueId, saved?.serverCert, crypto)
            // Only Apollo's own answer can say the pairing is gone; a failed connection is retried, then reported.
            var details = if (saved?.serverCert == null) null else secureDetails(http)
            if (saved?.serverCert == null || details?.pairState != PairingManager.PairState.PAIRED) {
                val pin = PairingManager.generatePinString()
                progress("First time only: enter PIN $pin in Apollo's web page on your PC (Pairing tab)")
                val pairingHttp = NvHTTP(address, 0, uniqueId, null, crypto)
                pairing(LaunchQuestions.Pairing(pin, pinPage(address)))
                val result = try { pairingHttp.pairingManager.pair(pairingHttp.getServerInfo(true), pin, null) } finally { pairing(null) }
                when (val state = result) {
                    PairingManager.PairState.PAIRED -> Unit
                    PairingManager.PairState.PIN_WRONG -> error("The PIN didn't match. Press Play again for a new one.")
                    PairingManager.PairState.ALREADY_IN_PROGRESS -> error("Your PC is already pairing with another device. Try again in a minute.")
                    else -> error("Pairing with your PC failed ($state). Press Play to try again.")
                }
                val cert: X509Certificate = pairingHttp.pairingManager.pairedCert ?: error("Your PC didn't send its certificate")
                http = NvHTTP(address, 0, uniqueId, cert, crypto)
                details = http.getComputerDetails(true)
                details.serverCert = cert
                details.manualAddress = address
                database.updateComputer(details)
                saved = details
            }
            val pc = checkNotNull(details) { "Your PC stopped answering" }
            progress("Connecting to ${pc.name ?: "your PC"}…")
            val app = findApp(http.appList, target)
            // One game at a time: Apollo refuses a new game while another runs, so close the old one first.
            if (pc.runningGameId != 0 && pc.runningGameId != app.appId) {
                val other = http.appList.firstOrNull { it.appId == pc.runningGameId }
                val running = RunningApp(pc.runningGameId, other?.appUUID, other?.appName ?: "A game")
                if (!replace && running.blocks(target.appUuid, app.appName)) throw OtherGameRunning(running.name)
                progress("Closing the game already running on your PC…")
                http.quitApp()
            }
            streamIntent(address, pc, app, uniqueId, saved?.serverCert ?: pc.serverCert)
        } finally {
            database.close()
        }
    }

    /** Apollo's details over the paired connection, tried [SECURE_TRIES] times. */
    private fun secureDetails(http: NvHTTP): ComputerDetails {
        var failure: IOException? = null
        repeat(SECURE_TRIES) { attempt ->
            if (attempt > 0) Thread.sleep(SECURE_RETRY_MS)
            try { return http.getComputerDetails(true) }
            catch (slow: SocketTimeoutException) { failure = slow }
            // Any other interrupt means the launch was cancelled.
            catch (stopped: InterruptedIOException) { throw stopped }
            catch (error: IOException) { failure = error }
        }
        throw IOException("Your PC is on, but its secure connection didn't answer. You're still paired; press Play to try again.", failure)
    }

    private fun streamIntent(address: ComputerDetails.AddressTuple, pc: ComputerDetails, app: NvApp, uniqueId: String, cert: X509Certificate?): Intent =
        Intent(context, Game::class.java)
            .putExtra(Game.EXTRA_HOST, address.address).putExtra(Game.EXTRA_PORT, address.port)
            .putExtra(Game.EXTRA_HTTPS_PORT, pc.httpsPort)
            .putExtra(Game.EXTRA_APP_NAME, app.appName).putExtra(Game.EXTRA_APP_UUID, app.appUUID)
            .putExtra(Game.EXTRA_APP_ID, app.appId).putExtra(Game.EXTRA_APP_HDR, app.isHdrSupported)
            .putExtra(Game.EXTRA_UNIQUEID, uniqueId).putExtra(Game.EXTRA_PC_UUID, pc.uuid)
            .putExtra(Game.EXTRA_PC_NAME, pc.name)
            .putExtra(Game.EXTRA_VDISPLAY, true)
            .putExtra(Game.EXTRA_SERVER_COMMANDS, ArrayList(pc.serverCommands ?: emptyList()))
            .putExtra(Game.EXTRA_SERVER_CERT, cert?.encoded)

    /**
     * What the PC is running, or null when nothing is or the PC isn't paired yet. Apollo only reports the
     * running game to a paired client, so this never starts pairing.
     */
    override suspend fun running(profile: HubSettings): RunningApp? = runInterruptible(Dispatchers.IO) {
        pairedHost(profile) { http, pc, cert ->
            val apps = runCatching { http.appList }.getOrNull()
            warm = apps?.let { Warm(profile.readinessUrl, System.currentTimeMillis(), pc, it, cert) }
            if (pc.runningGameId == 0) null
            else {
                val app = apps?.firstOrNull { it.appId == pc.runningGameId }
                RunningApp(pc.runningGameId, app?.appUUID, app?.appName ?: "A game")
            }
        }
    }

    /**
     * Apollo's app list, with box art for the apps [wantArt] picks. Null when the PC isn't paired yet:
     * Apollo only shows its list to a paired client, so this never starts pairing.
     */
    override suspend fun library(profile: HubSettings, wantArt: (uuid: String?, name: String) -> Boolean): List<ApolloApp>? = runInterruptible(Dispatchers.IO) {
        pairedHost(profile) { http, _, _ ->
            http.appList.map { app ->
                val uuid = app.appUUID?.takeIf { it.isNotBlank() }
                val art = if (!wantArt(uuid, app.appName)) null else runCatching {
                    http.getBoxArt(app)?.use { it.readBytesBounded(PcLibraryContract.MAX_IMAGE) }
                }.getOrNull()
                ApolloApp(uuid, app.appName, art)
            }
        }
    }

    /** Closes whatever is running on the PC. */
    override suspend fun quitRunning(profile: HubSettings): Boolean = runInterruptible(Dispatchers.IO) {
        checkNotNull(pairedHost(profile) { http, pc, _ -> warm = null; if (pc.runningGameId != 0) http.quitApp() else true }) { "Your PC isn't paired yet" }
    }

    private fun <T> pairedHost(profile: HubSettings, block: (NvHTTP, ComputerDetails, X509Certificate) -> T?): T? {
        val address = hostAddress(profile.readinessUrl)
        val crypto = AndroidCryptoProvider(context)
        val uniqueId = IdentityManager(context).uniqueId
        val database = ComputerDatabaseManager(context)
        try {
            val unpinned = NvHTTP(address, 0, uniqueId, null, crypto)
            val hostUuid = unpinned.getComputerDetails(unpinned.getServerInfo(true)).uuid ?: return null
            val saved = database.getComputerByUUID(hostUuid) ?: return null
            val cert = saved.serverCert ?: return null
            val http = NvHTTP(address, saved.httpsPort, uniqueId, cert, crypto)
            val pc = http.getComputerDetails(true)
            if (pc.pairState != PairingManager.PairState.PAIRED) return null
            return block(http, pc, cert)
        } finally {
            database.close()
        }
    }

    private fun findApp(apps: List<NvApp>, target: Target): NvApp =
        target.appUuid?.let { uuid -> apps.firstOrNull { it.appUUID.equals(uuid, ignoreCase = true) } }
            ?: apps.firstOrNull { it.appName.equals(target.appName, ignoreCase = true) }
            ?: error("${target.appName} isn't in Apollo's app list on your PC")

    companion object {
        /** How long a background check counts as fresh enough to start without a new handshake. */
        private const val WARM_MS = 20_000L
        private const val SECURE_TRIES = 3
        private const val SECURE_RETRY_MS = 700L
        /** Apollo serves its web page one port above its stream port. */
        internal fun pinPage(address: ComputerDetails.AddressTuple): String {
            val host = if (':' in address.address && !address.address.startsWith('[')) "[${address.address}]" else address.address
            return "https://$host:${address.port + 1}/pin"
        }
        @Volatile private var decodersWarmed = false

        /** Lists the device's video decoders once in the background, so the stream screen doesn't wait on it. */
        fun warmDecoders() {
            if (decodersWarmed) return
            decodersWarmed = true
            Thread({ runCatching { android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos } }, "pockethub-codec-warm").start()
        }

        /** Apollo's address from PocketHub's serverinfo URL, such as http://100.83.184.83:47989/serverinfo. */
        fun hostAddress(readinessUrl: String): ComputerDetails.AddressTuple {
            require(readinessUrl.isNotBlank()) { "Set your PC's Apollo address in Settings > Connection > PC & network setup" }
            val uri = URI(readinessUrl.trim())
            val host = requireNotNull(uri.host) { "Apollo's address in Settings has no host" }
            return ComputerDetails.AddressTuple(host, if (uri.port == -1) NvHTTP.DEFAULT_HTTP_PORT else uri.port)
        }

        /** The built-in client reads its settings from the app's default preferences file. */
        fun streamPreferences(context: Context) = context.getSharedPreferences("${context.packageName}_preferences", Context.MODE_PRIVATE)

        /**
         * Copies PocketHub's stream rows into the built-in client's preferences before each stream, with [preset]'s
         * resolution, frame rate and bitrate (the route's preset, or the game's own values).
         */
        fun applyQuality(context: Context, settings: HubSettings, preset: StreamPreset, flipButtons: Boolean = settings.streamFlipButtons) {
            val (resolution, fps) = resolutionAndFps(context, preset)
            streamPreferences(context).edit()
                .putString("list_resolution", resolution)
                .putString("list_fps", fps.toString())
                .putInt("seekbar_bitrate_kbps", preset.bitrateMbps * 1000)
                // A chosen bitrate is kept on metered networks too (the client would quarter it); Auto keeps the client's choice.
                .putInt("seekbar_metered_bitrate_kbps", preset.bitrateMbps * 1000)
                // Stats as one compact line, with the weak-connection warning kept on.
                .putBoolean("checkbox_enable_perf_overlay", settings.streamStats)
                .putBoolean("checkbox_enable_perf_overlay_lite", true)
                .putBoolean("checkbox_disable_warnings", false)
                .putString("video_format", settings.streamCodec)
                .putBoolean("checkbox_host_audio", settings.streamHostAudio)
                .putInt(Game.PREF_MENU_KEY, settings.streamMenuKey)
                // Fixed for the handheld: lowest latency, fit, SDR stereo, Apollo's virtual display, rumble and gyro on.
                .putString("frame_pacing", "latency")
                .putString("list_video_scale_mode", "fit")
                .putBoolean("checkbox_enable_hdr", false)
                .putString("list_audio_config", "2")
                .putBoolean("checkbox_use_virtual_display", true)
                .putBoolean("checkbox_enable_rumble", true)
                .putBoolean("checkbox_gamepad_motion_sensors", true)
                .putBoolean("checkbox_flip_face_buttons", flipButtons)
                // Upscaling: the 720p stream is upscaled to this screen on the GPU, with SGSR or FSR 1 (and its sharpness).
                .putString(Game.PREF_UPSCALER, preset.upscaler.name)
                .putInt(Game.PREF_SHARPNESS, settings.streamSharpness)
                .putBoolean(Game.PREF_BAD_CONNECTION, settings.streamBadConnection)
                .apply()
        }

        /** [preset]'s resolution ("WIDTHxHEIGHT") and frame rate, with Native and 0 fps read from this screen. */
        private fun resolutionAndFps(context: Context, preset: StreamPreset): Pair<String, Int> {
            val screen by lazy { nativeMode(context) }
            val chosen = preset.streamResolution()
            val resolution = if (chosen == StreamQuality.NATIVE) "${screen.width}x${screen.height}" else chosen
            return resolution to if (preset.fps == 0) screen.refreshRate else preset.fps
        }

        /** The size and frame rate the stream asks for with [preset]; null when the resolution can't be read. */
        fun streamSize(context: Context, preset: StreamPreset): com.pockethub.launcher.controller.PcGameActions.StreamSize? {
            val (resolution, fps) = resolutionAndFps(context, preset)
            val parts = resolution.lowercase().split('x').mapNotNull { it.trim().toIntOrNull() }
            return if (parts.size == 2) com.pockethub.launcher.controller.PcGameActions.StreamSize(parts[0], parts[1], fps) else null
        }

        data class ScreenMode(val width: Int, val height: Int, val refreshRate: Int)

        /** This screen in landscape, at its highest refresh rate for that size. */
        fun nativeMode(context: Context): ScreenMode {
            val display = context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
            val mode = display.mode
            val fastest = display.supportedModes.filter { it.physicalWidth == mode.physicalWidth && it.physicalHeight == mode.physicalHeight }
                .maxOfOrNull { it.refreshRate } ?: mode.refreshRate
            val long = maxOf(mode.physicalWidth, mode.physicalHeight)
            val short = minOf(mode.physicalWidth, mode.physicalHeight)
            return ScreenMode(long - long % 2, short - short % 2, kotlin.math.round(fastest).toInt().coerceIn(30, 240))
        }
    }
}
