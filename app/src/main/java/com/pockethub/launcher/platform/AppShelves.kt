package com.pockethub.launcher.platform

import org.json.JSONArray

enum class AppShelf(val title: String) { ALL("All apps"), PINNED("Pinned"), RECENT("Recent") }

fun shelfApps(apps: List<InstalledApp>, pins: Set<String>, recent: List<String>, shelf: AppShelf, pinOrder: List<String> = emptyList()): List<InstalledApp> = when (shelf) {
    AppShelf.ALL -> apps
    AppShelf.PINNED -> orderedPinnedApps(apps, pins, pinOrder)
    AppShelf.RECENT -> {
        val installed = apps.associateBy { it.component }
        recent.distinct().mapNotNull(installed::get)
    }
}

fun orderedPinnedApps(apps: List<InstalledApp>, pins: Set<String>, order: List<String>): List<InstalledApp> {
    val installed = apps.associateBy { it.component }
    return PinnedOrder.resolve(pins, order, apps.map { it.component }).mapNotNull(installed::get)
}

internal object PinnedOrder {
    fun decode(raw: String?): List<String> = runCatching {
        if (raw == null || raw.length > 262_144) return emptyList()
        val entries = JSONArray(raw)
        (0 until minOf(entries.length(), 1024)).mapNotNull { entries.optString(it).takeIf(::validComponent) }.distinct()
    }.getOrDefault(emptyList())
    fun resolve(pins: Set<String>, saved: List<String>, fallback: List<String>): List<String> =
        (saved + fallback + pins.sorted()).filter { it in pins && validComponent(it) }.distinct()
    fun move(pins: Set<String>, saved: List<String>, visible: List<String>, component: String, direction: Int): List<String> {
        val order = resolve(pins, saved, visible).toMutableList()
        val visibleSet = visible.toSet()
        val positions = order.indices.filter { order[it] in visibleSet }
        val current = positions.indexOfFirst { order[it] == component }
        if (current < 0) return order
        val destination = (current + direction.coerceIn(-1, 1)).coerceIn(0, positions.lastIndex)
        val from = positions[current]; val to = positions[destination]
        val previous = order[to]; order[to] = order[from]; order[from] = previous
        return order
    }
}

private fun validComponent(component: String) = component.length in 3..512 && component.count { it == '/' } == 1 && component.none { it.isWhitespace() || it.isISOControl() }

internal object AppHistory {
    const val LIMIT = 12
    fun decode(raw: String?): List<String> = runCatching {
        if (raw == null || raw.length > 32_768) return emptyList()
        val entries = JSONArray(raw)
        (0 until minOf(entries.length(), LIMIT)).mapNotNull { index ->
            entries.optString(index).takeIf(::validComponent)
        }.distinct()
    }.getOrDefault(emptyList())
    fun record(previous: List<String>, component: String): List<String> {
        require(validComponent(component)) { "Invalid app entry" }
        return (listOf(component) + previous).filter(::validComponent).distinct().take(LIMIT)
    }
}
