package com.pockethub.launcher.platform

import org.json.JSONArray

enum class AppShelf(val title: String) { ALL("All apps"), PINNED("Pinned"), RECENT("Recent") }

fun shelfApps(apps: List<InstalledApp>, pins: Set<String>, recent: List<String>, shelf: AppShelf): List<InstalledApp> = when (shelf) {
    AppShelf.ALL -> apps
    AppShelf.PINNED -> apps.filter { it.component in pins }
    AppShelf.RECENT -> {
        val installed = apps.associateBy { it.component }
        recent.distinct().mapNotNull(installed::get)
    }
}

internal object AppHistory {
    const val LIMIT = 12
    fun decode(raw: String?): List<String> = runCatching {
        if (raw == null || raw.length > 32_768) return emptyList()
        val entries = JSONArray(raw)
        (0 until minOf(entries.length(), LIMIT)).mapNotNull { index ->
            entries.optString(index).takeIf { valid(it) }
        }.distinct()
    }.getOrDefault(emptyList())
    fun record(previous: List<String>, component: String): List<String> {
        require(valid(component)) { "Invalid app entry" }
        return (listOf(component) + previous).filter(::valid).distinct().take(LIMIT)
    }
    private fun valid(component: String) = component.length in 3..512 && component.count { it == '/' } == 1 && component.none { it.isWhitespace() || it.isISOControl() }
}
