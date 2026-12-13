package com.pockethub.launcher.data

import java.util.Locale

/** A capture on the handheld, as the media store lists it. [takenAt] is epoch milliseconds; [folder] is its relative folder. */
data class Screenshot(val id: Long, val name: String, val takenAt: Long, val folder: String = "", val size: Long = 0, val width: Int = 0, val height: Int = 0)

/** Where a group of screenshots came from, for its tag and icon. */
enum class ShotSource(val title: String) { PC("PC game"), EMULATION("Emulation"), ANDROID("Android"), OTHER("Other") }

/** The screenshots of one game or app, newest first. */
data class ScreenshotGroup(val key: String, val title: String, val source: ShotSource, val shots: List<Screenshot>) {
    val latest: Long get() = shots.firstOrNull()?.takenAt ?: 0
}

/**
 * Sorts captures into games. In order of trust:
 * 1. a play session PocketHub recorded covers the moment the capture was taken (PC streams, RetroArch, Android apps
 *    opened from PocketHub);
 * 2. RetroArch's own naming, "<content>-YYMMDD-HHMMSS.png";
 * 3. the app name Android appends to "Screenshot_YYYYMMDD-HHMMSS_<App>.png";
 * 4. everything else lands in Other.
 */
object ScreenshotGrouping {
    /** Captures can be saved a moment after PocketHub comes back to the front. */
    const val SESSION_GRACE = 3_000L
    const val OTHER = "other"
    private val androidName = Regex("(?i)^screenshot[_-]\\d{8}[-_]\\d{6}(?:[-_]\\d+)?[_-](.+)\\.(png|jpe?g|webp)$")
    private val retroArchName = Regex("(?i)^(.+?)-\\d{6}-\\d{6}\\.(png|jpe?g|webp)$")

    fun group(shots: List<Screenshot>, sessions: List<PlaySession>, title: (String) -> String?): List<ScreenshotGroup> {
        val ordered = sessions.sortedBy { it.from }
        val starts = ordered.map { it.from }
        fun session(at: Long): PlaySession? {
            // The last session that started before [at]; captures are matched to the one they fall inside.
            var low = 0; var high = starts.size - 1; var found = -1
            while (low <= high) {
                val mid = (low + high) ushr 1
                if (starts[mid] <= at) { found = mid; low = mid + 1 } else high = mid - 1
            }
            return ordered.getOrNull(found)?.takeIf { at <= it.to + SESSION_GRACE }
        }
        val keyed = shots.groupBy { shot ->
            session(shot.takenAt)?.key
                ?: retroArchName.find(shot.name)?.takeIf { shot.folder.lowercase(Locale.ROOT).contains("retroarch") }?.let { "retroarch:${clean(it.groupValues[1])}" }
                ?: androidName.find(shot.name)?.let { "label:${clean(it.groupValues[1])}" }
                ?: OTHER
        }
        return keyed.map { (key, list) ->
            ScreenshotGroup(key, title(key) ?: fallbackTitle(key), source(key), list.sortedByDescending { it.takenAt })
        }.sortedWith(compareBy<ScreenshotGroup> { it.key == OTHER }.thenByDescending { it.latest })
    }

    fun source(key: String): ShotSource = when (key.substringBefore(':')) {
        "pc" -> ShotSource.PC
        "rom", "retroarch" -> ShotSource.EMULATION
        "app", "label" -> ShotSource.ANDROID
        else -> ShotSource.OTHER
    }

    /** A readable name when nothing better is known: the ROM's file name, the app name from the file, or the key itself. */
    fun fallbackTitle(key: String): String = when (key.substringBefore(':')) {
        "pc" -> "PC game"
        "rom" -> key.substringAfter(':').substringAfter(':').substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.').replace('_', ' ').ifBlank { "Emulated game" }
        "app" -> key.substringAfter(':').substringBefore('/').substringAfterLast('.').replaceFirstChar { it.titlecase(Locale.ROOT) }
        "retroarch", "label" -> key.substringAfter(':')
        else -> "Other captures"
    }

    private fun clean(text: String) = text.replace('_', ' ').replace(Regex("\\s+"), " ").trim().take(60)
}

/** The screenshot gallery: [granted] is false until Android's photos permission is given. */
data class GalleryState(val loading: Boolean = true, val granted: Boolean = true, val groups: List<ScreenshotGroup> = emptyList(), val error: String? = null) {
    val count: Int get() = groups.sumOf { it.shots.size }
}
