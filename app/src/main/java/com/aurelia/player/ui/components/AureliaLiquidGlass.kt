package com.aurelia.player.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Shared 3D Refractive Liquid Glass design system for Aurelia Music.
 * Use across app sections, queue/lyrics panels, action pills, dialogs, and notice banners.
 */
object AureliaGlassDefaults {
    val VioletAccent = Color(0xFF8B5CF6)
    val CyanRim = Color(0xFF60D5FF)
    val ObsidianTint = Color(0xFF101324)
    val GlassWhite = Color(0xFFFFFFFF)
}

/**
 * Layered refractive glass container with:
 * - Soft ambient drop shadow & 3D elevation
 * - Artwork-tinted translucent gradient core
 * - Caustic corner glow + top wet specular streak
 * - Dual-layer metallic/chromatic edge highlight
 */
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
                // Bottom caustic refraction glow
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(accentColor.copy(alpha = 0.28f), Color.Transparent),
                        center = Offset(size.width * 0.25f, size.height * 1.05f),
                        radius = size.width * 0.7f
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
                // Top-right light bloom
                drawRoundRect(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White.copy(alpha = 0.18f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.08f),
                        radius = size.width * 0.55f
                    ),
                    cornerRadius = CornerRadius(r, r)
                )
                // Wet specular highlight streak along top edge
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
                // Inner chromatic bevel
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

/**
 * 3D Liquid Glass notice/toast/alert banner for every app notice, error, download update,
 * or confirmation message so notices share the exact visual identity as the main player.
 */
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
                        modifier = Modifier.clickable(onClick = onAction)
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

/**
 * Pill-shaped 3D Liquid Glass shortcut chip for Equalizer, Audio FX, Sleep Timer,
 * Playlist+, Download, Share, and More actions.
 */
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
        modifier = modifier.clickable(onClick = onClick),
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
