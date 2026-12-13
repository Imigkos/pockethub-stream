package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/*
 * PocketHub's own icon set: 24-unit grid, 1.9-unit round strokes, drawn for this console. Icons are
 * tinted at use, so one set serves every theme.
 */
internal object ConsoleIcons {
    private val ink = SolidColor(Color.Black)

    private fun icon(name: String, vararg strokes: String, fills: List<String> = emptyList(), extra: (ImageVector.Builder.() -> Unit)? = null): ImageVector =
        ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f).apply {
            strokes.forEach { d ->
                addPath(addPathNodes(d), stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
            fills.forEach { d -> addPath(addPathNodes(d), fill = ink) }
            extra?.invoke(this)
        }.build()

    private fun ImageVector.Builder.strokePath(block: PathBuilder.() -> Unit) =
        path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round, pathBuilder = block)

    private fun polar(r: Float, turns: Float) = (12f + r * cos(turns * 2 * PI).toFloat()) to (12f + r * sin(turns * 2 * PI).toFloat())

    val Pc by lazy {
        icon("Pc", "M4.5 4.5h15a1.5 1.5 0 0 1 1.5 1.5v9a1.5 1.5 0 0 1-1.5 1.5h-15A1.5 1.5 0 0 1 3 15V6a1.5 1.5 0 0 1 1.5-1.5z",
            "M12 16.5v3.5", "M8.5 20h7", fills = listOf("M10.2 7.6v5.8l4.8-2.9z"))
    }
    val Cartridge by lazy {
        icon("Cartridge", "M6.5 3.5h8.8l2.7 2.7v14.3H6.5z", "M9 7h6.5v5H9z", "M9.5 20.5v-3", "M12.25 20.5v-3", "M15 20.5v-3")
    }
    val Apps by lazy {
        icon("Apps", "M5.5 4h3.5A1.5 1.5 0 0 1 10.5 5.5V9A1.5 1.5 0 0 1 9 10.5H5.5A1.5 1.5 0 0 1 4 9V5.5A1.5 1.5 0 0 1 5.5 4z",
            "M15 4h3.5A1.5 1.5 0 0 1 20 5.5V9a1.5 1.5 0 0 1-1.5 1.5H15A1.5 1.5 0 0 1 13.5 9V5.5A1.5 1.5 0 0 1 15 4z",
            "M5.5 13.5H9a1.5 1.5 0 0 1 1.5 1.5v3.5A1.5 1.5 0 0 1 9 20H5.5A1.5 1.5 0 0 1 4 18.5V15a1.5 1.5 0 0 1 1.5-1.5z",
            "M16.75 13.5v6.5", "M13.5 16.75h6.5")
    }
    val Gamepad by lazy {
        icon("Gamepad", "M7.2 7h9.6a4 4 0 0 1 3.9 3.1l1.1 5a2.6 2.6 0 0 1-4.5 2.2L15.5 15h-7l-1.8 2.3a2.6 2.6 0 0 1-4.5-2.2l1.1-5A4 4 0 0 1 7.2 7z",
            "M7.5 9.75v3.5", "M5.75 11.5h3.5", "M15.5 10.5h.01", "M17.5 12.5h.01")
    }
    val Home by lazy { icon("Home", "M4 11.2L12 4.5l8 6.7", "M6.2 9.6v9.9h11.6V9.6", "M10 19.5v-5h4v5") }
    val Settings by lazy {
        icon("Settings", extra = {
            strokePath {
                val teeth = 8
                for (i in 0 until teeth * 4) {
                    val step = i / (teeth * 4f)
                    val r = if ((i / 2) % 2 == 0) 9.2f else 7.1f
                    val (x, y) = polar(r, step - 1f / (teeth * 8f))
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
            addPath(addPathNodes("M12 9a3 3 0 1 0 0 6a3 3 0 1 0 0-6z"), stroke = ink, strokeLineWidth = 1.9f)
        })
    }
    val Sliders by lazy {
        icon("Sliders", "M4 7h8", "M18 7h2", "M4 17h2", "M12 17h8",
            "M15 4.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 1 0 0-4.4z", "M9 14.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 1 0 0-4.4z")
    }
    val Search by lazy { icon("Search", "M10.8 4.5a6.3 6.3 0 1 0 0 12.6a6.3 6.3 0 1 0 0-12.6z", "M15.5 15.5L20 20") }
    val Star by lazy {
        icon("Star", extra = {
            path(fill = ink, stroke = ink, strokeLineWidth = 1.4f, strokeLineJoin = StrokeJoin.Round) {
                for (i in 0 until 10) {
                    val (x, y) = polar(if (i % 2 == 0) 9f else 4f, i / 10f - 0.25f)
                    if (i == 0) moveTo(x, y + 0.6f) else lineTo(x, y + 0.6f)
                }
                close()
            }
        })
    }
    val StarOutline by lazy {
        icon("StarOutline", extra = {
            strokePath {
                for (i in 0 until 10) {
                    val (x, y) = polar(if (i % 2 == 0) 9f else 4.2f, i / 10f - 0.25f)
                    if (i == 0) moveTo(x, y + 0.6f) else lineTo(x, y + 0.6f)
                }
                close()
            }
        })
    }
    val Download by lazy { icon("Download", "M12 4v11", "M7.5 10.5L12 15l4.5-4.5", "M5 19.5h14") }
    val Minus by lazy { icon("Minus", "M6 12h12") }
    val Plus by lazy { icon("Plus", "M12 6v12", "M6 12h12") }
    val Check by lazy { icon("Check", "M5 12.5l4.5 4.5L19 7.5") }
    val Close by lazy { icon("Close", "M6.5 6.5l11 11", "M17.5 6.5l-11 11") }
    val Power by lazy { icon("Power", "M12 3.5v8", "M7.2 6.3a7.5 7.5 0 1 0 9.6 0") }
    val Moon by lazy { icon("Moon", "M19.5 14.6A7.8 7.8 0 1 1 9.4 4.5a6.3 6.3 0 0 0 10.1 10.1z") }
    val Route by lazy {
        icon("Route", "M6 9.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 1 0 0-4.4z", "M18 3.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 1 0 0-4.4z",
            "M18 15.8a2.2 2.2 0 1 0 0 4.4a2.2 2.2 0 1 0 0-4.4z", "M8 11l8-4", "M8 13l8 4")
    }
    val Volume by lazy { icon("Volume", "M4 9.5h3.5L12 5.5v13l-4.5-4H4z", "M15.5 9a4 4 0 0 1 0 6", "M18 6.5a7.5 7.5 0 0 1 0 11") }
    val Brightness by lazy {
        icon("Brightness", "M12 8.4a3.6 3.6 0 1 0 0 7.2a3.6 3.6 0 1 0 0-7.2z", extra = {
            strokePath {
                for (i in 0 until 8) {
                    val (x1, y1) = polar(6.4f, i / 8f)
                    val (x2, y2) = polar(8.6f, i / 8f)
                    moveTo(x1, y1); lineTo(x2, y2)
                }
            }
        })
    }
    val Refresh by lazy { icon("Refresh", "M19 12a7 7 0 1 1-2.05-4.95", "M18.6 4.6v3.9h-3.9") }
    val Play by lazy { icon("Play", fills = listOf("M8 5.2v13.6a.8.8 0 0 0 1.2.7l10.6-6.8a.8.8 0 0 0 0-1.4L9.2 4.5A.8.8 0 0 0 8 5.2z")) }
    val Back by lazy { icon("Back", "M19 12H5", "M11 6l-6 6 6 6") }
    val ChevronLeft by lazy { icon("ChevronLeft", "M14.5 6l-6 6 6 6") }
    val ChevronRight by lazy { icon("ChevronRight", "M9.5 6l6 6-6 6") }
    val ChevronUp by lazy { icon("ChevronUp", "M6 14.5l6-6 6 6") }
    val ChevronDown by lazy { icon("ChevronDown", "M6 9.5l6 6 6-6") }
    val Pin by lazy { icon("Pin", "M8.5 3.5h7", "M10 3.5v6l-3 3.5h10l-3-3.5v-6", "M12 13v7.5") }
    val Hidden by lazy {
        icon("Hidden", "M3 12s3.5-6.5 9-6.5 9 6.5 9 6.5-3.5 6.5-9 6.5S3 12 3 12z", "M12 9.2a2.8 2.8 0 1 0 0 5.6a2.8 2.8 0 1 0 0-5.6z", "M4.5 4.5l15 15")
    }
    val Info by lazy { icon("Info", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 11v5.5", "M12 7.8v.01") }
    val Warning by lazy { icon("Warning", "M10.6 4.6a1.6 1.6 0 0 1 2.8 0l7.4 13a1.6 1.6 0 0 1-1.4 2.4H4.6a1.6 1.6 0 0 1-1.4-2.4z", "M12 9.5v4.5", "M12 17v.01") }
    val Recent by lazy { icon("Recent", "M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18z", "M12 7.5V12l3 2") }
    val Folder by lazy {
        icon("Folder", "M3.5 6.5A1.5 1.5 0 0 1 5 5h4.2l2 2.2H19a1.5 1.5 0 0 1 1.5 1.5v9.3A1.5 1.5 0 0 1 19 19.5H5A1.5 1.5 0 0 1 3.5 18z")
    }
    val Server by lazy {
        icon("Server", "M6 4.5h12A1.5 1.5 0 0 1 19.5 6v3A1.5 1.5 0 0 1 18 10.5H6A1.5 1.5 0 0 1 4.5 9V6A1.5 1.5 0 0 1 6 4.5z",
            "M6 13.5h12a1.5 1.5 0 0 1 1.5 1.5v3a1.5 1.5 0 0 1-1.5 1.5H6A1.5 1.5 0 0 1 4.5 18v-3A1.5 1.5 0 0 1 6 13.5z", "M8 7.5h.01", "M8 16.5h.01")
    }
    val Bolt by lazy { icon("Bolt", fills = listOf("M13.2 2.8L5.6 13.4h5.6L10.4 21.2l8-10.8h-5.6z")) }
    val Key by lazy { icon("Key", "M8 9.5a4.5 4.5 0 1 0 0 9a4.5 4.5 0 1 0 0-9z", "M11.4 11L19.5 3", "M16.5 6l2.5 2.5", "M14.2 8.3l1.8 1.8") }
    val User by lazy { icon("User", "M12 4a3.8 3.8 0 1 0 0 7.6a3.8 3.8 0 1 0 0-7.6z", "M4.5 20a7.5 7.5 0 0 1 15 0") }
    val Timer by lazy { icon("Timer", "M12 6a7.5 7.5 0 1 0 0 15a7.5 7.5 0 1 0 0-15z", "M12 9.5V13.5", "M9.5 2.8h5", "M18.2 6.2l1.3-1.3") }
    val Trash by lazy { icon("Trash", "M4.5 6.5h15", "M9.5 6.5V4.5h5v2", "M6.5 6.5l1 13h9l1-13") }
    val Reorder by lazy { icon("Reorder", "M8 4v16", "M4.5 7.5L8 4l3.5 3.5", "M16 20V4", "M12.5 16.5L16 20l3.5-3.5") }
    val Palette by lazy {
        icon("Palette", "M12 3.5a8.5 8.5 0 1 0 0 17c1.2 0 1.8-.9 1.4-1.9l-.4-1c-.5-1.2.4-2.4 1.6-2.4h2.2a3.7 3.7 0 0 0 3.7-3.7C20.5 7 16.7 3.5 12 3.5z",
            "M7.6 12h.01", "M9.4 7.8h.01", "M14.4 7.6h.01")
    }
    val Handheld by lazy {
        icon("Handheld", "M5.5 6h13A2.5 2.5 0 0 1 21 8.5v7a2.5 2.5 0 0 1-2.5 2.5h-13A2.5 2.5 0 0 1 3 15.5v-7A2.5 2.5 0 0 1 5.5 6z",
            "M8.8 9h6.4v6H8.8z", "M5.9 12h.01", "M18.1 12h.01")
    }
    val Wrench by lazy { icon("Wrench", "M14.7 6.3a4 4 0 0 0-5.3 5.3L4 17l3 3 5.4-5.4a4 4 0 0 0 5.3-5.3l-2.4 2.4-2.4-.6-.6-2.4z") }
    val Layers by lazy { icon("Layers", "M4 8l8-4 8 4-8 4z", "M4 12l8 4 8-4", "M4 16l8 4 8-4") }
    val Filter by lazy { icon("Filter", "M4 6.5h16", "M7 12h10", "M10 17.5h4") }
    val Signal by lazy { icon("Signal", "M5 19v-3", "M10 19v-7", "M15 19V8.5", "M20 19V5") }
    val Pencil by lazy { icon("Pencil", "M15.5 4.5l4 4L9 19H5v-4z", "M13 7l4 4") }
    val Picture by lazy {
        icon("Picture", "M4.5 5.5h15a1 1 0 0 1 1 1v11a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1v-11a1 1 0 0 1 1-1z", "M3.5 16l5-5 4 4 2.5-2.5 5.5 5.5",
            "M15.5 8.2a1.3 1.3 0 1 0 0 2.6a1.3 1.3 0 1 0 0-2.6z")
    }
    val Storage by lazy {
        icon("Storage", "M7 3.5h7.5l3.5 3.5v13.5H7a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1z", "M9.5 3.5v3.5", "M12 3.5v3.5", "M14.5 3.5v3.5", "M9 15h6")
    }
    val Wake by lazy { icon("Wake", "M4 18.5h16", "M7.5 18.5a4.5 4.5 0 0 1 9 0", "M12 5v4", "M5.6 9.6l2 2", "M18.4 9.6l-2 2") }
    val Bell by lazy { icon("Bell", "M6.5 16.5V11a5.5 5.5 0 0 1 11 0v5.5l1.5 1.5H5z", "M10 20.2a2.2 2.2 0 0 0 4 0") }
    val Wifi by lazy { icon("Wifi", "M3.5 9.5a12 12 0 0 1 17 0", "M6.5 12.8a7.8 7.8 0 0 1 11 0", "M9.4 16a3.6 3.6 0 0 1 5.2 0", "M12 19.2v.01") }
    val Bluetooth by lazy { icon("Bluetooth", "M7 7.5l10 9-5 4.5V3l5 4.5-10 9") }
    val Lock by lazy { icon("Lock", "M6 10.5h12a1 1 0 0 1 1 1v8a1 1 0 0 1-1 1H6a1 1 0 0 1-1-1v-8a1 1 0 0 1 1-1z", "M8 10.5V8a4 4 0 0 1 8 0v2.5", "M12 14.5v2.5") }
    val Camera by lazy {
        icon("Camera", "M4.5 7.5h3l1.5-2.5h6l1.5 2.5h3a1 1 0 0 1 1 1v10a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1v-10a1 1 0 0 1 1-1z",
            "M12 10a3.2 3.2 0 1 0 0 6.4a3.2 3.2 0 1 0 0-6.4z")
    }
    val Battery by lazy { icon("Battery", "M4.5 7.5h13a1 1 0 0 1 1 1v7a1 1 0 0 1-1 1h-13a1 1 0 0 1-1-1v-7a1 1 0 0 1 1-1z", "M21 10.5v3", "M6.5 10v4", "M9.5 10v4") }
    val Calendar by lazy { icon("Calendar", "M5 5.5h14a1 1 0 0 1 1 1v12.5a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V6.5a1 1 0 0 1 1-1z", "M4 10h16", "M8.5 3.5v4", "M15.5 3.5v4") }
    val Shield by lazy { icon("Shield", "M12 3.5l7 2.8v5.2c0 4.3-3 7.6-7 9-4-1.4-7-4.7-7-9V6.3z", "M9 12l2.2 2.2L15.2 10") }
}

/** One of [ConsoleIcons], tinted. */
@Composable
internal fun ConsoleIcon(icon: ImageVector, tint: Color, size: Dp = 22.dp, modifier: Modifier = Modifier, contentDescription: String? = null) {
    Icon(icon, contentDescription, modifier.size(size), tint = tint)
}
