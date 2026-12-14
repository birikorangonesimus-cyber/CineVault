package com.onel.bazooka.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

data class NavItem(val route: String, val label: String, val icon: ImageVector)

/**
 * A floating bottom bar. A glowing pill slides (with a little spring) under the selected tab,
 * the selected icon lifts and its label brightens.
 */
@Composable
fun CineNavBar(items: List<NavItem>, selectedRoute: String?, onSelect: (String) -> Unit) {
    val selectedIndex = items.indexOfFirst { it.route == selectedRoute }.coerceAtLeast(0)
    Box(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 16.dp, vertical = 10.dp)) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            tonalElevation = 6.dp,
            shadowElevation = 10.dp,
            modifier = Modifier.fillMaxWidth()
        ) {
            BoxWithConstraints(Modifier.padding(6.dp)) {
                val itemWidth = maxWidth / items.size
                val pillX by animateDpAsState(
                    itemWidth * selectedIndex,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow),
                    label = "pill"
                )
                Box(
                    Modifier
                        .offset(x = pillX)
                        .width(itemWidth).height(56.dp)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.20f), RoundedCornerShape(22.dp))
                )
                androidx.compose.foundation.layout.Row {
                    items.forEachIndexed { i, item ->
                        val selected = i == selectedIndex
                        val tint by animateColorAsState(
                            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            label = "tint"
                        )
                        val lift by animateFloatAsState(
                            if (selected) 1f else 0f,
                            spring(dampingRatio = Spring.DampingRatioMediumBouncy), label = "lift"
                        )
                        Column(
                            Modifier
                                .width(itemWidth).height(56.dp)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onSelect(item.route) },
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
                        ) {
                            Icon(
                                item.icon, contentDescription = item.label, tint = tint,
                                modifier = Modifier.size(24.dp).graphicsLayer {
                                    translationY = -3.dp.toPx() * lift
                                    scaleX = 1f + 0.15f * lift; scaleY = 1f + 0.15f * lift
                                }
                            )
                            Text(item.label, style = MaterialTheme.typography.labelSmall, color = tint)
                        }
                    }
                }
            }
        }
    }
}
