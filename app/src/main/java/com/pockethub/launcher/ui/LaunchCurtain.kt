package com.pockethub.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import com.pockethub.launcher.LaunchCard
import com.pockethub.launcher.controller.LaunchController
import kotlin.math.roundToInt

/** The launch screen decodes its artwork at this size, on Home and over the stream alike, so both share one copy. */
internal const val LAUNCH_ART_EDGE = 1280

/** Where on screen the game about to start is pictured, so the launch screen can grow out of it. */
internal class LaunchOrigin {
    var coordinates: LayoutCoordinates? = null
    /** The picture's bounds now; null when it isn't on screen, and the launch screen simply fades in. */
    fun bounds(): Rect? = coordinates?.takeIf { it.isAttached }?.boundsInRoot()?.takeIf { it.width > 1f && it.height > 1f }
}

internal val LocalLaunchOrigin = staticCompositionLocalOf { LaunchOrigin() }

/** Marks the picture of the game that Play starts. The last one laid out counts. */
@Composable
internal fun Modifier.launchOrigin(): Modifier {
    val origin = LocalLaunchOrigin.current
    return onGloballyPositioned { origin.coordinates = it }
}

/** A button named on the launch screen, which a tap presses too. */
internal class CurtainHint(val button: String, val label: String, val press: () -> Unit)

/**
 * The full-screen moment between pressing Play and the game: its cover grows out of the page into the whole screen,
 * with its name and a line saying what is happening, such as the one-time pairing PIN. It stays up while the PC wakes
 * and through the handoff, so the stream opens over this screen rather than over Home. The stream screen shows the
 * same curtain until the game is in the picture.
 */
@Composable
internal fun LaunchCurtain(state: WakeState, card: LaunchCard?, demo: Boolean, artwork: ArtLoader, origin: LaunchOrigin, cancel: () -> Unit) {
    val visible = LaunchController.covers(state, card, demo)
    val shown = remember { arrayOfNulls<LaunchCard>(1) } // keeps the words during the exit fade
    if (visible) shown[0] = card
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(visible, Modifier.fillMaxSize(), enter = EnterTransition.None,
        exit = if (reduced) ExitTransition.None else fadeOut(tween(220))) {
        shown[0]?.let {
            val waking = state.phase == WakePhase.WAKING || state.phase == WakePhase.WAITING
            Curtain(it, demo, artwork, when {
                waking -> "Waking your PC…"
                state.phase == WakePhase.LAUNCHING && !demo -> state.detail
                else -> null
            }, grow = true, from = origin, hint = if (waking) CurtainHint("B", "Cancel", cancel) else null)
        }
    }
}

/**
 * [grow] plays the entrance, out of [from] when the game is pictured there; without it the curtain is simply there.
 * [ready] is the artwork when it is already decoded.
 */
@Composable
internal fun Curtain(card: LaunchCard, demo: Boolean, artwork: ArtLoader, line: String? = null, grow: Boolean = false, from: LaunchOrigin? = null,
    ready: ImageBitmap? = null, hint: CurtainHint? = null) {
    val p = Console.palette
    val type = Console.type
    val art = ready ?: rememberArtwork(card.art, artwork, LAUNCH_ART_EDGE)
    val start = remember(card) { if (grow) from?.bounds() else null }
    val progress = remember(card) { Animatable(0f) }
    val still = !grow || Console.reducedMotion
    LaunchedEffect(card) { if (!still) progress.animateTo(1f, tween(420, easing = Emphasized)) }
    val grown = { if (still) 1f else progress.value }
    Box(Modifier.fillMaxSize().testTag("launch-curtain").pointerInput(Unit) { detectTapGestures { } }
        .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Starting ${card.title}" }) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = grown() }.background(p.background))
        val picture = Modifier.growFrom(start, grown)
        when {
            art != null -> Image(art, null, picture, contentScale = ContentScale.Crop, filterQuality = FilterQuality.High)
            card.desktop -> DesktopArt(picture)
            // No cover: the theme's own backdrop.
            else -> Canvas(Modifier.fillMaxSize().graphicsLayer { alpha = grown() }) { if (p.backdrop != Backdrop.NONE) drawBackdrop(p) }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = grown() }.background(Brush.verticalGradient(
            listOf(p.background.copy(alpha = 0.3f), p.background.copy(alpha = 0.5f), p.background.copy(alpha = 0.97f)))))
        // The words follow once the picture has mostly settled.
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().graphicsLayer { alpha = ((grown() - 0.6f) / 0.4f).coerceIn(0f, 1f) }
            .padding(horizontal = 44.dp, vertical = 36.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (demo) Text("Demo · nothing is sent", style = type.label.copy(fontSize = 13.sp), color = p.accent)
            Text(card.title, style = type.display, color = p.foreground, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 680.dp))
            val firstTime = line?.startsWith("First time") == true
            Text(line ?: if (card.desktop) "Your Windows desktop" else "Getting ready…",
                style = if (firstTime) type.label else type.body, color = if (firstTime) p.accent else p.muted)
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(Modifier.width(240.dp).height(4.dp).clip(Console.shapes.pill), color = p.accent, trackColor = p.foreground.copy(alpha = 0.12f))
        }
        if (hint != null) Row(Modifier.align(Alignment.BottomEnd).padding(horizontal = 36.dp, vertical = 28.dp).clip(Console.shapes.small)
            .clickable(role = Role.Button, onClick = hint.press).padding(8.dp).testTag("launch-hint"),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ButtonGlyph(hint.button)
            Text(hint.label, style = type.caption, color = p.muted)
        }
    }
}

/** Lays the picture out between [start] and the whole screen, cropping rather than stretching it. Without a start it fades in, full size. */
@Composable
private fun Modifier.growFrom(start: Rect?, progress: () -> Float): Modifier {
    if (start == null) return fillMaxSize().graphicsLayer { alpha = progress() }
    val corner = Console.shapes.medium
    val moving = progress() < 1f
    return layout { measurable, constraints ->
        val t = progress()
        val width = between(start.width, constraints.maxWidth.toFloat(), t).roundToInt()
        val height = between(start.height, constraints.maxHeight.toFloat(), t).roundToInt()
        val placeable = measurable.measure(Constraints.fixed(width, height))
        layout(constraints.maxWidth, constraints.maxHeight) {
            placeable.place(between(start.left, 0f, t).roundToInt(), between(start.top, 0f, t).roundToInt())
        }
    }.then(if (moving) Modifier.clip(corner) else Modifier)
}

private fun between(from: Float, to: Float, t: Float) = from + (to - from) * t
