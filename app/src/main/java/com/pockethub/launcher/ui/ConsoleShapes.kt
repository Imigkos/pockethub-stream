package com.pockethub.launcher.ui

import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

/*
 * Corner languages. Sizes go xs (tags, focus dots) < small (buttons, rows) < medium (tiles, cards)
 * < large (panels, sheets), plus pill for chips. Hierarchy shows in the radius: a panel is always
 * rounder than the rows inside it.
 */

@Immutable
internal data class ConsoleShapes(val xs: Shape, val small: Shape, val medium: Shape, val large: Shape, val pill: Shape, val style: CornerStyle)

/** A notched corner pair for the competitive themes: two corners cut hard, two barely. */
private fun notched(size: Dp) = CutCornerShape(topStart = size, topEnd = size / 4, bottomEnd = size, bottomStart = size / 4)

internal fun consoleShapes(style: CornerStyle): ConsoleShapes = when (style) {
    CornerStyle.ROUNDED -> ConsoleShapes(RoundedCornerShape(8.dp), RoundedCornerShape(12.dp), RoundedCornerShape(18.dp),
        RoundedCornerShape(26.dp), RoundedCornerShape(50), style)
    CornerStyle.PILLOWED -> ConsoleShapes(RoundedCornerShape(12.dp), RoundedCornerShape(18.dp), RoundedCornerShape(26.dp),
        RoundedCornerShape(34.dp), RoundedCornerShape(50), style)
    CornerStyle.CUT -> ConsoleShapes(notched(4.dp), notched(7.dp), notched(11.dp), notched(16.dp), CutCornerShape(50), style)
    CornerStyle.SQUARE -> ConsoleShapes(RoundedCornerShape(2.dp), RoundedCornerShape(3.dp), RoundedCornerShape(4.dp),
        RoundedCornerShape(6.dp), RoundedCornerShape(3.dp), style)
    CornerStyle.PIXEL -> ConsoleShapes(PixelShape(2.dp), PixelShape(3.dp), PixelShape(4.dp), PixelShape(5.dp), PixelShape(4.dp), style)
    CornerStyle.BUBBLE -> ConsoleShapes(bubble(9.dp), bubble(16.dp), bubble(24.dp), bubble(32.dp), RoundedCornerShape(50), style)
    CornerStyle.CHAMFER -> ConsoleShapes(chamfer(4.dp), chamfer(8.dp), chamfer(14.dp), chamfer(22.dp), chamfer(10.dp), style)
    CornerStyle.ARCH -> ConsoleShapes(arch(8.dp), arch(14.dp), arch(22.dp), arch(30.dp), RoundedCornerShape(50), style)
    CornerStyle.SHELL -> ConsoleShapes(shell(8.dp), shell(14.dp), shell(22.dp), shell(30.dp), shell(14.dp), style)
}

/** Round shoulders over nearly square feet: a doorway in an elvish hall. */
private fun arch(size: Dp) = RoundedCornerShape(topStart = size, topEnd = size, bottomEnd = size / 6, bottomStart = size / 6)

/** Top-left and bottom-right swept wide, the other two kept sharp: a shell, a leaf, a mask's cheek. */
private fun shell(size: Dp) = RoundedCornerShape(topStart = size, topEnd = size / 8, bottomEnd = size, bottomStart = size / 8)

/** Round all over except the bottom-left corner, tucked in like the tail of a speech bubble. */
private fun bubble(size: Dp) = RoundedCornerShape(topStart = size, topEnd = size, bottomEnd = size, bottomStart = size / 4)

/** Square corners and one hard chamfer at the bottom right, with a nick at the top left: a HUD panel. */
private fun chamfer(size: Dp) = CutCornerShape(topStart = size / 5, topEnd = 0.dp, bottomEnd = size, bottomStart = 0.dp)

/** A rectangle whose corners step down in two pixel stairs, like sprites on a handheld LCD. */
@Immutable
internal class PixelShape(private val step: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val u = with(density) { step.toPx() }.coerceAtMost(minOf(size.width, size.height) / 4f)
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(2 * u, 0f)
            lineTo(w - 2 * u, 0f); lineTo(w - 2 * u, u); lineTo(w - u, u); lineTo(w - u, 2 * u); lineTo(w, 2 * u)
            lineTo(w, h - 2 * u); lineTo(w - u, h - 2 * u); lineTo(w - u, h - u); lineTo(w - 2 * u, h - u); lineTo(w - 2 * u, h)
            lineTo(2 * u, h); lineTo(2 * u, h - u); lineTo(u, h - u); lineTo(u, h - 2 * u); lineTo(0f, h - 2 * u)
            lineTo(0f, 2 * u); lineTo(u, 2 * u); lineTo(u, u); lineTo(2 * u, u)
            close()
        }
        return Outline.Generic(path)
    }

    override fun equals(other: Any?) = other is PixelShape && other.step == step
    override fun hashCode() = step.hashCode()
}

internal val LocalConsoleShapes = staticCompositionLocalOf { consoleShapes(CornerStyle.ROUNDED) }
