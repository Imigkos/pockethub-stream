package com.pockethub.launcher.data

import org.json.JSONObject

/**
 * The stream values that change with the network or the game: resolution, frame rate, bitrate and [upscaler].
 * With an upscaler on, the PC streams at [upscaleSource] (720p, 540p or 360p) and the handheld upscales it with SGSR or
 * FSR 1; the chosen [resolution] is kept for when it is turned off again.
 */
data class StreamPreset(val resolution: String, val fps: Int, val bitrateMbps: Int, val upscaler: Upscaler = Upscaler.OFF,
    val upscaleSource: String = UPSCALE_RESOLUTION) {
    /** Any upscaler is on. */
    val upscale: Boolean get() = upscaler != Upscaler.OFF
    fun valid() = StreamQuality.validResolution(resolution) && fps in StreamQuality.FRAME_RATES && StreamQuality.validBitrate(bitrateMbps)
    /** The resolution the PC streams at: [upscaleSource] while upscaling. */
    fun streamResolution() = if (upscale) upscaleSource else resolution
    /** Short words for a chip or a line, such as "720p · 60 fps · 10 Mbps". */
    fun label() = listOf(resolutionLabel(), StreamQuality.fpsLabel(fps), StreamQuality.bitrateLabel(bitrateMbps)).joinToString(" · ")
    fun resolutionLabel() = if (upscale) "${StreamQuality.resolutionLabel(upscaleSource)} · ${upscaler.label}" else StreamQuality.resolutionLabel(resolution)
    companion object {
        /** Upscaling streams at this size by default, so Apollo's virtual display renders at 720p on the PC too. */
        const val UPSCALE_RESOLUTION = "1280x720"
        /** The sizes upscaling can stream at: 720p, and 540p and 360p (exactly 2x and 3x to a 1080p screen) for weak connections. */
        val UPSCALE_SOURCES = listOf("1280x720", "960x540", "640x360")
    }
}

/** How the handheld upscales a 720p stream to its screen: off, Snapdragon GSR 1, or AMD FSR 1 (EASU + RCAS). */
enum class Upscaler(val label: String) {
    OFF("Off"), SGSR("SGSR"), FSR("FSR");
    companion object {
        /** A saved value: a name, or true / false from before FSR (true was SGSR). */
        fun parse(value: Any?): Upscaler = when (value) {
            true -> SGSR
            is String -> entries.firstOrNull { it.name == value } ?: if (value == "true") SGSR else OFF
            else -> OFF
        }
    }
}

/** RCAS sharpness for FSR, 0 (none) to 10 (strongest). */
object Sharpness {
    const val MIN = 0
    const val MAX = 10
    const val DEFAULT = 8
}

/** Which preset a stream uses: the one for the network the PC was found on, or always one of them. */
enum class StreamPresetMode { AUTO, HOME, REMOTE }

/** A quick-settings value on a game's page. */
enum class StreamField { RESOLUTION, FPS, BITRATE, UPSCALE }

/**
 * Per-game stream values, kept separately for home and remote so a game tuned for Wi-Fi at home doesn't
 * overload Tailscale away from it. Stored as one JSON object keyed by "HOME|game" or "REMOTE|game".
 */
object StreamProfiles {
    private const val MAX = 400
    private const val FLIP = "FLIP|"

    /** The game's key: Apollo's app UUID when known, else its name (Desktop has no UUID). */
    fun gameKey(appUuid: String?, appName: String): String = (appUuid?.takeIf { it.isNotBlank() } ?: appName).trim().lowercase()
    fun key(location: PlayLocation, game: String) = "${location.name}|$game"

    fun decode(raw: String?): Map<String, StreamPreset> = runCatching {
        if (raw.isNullOrBlank()) return emptyMap()
        val json = JSONObject(raw)
        json.keys().asSequence().mapNotNull { key ->
            val o = json.optJSONObject(key) ?: return@mapNotNull null
            StreamPreset(o.optString("r"), o.optInt("f", -1), o.optInt("b", -1), Upscaler.parse(o.opt("u")), o.optString("s").takeIf { it in StreamPreset.UPSCALE_SOURCES } ?: StreamPreset.UPSCALE_RESOLUTION).takeIf { it.valid() }?.let { key to it }
        }.toMap()
    }.getOrDefault(emptyMap())

    /** The A/B X/Y swap key of [game]: one per game, the same at home and away. */
    fun flipKey(game: String) = "$FLIP$game"

    /** Per-game A/B X/Y swap choices kept in the same JSON, keyed by [flipKey]; a game without one follows Settings. */
    fun decodeFlips(raw: String?): Map<String, Boolean> = runCatching {
        if (raw.isNullOrBlank()) return emptyMap()
        val json = JSONObject(raw)
        json.keys().asSequence().filter { it.startsWith(FLIP) }.mapNotNull { key ->
            json.optJSONObject(key)?.takeIf { it.has("x") }?.let { key to it.optBoolean("x") }
        }.toMap()
    }.getOrDefault(emptyMap())

    fun encode(profiles: Map<String, StreamPreset>, flips: Map<String, Boolean> = emptyMap()): String = JSONObject().apply {
        profiles.entries.toList().takeLast(MAX).forEach { (key, p) -> put(key, JSONObject().put("r", p.resolution).put("f", p.fps).put("b", p.bitrateMbps).apply { if (p.upscale) put("u", p.upscaler.name); if (p.upscaleSource != StreamPreset.UPSCALE_RESOLUTION) put("s", p.upscaleSource) }) }
        flips.entries.toList().takeLast(MAX).forEach { (key, on) -> put(key, JSONObject().put("x", on)) }
    }.toString()

    /** [preset] with [field] stepped by [by] through the same choices as the Settings rows (Upscale: Off, SGSR, FSR); while upscaling, resolution steps the upscale source (720p, 540p, 360p). */
    fun step(preset: StreamPreset, field: StreamField, by: Int, settings: HubSettings): StreamPreset = when (field) {
        StreamField.UPSCALE -> preset.copy(upscaler = StreamQuality.step(Upscaler.entries, preset.upscaler, by))
        StreamField.RESOLUTION -> if (preset.upscale) preset.copy(upscaleSource = StreamQuality.step(StreamPreset.UPSCALE_SOURCES, preset.upscaleSource, by)) else preset.copy(resolution = StreamQuality.step(StreamQuality.QUICK_RESOLUTIONS, preset.resolution, by))
        StreamField.FPS -> preset.copy(fps = StreamQuality.step(StreamQuality.FRAME_RATES, preset.fps, by))
        StreamField.BITRATE -> preset.copy(bitrateMbps = StreamQuality.step(StreamQuality.bitrateChoices(settings.streamCustomBitrate), preset.bitrateMbps, by))
    }
}
