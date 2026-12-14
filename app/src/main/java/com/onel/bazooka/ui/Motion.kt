package com.onel.bazooka.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.mutableStateOf
import kotlinx.coroutines.launch
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Dp
import com.onel.bazooka.ui.theme.LocalFancy
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Springy press with a little 3D tilt toward the finger: shrinks, leans toward where you
 * touched, and bounces back on release. Also handles the click.
 */
fun Modifier.bounceClick(onClick: () -> Unit): Modifier = composed {
    if (!LocalFancy.current) return@composed this.clickable(onClick = onClick)   // Plain theme: ordinary press
    val scope = rememberCoroutineScope()
    val scale = remember { Animatable(1f) }
    val tiltX = remember { Animatable(0f) }
    val tiltY = remember { Animatable(0f) }
    val bounce = spring<Float>(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
    this
        .graphicsLayer {
            scaleX = scale.value; scaleY = scale.value
            rotationX = tiltX.value; rotationY = tiltY.value
            cameraDistance = 14f * density
        }
        .pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                val w = size.width.coerceAtLeast(1); val h = size.height.coerceAtLeast(1)
                val nx = (down.position.x / w - 0.5f) * 2f
                val ny = (down.position.y / h - 0.5f) * 2f
                scope.launch { scale.animateTo(0.95f, bounce) }
                scope.launch { tiltY.animateTo(nx * 8f, bounce) }
                scope.launch { tiltX.animateTo(-ny * 8f, bounce) }
                waitForUpOrCancellation()
                scope.launch { scale.animateTo(1f, bounce) }
                scope.launch { tiltY.animateTo(0f, bounce) }
                scope.launch { tiltX.animateTo(0f, bounce) }
            }
        }
        .clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
}

/** Staggered entrance: each item fades and slides up a little after the one before it. */
fun Modifier.entrance(index: Int): Modifier = composed {
    if (!LocalFancy.current) return@composed this
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(420, delayMillis = (index.coerceAtMost(10)) * 45))
    }
    this.graphicsLayer {
        alpha = progress.value
        translationY = (1f - progress.value) * 36.dp.toPx()
        val s = 0.94f + 0.06f * progress.value
        scaleX = s; scaleY = s
    }
}

/** One double-tap seek. A new [stamp] replays the flash. */
data class SeekRipple(val forward: Boolean, val stamp: Long)

/** A quick expanding ring and chevrons on the side that was double-tapped. */
@Composable
fun SeekFlash(ripple: SeekRipple?) {
    val p = remember { Animatable(1f) }
    LaunchedEffect(ripple?.stamp) {
        if (ripple != null) {
            p.snapTo(0f)
            p.animateTo(1f, tween(520))
        }
    }
    if (ripple == null || p.value >= 1f) return
    val color = MaterialTheme.colorScheme.primary
    val blade = MaterialTheme.colorScheme.secondary
    Canvas(Modifier.fillMaxSize()) {
        val cx = if (ripple.forward) size.width * 0.8f else size.width * 0.2f
        val cy = size.height / 2f
        val radius = size.minDimension * 0.45f * p.value
        val fade = 1f - p.value
        drawCircle(color.copy(alpha = 0.28f * fade), radius = radius, center = Offset(cx, cy))
        drawCircle(blade.copy(alpha = 0.9f * fade), radius = radius, center = Offset(cx, cy), style = Stroke(width = 3.dp.toPx()))
        // two slash marks that lean the way we're seeking
        val dir = if (ripple.forward) 1f else -1f
        for (i in 0..1) {
            val off = (i * 18.dp.toPx() + 30.dp.toPx() * p.value) * dir
            drawLine(
                blade.copy(alpha = fade), Offset(cx + off - 8.dp.toPx() * dir, cy + 16.dp.toPx()),
                Offset(cx + off + 8.dp.toPx() * dir, cy - 16.dp.toPx()), strokeWidth = 4.dp.toPx()
            )
        }
    }
}

/**
 * A radar: a sweep rotates, rings pulse outward, and each [blips] entry shows up
 * as a dot (a room that was found). Used while looking for rooms.
 */
@Composable
fun RadarSweep(modifier: Modifier = Modifier, blips: Int = 0, size: Dp = 150.dp) {
    val primary = MaterialTheme.colorScheme.primary
    val blade = MaterialTheme.colorScheme.secondary
    val t = rememberInfiniteTransition(label = "radar")
    val angle by t.animateFloat(0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing), RepeatMode.Restart), label = "angle")
    val pulse by t.animateFloat(0f, 1f, infiniteRepeatable(tween(1800, easing = LinearEasing), RepeatMode.Restart), label = "pulse")

    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(size)) {
            val c = center
            val r = this.size.minDimension / 2f
            // static rings
            for (i in 1..3) drawCircle(primary.copy(alpha = 0.18f), radius = r * i / 3f, center = c, style = Stroke(1.dp.toPx()))
            // pulse
            drawCircle(primary.copy(alpha = 0.5f * (1f - pulse)), radius = r * pulse, center = c, style = Stroke(2.dp.toPx()))
            // sweep: a fading wedge trailing a bright line
            val rad = angle * PI.toFloat() / 180f
            val tip = Offset(c.x + r * cos(rad), c.y + r * sin(rad))
            rotate(angle, c) {
                drawArc(
                    brush = Brush.sweepGradient(
                        0f to Color.Transparent, 0.75f to Color.Transparent, 1f to primary.copy(alpha = 0.45f), center = c
                    ),
                    startAngle = -90f, sweepAngle = 90f, useCenter = true,
                    topLeft = Offset(c.x - r, c.y - r), size = androidx.compose.ui.geometry.Size(r * 2, r * 2),
                )
            }
            drawLine(blade, c, tip, strokeWidth = 2.dp.toPx())
            drawCircle(blade, radius = 4.dp.toPx(), center = c)
            // blips for found rooms, spread around the dial
            for (i in 0 until blips.coerceAtMost(6)) {
                val a = (i * 137.5f + 40f) * PI.toFloat() / 180f
                val d = r * (0.35f + 0.12f * (i % 3))
                drawCircle(blade, radius = 5.dp.toPx(), center = Offset(c.x + d * cos(a), c.y + d * sin(a)))
            }
        }
    }
}

/**
 * A soft glow that breathes around the edges of the screen while [visible] (used when the
 * movie is paused, like a lit frame around a stopped picture).
 */
@Composable
fun EdgeGlow(visible: Boolean, modifier: Modifier = Modifier) {
    val strength by androidx.compose.animation.core.animateFloatAsState(
        if (visible) 1f else 0f, tween(500), label = "glow"
    )
    if (strength <= 0.01f || !LocalFancy.current) return
    val color = MaterialTheme.colorScheme.primary
    val t = rememberInfiniteTransition(label = "glowPulse")
    val breathe by t.animateFloat(
        0.55f, 1f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "breathe"
    )
    Canvas(modifier.fillMaxSize()) {
        val a = 0.5f * strength * breathe
        val depth = size.minDimension * 0.22f
        val c0 = color.copy(alpha = a)
        val none = Color.Transparent
        drawRect(Brush.verticalGradient(listOf(c0, none), startY = 0f, endY = depth), size = androidx.compose.ui.geometry.Size(size.width, depth))
        drawRect(
            Brush.verticalGradient(listOf(none, c0), startY = size.height - depth, endY = size.height),
            topLeft = Offset(0f, size.height - depth), size = androidx.compose.ui.geometry.Size(size.width, depth)
        )
        drawRect(Brush.horizontalGradient(listOf(c0, none), startX = 0f, endX = depth), size = androidx.compose.ui.geometry.Size(depth, size.height))
        drawRect(
            Brush.horizontalGradient(listOf(none, c0), startX = size.width - depth, endX = size.width),
            topLeft = Offset(size.width - depth, 0f), size = androidx.compose.ui.geometry.Size(depth, size.height)
        )
    }
}

/** Two soft colored glows that slowly drift behind the screens, in the theme's colors. */
@Composable
fun AmbientBackdrop(modifier: Modifier = Modifier) {
    val c1 = MaterialTheme.colorScheme.primary
    val c2 = MaterialTheme.colorScheme.secondary
    val isLight = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val strength = if (isLight) 0.10f else 0.17f
    val t = rememberInfiniteTransition(label = "ambient")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(14_000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0f, 1f, infiniteRepeatable(tween(19_000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    Canvas(modifier.fillMaxSize()) {
        val r = size.maxDimension * 0.6f
        drawRect(
            Brush.radialGradient(
                listOf(c1.copy(alpha = strength), Color.Transparent),
                center = Offset(size.width * (0.15f + 0.7f * a), size.height * (0.1f + 0.25f * b)), radius = r
            )
        )
        drawRect(
            Brush.radialGradient(
                listOf(c2.copy(alpha = strength * 0.8f), Color.Transparent),
                center = Offset(size.width * (0.85f - 0.7f * b), size.height * (0.9f - 0.3f * a)), radius = r
            )
        )
    }
}
