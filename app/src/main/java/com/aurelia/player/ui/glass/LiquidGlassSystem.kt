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
 * Next-Generation Optical Liquid Glass Material System (v3.4.0).
 *
 * Inspired by Apple's 2025–2026 Liquid Glass material language:
 * 1. Crystal-clear optical lensing body (true translucency over artwork/custom wallpaper)
 * 2. Ambient color scattering & internal curved-surface depth gradient
 * 3. Directional specular meniscus highlights along top & bottom edges
 * 4. Chromatic-dispersion prism Fresnel rim (cyan / white / soft magenta glint)
 * 5. Moving caustic sheen on floating & prominent hero tiers
 * 6. Responsive spring-physics press feedback & edge illumination
 */
val LocalGlassProfile = staticCompositionLocalOf { GlassProfile.MAXIMUM }
val LocalAdaptiveAccent = staticCompositionLocalOf { Color(0xFF5DA9FF) }
val LocalReducedMotion = staticCompositionLocalOf { false }
val LocalGlassRefraction = staticCompositionLocalOf { 0.72f }

enum class GlassTier {
    /** Ultra-quiet crystal layer for dense song lists & secondary metadata */
    SUBTLE,
    /** Balanced optical card surface */
    SURFACE,
    /** Elevated floating lens (mini-player, bottom nav, lyric pill, chips) */
    FLOATING,
    /** Hero liquid lens (Now Playing controls, splash emblem, featured card) */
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
    val refraction = LocalGlassRefraction.current.coerceIn(0f, 1f)
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(520), label = "glassAccent")
    val shape = RoundedCornerShape(cornerRadius)
    val isPerf = profile == GlassProfile.PERFORMANCE
    val isLight = lightMode

    val shadowElevation = when {
        isPerf -> 0.dp
        tier == GlassTier.SUBTLE -> 0.dp
        tier == GlassTier.SURFACE -> 6.dp
        tier == GlassTier.FLOATING -> 16.dp
        else -> 22.dp
    }

    // Crystal-clear optical opacity (lets the background wave / custom wallpaper shine through)
    val darkTopAlpha = when (tier) {
        GlassTier.SUBTLE -> 0.16f
        GlassTier.SURFACE -> 0.22f
        GlassTier.FLOATING -> 0.30f
        GlassTier.PROMINENT -> 0.28f
    } * luminousBoost.coerceIn(0.65f, 1.3f)

    val darkBottomAlpha = when (tier) {
        GlassTier.SUBTLE -> 0.12f
        GlassTier.SURFACE -> 0.24f
        GlassTier.FLOATING -> 0.38f
        GlassTier.PROMINENT -> 0.40f
    }

    val lightTopAlpha = when (tier) {
        GlassTier.SUBTLE -> 0.34f
        GlassTier.SURFACE -> 0.46f
        GlassTier.FLOATING -> 0.56f
        GlassTier.PROMINENT -> 0.52f
    } * luminousBoost.coerceIn(0.65f, 1.25f)

    val lightBottomAlpha = when (tier) {
        GlassTier.SUBTLE -> 0.22f
        GlassTier.SURFACE -> 0.32f
        GlassTier.FLOATING -> 0.44f
        GlassTier.PROMINENT -> 0.38f
    }

    val rimStrength = when (tier) {
        GlassTier.SUBTLE -> 0.42f
        GlassTier.SURFACE -> 0.65f
        GlassTier.FLOATING -> 0.88f
        GlassTier.PROMINENT -> 0.96f
    } * (0.45f + refraction * 0.55f)

    val drift = if (profile == GlassProfile.MAXIMUM && !reducedMotion && (tier == GlassTier.FLOATING || tier == GlassTier.PROMINENT)) {
        rememberInfiniteTransition(label = "glassDrift").animateFloat(
            initialValue = 0.06f,
            targetValue = 0.94f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 9000, easing = LinearEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "driftX"
        )
    } else null

    val topColor = if (isLight) {
        Color.White.copy(alpha = lightTopAlpha.coerceIn(0f, 0.86f))
    } else {
        Color(0xFF172336).copy(alpha = darkTopAlpha.coerceIn(0.08f, 0.60f))
    }

    val bottomColor = if (isLight) {
        Color(0xFFEDF4FF).copy(alpha = lightBottomAlpha.coerceIn(0f, 0.82f))
    } else {
        Color(0xFF0A1220).copy(alpha = darkBottomAlpha.coerceIn(0.10f, 0.66f))
    }

    val prismCyan = Color(0xFF4BE6FF)
    val prismViolet = Color(0xFFD778FF)
    val tintAlpha = (0.06f + refraction * 0.10f) * when (tier) {
        GlassTier.SUBTLE -> 0.45f
        GlassTier.SURFACE -> 0.72f
        GlassTier.FLOATING -> 0.95f
        GlassTier.PROMINENT -> 1.15f
    }

    val shadowMod = if (shadowElevation > 0.dp) {
        Modifier.shadow(
            elevation = shadowElevation,
            shape = shape,
            ambientColor = if (isLight) Color(0x280E1B2E) else Color(0x9902050B),
            spotColor = if (isLight) Color(0x28102A52) else accent.copy(alpha = 0.28f)
        )
    } else Modifier

    Box(
        modifier = modifier
            .then(shadowMod)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(topColor, Color.Transparent.copy(alpha = (topColor.alpha + bottomColor.alpha) * 0.42f), bottomColor)
                )
            )
            // Soft internal light transmission from top-left
            .background(
                Brush.radialGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isLight) 0.34f * refraction else 0.14f * refraction),
                        accent.copy(alpha = if (isPerf) tintAlpha * 0.5f else tintAlpha),
                        Color.Transparent
                    ),
                    center = Offset(90f, 30f),
                    radius = 560f
                )
            )
            .drawWithContent {
                drawContent()
                val cr = CornerRadius(cornerRadius.toPx())

                if (!isPerf) {
                    // Curved-lens top meniscus sheen
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0.0f to Color.White.copy(alpha = if (isLight) 0.62f * (0.5f + refraction * 0.5f) else 0.26f * (0.5f + refraction * 0.5f)),
                            0.12f to Color.White.copy(alpha = if (isLight) 0.20f else 0.06f),
                            0.36f to Color.Transparent
                        ),
                        cornerRadius = cr
                    )

                    // Bottom lens bounce reflection
                    drawRoundRect(
                        brush = Brush.verticalGradient(
                            0.68f to Color.Transparent,
                            0.94f to prismCyan.copy(alpha = 0.05f * refraction),
                            1.0f to Color.White.copy(alpha = if (isLight) 0.30f else 0.12f * refraction)
                        ),
                        cornerRadius = cr
                    )

                    // Subtle chromatic edge refraction band (top-right violet + bottom-left cyan)
                    if (refraction > 0.08f && (tier == GlassTier.FLOATING || tier == GlassTier.PROMINENT || tier == GlassTier.SURFACE)) {
                        val inset = 1.6.dp.toPx()
                        if (size.width > inset * 6 && size.height > inset * 6) {
                            drawRoundRect(
                                brush = Brush.linearGradient(
                                    colors = listOf(
                                        Color.White.copy(alpha = 0.26f * rimStrength),
                                        prismCyan.copy(alpha = 0.18f * refraction * (if (tier == GlassTier.PROMINENT) 1.2f else 0.85f)),
                                        Color.Transparent,
                                        prismViolet.copy(alpha = 0.17f * refraction * (if (tier == GlassTier.PROMINENT) 1.15f else 0.8f)),
                                        Color.White.copy(alpha = 0.18f * rimStrength)
                                    ),
                                    start = Offset(0f, size.height),
                                    end = Offset(size.width, 0f)
                                ),
                                topLeft = Offset(inset, inset),
                                size = Size(size.width - inset * 2, size.height - inset * 2),
                                cornerRadius = cr,
                                style = Stroke(width = 2.6.dp.toPx())
                            )
                        }
                    }
                }

                // Moving caustic light glint on elevated / hero glass
                drift?.let { d ->
                    drawRoundRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isLight) 0.28f else 0.12f),
                                prismCyan.copy(alpha = 0.05f * refraction),
                                Color.Transparent
                            ),
                            center = Offset(size.width * d.value, 0f),
                            radius = size.width * 0.56f + 1f
                        ),
                        cornerRadius = cr
                    )
                }

                // Crisp optical Fresnel outer rim (fine specular edge + prismatic dispersion)
                val rimBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = (0.78f * rimStrength).coerceIn(0f, 0.96f)),
                        prismCyan.copy(alpha = (0.46f * refraction * rimStrength).coerceIn(0f, 0.72f)),
                        Color.White.copy(alpha = (0.28f * rimStrength).coerceIn(0f, 0.65f)),
                        prismViolet.copy(alpha = (0.42f * refraction * rimStrength).coerceIn(0f, 0.68f)),
                        Color.White.copy(alpha = (0.62f * rimStrength).coerceIn(0f, 0.88f))
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = cr,
                    style = Stroke(width = if (tier == GlassTier.PROMINENT || tier == GlassTier.FLOATING) 1.15.dp.toPx() else 0.9.dp.toPx())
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
    val refraction = LocalGlassRefraction.current.coerceIn(0f, 1f)
    val isLight = lightMode
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.93f else 1f,
        animationSpec = spring(stiffness = 560f, dampingRatio = 0.72f),
        label = "capScale"
    )

    val bg by animateColorAsState(
        targetValue = when {
            selected && isLight -> accent.copy(alpha = 0.24f)
            selected -> accent.copy(alpha = 0.36f)
            isLight -> Color.White.copy(alpha = 0.56f)
            else -> Color.White.copy(alpha = 0.13f)
        },
        animationSpec = tween(220),
        label = "capBg"
    )

    val prismCyan = Color(0xFF4BE6FF)
    val prismViolet = Color(0xFFD778FF)
    val borderColors = when {
        selected -> listOf(
            Color.White.copy(alpha = 0.92f),
            prismCyan.copy(alpha = 0.55f * refraction),
            accent.copy(alpha = 0.70f)
        )
        isLight -> listOf(
            Color.White.copy(alpha = 0.95f),
            Color(0xFFD5E6FF).copy(alpha = 0.65f),
            Color(0x220E1B2E)
        )
        else -> listOf(
            Color.White.copy(alpha = 0.44f),
            prismCyan.copy(alpha = 0.18f * refraction),
            prismViolet.copy(alpha = 0.14f * refraction),
            Color.White.copy(alpha = 0.16f)
        )
    }

    Surface(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = CircleShape,
        color = bg,
        border = BorderStroke(
            width = if (selected) 1.1.dp else 0.85.dp,
            brush = Brush.linearGradient(borderColors)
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
    val refraction = LocalGlassRefraction.current.coerceIn(0f, 1f)
    val isLight = lightMode
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = spring(stiffness = 600f, dampingRatio = 0.70f),
        label = "btnScale"
    )

    val bgBrush = when {
        highlighted -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.96f),
                accent.copy(alpha = 0.90f)
            )
        )
        isLight -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.72f),
                Color(0xFFE3EEFF).copy(alpha = 0.56f)
            )
        )
        else -> Brush.linearGradient(
            listOf(
                Color.White.copy(alpha = 0.24f),
                Color.White.copy(alpha = 0.08f)
            )
        )
    }

    val shadowMod = if (highlighted) {
        Modifier.shadow(
            elevation = 14.dp,
            shape = CircleShape,
            ambientColor = accent.copy(alpha = 0.44f),
            spotColor = accent.copy(alpha = 0.52f)
        )
    } else Modifier

    val prismCyan = Color(0xFF4BE6FF)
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
                            Color.White.copy(alpha = if (highlighted) 0.95f else if (isLight) 0.92f else 0.58f),
                            prismCyan.copy(alpha = if (highlighted) 0.4f else 0.22f * refraction),
                            if (isLight && !highlighted) Color(0x200E1B2E) else Color.White.copy(alpha = 0.16f)
                        )
                    ),
                    style = Stroke(width = 1.dp.toPx())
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
