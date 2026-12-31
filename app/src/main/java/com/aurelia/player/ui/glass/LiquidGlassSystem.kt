package com.aurelia.player.ui.glass
import androidx.compose.foundation.layout.width
import com.aurelia.player.ui.BodyFont
import com.aurelia.player.ui.DisplayFont

import androidx.compose.foundation.border
import androidx.compose.ui.draw.drawBehind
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
    val accent = LocalAdaptiveAccent.current
    val refraction = LocalGlassRefraction.current.coerceIn(0f, 1f)
    val shape = RoundedCornerShape(cornerRadius)
    val isLight = lightMode
    // Only the floating bars bend the wallpaper; sheets live in their own window and can't share it.
    val view = androidx.compose.ui.platform.LocalView.current
    val inDialog = view.parent is androidx.compose.ui.window.DialogWindowProvider
    val source = if (inDialog) LocalSheetBackdrop.current?.takeIf { it.second === view }?.first else LocalBackdropLayer.current
    val backdrop = source.takeIf { tier == GlassTier.FLOATING && android.os.Build.VERSION.SDK_INT >= 33 }
    val dense = when (tier) {
        GlassTier.SUBTLE -> if (isLight) 0.62f else 0.22f
        GlassTier.SURFACE -> if (isLight) 0.72f else 0.38f
        GlassTier.FLOATING -> if (backdrop != null) 0.58f else 0.93f
        GlassTier.PROMINENT -> if (isLight) 0.82f else 0.50f
    }
    // Long lists use the faint tier without bevels so scrolling stays smooth.
    val strength = if (tier == GlassTier.SUBTLE) 0f else 0.55f + 0.45f * refraction
    // Metallic bevel: bright top-left edge, album-tinted lower-right. Long lists (SUBTLE) stay flat.
    val rim = androidx.compose.ui.graphics.Brush.linearGradient(listOf(
        Color.White.copy(alpha = 0.75f), Color.White.copy(alpha = 0.10f),
        accent.copy(alpha = 0.25f), accent.copy(alpha = 0.85f), Color.White.copy(alpha = 0.40f)))
    val edged = if (tier == GlassTier.SUBTLE) Modifier else Modifier.border(BorderStroke(1.4.dp, rim), shape)
    Box(modifier = modifier.clip(shape).then(edged)) {
        if (backdrop != null) RefractedBackdrop(backdrop, cornerRadius)
        Box(Modifier.matchParentSize().liquid3d(cornerRadius, accent, isLight, strength, dense))
        Column(Modifier.padding(contentPadding), content = content)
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
            .liquid3d(100.dp, LocalAdaptiveAccent.current, isLight, 0.6f, 0f)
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
    dome: Boolean = false,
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
                Color(0xFFFF9A7A),
                Color(0xFFF0452D)
            )
        )
        isLight -> Brush.linearGradient(
            listOf(
                Color(0xFFF4FAFF).copy(alpha = 0.85f),
                Color(0xFF8FC0FF).copy(alpha = 0.70f)
            )
        )
        else -> Brush.linearGradient(
            listOf(
                Color(0xFF6FB4FF).copy(alpha = 0.42f),
                Color(0xFF12336F).copy(alpha = 0.34f)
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
            .liquid3d(100.dp, accent, isLight, 0.75f, 0f)
            .background(bgBrush)
            .drawBehind {
                if (dome) drawCircle(
                    Brush.verticalGradient(listOf(Color.White, Color(0xFFCFE3FF))), this.size.minDimension * 0.38f
                )
            }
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
    onAction: (() -> Unit)? = null,
    accent: Color = AureliaPalette.accentSection
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(4.dp)
                    .height(18.dp)
                    .clip(RoundedCornerShape(50))
                    .background(accent)
            )
            Text(
                text = title,
                color = AureliaPalette.inkPrimary,
                fontFamily = DisplayFont,
                fontSize = 18.5.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = (-0.3).sp
            )
        }
        if (actionLabel != null && onAction != null) {
            Text(
                text = actionLabel,
                color = AureliaPalette.accentAction,
                fontFamily = BodyFont,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(50))
                    .background(AureliaPalette.accentAction.copy(alpha = 0.12f))
                    .clickable(onClick = onAction)
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }
    }
}
