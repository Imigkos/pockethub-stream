package com.pockethub.launcher.data

import com.pockethub.core.PcAppReport
import com.pockethub.core.PcPower
import com.pockethub.core.PcStatus
import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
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
import java.net.InetAddress
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.SocketException
import java.net.URI
import java.net.UnknownHostException
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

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
    /** The PC game library's revision (`library.revision`), or null from a PC app too old to serve the library. */
    val libraryRevision: String? = null,
    /** False after a boot until someone signs in to Windows: Desktop streams, games can't start yet. */
    val signedIn: Boolean = true,
    /** True while a download on the PC holds its idle sleep off. */
    val waitingForDownload: Boolean = false,
    val version: String? = null,
    /** Whether the running game is on screen yet; null from a PC app too old to say. */
    val gameScreen: GameScreen? = null,
) {
    enum class ApolloService { MISSING, STOPPED, STARTING, RUNNING, STOPPING, OTHER }
    enum class Watchdog { OK, WAITING, RECOVERING, GAVE_UP, MISSING, DISABLED, OTHER }
    enum class GameScreen { NONE, STARTING, READY, OTHER }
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
            val library = json.optJSONObject("library")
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
                libraryRevision = library?.text("revision"),
                signedIn = power?.optBoolean("signedIn", true) ?: true,
                waitingForDownload = autoSleep?.text("waitingFor") == "download",
                version = json.text("version"),
                gameScreen = stream?.text("screen")?.let { enumOf(it, GameScreen.OTHER) },
            )
        }

        private inline fun <reified E : Enum<E>> enumOf(value: String?, other: E): E =
            enumValues<E>().firstOrNull { value != null && it.name.equals(value, ignoreCase = true) } ?: other

        /** A string field, or null when it is missing, JSON null or blank. */
        private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).takeIf { it.isNotBlank() }
    }
}

/** One game of the PC library as `GET /v1/library` serves it. [cover] is the SHA-256 of its box art. */
data class PcAppGame(val id: String, val name: String, val uuid: String?, val playniteId: String?, val cover: String?, val desktop: Boolean,
    val playnite: PlayniteFacts? = null)

/** The PC game library from the PocketHub PC app. [revision] changes whenever the list or a cover does. */
data class PcAppLibrary(val revision: String, val games: List<PcAppGame>)

/** What force close did: the [process] it ended, or null when only Apollo closed the game, with why in [warning] when the PC says. */
data class PcKillResult(val process: String?, val warning: String? = null)

/** What `GET /v1/events` pushes. */
sealed interface PcAppEvent {
    /** First event on every connection: the full status, so nothing missed while disconnected stays missed. */
    data class Hello(val status: PocketHubPcStatus) : PcAppEvent
    /** Apollo started, paused, resumed or stopped a game. [gameUuid] and [gameName] stay set while paused. */
    data class Stream(val active: Boolean, val gameUuid: String?, val gameName: String?) : PcAppEvent
    /** The PC's game library changed; fetch it again if [revision] isn't the one saved. */
    data class Library(val revision: String) : PcAppEvent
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
    suspend fun launch(token: String, request: PcLaunchRequest): Boolean = throw IOException("This PC app can't start games")
    /** Force closes the game running on the PC: its process, and the app in Apollo. */
    suspend fun kill(token: String): PcKillResult = throw IOException("This PC app can't close games")
    /** The PC game library; null when it still has [revision] (nothing changed). */
    suspend fun library(token: String, revision: String?): PcAppLibrary? = throw IOException("This PC app can't serve the library")
    /** The box art whose SHA-256 is [sha256], checked against it. */
    suspend fun cover(token: String, sha256: String): ByteArray = throw IOException("This PC app can't serve box art")
    /** Listens to the PC's events until the connection ends or the caller is cancelled; throws when it can't connect. */
    suspend fun events(token: String, onEvent: suspend (PcAppEvent) -> Unit): Unit = throw IOException("This PC app can't send events")
    /** Calls off the idle sleep the PC counts down to after a stream. True when one was coming, false when none was. */
    suspend fun cancelSleep(token: String): Boolean
    /** How this handheld reaches the PC: home network, or Tailscale direct or relayed. Null from a PC app too old to say. */
    suspend fun connection(token: String): PcConnection? = null
    /** Asks the PC to forget this handheld (`DELETE /v1/pair`). Returns normally when it did, or already had. */
    suspend fun unpair(token: String)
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
        val sleeps = clock(app?.sleepAt, zone)?.let { " · PC sleeps at $it" }
            ?: if (app?.waitingForDownload == true) " · PC sleeps after its download" else ""
        return when {
            // Apollo answers until the very last second.
            app?.sleeping == true -> PcStatus(PcPower.ON, false, app.apolloProblem(), report, certain = true)
            apolloReady && app?.signedIn == false -> PcStatus(PcPower.ON, true, "Windows waits for a sign-in · start Desktop first", report)
            apolloReady -> PcStatus(PcPower.ON, true, "Apollo is ready to stream$sleeps", report)
            app == null -> null
            app.apolloReady -> PcStatus(PcPower.ON, false, APOLLO_UNREACHABLE, report)
            else -> PcStatus(PcPower.ON, false, app.apolloProblem(), report)
        }
    }

    /** The PC is on, by the PC app or UpSnap, but Apollo doesn't answer this handheld. */
    const val APOLLO_UNREACHABLE = "PC is on, but Apollo can't be reached from here"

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

    /** True when [error] is the line to the PC being down, not something the PC answered. */
    fun lineDown(error: Throwable): Boolean = when (error) {
        is SocketException, is InterruptedIOException, is UnknownHostException, is EOFException -> true
        else -> error is IOException && error.message.orEmpty().contains("unexpected end of stream", ignoreCase = true)
    }

    private val sha256 = Regex("[a-f0-9]{64}")

    /**
     * Reads `GET /v1/library` leniently: entries without an id or a name are skipped, a malformed cover is none. A list
     * the PC couldn't read comes empty with a `problem`; that is a failure, so the games saved here stay.
     */
    fun library(raw: String): PcAppLibrary {
        val json = JSONObject(raw)
        val revision = json.optString("revision").takeIf { !json.isNull("revision") && it.isNotBlank() && it.length <= 128 }
            ?: throw IOException("Your PC sent a game list without a revision")
        when (json.optString("problem").takeIf { !json.isNull("problem") && it.isNotBlank() }) {
            null -> Unit
            "apollo_not_found" -> throw IOException("PocketHub PC can't find Apollo on your PC. Your saved games are kept.")
            else -> throw IOException("PocketHub PC can't read Apollo's game list. Your saved games are kept.")
        }
        val list = json.optJSONArray("games") ?: throw IOException("Your PC sent no game list")
        val seen = HashSet<String>()
        val games = (0 until minOf(list.length(), MAX_GAMES)).mapNotNull { index ->
            val g = list.optJSONObject(index) ?: return@mapNotNull null
            val id = g.optString("id").takeIf { !g.isNull("id") && it.isNotBlank() && it.length <= 300 } ?: return@mapNotNull null
            val name = g.optString("name").takeIf { !g.isNull("name") && it.isNotBlank() && it.length <= 200 } ?: return@mapNotNull null
            if (!seen.add(id)) return@mapNotNull null
            fun text(key: String) = g.optString(key).takeIf { !g.isNull(key) && it.isNotBlank() }
            PcAppGame(id, name, text("uuid"), text("playniteId"), text("cover")?.lowercase()?.takeIf { sha256.matches(it) }, g.optBoolean("desktop"),
                g.optJSONObject("playnite")?.let(::playnite))
        }
        return PcAppLibrary(revision, games)
    }

    /** What Playnite says about a game; missing fields count as unknown. */
    private fun playnite(json: JSONObject): PlayniteFacts {
        val genres = json.optJSONArray("genres")
        return PlayniteFacts(
            installed = json.optBoolean("installed", true),
            installing = json.optBoolean("installing", false),
            playtime = json.optLong("playtimeSec").coerceIn(0, MAX_PLAYTIME_SEC) * 1000,
            lastPlayed = json.optString("lastPlayed").takeIf { !json.isNull("lastPlayed") }
                ?.let { runCatching { OffsetDateTime.parse(it).toInstant().toEpochMilli() }.getOrNull() }?.takeIf { it > 0 },
            genres = (0 until minOf(genres?.length() ?: 0, 12)).map { genres!!.optString(it).trim().take(60) }.filter { it.isNotBlank() },
            source = json.optString("source").takeIf { !json.isNull("source") && it.isNotBlank() }?.take(60),
        )
    }

    /** One server-sent event as a [PcAppEvent]; null for events this handheld doesn't know or can't read. */
    fun event(name: String, data: String): PcAppEvent? = runCatching {
        when (name) {
            "hello" -> PcAppEvent.Hello(PocketHubPcStatus.parse(data))
            "stream" -> JSONObject(data).let { json ->
                val game = json.optJSONObject("game")
                fun text(key: String) = game?.takeIf { !it.isNull(key) }?.optString(key)?.takeIf { it.isNotBlank() }
                PcAppEvent.Stream(json.optBoolean("active", false), text("uuid"), text("name"))
            }
            "library" -> JSONObject(data).optString("revision").takeIf { it.isNotBlank() }?.let { PcAppEvent.Library(it) }
            else -> null
        }
    }.getOrNull()

    /** Reads a server-sent event stream line by line: [line] returns an event once a blank line ends it. */
    class EventReader {
        private var name = "message"
        private val data = StringBuilder()

        fun line(text: String): PcAppEvent? {
            when {
                text.isEmpty() -> {
                    val event = if (data.isEmpty()) null else event(name, data.toString())
                    name = "message"
                    data.setLength(0)
                    return event
                }
                text.startsWith(':') -> Unit
                else -> {
                    val colon = text.indexOf(':')
                    val field = if (colon < 0) text else text.substring(0, colon)
                    val value = if (colon < 0) "" else text.substring(colon + 1).removePrefix(" ")
                    when (field) {
                        "event" -> name = value
                        "data" -> { if (data.isNotEmpty()) data.append('\n'); if (data.length + value.length <= MAX_EVENT) data.append(value) }
                    }
                }
            }
            return null
        }
    }

    const val MAX_GAMES = 5000
    private const val MAX_EVENT = 256 * 1024
    /** A century: enough for any game, and safe to turn into milliseconds. */
    private const val MAX_PLAYTIME_SEC = 100L * 366 * 24 * 3600

    /** The PC removed this handheld, or it was never paired: pair again. */
    class Unpaired : IOException("Your PC doesn't know this handheld any more. Pair again in Settings > Advanced > PocketHub PC.")
    /** No pairing code is showing on the PC, it expired, or it was used. */
    class PairingClosed : IOException("No pairing code is open on your PC. Click Pair a handheld in PocketHub PC, then enter the new code.")
    class WrongCode : IOException("That code is not right. Check the code on your PC and try again.")
    /** The PC app can't start or close games until Apollo's web login is saved in it, or that login stopped working. */
    class NeedsApolloLogin(message: String?) : IOException(message ?: "Click Add login in PocketHub PC's Apollo card and save Apollo's web login first.")
    class NothingRunning : IOException("Nothing is running on your PC.")
    /** The PC app answered with an error; [code] is its error code, [message] its own words. */
    class Refused(val code: String, message: String) : IOException(message)
    /** The PC app predates `POST /v1/sleep/cancel`. */
    class TooOld : IOException("Update PocketHub PC on your PC to stop its sleep from here. Until then, click Keep awake on the PC.")
}

class LivePocketHubPc(private val baseUrl: String, timeoutSeconds: Int = 5, private val client: OkHttpClient = PrivateHttp.client(timeoutSeconds)) : PocketHubPcLink {
    /** The game list and box art can be large: same connect timeout, longer to read. */
    private val bulk = client.newBuilder().readTimeout(20, TimeUnit.SECONDS).callTimeout(60, TimeUnit.SECONDS).build()
    /**
     * The PC answers a launch or force close only once Apollo has started or closed the app, and a frozen process has
     * had its time to end: up to half a minute. An unreachable PC still fails at the ordinary connect timeout.
     */
    private val acting = client.newBuilder().readTimeout(45, TimeUnit.SECONDS).callTimeout(50, TimeUnit.SECONDS).build()
    /** Events keep the line open: the PC sends a ping every 20 s, so 45 s of silence means it is gone. */
    private val listening = client.newBuilder().readTimeout(45, TimeUnit.SECONDS).callTimeout(0, TimeUnit.SECONDS).build()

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
        PrivateHttp.response(acting, call).use { response ->
            val json = response.json()
            when {
                response.code == 202 -> false
                response.code == 200 -> json.optBoolean("alreadyRunning", false)
                else -> throw failure(response.code, json)
            }
        }
    }

    override suspend fun library(token: String, revision: String?): PcAppLibrary? = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(endpoint("/v1/library")).header("Authorization", "Bearer $token")
            .apply { if (revision != null) header("If-None-Match", "\"$revision\"") }.build()
        PrivateHttp.response(bulk, request).use { response ->
            when {
                response.code == 304 -> null
                response.code == 401 -> throw PocketHubPc.Unpaired()
                response.code == 404 -> throw IOException("Update PocketHub PC on your PC to serve the game list")
                !response.isSuccessful -> throw IOException("PocketHub PC answered HTTP ${response.code}")
                else -> PocketHubPc.library(response.body?.byteStream()?.use { String(it.readBytesBounded(8 * 1024 * 1024), Charsets.UTF_8) }.orEmpty())
            }
        }
    }

    override suspend fun kill(token: String): PcKillResult = withContext(Dispatchers.IO) {
        val call = Request.Builder().url(endpoint("/v1/games/kill")).header("Authorization", "Bearer $token")
            .post(ByteArray(0).toRequestBody()).build()
        PrivateHttp.response(acting, call).use { response ->
            val json = response.json()
            if (response.code != 200) throw failure(response.code, json)
            val process = json.optJSONObject("process")?.optString("name")?.takeIf { it.isNotBlank() } ?: "the game"
            PcKillResult(process.takeIf { json.optBoolean("killed", false) }, json.optString("message").takeIf { !json.isNull("message") && it.isNotBlank() })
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

    override suspend fun cover(token: String, sha256: String): ByteArray = withContext(Dispatchers.IO) {
        require(Regex("[a-f0-9]{64}").matches(sha256)) { "Not a box art hash" }
        val request = Request.Builder().url(endpoint("/v1/library/covers/$sha256")).header("Authorization", "Bearer $token").build()
        PrivateHttp.response(bulk, request).use { response ->
            if (response.code == 401) throw PocketHubPc.Unpaired()
            if (!response.isSuccessful) throw IOException("PocketHub PC answered HTTP ${response.code}")
            val bytes = response.body?.byteStream()?.use { it.readBytesBounded(PcLibraryContract.MAX_IMAGE) } ?: throw IOException("Empty box art")
            if (PcLibraryContract.sha256(bytes) != sha256) throw IOException("Box art didn't match its hash")
            bytes
        }
    }

    override suspend fun events(token: String, onEvent: suspend (PcAppEvent) -> Unit): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(endpoint("/v1/events")).header("Authorization", "Bearer $token")
            .header("Accept", "text/event-stream").header("Cache-Control", "no-store").build()
        val call = listening.newCall(request)
        coroutineScope {
            // Reading blocks: cancelling the call is what ends it when the caller is cancelled.
            val closer = launch { try { awaitCancellation() } finally { call.cancel() } }
            try {
                call.execute().use { response ->
                    if (response.code == 401) throw PocketHubPc.Unpaired()
                    if (!response.isSuccessful) throw IOException("PocketHub PC answered HTTP ${response.code}")
                    val source = response.body?.source() ?: throw IOException("Empty event stream")
                    val reader = PocketHubPc.EventReader()
                    while (true) {
                        val line = try { source.readUtf8LineStrict(256L * 1024) } catch (_: EOFException) { break }
                        reader.line(line)?.let { onEvent(it) }
                    }
                }
            } finally {
                closer.cancel()
            }
        }
    }

    override suspend fun cancelSleep(token: String): Boolean = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(endpoint("/v1/sleep/cancel")).header("Authorization", "Bearer $token")
            .post(ByteArray(0).toRequestBody()).build()
        PrivateHttp.response(client, request).use { response ->
            when {
                response.code == 401 -> throw PocketHubPc.Unpaired()
                response.code == 404 || response.code == 405 -> throw PocketHubPc.TooOld()
                !response.isSuccessful -> throw IOException("PocketHub PC answered HTTP ${response.code}")
            }
            val raw = response.body?.byteStream()?.use { String(it.readBytesBounded(4_096), Charsets.UTF_8) }.orEmpty()
            runCatching { JSONObject(raw).optBoolean("cancelled", true) }.getOrDefault(true)
        }
    }

    override suspend fun connection(token: String): PcConnection? = withContext(Dispatchers.IO) {
        val local = AtomicReference<InetAddress?>()
        val watching = client.newBuilder().addNetworkInterceptor { chain ->
            local.set(chain.connection()?.socket()?.localAddress)
            chain.proceed(chain.request())
        }.build()
        val request = Request.Builder().url(endpoint("/v1/connection")).header("Authorization", "Bearer $token").header("Cache-Control", "no-store").build()
        PrivateHttp.response(watching, request).use { response ->
            when {
                response.code == 401 -> throw PocketHubPc.Unpaired()
                response.code == 404 -> null
                !response.isSuccessful -> throw IOException("PocketHub PC answered HTTP ${response.code}")
                else -> response.json().let { json ->
                    PcConnection.of(json.optString("path"), json.optString("relayRegion").takeIf { !json.isNull("relayRegion") }, local.get())
                }
            }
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

    override suspend fun unpair(token: String): Unit = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(endpoint("/v1/pair")).header("Authorization", "Bearer $token").delete().build()
        PrivateHttp.response(client, request).use { response ->
            // 401: the PC had already removed this handheld, which is what we wanted.
            if (!response.isSuccessful && response.code != 401) throw IOException("PocketHub PC answered HTTP ${response.code}")
        }
    }
}
