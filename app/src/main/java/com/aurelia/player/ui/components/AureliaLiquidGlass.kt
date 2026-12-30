package com.aurelia.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared 3D Refractive Liquid Glass design system + Gemini-style iridescent AI aura
 * & liquid touch ripple feedback for Aurelia Music.
 */
object AureliaGlassDefaults {
    val VioletAccent = Color(0xFF8B5CF6)
    val CyanRim = Color(0xFF60D5FF)
    val MagentaGlow = Color(0xFFE879F9)
    val BlueGlow = Color(0xFF38BDF8)
    val ObsidianTint = Color(0xFF101324)
    val GlassWhite = Color(0xFFFFFFFF)
}

/**
 * Smooth, iridescent AI-assistant edge glow & expanding ripple aura.
 * Drop inside a full-screen Box on AiDjScreen (or when opening the AI assistant).
 */
@Composable
fun AiAssistantAuraOverlay(
    active: Boolean,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 32.dp
) {
    AnimatedVisibility(
        visible = active,
        enter = fadeIn(tween(420, easing = FastOutSlowInEasing)),
        exit = fadeOut(tween(520, easing = FastOutSlowInEasing)),
        modifier = modifier
    ) {
        val transition = rememberInfiniteTransition(label = "ai_aura")
        val angle by transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(4600, easing = LinearEasing)),
            label = "aura_angle"
        )
        val pulse by transition.animateFloat(
            initialValue = 0.65f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                tween(1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "aura_pulse"
        )

        val colors = listOf(
            AureliaGlassDefaults.BlueGlow.copy(alpha = 0.85f * pulse),
            AureliaGlassDefaults.VioletAccent.copy(alpha = 0.90f * pulse),
            AureliaGlassDefaults.MagentaGlow.copy(alpha = 0.82f * pulse),
            AureliaGlassDefaults.CyanRim.copy(alpha = 0.88f * pulse),
            AureliaGlassDefaults.BlueGlow.copy(alpha = 0.85f * pulse)
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .drawBehind {
                    val r = cornerRadius.toPx()
                    val sweep = Brush.sweepGradient(colors = colors, center = center)
                    // Soft wide outer bloom along screen edges
                    rotate(angle, pivot = center) {
                        drawRoundRect(
                            brush = sweep,
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = (18.dp.toPx() * pulse))
                        )
                    }
                    // Crisp bright chromatic inner rim
                    rotate(angle * 0.7f, pivot = center) {
                        drawRoundRect(
                            brush = sweep,
                            cornerRadius = CornerRadius(r, r),
                            style = Stroke(width = 3.dp.toPx())
                        )
                    }
                }
        )
    }
}

/**
 * Tactile spring scale + subtle luminous touch press highlight for snappy glass buttons.
 */
fun Modifier.liquidTouchRipple(
    onClick: () -> Unit,
    accentColor: Color = AureliaGlassDefaults.CyanRim
): Modifier = composed {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.55f, stiffness = 500f),
        label = "touch_scale"
    )
    val glowAlpha by animateFloatAsState(
        targetValue = if (pressed) 0.30f else 0f,
        animationSpec = tween(180),
        label = "touch_glow"
    )
    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .drawWithContent {
            drawContent()
            if (glowAlpha > 0.01f) {
                drawRoundRect(
                    color = accentColor.copy(alpha = glowAlpha),
                    cornerRadius = CornerRadius(20.dp.toPx(), 20.dp.toPx())
                )
            }
        }
        .clickable(interactionSource = source, indication = null, onClick = onClick)
}

/** Layered 3D refractive glass container with caustic bloom, wet specular top line & chromatic rim. */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    accentColor: Color = AureliaGlassDefaults.VioletAccent,
    elevation: Dp = 14.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable BoxScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .shadow(
                elevation = elevation,
                shape = shape,
                ambientColor = accentColor.copy(alpha = 0.42f),
                spotColor = AureliaGlassDefaults.CyanRim.copy(alpha = 0.28f)
            )
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.16f),
                        accentColor.copy(alpha = 0.14f),
                        AureliaGlassDefaults.ObsidianTint.copy(alpha = 0.72f)
                    ),
                    start = Offset.Zero,
                    end = Offset(600f, 600f)
                )
            )
            .drawBehind {
                val r = cornerRadius.toPx()
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(size.width * 0.25f, size.height * 1.05f),
                        radius = size.width * 0.7f
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.08f),
                        radius = size.width * 0.55f
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
                drawRoundRect(
                    brush = Brush.horizontalGradient(
                        colors = listOf(
                            Color.Transparent,
                            Color.White.copy(alpha = 0.65f),
                            AureliaGlassDefaults.CyanRim.copy(alpha = 0.35f),
                            Color.Transparent
                        )
                    ),
                    topLeft = Offset(r * 0.65f, 3f),
                    size = Size(size.width - r * 1.3f, 2.5f),
                    cornerRadius = CornerRadius(2f, 2f)
                )
                drawRoundRect(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color.White.copy(alpha = 0.55f),
                            accentColor.copy(alpha = 0.32f),
                            AureliaGlassDefaults.CyanRim.copy(alpha = 0.45f),
                            Color.White.copy(alpha = 0.40f)
                        )
                    ),
                    cornerRadius = CornerRadius(r, r),
                    style = Stroke(width = 1.4.dp.toPx())
                )
            }
            .padding(contentPadding),
        content = content
    )
}

/** 3D Liquid Glass notice/toast/alert banner matching the player's refractive glass style. */
@Composable
fun LiquidGlassNoticeBanner(
    visible: Boolean,
    title: String,
    message: String,
    icon: ImageVector? = null,
    accentColor: Color = AureliaGlassDefaults.VioletAccent,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(),
        exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(),
        modifier = modifier
    ) {
        LiquidGlassCard(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp),
            cornerRadius = 20.dp,
            accentColor = accentColor,
            elevation = 16.dp,
            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (icon != null) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(accentColor.copy(alpha = 0.25f))
                            .border(
                                width = 1.dp,
                                brush = Brush.linearGradient(
                                    listOf(Color.White.copy(alpha = 0.7f), accentColor.copy(alpha = 0.5f))
                                ),
                                shape = CircleShape
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = message,
                        color = Color.White.copy(alpha = 0.80f),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        maxLines = 2
                    )
                }
                if (actionLabel != null && onAction != null) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = accentColor.copy(alpha = 0.35f),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                        modifier = Modifier.liquidTouchRipple(onClick = onAction, accentColor = accentColor)
                    ) {
                        Text(
                            text = actionLabel,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

/** Pill-shaped 3D Liquid Glass shortcut chip with springy touch ripple. */
@Composable
fun LiquidGlassActionChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    accentColor: Color = AureliaGlassDefaults.VioletAccent,
    active: Boolean = false,
    modifier: Modifier = Modifier
) {
    LiquidGlassCard(
        modifier = modifier.liquidTouchRipple(onClick = onClick, accentColor = accentColor),
        cornerRadius = 18.dp,
        accentColor = if (active) accentColor else AureliaGlassDefaults.CyanRim.copy(alpha = 0.55f),
        elevation = if (active) 12.dp else 6.dp,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = if (active) Color.White else Color.White.copy(alpha = 0.88f),
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = label,
                color = Color.White.copy(alpha = if (active) 1f else 0.85f),
                fontSize = 10.5.sp,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
