package com.pockethub.launcher.platform

/**
 * A game made of several files, such as a .cue with its .bin tracks or one image per disc. Its files keep their names
 * in one folder inside the console folder, and the emulator opens [launch].
 */
data class DiscSet(val launch: String, val playlist: List<String> = emptyList()) {
    companion object {
        const val MAX_FILES = 200
        /** What an emulator can open, best first: a playlist, then a sheet that lists tracks, then plain images. */
        private val launchable = listOf("m3u", "cue", "gdi", "ccd", "toc", "chd", "rvz", "gcz", "wbfs", "iso", "cso", "pbp")
        private val parts = launchable + listOf("bin", "img", "sub", "raw", "wav", "mdf", "mds", "ecm", "sbi")
        private val disc = Regex("""[\[( _-](disc|disk|cd|side)[ _-]?([0-9]{1,2}|[a-d])\b""", RegexOption.IGNORE_CASE)

        /** Whether [name] can be the file an emulator opens. */
        fun opens(name: String): Boolean = ConsoleLibrary.extension(name) in launchable
        /** Whether [name] belongs to a game's own files, unlike a save the emulator put next to them. */
        fun isPart(name: String): Boolean = ConsoleLibrary.extension(name) in parts

        /**
         * How to open the game made of [names]; null when there is no single game among them. Several discs without a
         * playlist get one, called after [title], which has to be written next to them ([playlist] holds its lines).
         */
        fun of(names: List<String>, title: String): DiscSet? {
            val best = launchable.firstOrNull { extension -> names.any { ConsoleLibrary.extension(it) == extension } } ?: return null
            val found = names.filter { ConsoleLibrary.extension(it) == best }.sortedWith(compareBy({ number(it) }, { it.lowercase() }))
            if (found.size == 1) return DiscSet(found.single())
            // Two playlists, or images that aren't numbered discs, are different games or versions.
            if (best == "m3u" || found.any { number(it) == null } || found.map(::number).distinct().size != found.size) return null
            return DiscSet("$title.m3u", found)
        }
        private fun number(name: String): String? = disc.find(name)?.groupValues?.get(2)?.lowercase()?.padStart(2, '0')
    }
}
