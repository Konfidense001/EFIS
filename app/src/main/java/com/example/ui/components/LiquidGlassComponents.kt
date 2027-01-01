package com.example.ui.components

import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalEfisGlass
import com.example.ui.theme.LocalEfisReducedEffects

/**
 * Three-tier 3D Liquid Glass elevation system mixing Electric Cyan + Dark Espresso Brown:
 * - SURFACE: lightweight translucent glass panel (zero heavy shadow overdraw on Android Go).
 * - ELEVATED: richer cyan-to-bronze rim light, inner specular sheen & soft shadow.
 * - FLOATING: premium glass treatment for navigation dock, primary actions & modal sheets.
 */
enum class GlassElevation {
    SURFACE,
    ELEVATED,
    FLOATING
}

/** Respects system Animator Duration Scale for reduced-motion / budget Android devices. */
@Composable
fun rememberReducedMotionEnabled(): Boolean {
    val context = LocalContext.current
    return remember(context) {
        try {
            val scale = Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
            scale == 0f
        } catch (_: Exception) {
            false
        }
    }
}

/**
 * Dual-tone Pitch Black + Electric Cyan + subtle Dark Espresso Brown ambient backdrop.
 * Zero continuous animations, zero GPU blur shaders — smooth even on Android Go.
 */
@Composable
fun EfisBackdrop(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    val glass = LocalEfisGlass.current
    val reducedEffects = LocalEfisReducedEffects.current
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(glass.canvasStart, glass.canvasEnd, glass.canvasStart)
                )
            )
            .then(
                if (reducedEffects) Modifier else Modifier.drawBehind {
                    // Upper-right soft white-glass ambient reflection
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glass.ambientGlow, Color.Transparent),
                            center = Offset(size.width * 0.88f, size.height * 0.05f),
                            radius = size.width * 0.85f
                        ),
                        center = Offset(size.width * 0.88f, size.height * 0.05f),
                        radius = size.width * 0.85f
                    )
                    // Whisper of cool cyan depth behind glass
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glass.secondaryGlow, Color.Transparent),
                            center = Offset(size.width * 0.18f, size.height * 0.22f),
                            radius = size.width * 0.72f
                        ),
                        center = Offset(size.width * 0.18f, size.height * 0.22f),
                        radius = size.width * 0.72f
                    )
                    // Lower-left Dark Espresso Brown / Bronze counter-glow
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(glass.espressoGlow, Color.Transparent),
                            center = Offset(size.width * 0.10f, size.height * 0.72f),
                            radius = size.width * 0.80f
                        ),
                        center = Offset(size.width * 0.10f, size.height * 0.72f),
                        radius = size.width * 0.80f
                    )
                }
            )
    ) {
        content()
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    elevated: Boolean = false,
    elevation: GlassElevation = if (elevated) GlassElevation.ELEVATED else GlassElevation.SURFACE,
    accentRim: Boolean = false,
    warmTint: Boolean = false,
    padding: PaddingValues = PaddingValues(16.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val glass = LocalEfisGlass.current
    val reducedEffects = LocalEfisReducedEffects.current
    val resolvedElevation = if (elevated && elevation == GlassElevation.SURFACE) GlassElevation.ELEVATED else elevation

    // Lightweight shadows: skip shadow pass on SURFACE cards (and when reducedEffects is on) for smooth scrolling on Android Go.
    val shadowDp = when {
        reducedEffects -> 0.dp
        resolvedElevation == GlassElevation.SURFACE -> 0.dp
        resolvedElevation == GlassElevation.ELEVATED -> if (glass.isDark) 10.dp else 7.dp
        else -> if (glass.isDark) 18.dp else 14.dp
    }
    val spotColor = when {
        reducedEffects -> Color.Transparent
        glass.isDark -> Color.Black.copy(alpha = 0.56f)
        else -> Color(0xFF0A1418).copy(alpha = 0.14f)
    }

    val topFill = when {
        warmTint -> glass.glassFillWarm
        resolvedElevation == GlassElevation.SURFACE -> glass.glassFill
        resolvedElevation == GlassElevation.ELEVATED -> glass.glassFillElevated
        else -> glass.glassFillFloating
    }
    val bottomFill = when {
        warmTint -> glass.glassFill.copy(alpha = if (glass.isDark) 0.74f else 0.90f)
        resolvedElevation == GlassElevation.SURFACE -> glass.glassFill.copy(alpha = if (glass.isDark) 0.72f else 0.88f)
        resolvedElevation == GlassElevation.ELEVATED -> glass.glassFill.copy(alpha = if (glass.isDark) 0.82f else 0.92f)
        else -> glass.glassFillElevated.copy(alpha = if (glass.isDark) 0.88f else 0.96f)
    }

    // Translucent frosted white-glass specular borders with only subtle semantic/warm tinting
    val borderBrush = when {
        accentRim -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (glass.isDark) 0.46f else 0.95f),
                glass.accent.copy(alpha = if (glass.isDark) 0.20f else 0.22f),
                glass.glassBorderBottom
            )
        )
        warmTint -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (glass.isDark) 0.30f else 0.90f),
                glass.bronzeBorder,
                glass.glassBorderBottom
            )
        )
        resolvedElevation == GlassElevation.FLOATING -> Brush.verticalGradient(
            colors = listOf(
                Color.White.copy(alpha = if (glass.isDark) 0.44f else 0.96f),
                glass.glassBorderMid,
                glass.glassBorderBottom
            )
        )
        resolvedElevation == GlassElevation.ELEVATED -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (glass.isDark) 0.38f else 0.94f),
                glass.glassBorderMid,
                glass.glassBorderBottom
            )
        )
        else -> Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (glass.isDark) 0.24f else 0.85f),
                glass.glassBorderMid.copy(alpha = if (glass.isDark) 0.12f else 0.45f),
                glass.glassBorderBottom
            )
        )
    }

    val sheenAlpha = when {
        reducedEffects -> 0f
        resolvedElevation == GlassElevation.SURFACE -> if (glass.isDark) 0.06f else 0.30f
        resolvedElevation == GlassElevation.ELEVATED -> if (glass.isDark) 0.10f else 0.45f
        else -> if (glass.isDark) 0.13f else 0.55f
    }

    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier
    val shadowMod = if (shadowDp > 0.dp) {
        Modifier.shadow(
            elevation = shadowDp,
            shape = shape,
            ambientColor = Color.Black.copy(alpha = if (glass.isDark) 0.70f else 0.14f),
            spotColor = spotColor
        )
    } else Modifier

    Box(
        modifier = modifier
            .then(shadowMod)
            .clip(shape)
            .background(Brush.verticalGradient(listOf(topFill, bottomFill)))
            .then(
                if (sheenAlpha > 0f) {
                    Modifier.drawWithContent {
                        drawRect(
                            brush = Brush.verticalGradient(
                                colors = listOf(Color.White.copy(alpha = sheenAlpha), Color.Transparent),
                                startY = 0f,
                                endY = size.height * 0.30f
                            )
                        )
                        drawContent()
                        val inset = 1.dp.toPx()
                        drawRoundRect(
                            brush = Brush.horizontalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = if (glass.isDark) 0.38f else 0.85f),
                                    Color.Transparent
                                )
                            ),
                            topLeft = Offset(size.width * 0.10f, inset),
                            size = Size(size.width * 0.80f, 1.dp.toPx()),
                            cornerRadius = CornerRadius(2f, 2f)
                        )
                    }
                } else Modifier
            )
            .border(width = 1.dp, brush = borderBrush, shape = shape)
            .then(clickMod)
    ) {
        Column(modifier = Modifier.padding(padding), content = content)
    }
}

@Composable
fun GlassPill(
    text: String,
    color: Color = LocalEfisGlass.current.accent,
    softBg: Color = LocalEfisGlass.current.accentSoft,
    dotColor: Color? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(50))
            .background(softBg)
            .border(1.dp, color.copy(alpha = 0.42f), RoundedCornerShape(50))
            .padding(horizontal = 10.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        if (dotColor != null) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
        }
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = glass.textPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = glass.textSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (actionLabel != null && onAction != null) {
            Surface(
                onClick = onAction,
                shape = RoundedCornerShape(50),
                color = Color.Transparent,
                modifier = Modifier.height(48.dp)
            ) {
                Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(horizontal = 10.dp)) {
                    Text(
                        text = actionLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = glass.accent
                    )
                }
            }
        }
    }
}

@Composable
fun MetricTile(
    label: String,
    value: String,
    caption: String? = null,
    accent: Color = LocalEfisGlass.current.textPrimary,
    modifier: Modifier = Modifier,
    warmTint: Boolean = false
) {
    val glass = LocalEfisGlass.current
    GlassCard(
        modifier = modifier,
        shape = RoundedCornerShape(18.dp),
        elevation = GlassElevation.SURFACE,
        warmTint = warmTint,
        padding = PaddingValues(13.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = MaterialTheme.typography.labelSmall,
            color = glass.textSecondary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(5.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
            color = accent,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        if (!caption.isNullOrBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = caption,
                style = MaterialTheme.typography.bodySmall,
                color = glass.textSubtle,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun EmptyIntelligenceState(
    icon: ImageVector,
    title: String,
    message: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    GlassCard(
        modifier = modifier.fillMaxWidth(),
        elevation = GlassElevation.ELEVATED,
        warmTint = true,
        padding = PaddingValues(24.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .background(if (glass.isDark) Color.White.copy(alpha = 0.07f) else glass.bronzeSoft)
                    .border(1.dp, Color.White.copy(alpha = if (glass.isDark) 0.28f else 0.80f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = title,
                    tint = glass.accent,
                    modifier = Modifier.size(24.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = glass.textPrimary
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = glass.textSecondary
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(14.dp))
                Surface(
                    onClick = onAction,
                    shape = RoundedCornerShape(50),
                    color = glass.accent,
                    modifier = Modifier.height(48.dp)
                ) {
                    Box(
                        modifier = Modifier.padding(horizontal = 22.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = actionLabel,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                            color = glass.onAccent
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun GlassFilterChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val glass = LocalEfisGlass.current
    val shape = RoundedCornerShape(50)
    Box(
        modifier = modifier
            .height(48.dp)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = shape,
            color = if (selected) {
                if (glass.isDark) Color.White.copy(alpha = 0.12f) else glass.accentSoft
            } else {
                if (glass.isDark) Color.White.copy(alpha = 0.04f) else glass.glassFill.copy(alpha = 0.78f)
            },
            border = BorderStroke(
                1.dp,
                if (selected) {
                    if (glass.isDark) Color.White.copy(alpha = 0.36f) else glass.accent.copy(alpha = 0.45f)
                } else {
                    if (glass.isDark) Color.White.copy(alpha = 0.14f) else Color(0x22061014)
                }
            )
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (selected) glass.accent else glass.textSecondary,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                maxLines = 1
            )
        }
    }
}

@Composable
fun HorizontalGap(width: Dp) = Spacer(Modifier.width(width))
