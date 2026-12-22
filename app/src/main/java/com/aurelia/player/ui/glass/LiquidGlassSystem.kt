package com.aurelia.player.ui.glass

import androidx.compose.animation.core.animateFloat
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aurelia.player.data.GlassProfile

/**
 * Luminous Liquid Glass panel styled after the reference optical glass card:
 * vibrant translucent tint bleed, top inner specular sheen, and crisp bright
 * iridescent white/cyan Fresnel rim border.
 */
val LocalGlassProfile = staticCompositionLocalOf { GlassProfile.MAXIMUM }
val LocalAdaptiveAccent = staticCompositionLocalOf { Color(0xFF4CA8FF) }

@Composable
fun LiquidGlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 26.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    luminousBoost: Float = 1.0f,
    content: @Composable ColumnScope.() -> Unit
) {
    val profile = LocalGlassProfile.current
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(550), label = "glassTint")
    val shape = RoundedCornerShape(cornerRadius)
    val isPerf = profile == GlassProfile.PERFORMANCE

    val light = com.aurelia.player.ui.lightMode
    // Moving highlight only on the Maximum profile, to save battery elsewhere
    val drift = if (profile == GlassProfile.MAXIMUM) {
        androidx.compose.animation.core.rememberInfiniteTransition(label = "glass").animateFloat(
            0f, 1f, androidx.compose.animation.core.infiniteRepeatable(tween(7000), androidx.compose.animation.core.RepeatMode.Reverse), label = "drift")
    } else null

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isPerf) 0.14f else 0.22f * luminousBoost),
                        accent.copy(alpha = if (isPerf) 0.10f else 0.22f * luminousBoost),
                        accent.copy(alpha = if (isPerf) 0.16f else 0.34f * luminousBoost),
                        (if (light) Color(0xFFF4F8FF) else Color(0xFF0A142E)).copy(alpha = if (isPerf) 0.88f else 0.42f)
                    ),
                    start = Offset(0f, 0f),
                    end = Offset(700f, 700f)
                )
            )
            .drawWithContent {
                drawContent()
                // Glossy top specular light sheen
                drawRoundRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.White.copy(alpha = 0.20f),
                        0.28f to Color.White.copy(alpha = 0.03f),
                        1.0f to Color.Transparent
                    ),
                    cornerRadius = CornerRadius(cornerRadius.toPx())
                )
                val r = CornerRadius(cornerRadius.toPx())
                // Thick-edge lensing: soft inner bands fading inward
                for (k in 1..5) {
                    val inset = k * 1.6.dp.toPx()
                    drawRoundRect(
                        brush = Brush.verticalGradient(listOf(Color.White.copy(0.16f / k), Color.Transparent, accent.copy(0.30f / k))),
                        topLeft = Offset(inset, inset),
                        size = androidx.compose.ui.geometry.Size(size.width - inset * 2, size.height - inset * 2),
                        cornerRadius = r, style = Stroke(1.6.dp.toPx()))
                }
                drift?.let {
                    drawRoundRect(
                        brush = Brush.radialGradient(listOf(Color.White.copy(0.16f), Color.Transparent),
                            center = Offset(size.width * it.value, 0f), radius = size.width * 0.55f + 1f),
                        cornerRadius = r)
                }
                // Crisp multi-stop iridescent Liquid Glass rim
                val rimBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.72f),
                        Color(0xFFB3E5FC).copy(alpha = 0.45f),
                        Color(0xFFE0B0FF).copy(alpha = 0.38f),
                        Color.White.copy(alpha = 0.55f)
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
                drawRoundRect(
                    brush = rimBrush,
                    cornerRadius = CornerRadius(cornerRadius.toPx()),
                    style = Stroke(width = 1.25.dp.toPx())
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
    content: @Composable RowScope.() -> Unit
) {
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(350), label = "capTint")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.94f else 1f, spring(stiffness = 500f), label = "capScale")

    Surface(
        modifier = modifier
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        shape = CircleShape,
        color = if (selected) accent.copy(alpha = 0.38f) else (if (com.aurelia.player.ui.lightMode) accent else Color.White).copy(alpha = 0.14f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color.White.copy(alpha = if (selected) 0.85f else 0.48f),
                    accent.copy(alpha = 0.25f)
                )
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 9.dp),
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
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(350), label = "btnTint")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.90f else 1f, spring(stiffness = 520f), label = "btnScale")

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(CircleShape)
            .background(
                if (highlighted) Brush.linearGradient(listOf(Color.White.copy(alpha = 0.95f), accent.copy(alpha = 0.92f)))
                else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.26f), Color.White.copy(alpha = 0.10f)))
            )
            .drawWithContent {
                drawContent()
                drawCircle(
                    brush = Brush.linearGradient(listOf(Color.White.copy(alpha = 0.72f), Color.White.copy(alpha = 0.15f))),
                    style = Stroke(width = 1.dp.toPx())
                )
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}
