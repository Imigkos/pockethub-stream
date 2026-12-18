package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.StreamField
import com.pockethub.launcher.data.StreamPreset
import com.pockethub.launcher.data.StreamQuality

/**
 * Quick stream settings beside Play on a game's page: resolution, frame rate, bitrate and SGSR upscaling (which locks
 * the resolution at 720p). They are the Settings values themselves (the preset for the route in use, [location]):
 * A steps one, and the change applies to every game. Below them, the A/B X/Y swap ([flip]), also the Settings row.
 */
@Composable
internal fun StreamQuickSettings(location: PlayLocation, preset: StreamPreset, step: (StreamField) -> Unit,
    modifier: Modifier = Modifier, flip: Boolean = false, toggleFlip: (() -> Unit)? = null) {
    val p = Console.palette
    val route = if (location == PlayLocation.HOME) "Home Wi-Fi" else "Remote"
    Column(modifier.testTag("stream-quick-settings"), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Stream · $route · same as Settings",
            style = Console.type.caption, color = p.muted, maxLines = 1)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QuickChip(preset.resolutionLabel(), "Resolution", "stream-quick-resolution", ConsoleIcons.Pc, enabled = !preset.upscale) { step(StreamField.RESOLUTION) }
            QuickChip(StreamQuality.fpsLabel(preset.fps), "Frame rate", "stream-quick-fps", ConsoleIcons.Bolt) { step(StreamField.FPS) }
            QuickChip(StreamQuality.bitrateLabel(preset.bitrateMbps), "Bitrate", "stream-quick-bitrate", ConsoleIcons.Signal) { step(StreamField.BITRATE) }
            QuickChip(if (preset.upscale) "Upscale on" else "Upscale off", "Upscale", "stream-quick-upscale", ConsoleIcons.Sliders) { step(StreamField.UPSCALE) }
        }
        if (toggleFlip != null) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val label = if (flip) "A/B X/Y swapped" else "A/B X/Y normal"
            ConsoleControl(label, toggleFlip, Modifier.testTag("stream-quick-flip").semantics {
                contentDescription = "Buttons: $label. Press to change."
            }, icon = ConsoleIcons.Gamepad)
        }
    }
}

@Composable
private fun QuickChip(value: String, name: String, tag: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean = true, onClick: () -> Unit) {
    ConsoleControl(value, onClick, Modifier.testTag(tag).semantics {
        contentDescription = if (enabled) "$name: $value. Press to change." else "$name: $value. Locked while upscaling."
    }, enabled = enabled, icon = icon)
}
