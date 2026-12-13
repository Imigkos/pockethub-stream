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
        val searchable = normalized(app.label + " " + app.systemLabel + " " + app.component.substringBefore('/'))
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

/** Names given to apps in PocketHub, by component. Android's own name is kept and comes back when a name is cleared. */
internal object AppNames {
    const val MAX_LENGTH = 40
    private const val MAX_ENTRIES = 1024
    fun decode(raw: String?): Map<String, String> = runCatching {
        if (raw.isNullOrBlank() || raw.length > 131_072) return emptyMap()
        val json = org.json.JSONObject(raw)
        json.keys().asSequence().take(MAX_ENTRIES).mapNotNull { key ->
            val name = clean(json.optString(key))
            if (validComponent(key) && name.isNotEmpty()) key to name else null
        }.toMap()
    }.getOrDefault(emptyMap())
    fun encode(names: Map<String, String>): String = org.json.JSONObject().apply {
        names.entries.take(MAX_ENTRIES).forEach { (component, name) -> put(component, name) }
    }.toString()
    /** One line, no runs of spaces, at most [MAX_LENGTH] characters. */
    fun clean(name: String): String = name.filterNot { it.isISOControl() }.replace(Regex("\\s+"), " ").trim().take(MAX_LENGTH).trim()
    /** [names] with [component] renamed; a blank name, or Android's own, removes the entry. */
    fun rename(names: Map<String, String>, component: String, name: String?, original: String): Map<String, String> {
        require(validComponent(component)) { "Invalid app entry" }
        val cleaned = name?.let(::clean).orEmpty()
        return if (cleaned.isEmpty() || cleaned == original) names - component else names + (component to cleaned)
    }
}

/**
 * Installed apps as PocketHub shows them: given names and artwork applied, sorted by the name shown. Android's own
 * name stays in [InstalledApp.systemLabel], so search still finds an app by either name.
 */
fun customizedApps(apps: List<InstalledApp>, names: Map<String, String>, art: Map<String, androidx.compose.ui.graphics.ImageBitmap>): List<InstalledApp> {
    if (names.isEmpty() && art.isEmpty()) return apps
    return apps.map { app ->
        val name = names[app.component]
        val image = art[app.component]
        if (name == null && image == null) app else app.copy(label = name ?: app.label, icon = image ?: app.icon, customArt = image != null)
    }.sortedBy { it.label.lowercase(Locale.ROOT) }
}
