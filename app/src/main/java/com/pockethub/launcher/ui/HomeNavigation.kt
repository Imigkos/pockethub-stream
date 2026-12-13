package com.pockethub.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp

/** A round icon button in the status bar: the quick menu and Settings. */
@Composable
internal fun ChromeButton(kind: String, description: String, click: () -> Unit, badge: Boolean = false) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val pressed by interaction.collectIsPressedAsState()
    FocusSound(focused)
    val shape = Console.shapes.small
    val ink = actionContent(focused)
    Box(Modifier.size(40.dp).cursor(focused, shape, pressed, gap = 2.dp).clip(shape).background(actionFill(focused, p.foreground.copy(alpha = 0.06f)))
        .semantics { contentDescription = description }
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = click),
        contentAlignment = Alignment.Center) {
        ConsoleIcon(NavigationIcon(kind), ink, 21.dp)
        if (badge) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(7.dp).clip(Console.shapes.pill).background(p.accent))
    }
}

private fun NavigationIcon(kind: String) = when (kind) {
    "settings" -> ConsoleIcons.Settings
    "apps" -> ConsoleIcons.Apps
    "update" -> ConsoleIcons.Download
    "bell" -> ConsoleIcons.Bell
    else -> ConsoleIcons.Sliders
}

/**
 * The top of every page: the console's name on Home (pages name themselves), then the clock, the
 * battery, notifications and the two buttons that are always there.
 */
@Composable
internal fun StatusBar(home: Boolean, clock: @Composable () -> Unit, battery: @Composable () -> Unit, quick: () -> Unit, settings: () -> Unit,
    hasUpdate: Boolean, modifier: Modifier = Modifier, notifications: Int = 0, onNotifications: (() -> Unit)? = null) {
    val p = Console.palette
    Row(modifier.fillMaxWidth().height(44.dp), verticalAlignment = Alignment.CenterVertically) {
        if (home) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Box(Modifier.size(10.dp).clip(Console.shapes.xs).background(p.accent))
            Text("PocketHub", style = Console.type.heading, color = p.foreground, maxLines = 1)
        }
        Spacer(Modifier.weight(1f))
        Row(Modifier.clip(Console.shapes.pill).background(p.background.copy(alpha = 0.35f)).padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            clock()
            battery()
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                if (onNotifications != null) ChromeButton("bell", if (notifications > 0) "Notifications, $notifications new" else "Notifications",
                    onNotifications, badge = notifications > 0)
                ChromeButton("menu", "Quick menu", quick)
                ChromeButton("settings", if (hasUpdate) "Settings, update available" else "Settings", settings, badge = hasUpdate)
            }
        }
    }
}
