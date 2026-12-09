package com.pockethub.launcher.platform

import org.json.JSONArray
import java.text.Normalizer
import java.util.Locale

enum class AppShelf(val title: String) {
    ALL("All apps"), PINNED("Pinned"), RECENT("Recent");
    fun step(direction: Int) = entries[Math.floorMod(ordinal + direction.coerceIn(-1, 1), entries.size)]
    companion object { fun restore(value: String?) = entries.firstOrNull { it.name == value } ?: ALL }
}

/** Hiding changes presentation only: pins, order and launch history are retained. */
fun curatedApps(apps: List<InstalledApp>, hidden: Set<String>) = apps.filterNot { it.component in hidden }

fun searchApps(apps: List<InstalledApp>, query: String): List<InstalledApp> {
    fun normalized(text: String) = Normalizer.normalize(text, Normalizer.Form.NFD)
        .replace(Regex("\\p{M}+"), "").lowercase(Locale.ROOT)
    val words = normalized(query.take(80)).trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (words.isEmpty()) return apps
    return apps.filter { app ->
        val searchable = normalized(app.label + " " + app.component.substringBefore('/'))
        words.all { it in searchable }
    }
}

fun shelfApps(apps: List<InstalledApp>, pins: Set<String>, recent: List<String>, shelf: AppShelf, pinOrder: List<String> = emptyList()): List<InstalledApp> = when (shelf) {
    AppShelf.ALL -> apps
    AppShelf.PINNED -> orderedPinnedApps(apps, pins, pinOrder)
    AppShelf.RECENT -> {
        val installed = apps.associateBy { it.component }
        recent.distinct().mapNotNull(installed::get)
    }
}

/**
 * L1 / R1 in Browse apps: the index of the first app in the next (or previous) letter group,
 * or null at either end. Digits and symbols share one "#" group.
 */
fun letterJump(apps: List<InstalledApp>, selected: String?, direction: Int): Int? {
    if (apps.isEmpty() || direction == 0) return null
    fun initial(index: Int) = apps[index].label.trim().firstOrNull()?.uppercaseChar()?.takeIf { it.isLetter() } ?: '#'
    val current = apps.indexOfFirst { it.component == selected }.coerceAtLeast(0)
    val letter = initial(current)
    if (direction > 0) return (current + 1 until apps.size).firstOrNull { initial(it) != letter }
    var start = current
    while (start > 0 && initial(start - 1) == letter) start--
    if (start == 0) return null
    val previous = initial(start - 1)
    var index = start - 1
    while (index > 0 && initial(index - 1) == previous) index--
    return index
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
    fun moveVisible(pins: Set<String>, saved: List<String>, all: List<String>, hidden: Set<String>, component: String, direction: Int): List<String> =
        move(pins, resolve(pins, saved, all), all.filterNot { it in hidden }, component, direction)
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
