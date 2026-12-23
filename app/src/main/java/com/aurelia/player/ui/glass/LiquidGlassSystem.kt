package com.aurelia.player.ui.glass

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.data.GlassProfile
import com.aurelia.player.ui.AureliaPalette
import com.aurelia.player.ui.lightMode

/**
 * Authentic Apple-inspired Liquid Glass material system.
 *
 * Layered optical rendering:
 * 1. Neutral frosted body (obsidian-tinted in dark mode, milky crystalline in light mode)
 * 2. Subtle artwork-derived ambient color refraction
 * 3. Top internal specular sheen simulating curved glass curvature
 * 4. Optional slow light-caustic drift on MAXIMUM profile
 * 5. Crisp hairline Fresnel rim border (bright top-left, prism mid, soft bottom-right)
 * 6. Depth-aware soft shadow on elevated / floating tiers
 */
val LocalGlassProfile = staticCompositionLocalOf { GlassProfile.MAXIMUM }
val LocalAdaptiveAccent = staticCompositionLocalOf { Color(0xFF5DA9FF) }
val LocalReducedMotion = staticCompositionLocalOf { false }

enum class GlassTier {
    /** Very quiet backdrop for dense list items & subtle groupings */
    SUBTLE,
    /** Standard card/panel surface */
    SURFACE,
    /** Elevated floating bars (mini-player, bottom nav, chips) */
    FLOATING,
    /** Hero surfaces (Now Playing controls, splash emblem, featured Daily Mix) */
    PROMINENT
}

@Composable
fun LiquidGlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    luminousBoost: Float = 1.0f,
    tier: GlassTier = GlassTier.SURFACE,
    content: @Composable ColumnScope.() -> Unit
) {
    val profile = LocalGlassProfile.current
    val reducedMotion = LocalReducedMotion.current
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(520), label = "glassAccent")
    val shape = RoundedCornerShape(cornerRadius)
    val isPerf = profile == GlassProfile.PERFORMANCE
    val isLight = lightMode

    val shadowElevation = when {
        isPerf -> 0.dp
        tier == GlassTier.SUBTLE -> 0.dp
        tier == GlassTier.SURFACE -> 4.dp
        tier == GlassTier.FLOATING -> 14.dp
        else -> 18.dp
    }

    val baseTopAlpha = when (tier) {
        GlassTier.SUBTLE -> if (isLight) 0.56f else 0.08f
        GlassTier.SURFACE -> if (isLight) 0.72f else 0.13f
        GlassTier.FLOATING -> if (isLight) 0.84f else 0.22f
        GlassTier.PROMINENT -> if (isLight) 0.88f else 0.24f
    } * luminousBoost.coerceIn(0.6f, 1.35f)

    val baseBottomAlpha = when (tier) {
        GlassTier.SUBTLE -> if (isLight) 0.42f else 0.06f
        GlassTier.SURFACE -> if (isLight) 0.58f else 0.11f
        GlassTier.FLOATING -> if (isLight) 0.76f else 0.34f
        GlassTier.PROMINENT -> if (isLight) 0.78f else 0.38f
    }

    val tintAlpha = when (tier) {
        GlassTier.SUBTLE -> 0.03f
        GlassTier.SURFACE -> if (isLight) 0.05f else 0.08f
        GlassTier.FLOATING -> if (isLight) 0.07f else 0.11f
        GlassTier.PROMINENT -> if (isLight) 0.09f else 0.15f
    }

    val rimAlpha = when (tier) {
        GlassTier.SUBTLE -> if (isLight) 0.55f else 0.16f
        GlassTier.SURFACE -> if (isLight) 0.72f else 0.28f
        GlassTier.FLOATING -> if (isLight) 0.88f else 0.42f
        GlassTier.PROMINENT -> if (isLight) 0.92f else 0.48f
    }

    val drift = if (profile == GlassProfile.MAXIMUM && !reducedMotion && (tier == GlassTier.FLOATING || tier == GlassTier.PROMINENT)) {
        rememberInfiniteTransition(label = "glassDrift").animateFloat(
            initialValue = 0.08f,
            targetValue = 0.92f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 8500, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "driftX"
        )
    } else null

    val topColor = if (isLight) {
        Color.White.copy(alpha = baseTopAlpha.coerceIn(0f, 0.96f))
    } else {
        Color(0xFF1F2A3E).copy(alpha = (baseTopAlpha + 0.36f).coerceIn(0f, 0.78f))
    }

    val bottomColor = if (isLight) {
        Color(0xFFEAF0F9).copy(alpha = baseBottomAlpha.coerceIn(0f, 0.94f))
    } else {
        Color(0xFF0A101D).copy(alpha = (baseBottomAlpha + 0.40f).coerceIn(0f, 0.82f))
    }

    val shadowMod = if (shadowElevation > 0.dp) {
        Modifier.shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = if (isLight) Color(0x280E1B2E) else Color(0x8802050B),
            spotColor = if (isLight) Color(0x240E1B2E) else accent.copy(alpha = 0.22f)
        )
    } else Modifier

    Box(
        modifier = modifier
            .then(shadowMod)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(topColor, bottomColor)
                )
            )
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = if (isPerf) tintAlpha * 0.6f else tintAlpha),
                        Color.Transparent
                    ),
                    center = Offset(120f, 40f),
                    radius = 520f
                )
            )
            .drawWithContent {
                drawContent()
                val cr = CornerRadius(cornerRadius.toPx())

                // Subtle internal curved-glass specular sheen along top edge
                if (!isPerf) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = if (isLight) 0.55f else 0.14f),
                            0.18f to Color.White.copy(alpha = if (isLight) 0.16f else 0.03f),
                            0.45f to Color.Transparent
                        ),
                        cornerRadius = cr
                    )
                }

                // Soft moving caustic sheen on hero / floating glass
                drift?.let { d ->
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isLight) 0.24f else 0.09f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * d.value, 0f),
                            radius = size.width * 0.52f + 1f
                        ),
                        cornerRadius = cr
                    )
                }

                // Subtle inner shadow bevel at bottom edge for perceived thickness
                val inset = 1.dp.toPx()
                if (!isPerf && size.width > inset * 4 && size.height > inset * 4) {
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.Transparent,
                            0.85f to Color.Transparent,
                            1.0f to (if (isLight) Color(0x140E1B2E) else Color(0x38000000))
                        ),
                        topLeft = Offset(inset, inset),
                        size = Size(size.width - inset * 2, size.height - inset * 2),
                        cornerRadius = cr,
                        style = Stroke(width = 1.2.dp.toPx())
                    )
                }

                // Crisp hairline Fresnel rim border
                val rimBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = rimAlpha),
                        Color(0xFFD6E9FF).copy(alpha = rimAlpha * 0.42f),
                        accent.copy(alpha = rimAlpha * 0.30f),
                        Color.White.copy(alpha = rimAlpha * 0.52f)
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = cr,
                    style = Stroke(width = if (isLight) 1.dp.toPx() else 0.9.dp.toPx())
                )
            }
            .padding(contentPadding)
    ) {
        Column(content = content)
    }
}

@Composable
fun LiquidGlassCapsule(
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    content: @Composable RowScope.() -> Unit
) {
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(320), label = "capTint")
    val isLight = lightMode
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(stiffness = 560f, dampingRatio = 0.78f),
        label = "capScale"
    )

    val bg by animateColorAsState(
        targetValue = when {
            selected && isLight -> accent.copy(alpha = 0.22f)
            selected -> accent.copy(alpha = 0.32f)
            isLight -> Color.White.copy(alpha = 0.72f)
            else -> Color.White.copy(alpha = 0.10f)
        },
        animationSpec = tween(220),
        label = "capBg"
    )

    val borderTop = when {
        selected -> Color.White.copy(alpha = if (isLight) 0.95f else 0.78f)
        isLight -> Color.White.copy(alpha = 0.9f)
        else -> Color.White.copy(alpha = 0.28f)
    }
    val borderBottom = when {
        selected -> accent.copy(alpha = 0.65f)
        isLight -> Color(0x1C0E1B2E)
        else -> Color.White.copy(alpha = 0.08f)
    }

    Surface(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(
            width = 0.9.dp,
            brush = Brush.linearGradient(listOf(borderTop, borderBottom))
        )
    ) {
        Row(
            modifier = Modifier.padding(contentPadding),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            content = content
        )
    }
}

@Composable
fun LiquidGlassButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    size: Dp = 44.dp,
    highlighted: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(320), label = "btnTint")
    val isLight = lightMode
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.89f else 1f,
        animationSpec = spring(stiffness = 580f, dampingRatio = 0.72f),
        label = "btnScale"
    )

    val bgBrush = when {
        highlighted -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.96f),
                accent.copy(alpha = 0.88f)
            )
        )
        isLight -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.88f),
                Color(0xFFE7EEF8).copy(alpha = 0.82f)
            )
        )
        else -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.07f)
            )
        )
    }

    val shadowMod = if (highlighted) {
        Modifier.shadow(
            elevation = 12.dp,
            shape = CircleShape,
            ambientColor = accent.copy(alpha = 0.4f),
            spotColor = accent.copy(alpha = 0.45f)
        )
    } else Modifier

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .then(shadowMod)
            .clip(CircleShape)
            .background(bgBrush)
            .drawWithContent {
                drawContent()
                drawCircle(
                    brush = Brush.linearGradient(
                        listOf(
                            Color.White.copy(alpha = if (highlighted) 0.92f else if (isLight) 0.95f else 0.42f),
                            if (isLight && !highlighted) Color(0x200E1B2E) else Color.White.copy(alpha = 0.10f)
                        )
                    ),
                    style = Stroke(width = 0.9.dp.toPx())
                )
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
fun LiquidGlassDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(0.6.dp)
            .background(AureliaPalette.divider)
    )
}

@Composable
fun LiquidGlassSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            color = AureliaPalette.inkPrimary,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = (-0.2).sp
        )
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                color = LocalAdaptiveAccent.current,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 6.dp, vertical = 4.dp)
            )
        }
    }
}
