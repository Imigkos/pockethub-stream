package com.pockethub.launcher.data

import com.pockethub.core.DemoScenario
import com.pockethub.core.PrivateEndpoints
import com.pockethub.core.ConnectionMode
import org.json.JSONObject

enum class WakeBackend { UPSNAP, BRIDGE }
enum class PlayLocation { HOME, REMOTE }
/** Where PocketHub opens when it starts. [LAST_GAME] resumes the last game once per device boot, then opens Home. Stored by name. */
enum class StartupPage(val title: String) {
    HOME("Home"), APPS("Apps"), EMULATION("Emulation"), PC_GAMES("PC games"), LAST_GAME("Resume last game");
    fun step(by: Int) = entries[Math.floorMod(ordinal + by.coerceIn(-1, 1), entries.size)]
}
/** Stored by name, so new themes are appended and an unknown name falls back to Midnight. */
enum class ConsoleTheme { MIDNIGHT, GLACIER, EMBER, AMOLED, NEON, PHOSPHOR, DOT_MATRIX, PAPER, SAKURA, MOSS, ABYSS, SUNSET, CRIMSON, GRAPE, MOCHA, VOLT,
    PRISM, BLUEPRINT, CARTRIDGE, AURORA, WOLF_SCHOOL, SEASIDE_TOWN, NIGHT_CITY, ONE_RING, HALLOWNEST }
data class HubSettings(
    val demo: Boolean = true,
    val scenario: DemoScenario = DemoScenario.WAKING,
    val readinessUrl: String = "",
    val upsnapUrl: String = "http://100.96.25.125:8091",
    val deviceId: String = "",
    val upsnapVersion: String = "",
    val bridgeUrl: String = "",
    val backend: WakeBackend = WakeBackend.UPSNAP,
    val timeoutSeconds: Int = 90,
    val pollSeconds: Int = 2,
    val requestSeconds: Int = 5,
    val updateUrl: String = "",
    val location: PlayLocation = PlayLocation.REMOTE,
    val homeReadinessUrl: String = "",
    val homeUpsnapUrl: String = "",
    val connectionMode: ConnectionMode = ConnectionMode.AUTO,
    val theme: ConsoleTheme = ConsoleTheme.MIDNIGHT,
    val keepAwake: Boolean = false,
    val reducedMotion: Boolean = false,
    val checkUpdatesOnStart: Boolean = true,
    val artworkDimPercent: Int = 50,
    val navigationSounds: Boolean = true,
    /** Built-in stream: "native" (this screen), a preset or a custom WIDTHxHEIGHT. */
    val streamResolution: String = StreamQuality.DEFAULT_RESOLUTION,
    /** Frames per second; 0 follows this screen's refresh rate. */
    val streamFps: Int = StreamQuality.DEFAULT_FPS,
    /** 0 picks a bitrate from the resolution and frame rate. */
    val streamBitrateMbps: Int = 0,
    val streamStats: Boolean = false,
    val streamCodec: String = "auto",
    val streamHostAudio: Boolean = false,
    val streamFlipButtons: Boolean = false,
    /** Android key code of the controller button that opens the in-stream quick menu; 0 for none. */
    val streamMenuKey: Int = 0,
    /** The last custom resolution typed (WIDTHxHEIGHT), kept as its own choice on the Resolution row; blank for none. */
    val streamCustomResolution: String = "",
    /** The last custom bitrate typed, kept as its own choice on the Bitrate row; 0 for none. */
    val streamCustomBitrate: Int = 0,
    /** The Remote (Tailscale) preset; the stream* resolution, frame rate and bitrate above are the Home Wi-Fi preset. */
    val remoteResolution: String = "1280x720",
    val remoteFps: Int = StreamQuality.DEFAULT_FPS,
    val remoteBitrateMbps: Int = 10,
    /** Upscaling per preset (Off, SGSR or FSR 1): streams at 720p and upscales on the handheld. */
    val streamUpscaler: Upscaler = Upscaler.OFF,
    val remoteUpscaler: Upscaler = Upscaler.OFF,
    /** FSR's RCAS sharpness, [Sharpness.MIN] (none) to [Sharpness.MAX]. */
    val streamSharpness: Int = Sharpness.DEFAULT,
    /** What the PC streams at while upscaling: one of [StreamPreset.UPSCALE_SOURCES]. */
    val streamUpscaleSource: String = StreamPreset.UPSCALE_RESOLUTION,
    /** Auto uses the preset for the network the PC was found on. */
    val streamPresetMode: StreamPresetMode = StreamPresetMode.AUTO,
    /** The held buttons that open PocketHub's quick panel over any app (needs PocketHub controls in Accessibility). */
    val systemCombo: SystemCombo = SystemCombo.SELECT_START,
    /** PocketHub's own lock screen when the screen turns off. */
    val lockScreen: Boolean = true,
    /** The recent apps key opens PocketHub's switcher instead of Android's. */
    val replaceRecents: Boolean = true,
    val startupPage: StartupPage = StartupPage.HOME,
    /** The PocketHub PC app's port; its address is each route's PC address on this port. */
    val pcAppPort: Int = PocketHubPc.DEFAULT_PORT,
    /** With PocketHub PC paired: start the game on the PC first, at the stream's size, and open the stream once it is up. */
    val pcStartFirst: Boolean = true,
    /** Interface sound volume in percent (10–100, steps of 10); [navigationSounds] turns them off. */
    val uiSoundVolume: Int = 70,
    /** Bad connection mode: the stream lowers its bitrate on its own when frames keep getting lost, per network. */
    val streamBadConnection: Boolean = false,
) {
    fun preset(target: PlayLocation): StreamPreset =
        if (target == PlayLocation.HOME) StreamPreset(streamResolution, streamFps, streamBitrateMbps, streamUpscaler, streamUpscaleSource)
        else StreamPreset(remoteResolution, remoteFps, remoteBitrateMbps, remoteUpscaler, streamUpscaleSource)
    fun withPreset(target: PlayLocation, p: StreamPreset): HubSettings =
        if (target == PlayLocation.HOME) copy(streamResolution = p.resolution, streamFps = p.fps, streamBitrateMbps = p.bitrateMbps, streamUpscaler = p.upscaler, streamUpscaleSource = p.upscaleSource)
        else copy(remoteResolution = p.resolution, remoteFps = p.fps, remoteBitrateMbps = p.bitrateMbps, remoteUpscaler = p.upscaler, streamUpscaleSource = p.upscaleSource)
    /** The preset a stream uses now, given the route the PC was last found on ([found], null before any check). */
    fun presetLocation(found: PlayLocation?): PlayLocation = when (streamPresetMode) {
        StreamPresetMode.AUTO -> found ?: location
        StreamPresetMode.HOME -> PlayLocation.HOME
        StreamPresetMode.REMOTE -> PlayLocation.REMOTE
    }
    fun activeProfile(target: PlayLocation = location): HubSettings = copy(location = target,
        readinessUrl = if (target == PlayLocation.HOME) homeReadinessUrl else readinessUrl,
        upsnapUrl = if (target == PlayLocation.HOME) homeUpsnapUrl.ifBlank { upsnapUrl } else upsnapUrl)
    /** The PocketHub PC app's address on this route (use on an [activeProfile]); blank without a PC address. */
    fun pcAppUrl(): String = PocketHubPc.baseUrl(readinessUrl, pcAppPort)
    fun validate() {
        listOf(readinessUrl, upsnapUrl, homeReadinessUrl, homeUpsnapUrl, bridgeUrl, updateUrl).filter { it.isNotBlank() }.forEach { PrivateEndpoints.parse(it) }
        require(timeoutSeconds in 5..300) { "Timeout must be 5–300 seconds" }
        require(pollSeconds in 1..10) { "Poll interval must be 1–10 seconds" }
        require(requestSeconds in 1..15) { "Request timeout must be 1–15 seconds" }
        require(artworkDimPercent in 20..85) { "Artwork dimming must be 20–85 percent" }
        require(StreamQuality.validResolution(streamResolution)) { "Unsupported stream resolution" }
        require(streamFps in StreamQuality.FRAME_RATES) { "Unsupported stream frame rate" }
        require(StreamQuality.validBitrate(streamBitrateMbps)) { "Unsupported stream bitrate" }
        require(preset(PlayLocation.REMOTE).valid()) { "Unsupported remote stream preset" }
        require(pcAppPort in 1..65535) { "PC app port must be 1–65535" }
        require(deviceId.isBlank() || Regex("[a-zA-Z0-9_-]{1,80}").matches(deviceId)) { "Invalid UpSnap device ID" }
    }
    fun json() = JSONObject().apply {
        put("demo", demo); put("scenario", scenario.name); put("readinessUrl", readinessUrl)
        put("upsnapUrl", upsnapUrl); put("deviceId", deviceId); put("upsnapVersion", upsnapVersion)
        put("bridgeUrl", bridgeUrl); put("backend", backend.name); put("timeoutSeconds", timeoutSeconds)
        put("pollSeconds", pollSeconds); put("requestSeconds", requestSeconds); put("updateUrl", updateUrl)
        put("location", location.name); put("homeReadinessUrl", homeReadinessUrl); put("homeUpsnapUrl", homeUpsnapUrl)
        put("connectionMode", connectionMode.name); put("theme", theme.name); put("keepAwake", keepAwake)
        put("reducedMotion", reducedMotion); put("checkUpdatesOnStart", checkUpdatesOnStart)
        put("artworkDimPercent", artworkDimPercent)
        put("navigationSounds", navigationSounds); put("uiSoundVolume", uiSoundVolume)
        put("streamResolution", streamResolution); put("streamFps", streamFps); put("streamBitrateMbps", streamBitrateMbps)
        put("streamCustomResolution", streamCustomResolution); put("streamCustomBitrate", streamCustomBitrate)
        put("streamStats", streamStats); put("streamBadConnection", streamBadConnection)
        put("streamCodec", streamCodec); put("streamHostAudio", streamHostAudio); put("streamFlipButtons", streamFlipButtons); put("streamMenuKey", streamMenuKey)
        put("remoteResolution", remoteResolution); put("remoteFps", remoteFps); put("remoteBitrateMbps", remoteBitrateMbps)
        put("streamUpscaler", streamUpscaler.name); put("remoteUpscaler", remoteUpscaler.name); put("streamSharpness", streamSharpness); put("streamUpscaleSource", streamUpscaleSource)
        put("streamPresetMode", streamPresetMode.name)
        put("startupPage", startupPage.name)
        put("pcAppPort", pcAppPort); put("pcStartFirst", pcStartFirst)
        put("systemCombo", systemCombo.name); put("lockScreen", lockScreen); put("replaceRecents", replaceRecents)
    }.toString()
    companion object {
        fun fromJson(raw: String?): HubSettings = runCatching {
            if (raw == null) return HubSettings()
            val j = JSONObject(raw)
            HubSettings(j.optBoolean("demo", true), DemoScenario.valueOf(j.optString("scenario", "WAKING")),
                j.optString("readinessUrl"), j.optString("upsnapUrl", "http://100.96.25.125:8091"),
                j.optString("deviceId"), j.optString("upsnapVersion"), j.optString("bridgeUrl"),
                WakeBackend.valueOf(j.optString("backend", "UPSNAP")), j.optInt("timeoutSeconds", 90),
                j.optInt("pollSeconds", 2), j.optInt("requestSeconds", 5), j.optString("updateUrl"),
                PlayLocation.valueOf(j.optString("location", "REMOTE")), j.optString("homeReadinessUrl"), j.optString("homeUpsnapUrl"),
                runCatching { ConnectionMode.valueOf(j.optString("connectionMode", "AUTO")) }.getOrDefault(ConnectionMode.AUTO),
                runCatching { ConsoleTheme.valueOf(j.optString("theme", "MIDNIGHT")) }.getOrDefault(ConsoleTheme.MIDNIGHT),
                j.optBoolean("keepAwake", false), j.optBoolean("reducedMotion", false), j.optBoolean("checkUpdatesOnStart", true),
                j.optInt("artworkDimPercent", 50).coerceIn(20, 85), j.optBoolean("navigationSounds", true),
                j.optString("streamResolution", StreamQuality.DEFAULT_RESOLUTION).takeIf { StreamQuality.validResolution(it) } ?: StreamQuality.DEFAULT_RESOLUTION,
                j.optInt("streamFps", StreamQuality.DEFAULT_FPS).takeIf { it in StreamQuality.FRAME_RATES } ?: StreamQuality.DEFAULT_FPS,
                j.optInt("streamBitrateMbps", 0).takeIf { StreamQuality.validBitrate(it) } ?: 0,
                j.optBoolean("streamStats", false),
                streamCodec = j.optString("streamCodec").takeIf { it in StreamQuality.CODECS } ?: "auto",
                streamHostAudio = j.optBoolean("streamHostAudio", false),
                streamFlipButtons = j.optBoolean("streamFlipButtons", false),
                streamMenuKey = j.optInt("streamMenuKey", 0).coerceIn(0, 1_000),
                streamCustomResolution = j.optString("streamCustomResolution").takeIf { it.isNotEmpty() && it != StreamQuality.NATIVE && StreamQuality.validResolution(it) } ?: "",
                streamCustomBitrate = j.optInt("streamCustomBitrate", 0).takeIf { it in 1..500 } ?: 0,
                // Saved before FSR: streamUpscale was On / Off, and On meant SGSR.
                streamUpscaler = Upscaler.parse(j.opt("streamUpscaler") ?: j.opt("streamUpscale")),
                streamSharpness = j.optInt("streamSharpness", Sharpness.DEFAULT).coerceIn(Sharpness.MIN, Sharpness.MAX),
                streamUpscaleSource = j.optString("streamUpscaleSource").takeIf { it in StreamPreset.UPSCALE_SOURCES } ?: StreamPreset.UPSCALE_RESOLUTION)
                .let { s ->
                    // Settings saved before the custom choice was kept: the active custom value becomes the saved one.
                    s.copy(streamCustomResolution = s.streamCustomResolution.ifEmpty { s.streamResolution.takeIf { it !in StreamQuality.RESOLUTIONS }.orEmpty() },
                        streamCustomBitrate = if (s.streamCustomBitrate == 0 && s.streamBitrateMbps !in StreamQuality.BITRATES) s.streamBitrateMbps else s.streamCustomBitrate)
                }
                .let { s ->
                    // Settings saved before presets: the Remote preset starts as the values in use, so nothing changes until it's edited.
                    val remote = if (!j.has("remoteResolution")) s.preset(PlayLocation.HOME)
                        else StreamPreset(j.optString("remoteResolution"), j.optInt("remoteFps", -1), j.optInt("remoteBitrateMbps", -1), Upscaler.parse(j.opt("remoteUpscaler") ?: j.opt("remoteUpscale")), s.streamUpscaleSource)
                    s.withPreset(PlayLocation.REMOTE, if (remote.valid()) remote else HubSettings().preset(PlayLocation.REMOTE)).copy(
                        streamPresetMode = runCatching { StreamPresetMode.valueOf(j.optString("streamPresetMode", "AUTO")) }.getOrDefault(StreamPresetMode.AUTO))
                }
                .copy(startupPage = StartupPage.entries.firstOrNull { it.name == j.optString("startupPage") } ?: StartupPage.HOME)
                .copy(systemCombo = runCatching { SystemCombo.valueOf(j.optString("systemCombo", "SELECT_START")) }.getOrDefault(SystemCombo.SELECT_START),
                    lockScreen = j.optBoolean("lockScreen", true), replaceRecents = j.optBoolean("replaceRecents", true))
                .copy(pcAppPort = j.optInt("pcAppPort", PocketHubPc.DEFAULT_PORT).takeIf { it in 1..65535 } ?: PocketHubPc.DEFAULT_PORT,
                    pcStartFirst = j.optBoolean("pcStartFirst", true))
                .copy(uiSoundVolume = (j.optInt("uiSoundVolume", 70) / 10 * 10).coerceIn(10, 100),
                    streamBadConnection = j.optBoolean("streamBadConnection", false))
        }.getOrDefault(HubSettings())
    }
}
/** The choices the stream Settings rows step through, with the values the built-in client stores. */
object StreamQuality {
    const val NATIVE = "native"
    const val DEFAULT_RESOLUTION = NATIVE
    const val DEFAULT_FPS = 60
    val RESOLUTIONS = listOf(NATIVE, "1280x720", "1920x1080", "2560x1440", "3840x2160")
    /** 0 follows this screen's refresh rate. */
    val FRAME_RATES = listOf(0, 30, 60, 90, 120, 144)
    val BITRATES = listOf(0, 5, 10, 15, 20, 30, 40, 50, 80, 100, 150)
    val CODECS = listOf("auto", "neverh265", "forceh265", "forceav1")
    private val SIZE = Regex("(\\d{3,4})x(\\d{3,4})")

    fun validResolution(value: String) = value == NATIVE || SIZE.matchEntire(value)?.destructured?.let { (w, h) -> w.toInt() in 320..7680 && h.toInt() in 240..4320 } == true
    fun validBitrate(mbps: Int) = mbps in 0..500
    /** Reads what a person typed, such as "2400x1080", "2400 x 1080" or "native". */
    fun parseResolution(text: String): String {
        val clean = text.trim().lowercase().replace(Regex("\\s+"), "").replace('×', 'x').replace('*', 'x')
        if (clean == NATIVE) return NATIVE
        val match = SIZE.matchEntire(clean) ?: throw IllegalArgumentException("Enter width x height, such as 2400x1080")
        val (w, h) = match.destructured.toList().map { it.toInt() }
        require(w in 320..7680 && h in 240..4320) { "Use a width of 320 to 7680 and a height of 240 to 4320" }
        // Video encoders want even sizes.
        return "${w - w % 2}x${h - h % 2}"
    }
    fun parseBitrate(text: String): Int {
        val mbps = text.trim().lowercase().removeSuffix("mbps").trim().toIntOrNull() ?: throw IllegalArgumentException("Enter a whole number of Mbps, such as 35")
        require(mbps in 1..500) { "Use 1 to 500 Mbps" }
        return mbps
    }
    fun resolutionLabel(value: String) = when (value) {
        NATIVE -> "Native"; "640x360" -> "360p"; "960x540" -> "540p"; "1280x720" -> "720p"; "1920x1080" -> "1080p"; "2560x1440" -> "1440p"; "3840x2160" -> "4K"; else -> value
    }
    fun fpsLabel(fps: Int) = if (fps == 0) "Native" else "$fps fps"
    fun bitrateLabel(mbps: Int) = if (mbps == 0) "Auto" else "$mbps Mbps"
    /** A button's name from its Android key code, such as "L2" or "Select". */
    fun keyLabel(code: Int): String {
        if (code == 0) return "Off"
        val name = android.view.KeyEvent.keyCodeToString(code).removePrefix("KEYCODE_").removePrefix("BUTTON_")
        return when (name) {
            "MODE" -> "Home / Guide"; "THUMBL" -> "L3"; "THUMBR" -> "R3"; "SELECT" -> "Select"; "START" -> "Start"; "BACK" -> "Back"
            else -> name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() }.let { if (it.length <= 3) it.uppercase() else it }
        }
    }
    fun codecLabel(value: String) = when (value) { "neverh265" -> "H.264"; "forceh265" -> "HEVC"; "forceav1" -> "AV1"; else -> "Auto" }
    /** The Resolution row's choices: the presets, then the saved custom size if there is one. */
    /** A game page's resolution choices. */
    val QUICK_RESOLUTIONS = listOf("1280x720", "1920x1080", "2560x1440", NATIVE)
    /** A game page's bitrate slider range, in steps of [SLIDER_STEP]. */
    const val SLIDER_MIN = 5
    const val SLIDER_MAX = 150
    const val SLIDER_STEP = 5
    fun resolutionChoices(custom: String) = if (custom.isEmpty()) RESOLUTIONS else RESOLUTIONS + custom
    /** The Bitrate row's choices: the presets, then the saved custom bitrate if there is one. */
    fun bitrateChoices(custom: Int) = if (custom == 0 || custom in BITRATES) BITRATES else BITRATES + custom
        /** ◀▶ on a row: a custom value not in [options] steps from the start of the list. */
    fun <T> step(options: List<T>, current: T, by: Int): T {
        val at = options.indexOf(current)
        return if (at < 0) options[if (by > 0) 0 else options.size - 1] else options[Math.floorMod(at + by, options.size)]
    }
}

/** Held combos that can open the quick panel. Key codes are Android's gamepad codes (L1 102, L3 106, R3 107, Start 108, Select 109). */
enum class SystemCombo(val label: String, val keys: Set<Int>) {
    SELECT_START("Hold Select + Start", setOf(109, 108)),
    SELECT_L1("Hold Select + L1", setOf(109, 102)),
    L3_R3("Hold L3 + R3", setOf(106, 107)),
    OFF("Off", emptySet())
}
