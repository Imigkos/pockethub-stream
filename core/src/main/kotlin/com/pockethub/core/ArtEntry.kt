package com.pockethub.core

import java.util.UUID

data class ArtEntry(val hostUuid: String?, val hostName: String?, val appUuid: String?, val appId: Int?, val appName: String?) {
    val title: String get() = appName ?: "PC game"

    /** The same line-based format Apollo exports and Artemis reads; parse(toArt()) round-trips. */
    fun toArt(): String = buildString {
        hostUuid?.let { append("[host_uuid] ").append(it).append('\n') }
        hostName?.let { append("[host_name] ").append(it).append('\n') }
        appUuid?.let { append("[app_uuid] ").append(it).append('\n') }
        appId?.let { append("[app_id] ").append(it).append('\n') }
        appName?.let { append("[app_name] ").append(it).append('\n') }
    }

    /** A launch file for another app on the same Apollo host, such as one Playnite game. */
    fun forApp(appUuid: String, appName: String): ArtEntry {
        val name = appName.replace(Regex("\\s+"), " ").trim()
        require(name.isNotEmpty() && name.length <= 200) { "Invalid game name" }
        return parse(ArtEntry(hostUuid, hostName, appUuid.uppercase(), null, name).toArt())
    }

    companion object {
        const val MAX_BYTES = 65_536
        /** Upstream ShortcutTrampoline/ShortcutHelper format; preserve the imported bytes for handoff. */
        fun parse(text: String): ArtEntry {
            require(text.toByteArray(Charsets.UTF_8).size <= MAX_BYTES) { ".art file exceeds 64 KiB" }
            val fields = linkedMapOf<String, String>()
            text.removePrefix("\uFEFF").lineSequence().forEachIndexed { index, raw ->
                val line = raw.trim()
                if (line.isEmpty() || line.startsWith('#')) return@forEachIndexed
                val match = Regex("^\\[([a-z_]+)] +(.+)$").matchEntire(line)
                    ?: throw IllegalArgumentException("Invalid .art line ${index + 1}; expected [key] value")
                val (key, value) = match.destructured
                require(!fields.containsKey(key)) { "Duplicate .art key: $key" }
                fields[key] = value.trim()
            }
            fun uuid(key: String): String? = fields[key]?.also {
                require(Regex("[0-9a-fA-F]{8}(-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}").matches(it)) { "Invalid $key" }
                UUID.fromString(it)
            }
            val host = uuid("host_uuid")
            val app = uuid("app_uuid")
            val appId = fields["app_id"]?.let { it.toIntOrNull()?.takeIf { id -> id > 0 }
                ?: throw IllegalArgumentException("Invalid app_id") }
            require(host != null || !fields["host_name"].isNullOrBlank()) { "Missing host_uuid or host_name" }
            require(app != null || appId != null || !fields["app_name"].isNullOrBlank()) { "Missing app_uuid, app_id or app_name" }
            return ArtEntry(host, fields["host_name"], app, appId, fields["app_name"])
        }
    }
}
