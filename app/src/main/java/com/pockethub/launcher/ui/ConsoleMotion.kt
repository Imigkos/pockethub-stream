package com.pockethub.launcher.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp

/** Sentence-case name for settings enums shown in the UI. */
internal val Enum<*>.label: String get() = name.lowercase().replaceFirstChar { it.uppercase() }

/**
 * One short entrance when [key] changes: a slide from the right ([from] = 1) or left (-1), or a rise (0), with a fade.
 * Only the incoming screen is composed, so it costs a few frames, then nothing.
 */
@Composable
internal fun Entrance(key: Any, modifier: Modifier = Modifier.fillMaxSize(), from: Int = 0, animateFirst: Boolean = true,
    content: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    // With [animateFirst] off, only later changes of [key] animate (the parent already animated this screen in).
    val first = remember { booleanArrayOf(true) }
    val progress = remember(key) { Animatable(if (reduced || (first[0] && !animateFirst)) 1f else 0f) }
    SideEffect { first[0] = false }
    LaunchedEffect(key) { progress.animateTo(1f, tween(260, easing = Emphasized)) }
    Box(modifier.graphicsLayer {
        val t = progress.value
        alpha = t
        if (from == 0) translationY = (1f - t) * 14.dp.toPx() else translationX = (1f - t) * from * 36.dp.toPx()
        scaleX = 0.985f + 0.015f * t; scaleY = scaleX
    }) { content() }
}
