package com.onel.bazooka.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

/** A round badge with the person's initials, in a color picked from their name so it stays the same. */
@Composable
fun Avatar(name: String, size: Dp = 40.dp, modifier: Modifier = Modifier) {
    val hue = (abs(name.hashCode()) % 360).toFloat()
    val initials = name.trim().split(" ", "-").filter { it.isNotEmpty() }
        .take(2).joinToString("") { it.first().uppercase() }.ifEmpty { "?" }
    Box(
        modifier
            .size(size)
            .clip(CircleShape)
            .background(Color.hsv(hue, 0.55f, 0.85f))
            .border(2.dp, MaterialTheme.colorScheme.background, CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(initials, color = Color(0xFF111111), fontWeight = FontWeight.Bold, fontSize = (size.value * 0.4f).sp)
    }
}

/** Avatars overlapping in a row, like the people watching. */
@Composable
fun AvatarStack(names: List<String>, size: Dp = 40.dp, max: Int = 6) {
    Row {
        names.take(max).forEachIndexed { i, n ->
            Avatar(n, size, Modifier.offset(x = -(size * 0.3f) * i))
        }
        if (names.size > max) {
            Box(
                Modifier.offset(x = -(size * 0.3f) * max).size(size).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.surfaceVariant),
                contentAlignment = Alignment.Center
            ) { Text("+${names.size - max}", style = MaterialTheme.typography.labelMedium) }
        }
    }
}
