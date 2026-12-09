package com.pockethub.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.cos
import kotlin.math.sin

@Composable
internal fun ChromeButton(kind: String, description: String, click: () -> Unit, badge: Boolean = false) {
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FocusSound(focused)
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(10.dp))
        .border(if (focused) 2.dp else 0.dp, if (focused) Lime else androidx.compose.ui.graphics.Color.Transparent, RoundedCornerShape(10.dp))
        .semantics { contentDescription = description }
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = click)
        .padding(9.dp)) {
        NavigationGlyph(kind, Modifier.fillMaxSize())
        if (badge) Box(Modifier.align(Alignment.TopEnd).size(5.dp).background(Lime, RoundedCornerShape(3.dp)))
    }
}

@Composable
internal fun NavigationGlyph(kind: String, modifier: Modifier) {
    val color = Cream
    Canvas(modifier) {
        val w = size.width; val h = size.height
        when (kind) {
            "settings" -> {
                drawCircle(color, w * 0.26f, style = Stroke(w * 0.09f))
                drawCircle(color, w * 0.07f)
                for (n in 0..7) {
                    val angle = n * Math.PI / 4
                    drawLine(color, Offset(w / 2 + cos(angle).toFloat() * w * 0.31f, h / 2 + sin(angle).toFloat() * h * 0.31f),
                        Offset(w / 2 + cos(angle).toFloat() * w * 0.44f, h / 2 + sin(angle).toFloat() * h * 0.44f), w * 0.11f)
                }
            }
            "apps" -> for (x in 0..1) for (y in 0..1) drawRoundRect(color, Offset(w * (0.08f + x * 0.49f), h * (0.08f + y * 0.49f)),
                Size(w * 0.34f, h * 0.34f), androidx.compose.ui.geometry.CornerRadius(w * 0.06f))
            "update" -> {
                drawLine(color, Offset(w / 2, h * 0.1f), Offset(w / 2, h * 0.85f), w * 0.1f)
                drawLine(color, Offset(w * 0.22f, h * 0.55f), Offset(w / 2, h * 0.85f), w * 0.1f)
                drawLine(color, Offset(w * 0.78f, h * 0.55f), Offset(w / 2, h * 0.85f), w * 0.1f)
            }
            else -> for (n in 0..2) drawLine(color, Offset(w * 0.08f, h * (0.2f + n * 0.3f)), Offset(w * 0.92f, h * (0.2f + n * 0.3f)), w * 0.1f)
        }
    }
}

@Composable
internal fun HomeDestination(label: String, kind: String, selected: Boolean, focus: () -> Unit, open: () -> Unit, modifier: Modifier) {
    TileFocus(selected, focus, modifier.testTag("home-$kind")) { base, focused ->
        Row(base.clip(RoundedCornerShape(20.dp)).background(Panel.copy(alpha = 0.8f))
            .border(if (focused) 2.dp else 1.dp, if (focused) Lime else Muted.copy(alpha = 0.15f), RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = open).padding(14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (kind == "emulation") ConsoleArtwork("generic", Modifier.size(58.dp))
            else NavigationGlyph("apps", Modifier.size(34.dp))
            Text(label, color = Cream, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2)
        }
    }
}
