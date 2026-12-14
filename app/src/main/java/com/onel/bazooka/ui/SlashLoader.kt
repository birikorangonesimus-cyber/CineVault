package com.onel.bazooka.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.res.stringResource
import com.onel.bazooka.R
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.layout.offset
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The app's loading indicator: a slash cuts through the app name, the two
 * halves slide apart along the cut, then snap back together. Use it anywhere
 * something is loading.
 */
@Composable
fun SlashLoader(
    modifier: Modifier = Modifier,
    text: String = stringResource(R.string.app_name).uppercase(),
    fontSize: TextUnit = 34.sp,
) {
    val primary = MaterialTheme.colorScheme.primary
    val blade = MaterialTheme.colorScheme.secondary
    val transition = rememberInfiniteTransition(label = "slash")
    val p by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
        label = "p"
    )

    // Timeline: 0..0.22 the blade draws, 0.22..0.72 halves slide apart and back, rest is a pause.
    val draw = (p / 0.22f).coerceIn(0f, 1f)
    val phase = ((p - 0.22f) / 0.5f).coerceIn(0f, 1f)
    val sep = if (p < 0.22f) 0f else sin(PI * phase).toFloat()
    val glow = if (p < 0.22f) 1f else (1f - phase).coerceIn(0f, 1f)

    val shift = with(LocalDensity.current) { 10.dp.toPx() } * sep
    // The cut leans right ("/"): its horizontal run is 0.6 x the text height.
    val dx = 0.51f
    val dy = 0.86f

    val left = GenericShape { s, _ ->
        val slant = s.height * 0.6f
        moveTo(0f, 0f); lineTo(s.width / 2 + slant / 2, 0f)
        lineTo(s.width / 2 - slant / 2, s.height); lineTo(0f, s.height); close()
    }
    val right = GenericShape { s, _ ->
        val slant = s.height * 0.6f
        moveTo(s.width / 2 + slant / 2, 0f); lineTo(s.width, 0f)
        lineTo(s.width, s.height); lineTo(s.width / 2 - slant / 2, s.height); close()
    }

    Box(modifier.padding(horizontal = 12.dp, vertical = 6.dp), contentAlignment = Alignment.Center) {
        Text(
            text, fontSize = fontSize, fontWeight = FontWeight.Black, letterSpacing = 5.sp,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier
                .offset { IntOffset((-dx * shift).roundToInt(), (dy * shift).roundToInt()) }
                .clip(left)
        )
        Text(
            text, fontSize = fontSize, fontWeight = FontWeight.Black, letterSpacing = 5.sp,
            color = primary,
            modifier = Modifier
                .offset { IntOffset((dx * shift).roundToInt(), (-dy * shift).roundToInt()) }
                .clip(right)
        )
        Canvas(Modifier.matchParentSize()) {
            val slant = size.height * 0.6f
            val start = Offset(size.width / 2 - slant / 2, size.height)
            val end = Offset(size.width / 2 + slant / 2, 0f)
            val cur = Offset(start.x + (end.x - start.x) * draw, start.y + (end.y - start.y) * draw)
            drawLine(primary.copy(alpha = 0.35f * glow), start, cur, strokeWidth = 10.dp.toPx(), cap = StrokeCap.Round)
            drawLine(blade.copy(alpha = glow), start, cur, strokeWidth = 2.5.dp.toPx(), cap = StrokeCap.Round)
        }
    }
}
