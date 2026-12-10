package com.pockethub.launcher.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.core.WakePhase
import com.pockethub.core.WakeState
import com.pockethub.launcher.LaunchCard
import com.pockethub.launcher.platform.ArtworkMemory
import kotlinx.coroutines.CancellationException

/**
 * The full-screen moment between pressing Play and the stream: the game's artwork, its name and a progress line.
 * It fades in on LAUNCHING and stays up through the handoff, so the stream opens over this screen rather than over
 * Home, and nothing of PocketHub's menus flashes in between. While LAUNCHING its line shows what is happening,
 * such as the one-time pairing PIN. The stream screen shows the same curtain until the first frame arrives.
 */
@Composable
internal fun LaunchCurtain(state: WakeState, card: LaunchCard?, demo: Boolean, artwork: ArtworkMemory) {
    val visible = card != null && (state.phase == WakePhase.LAUNCHING || (state.phase == WakePhase.HANDED_OFF && !demo))
    val shown = remember { arrayOfNulls<LaunchCard>(1) } // keeps the words during the exit fade
    if (visible) shown[0] = card
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(visible, Modifier.fillMaxSize(),
        enter = if (reduced) EnterTransition.None else fadeIn(tween(260)),
        exit = if (reduced) ExitTransition.None else fadeOut(tween(220))) {
        shown[0]?.let { Curtain(it, demo, artwork, state.detail.takeIf { state.phase == WakePhase.LAUNCHING && !demo }) }
    }
}

@Composable
internal fun Curtain(card: LaunchCard, demo: Boolean, artwork: ArtworkMemory, line: String? = null) {
    val p = LocalConsolePalette.current
    val reduced = LocalReducedMotion.current
    var art by remember(card.art?.path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(card.art?.path) {
        art = try { card.art?.let { artwork.load(it, 1280) } } catch (e: Exception) { if (e is CancellationException) throw e; null }
    }
    // A slow push-in on the artwork: the screen feels like it is moving towards the game.
    val zoom = remember(card) { Animatable(1f) }
    LaunchedEffect(card) { if (!reduced) zoom.animateTo(1.08f, tween(6_000, easing = LinearEasing)) }
    Box(Modifier.fillMaxSize().background(p.background).testTag("launch-curtain")
        .semantics { liveRegion = LiveRegionMode.Polite; contentDescription = "Starting ${card.title}" }) {
        val image = art
        val scaled = Modifier.fillMaxSize().graphicsLayer { scaleX = zoom.value; scaleY = zoom.value }
        when {
            image != null -> FadeInImage(image, null, scaled)
            card.desktop -> DesktopArt(scaled)
            else -> Box(scaled.background(Brush.radialGradient(listOf(p.glow.copy(alpha = 0.45f), p.background))))
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            listOf(p.background.copy(alpha = 0.35f), p.background.copy(alpha = 0.55f), p.background.copy(alpha = 0.96f)))))
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(horizontal = 40.dp, vertical = 34.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(if (demo) "DEMO · NOTHING IS SENT" else "STARTING STREAM", color = p.accent, fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold, letterSpacing = 2.4.sp)
            Text(card.title, color = p.foreground, fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.widthIn(max = 640.dp))
            Text(line ?: if (card.desktop) "Your Windows desktop" else "End the stream to come back here",
                color = if (line?.startsWith("First time") == true) p.accent else p.muted, fontSize = if (line?.startsWith("First time") == true) 16.sp else 13.sp)
            Spacer(Modifier.height(10.dp))
            LinearProgressIndicator(Modifier.width(220.dp).height(3.dp).clip(RoundedCornerShape(2.dp)),
                color = p.accent, trackColor = p.foreground.copy(alpha = 0.12f))
        }
    }
}
