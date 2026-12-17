package com.pockethub.launcher.data

import org.json.JSONObject

/** One image theme offered by the theme store on hserver: [id] is the [ConsoleTheme] name the app gives it its look by. */
data class StoreTheme(val id: String, val name: String, val tagline: String, val game: String, val version: Int,
    val previewBytes: Long, val backdropBytes: Long) {
    /** The look this app version has for it; null when the theme needs a newer app. */
    val theme: ConsoleTheme? get() = ConsoleTheme.entries.firstOrNull { it.name == id }
}

/** What the theme store screen shows: the catalog, what is downloaded (theme name to its version) and what is in progress. */
data class ThemeStoreState(
    val loading: Boolean = false,
    val error: String? = null,
    val catalog: List<StoreTheme> = emptyList(),
    val installed: Map<String, Int> = emptyMap(),
    val installedBytes: Map<String, Long> = emptyMap(),
    val downloading: String? = null,
) {
    fun entry(theme: ConsoleTheme): StoreTheme? = catalog.firstOrNull { it.id == theme.name }
    fun isInstalled(theme: ConsoleTheme) = theme.name in installed
    /** Downloaded, but hserver has a newer picture. */
    fun hasUpdate(theme: ConsoleTheme): Boolean {
        val have = installed[theme.name] ?: return false
        return (entry(theme)?.version ?: 0) > have
    }
}

/** What choosing a theme in the store does. */
sealed interface ThemeChoice {
    /** Apply this theme now: a built-in one, or a game theme whose own picture is downloaded and current. */
    data class Apply(val theme: ConsoleTheme) : ThemeChoice
    /** Download this entry's picture first, then apply its theme. */
    data class Download(val entry: StoreTheme) : ThemeChoice
    /** Another download is running. */
    data object Busy : ThemeChoice
    /** The catalog is still loading. */
    data object Checking : ThemeChoice
    /** A game theme with no picture here and none reachable on hserver: it can't be applied. */
    data object Unavailable : ThemeChoice
}

/** Decides what choosing [theme] does. Only the chosen theme's own catalog entry is ever downloaded or applied. */
fun ThemeStoreState.choose(theme: ConsoleTheme, gameThemes: Set<ConsoleTheme>): ThemeChoice {
    if (theme !in gameThemes) return ThemeChoice.Apply(theme)
    val entry = entry(theme)?.takeIf { it.theme == theme }
    return when {
        downloading != null -> ThemeChoice.Busy
        isInstalled(theme) && (entry == null || !hasUpdate(theme)) -> ThemeChoice.Apply(theme)
        entry != null -> ThemeChoice.Download(entry)
        loading -> ThemeChoice.Checking
        else -> ThemeChoice.Unavailable
    }
}

/** Reads GET /v1/themes. Unknown fields are ignored, and entries with a malformed id are left out. */
object ThemeCatalog {
    private val ID = Regex("^[A-Z][A-Z0-9_]{0,39}$")

    fun parse(json: String): List<StoreTheme> {
        val themes = JSONObject(json).optJSONArray("themes") ?: return emptyList()
        return (0 until themes.length()).mapNotNull { i ->
            val t = themes.optJSONObject(i) ?: return@mapNotNull null
            val id = t.optString("id")
            if (!ID.matches(id)) return@mapNotNull null
            StoreTheme(id, t.optString("name").ifBlank { id }.take(60), t.optString("tagline").take(200), t.optString("game").take(80),
                t.optInt("version", 1).coerceAtLeast(1), t.optLong("previewBytes"), t.optLong("backdropBytes"))
        }
    }

    /** Downloaded versions, stored as a small JSON object of theme name to version. */
    fun parseVersions(json: String): Map<String, Int> = runCatching {
        val o = JSONObject(json)
        o.keys().asSequence().filter { ID.matches(it) }.associateWith { o.optInt(it, 1) }
    }.getOrDefault(emptyMap())

    /**
     * Which artwork files count as downloaded: only those the store saved (they have a version). Anything else in the
     * folder, such as a picture an older version let you pick by hand for a theme, is stale and must not be shown.
     */
    fun downloaded(files: Collection<String>, versions: Map<String, Int>): Map<String, Int> =
        files.filter { it in versions }.associateWith { versions.getValue(it) }

    fun versionsJson(versions: Map<String, Int>): String = JSONObject().apply { versions.forEach { (k, v) -> put(k, v) } }.toString()
}
