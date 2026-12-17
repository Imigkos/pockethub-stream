package com.pockethub.launcher.data

import org.json.JSONObject

/** The three stream values that change with the network or the game: resolution, frame rate and bitrate. */
data class StreamPreset(val resolution: String, val fps: Int, val bitrateMbps: Int) {
    fun valid() = StreamQuality.validResolution(resolution) && fps in StreamQuality.FRAME_RATES && StreamQuality.validBitrate(bitrateMbps)
    /** Short words for a chip or a line, such as "720p · 60 fps · 10 Mbps". */
    fun label() = listOf(StreamQuality.resolutionLabel(resolution), StreamQuality.fpsLabel(fps), StreamQuality.bitrateLabel(bitrateMbps)).joinToString(" · ")
}

/** Which preset a stream uses: the one for the network the PC was found on, or always one of them. */
enum class StreamPresetMode { AUTO, HOME, REMOTE }

/** A quick-settings value on a game's page. */
enum class StreamField { RESOLUTION, FPS, BITRATE }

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
            StreamPreset(o.optString("r"), o.optInt("f", -1), o.optInt("b", -1)).takeIf { it.valid() }?.let { key to it }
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
        profiles.entries.toList().takeLast(MAX).forEach { (key, p) -> put(key, JSONObject().put("r", p.resolution).put("f", p.fps).put("b", p.bitrateMbps)) }
        flips.entries.toList().takeLast(MAX).forEach { (key, on) -> put(key, JSONObject().put("x", on)) }
    }.toString()

    /** [preset] with [field] stepped by [by] through the same choices as the Settings rows. */
    fun step(preset: StreamPreset, field: StreamField, by: Int, settings: HubSettings): StreamPreset = when (field) {
        StreamField.RESOLUTION -> preset.copy(resolution = StreamQuality.step(StreamQuality.resolutionChoices(settings.streamCustomResolution), preset.resolution, by))
        StreamField.FPS -> preset.copy(fps = StreamQuality.step(StreamQuality.FRAME_RATES, preset.fps, by))
        StreamField.BITRATE -> preset.copy(bitrateMbps = StreamQuality.step(StreamQuality.bitrateChoices(settings.streamCustomBitrate), preset.bitrateMbps, by))
    }
}
