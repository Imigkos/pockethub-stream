package com.pockethub.launcher.data

import com.pockethub.core.PcAppReport
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.EOFException
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketException
import java.net.URI
import java.net.UnknownHostException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** The PocketHub PC app's pairing, kept encrypted on the handheld. One PC: home and remote reach the same app. */
data class PcAppPairing(val token: String, val pcName: String)

/** What `GET /v1/status` says, read leniently: unknown values become OTHER and extra fields are ignored. */
data class PocketHubPcStatus(
    val pcName: String,
    val sleeping: Boolean,
    val apolloReady: Boolean,
    val apolloService: ApolloService,
    val watchdog: Watchdog,
    val hostId: String?,
    val streamActive: Boolean,
    val gameUuid: String?,
    val gameName: String?,
    val client: String?,
    val autoSleepEnabled: Boolean,
    val sleepAt: String?,
    /** The last launch from a handheld, null when none in the last couple of minutes. */
    val launch: Launch? = null,
    /** The game's process on the PC, which force close ends; null when the PC app doesn't know it. */
    val gameProcess: GameProcess? = null,
) {
    enum class ApolloService { MISSING, STOPPED, STARTING, RUNNING, STOPPING, OTHER }
    enum class Watchdog { OK, WAITING, RECOVERING, GAVE_UP, MISSING, DISABLED, OTHER }
    enum class LaunchState { STARTING, READY, FAILED, OTHER }
    data class Launch(val state: LaunchState, val uuid: String, val name: String?, val message: String?)
    data class GameProcess(val name: String, val responding: Boolean)

    fun report() = PcAppReport(pcName, gameUuid, gameName, streamActive, sleepAt, gameResponding = gameProcess?.responding)

    /** Why Apollo can't stream, when the PC app answers but Apollo doesn't. */
    fun apolloProblem(): String = when {
        sleeping -> "Your PC is going to sleep"
        watchdog == Watchdog.RECOVERING -> "Apollo is restarting…"
        watchdog == Watchdog.GAVE_UP -> "Apollo keeps failing. PocketHub PC stopped restarting it for now."
        apolloService == ApolloService.MISSING || watchdog == Watchdog.MISSING -> "PC is on, but Apollo isn't installed as a service"
        apolloService == ApolloService.STOPPED -> "PC is on, but Apollo is stopped"
        apolloService == ApolloService.STARTING -> "Apollo is starting…"
        apolloService == ApolloService.STOPPING -> "Apollo is stopping"
        watchdog == Watchdog.WAITING -> "PC is on. Apollo isn't answering yet."
        else -> "PC is on. Apollo isn't answering."
    }

    companion object {
        fun parse(raw: String): PocketHubPcStatus {
            val json = JSONObject(raw)
            val power = json.optJSONObject("power")
            val apollo = json.optJSONObject("apollo")
            val watchdog = apollo?.optJSONObject("watchdog")
            val stream = json.optJSONObject("stream")
            val game = stream?.optJSONObject("game")
            val autoSleep = json.optJSONObject("autoSleep")
            val launch = json.optJSONObject("launch")
            val process = json.optJSONObject("gameProcess")
            return PocketHubPcStatus(
                pcName = json.text("pcName") ?: "Your PC",
                sleeping = power?.text("state") == "sleeping",
                apolloReady = apollo?.optBoolean("ready", false) ?: false,
                apolloService = enumOf(apollo?.text("service"), ApolloService.OTHER),
                watchdog = enumOf(watchdog?.text("health"), Watchdog.OTHER),
                hostId = apollo?.text("hostId"),
                streamActive = stream?.optBoolean("active", false) ?: false,
                gameUuid = game?.text("uuid"),
                gameName = game?.text("name"),
                client = stream?.text("client"),
                autoSleepEnabled = autoSleep?.optBoolean("enabled", false) ?: false,
                sleepAt = autoSleep?.text("sleepAt"),
                launch = launch?.text("uuid")?.let { uuid ->
                    Launch(enumOf(launch.text("state"), LaunchState.OTHER), uuid, launch.text("name"), launch.text("message"))
                },
                gameProcess = process?.text("name")?.let { GameProcess(it, process.optBoolean("responding", true)) },
            )
        }

        private inline fun <reified E : Enum<E>> enumOf(value: String?, other: E): E =
            enumValues<E>().firstOrNull { value != null && it.name.equals(value, ignoreCase = true) } ?: other

        /** A string field, or null when it is missing, JSON null or blank. */
        private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
    }
}

/** The PocketHub PC app on one route. [LivePocketHubPc] is the real one; tests use a fake. */
interface PocketHubPcLink {
    /** True when the app answers `GET /v1/health`. Needs no pairing. */
    suspend fun health(): Boolean
    /** Trades the 6-digit code shown on the PC for a long-lived token. */
    suspend fun pair(code: String, deviceName: String): PcAppPairing
    suspend fun status(token: String): PocketHubPcStatus
    /** Asks the PC to sleep. Returns normally when it accepted, or when the line dropped after the request went out. */
    suspend fun sleep(token: String)
    /** Asks the PC to start a game now, before the stream opens. True when that game was already running. */
    suspend fun launch(token: String, request: PcLaunchRequest): Boolean
    /** Force closes the game running on the PC. Returns the name of the process it ended, or null when Apollo closed it. */
    suspend fun kill(token: String): String?
}

/** What to start on the PC, and the stream's size so the game starts at it. [replace] closes another running game first. */
data class PcLaunchRequest(val uuid: String, val width: Int, val height: Int, val fps: Int, val hdr: Boolean = false, val replace: Boolean = true)

object PocketHubPc {
    const val DEFAULT_PORT = 47880

    /** The PC app's address on one route: the route's Apollo host on the app's own port; blank when the route has none. */
    fun baseUrl(readinessUrl: String, port: Int): String {
        if (readinessUrl.isBlank()) return ""
        val raw = readinessUrl.trim().let { if (it.contains("://")) it else "http://$it" }
        val host = runCatching { URI(raw).host }.getOrNull()?.takeIf { it.isNotBlank() } ?: return ""
        val bracketed = if (host.contains(':') && !host.startsWith('[')) "[$host]" else host
        return "http://$bracketed:$port"
    }

    /** The code as the PC shows it ("482 913") or typed any way, as the 6 digits the app expects. */
    fun code(text: String): String {
        val digits = text.filterNot { it.isWhitespace() || it == '-' }
        require(Regex("\\d{6}").matches(digits)) { "Enter the 6-digit code shown on your PC" }
        return digits
    }

    /**
     * Home's status line when Apollo answered on this route or the PC app did; null when neither did, which leaves
     * it to UpSnap. The PC app explains why Apollo can't stream and reports the game and the idle-sleep time.
     */
    fun pcStatus(apolloReady: Boolean, app: PocketHubPcStatus?, zone: ZoneId = ZoneId.systemDefault()): PcStatus? {
        val report = app?.report()
        val sleeps = clock(app?.sleepAt, zone)?.let { " · PC sleeps at $it" }.orEmpty()
        return when {
            apolloReady -> PcStatus(PcPower.ON, true, "Apollo is ready to stream$sleeps", report)
            app == null -> null
            app.apolloReady && !app.sleeping -> PcStatus(PcPower.ON, false, "PC is on. Streaming service is not reachable on this route.", report)
            else -> PcStatus(PcPower.ON, false, app.apolloProblem(), report)
        }
    }

    /** "21:40" for a `sleepAt` timestamp, in the handheld's time zone; null when it can't be read. */
    fun clock(sleepAt: String?, zone: ZoneId = ZoneId.systemDefault()): String? = sleepAt?.let {
        runCatching { OffsetDateTime.parse(it).atZoneSameInstant(zone).format(DateTimeFormatter.ofPattern("HH:mm")) }.getOrNull()
    }

    /**
     * True when [error] came after the sleep request had gone out: the answer timed out or the line dropped, which is
     * what a PC going to sleep looks like. A refused or unreachable connection never reached the PC.
     */
    fun probablySent(error: Throwable): Boolean = when (error) {
        is ConnectException, is NoRouteToHostException, is UnknownHostException, is PortUnreachableException -> false
        is InterruptedIOException -> !error.message.orEmpty().contains("connect", ignoreCase = true)
        is SocketException, is EOFException -> true
        else -> error.message.orEmpty().contains("unexpected end of stream", ignoreCase = true)
    }

    /** The PC removed this handheld, or it was never paired: pair again. */
    class Unpaired : IOException("Your PC doesn't know this handheld any more. Pair again in Settings > Advanced > PocketHub PC.")
    /** No pairing code is showing on the PC, it expired, or it was used. */
    class PairingClosed : IOException("No pairing code is open on your PC. Click Pair a handheld in PocketHub PC, then enter the new code.")
    class WrongCode : IOException("That code is not right. Check the code on your PC and try again.")
    /** The PC app can't start or close games until Apollo's web login is saved in it, or that login stopped working. */
    class NeedsApolloLogin(message: String?) : IOException(message ?: "Click Apollo web login in PocketHub PC and save Apollo's login first.")
    class NothingRunning : IOException("Nothing is running on your PC.")
    /** The PC app answered with an error; [code] is its error code, [message] its own words. */
    class Refused(val code: String, message: String) : IOException(message)
}

class LivePocketHubPc(private val baseUrl: String, timeoutSeconds: Int = 5, private val client: OkHttpClient = PrivateHttp.client(timeoutSeconds)) : PocketHubPcLink {
    private fun endpoint(path: String): String {
        require(baseUrl.isNotBlank()) { "Set this play location's PC address in Settings first" }
        PrivateEndpoints.parse(baseUrl)
        return baseUrl.trimEnd('/') + path
    }

    override suspend fun health(): Boolean = withContext(Dispatchers.IO) {
        val raw = PrivateHttp.text(client, Request.Builder().url(endpoint("/v1/health")).header("Cache-Control", "no-store").build())
        JSONObject(raw).optString("service") == "pockethub-pc"
    }

    override suspend fun pair(code: String, deviceName: String): PcAppPairing = withContext(Dispatchers.IO) {
        val body = JSONObject().put("code", PocketHubPc.code(code)).put("deviceName", deviceName.take(60)).toString()
        val request = Request.Builder().url(endpoint("/v1/pair")).post(body.toRequestBody("application/json".toMediaType())).build()
        PrivateHttp.response(client, request).use { response ->
            when (response.code) {
                200 -> {
                    val json = JSONObject(response.body?.byteStream()?.use { String(it.readBytesBounded(16_384), Charsets.UTF_8) }.orEmpty())
                    val token = json.optString("token")
                    if (!Regex("[0-9a-fA-F]{32,256}").matches(token)) throw IOException("Your PC answered without a pairing token")
                    PcAppPairing(token, json.optString("pcName").ifBlank { "Your PC" })
                }
                401 -> throw PocketHubPc.WrongCode()
                409 -> throw PocketHubPc.PairingClosed()
                403 -> throw IOException("Your PC refused this address. Use its LAN or Tailscale address.")
                else -> throw IOException("PocketHub PC answered HTTP ${response.code}")
            }
        }
    }

    override suspend fun status(token: String): PocketHubPcStatus = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(endpoint("/v1/status")).header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build()
        PrivateHttp.response(client, request).use { response ->
            if (response.code == 401) throw PocketHubPc.Unpaired()
            if (!response.isSuccessful) throw IOException("PocketHub PC answered HTTP ${response.code}")
            PocketHubPcStatus.parse(response.body?.byteStream()?.use { String(it.readBytesBounded(65_536), Charsets.UTF_8) }.orEmpty())
        }
    }

    override suspend fun launch(token: String, request: PcLaunchRequest): Boolean = withContext(Dispatchers.IO) {
        val body = JSONObject().put("uuid", request.uuid).put("width", request.width).put("height", request.height)
            .put("fps", request.fps).put("hdr", request.hdr).put("replace", request.replace).toString()
        val call = Request.Builder().url(endpoint("/v1/games/launch")).header("Authorization", "Bearer $token")
            .post(body.toRequestBody("application/json".toMediaType())).build()
        PrivateHttp.response(client, call).use { response ->
            val json = response.json()
            when {
                response.code == 202 -> false
                response.code == 200 -> json.optBoolean("alreadyRunning", false)
                else -> throw failure(response.code, json)
            }
        }
    }

    override suspend fun kill(token: String): String? = withContext(Dispatchers.IO) {
        val call = Request.Builder().url(endpoint("/v1/games/kill")).header("Authorization", "Bearer $token")
            .post(ByteArray(0).toRequestBody()).build()
        PrivateHttp.response(client, call).use { response ->
            val json = response.json()
            if (response.code != 200) throw failure(response.code, json)
            if (json.optBoolean("killed", false)) json.optJSONObject("process")?.optString("name")?.takeIf { it.isNotBlank() } ?: "the game" else null
        }
    }

    private fun okhttp3.Response.json(): JSONObject =
        runCatching { JSONObject(body?.byteStream()?.use { String(it.readBytesBounded(16_384), Charsets.UTF_8) }.orEmpty()) }.getOrDefault(JSONObject())

    private fun failure(status: Int, json: JSONObject): IOException {
        val code = json.optString("error")
        val message = json.optString("message").takeIf { it.isNotBlank() }
        return when {
            status == 401 && code == "unauthorized" -> PocketHubPc.Unpaired()
            code == "apollo_login_missing" || code == "apollo_login_rejected" -> PocketHubPc.NeedsApolloLogin(message)
            code == "nothing_running" -> PocketHubPc.NothingRunning()
            status == 404 -> PocketHubPc.Refused("not_supported", "Update PocketHub PC on your PC to start and close games from here.")
            else -> PocketHubPc.Refused(code.ifBlank { "http_$status" }, message ?: "PocketHub PC answered HTTP $status")
        }
    }

    override suspend fun sleep(token: String): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(endpoint("/v1/sleep")).header("Authorization", "Bearer $token")
            .post(ByteArray(0).toRequestBody()).build()
        try {
            PrivateHttp.response(client, request).use { response ->
                if (response.code == 401) throw PocketHubPc.Unpaired()
                if (!response.isSuccessful) throw IOException("PocketHub PC answered HTTP ${response.code}")
            }
        } catch (error: IOException) {
            // The PC sleeps about 2 s after it answers, and may drop the line first: once the request went out, it was
            // probably carried out, like UpSnap's sleep.
            if (!PocketHubPc.probablySent(error)) throw error
        }
    }
}
