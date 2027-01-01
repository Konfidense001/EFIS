package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.outlined.GridView
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.ui.navigation.EfisDestination
import com.example.ui.theme.LocalEfisGlass

/**
 * Floating 3D Liquid-Glass bottom navigation dock (Level 3 elevation).
 * Horizontally centered, pitch-black translucent glass with fine electric cyan rim light,
 * subtle top-edge specular reflection, and smooth elevated active-state transitions.
 */
@Composable
fun FloatingGlassDock(
    current: EfisDestination,
    liveCount: Int,
    onSelect: (EfisDestination) -> Unit,
    onOpenHub: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val reducedEffects = com.example.ui.theme.LocalEfisReducedEffects.current
    val secondaryActive = current !in listOf(
        EfisDestination.DASHBOARD,
        EfisDestination.FIXTURES,
        EfisDestination.LIVE_CENTRE,
        EfisDestination.PREDICTIONS
    )
    val dockShape = RoundedCornerShape(34.dp)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        val shadowMod = if (reducedEffects) Modifier else Modifier.shadow(
            elevation = 20.dp,
            shape = dockShape,
            ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.80f else 0.20f),
            spotColor = Color.Black.copy(alpha = if (glass.isDark) 0.65f else 0.16f)
        )
        Row(
            modifier = Modifier
                .widthIn(max = 500.dp)
                .fillMaxWidth()
                .then(shadowMod)
                .clip(dockShape)
                .background(
                    Brush.verticalGradient(
                        listOf(
                            glass.glassFillFloating.copy(alpha = if (glass.isDark) 0.84f else 0.92f),
                            glass.glassFill.copy(alpha = if (glass.isDark) 0.76f else 0.88f)
                        )
                    )
                )
                .then(
                    if (reducedEffects) Modifier else Modifier.drawWithContent {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(
                                    Color.White.copy(alpha = if (glass.isDark) 0.09f else 0.35f),
                                    Color.Transparent
                                ),
                                startY = 0f,
                                endY = size.height * 0.45f
                            )
                        )
                        drawContent()
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = if (glass.isDark) 0.48f else 0.90f),
                                    Color.White.copy(alpha = if (glass.isDark) 0.24f else 0.55f),
                                    Color.White.copy(alpha = if (glass.isDark) 0.48f else 0.90f),
                                    Color.Transparent
                                )
                            ),
                            topLeft = Offset(size.width * 0.12f, 1.dp.toPx()),
                            size = Size(size.width * 0.76f, 1.dp.toPx()),
                            cornerRadius = CornerRadius(2f, 2f)
                        )
                    }
                )
                .border(
                    width = 1.dp,
                    brush = Brush.verticalGradient(
                        listOf(
                            Color.White.copy(alpha = if (glass.isDark) 0.42f else 0.92f),
                            glass.glassBorderMid,
                            glass.glassBorderBottom
                        )
                    ),
                    shape = dockShape
                )
                .padding(horizontal = 8.dp, vertical = 7.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            DockItem(
                label = "Home",
                icon = if (current == EfisDestination.DASHBOARD) EfisDestination.DASHBOARD.selectedIcon else EfisDestination.DASHBOARD.unselectedIcon,
                selected = current == EfisDestination.DASHBOARD,
                badgeCount = 0,
                testTag = "dock_dashboard",
                onClick = { onSelect(EfisDestination.DASHBOARD) },
                modifier = Modifier.weight(1f)
            )
            DockItem(
                label = "Fixtures",
                icon = if (current == EfisDestination.FIXTURES) EfisDestination.FIXTURES.selectedIcon else EfisDestination.FIXTURES.unselectedIcon,
                selected = current == EfisDestination.FIXTURES,
                badgeCount = 0,
                testTag = "dock_fixtures",
                onClick = { onSelect(EfisDestination.FIXTURES) },
                modifier = Modifier.weight(1f)
            )
            DockItem(
                label = "Live",
                icon = if (current == EfisDestination.LIVE_CENTRE) EfisDestination.LIVE_CENTRE.selectedIcon else EfisDestination.LIVE_CENTRE.unselectedIcon,
                selected = current == EfisDestination.LIVE_CENTRE,
                badgeCount = liveCount,
                testTag = "dock_live",
                onClick = { onSelect(EfisDestination.LIVE_CENTRE) },
                modifier = Modifier.weight(1f)
            )
            DockItem(
                label = "Predict",
                icon = if (current == EfisDestination.PREDICTIONS) EfisDestination.PREDICTIONS.selectedIcon else EfisDestination.PREDICTIONS.unselectedIcon,
                selected = current == EfisDestination.PREDICTIONS,
                badgeCount = 0,
                testTag = "dock_predictions",
                onClick = { onSelect(EfisDestination.PREDICTIONS) },
                modifier = Modifier.weight(1f)
            )
            DockItem(
                label = "Hub",
                icon = if (secondaryActive) Icons.Filled.GridView else Icons.Outlined.GridView,
                selected = secondaryActive,
                badgeCount = 0,
                testTag = "dock_hub",
                onClick = onOpenHub,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun DockItem(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    badgeCount: Int,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val itemColor by animateColorAsState(
        targetValue = if (selected) glass.accent else glass.textSecondary,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dockItemColor"
    )
    val pillBg by animateColorAsState(
        targetValue = if (selected) {
            if (glass.isDark) Color.White.copy(alpha = 0.11f) else Color.White.copy(alpha = 0.70f)
        } else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dockPillBg"
    )
    val pillBorder by animateColorAsState(
        targetValue = if (selected) {
            if (glass.isDark) Color.White.copy(alpha = 0.28f) else Color.White.copy(alpha = 0.90f)
        } else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dockPillBorder"
    )
    val glowWidth by animateDpAsState(
        targetValue = if (selected) 20.dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "dockGlowWidth"
    )
    val liftY by animateDpAsState(
        targetValue = if (selected) (-1.5).dp else 0.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "dockLiftY"
    )

    val itemShape = RoundedCornerShape(26.dp)
    Box(
        modifier = modifier
            .height(56.dp)
            .offset(y = liftY)
            .clip(itemShape)
            .background(pillBg)
            .border(width = 1.dp, color = pillBorder, shape = itemShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = ripple(bounded = true, color = glass.accent),
                onClick = onClick
            )
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = label,
                    tint = itemColor,
                    modifier = Modifier.size(22.dp)
                )
                if (badgeCount > 0) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .align(Alignment.TopEnd)
                            .clip(CircleShape)
                            .background(glass.live)
                            .border(1.dp, glass.glassFillFloating, CircleShape)
                    )
                }
            }
            Spacer(Modifier.height(3.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                ),
                color = itemColor,
                maxLines = 1
            )
            if (glowWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp)
                        .size(width = glowWidth, height = 2.dp)
                        .clip(RoundedCornerShape(50))
                        .background(glass.accent)
                )
            }
        }
    }
}
