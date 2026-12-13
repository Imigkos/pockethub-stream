package com.pockethub.launcher.data

import java.util.Locale

/** One storage volume: the internal storage or an SD card. Sizes in bytes. */
data class DriveSpace(val id: String, val label: String, val removable: Boolean, val total: Long, val free: Long) {
    val used: Long get() = (total - free).coerceAtLeast(0)
    /** Used share, 0 to 100. */
    val percentUsed: Int get() = if (total <= 0) 0 else ((used * 100) / total).toInt().coerceIn(0, 100)
}

enum class FileKind { ROM, APK }

/**
 * A file the Storage page manages. [id] is the ROM's document id or the APK's document URI; [group] is the console's
 * name for ROMs, and [detail] a short second line.
 */
data class StoredFile(val id: String, val name: String, val title: String, val size: Long, val kind: FileKind, val group: String,
    val modified: Long = 0, val detail: String = "")

/** Settings > Device > Storage: the drives, the APK folder's files and how much the screenshots take. */
data class StorageState(
    val loading: Boolean = false,
    val drives: List<DriveSpace> = emptyList(),
    /** The APK folder's name, or null before one is chosen. */
    val apkFolder: String? = null,
    val apks: List<StoredFile> = emptyList(),
    val error: String? = null
)

object Bytes {
    /** "812 KB", "3.4 MB", "118 GB": one decimal under ten, whole numbers above. Uses 1000-based units like Android's storage screens. */
    fun format(bytes: Long): String {
        if (bytes < 1000) return "${bytes.coerceAtLeast(0)} B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes / 1000.0
        var unit = 0
        while (value >= 999.5 && unit < units.lastIndex) { value /= 1000.0; unit++ }
        return if (value < 9.95) String.format(Locale.ROOT, "%.1f %s", value, units[unit]) else "${Math.round(value)} ${units[unit]}"
    }
}
