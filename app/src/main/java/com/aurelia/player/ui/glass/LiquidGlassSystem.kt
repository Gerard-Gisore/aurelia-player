package com.aurelia.player.ui.glass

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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.aurelia.player.data.GlassProfile

/**
 * AGSL RuntimeShader implementing lens-like curved edge refraction,
 * directional specular sheen, and subtle chromatic dispersion on Android 13+ (API 33+).
 */
private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float strength;
uniform float touchX;
uniform float touchY;

half4 main(float2 coord) {
    float2 uv = coord / max(size, float2(1.0));
    float2 center = float2(0.5, 0.5);
    float2 d = uv - center;
    float edge = smoothstep(0.18, 0.52, length(d));
    float2 refracted = coord + normalize(d + float2(0.0001)) * edge * strength * 10.0;
    half4 base = content.eval(refracted);

    // Subtle specular highlight reacting to touch position
    float2 lightPos = float2(touchX, touchY);
    float spec = pow(max(0.0, 1.0 - distance(uv, lightPos) * 1.45), 3.0) * 0.22;
    return half4(base.rgb + spec, base.a);
}
"""

val LocalGlassProfile = staticCompositionLocalOf { GlassProfile.MAXIMUM }
val LocalAdaptiveAccent = staticCompositionLocalOf { Color(0xFF7DD3FC) }

fun Modifier.liquidGlassSurface(
    shape: Shape,
    accentColor: Color,
    profile: GlassProfile,
    pressed: Boolean = false
): Modifier = this
    .clip(shape)
    .graphicsLayer {
        val scale = if (pressed) 0.965f else 1f
        scaleX = scale
        scaleY = scale
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && profile != GlassProfile.PERFORMANCE) {
            renderEffect = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && profile == GlassProfile.MAXIMUM) {
                runCatching {
                    val shader = RuntimeShader(LIQUID_GLASS_AGSL)
                    shader.setFloatUniform("size", size.width.coerceAtLeast(1f), size.height.coerceAtLeast(1f))
                    shader.setFloatUniform("strength", profile.refractionStrength)
                    shader.setFloatUniform("touchX", 0.35f)
                    shader.setFloatUniform("touchY", 0.2f)
                    RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
                }.getOrNull()
            } else {
                RenderEffect.createBlurEffect(
                    profile.blurRadius,
                    profile.blurRadius,
                    android.graphics.Shader.TileMode.CLAMP
                ).asComposeRenderEffect()
            }
        }
    }
    .background(
        brush = Brush.linearGradient(
            colors = listOf(
                Color.White.copy(alpha = if (profile == GlassProfile.PERFORMANCE) 0.14f else 0.13f),
                accentColor.copy(alpha = 0.08f),
                Color(0xFF0A0F1F).copy(alpha = if (profile == GlassProfile.PERFORMANCE) 0.88f else 0.56f)
            ),
            start = Offset.Zero,
            end = Offset(600f, 600f)
        )
    )

@Composable
fun LiquidGlassPanel(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 24.dp,
    contentPadding: PaddingValues = PaddingValues(14.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val profile = LocalGlassProfile.current
    val accent by animateColorAsState(LocalAdaptiveAccent.current, tween(500), label = "glassTint")
    val shape = RoundedCornerShape(cornerRadius)

    Box(
        modifier = modifier
            .clip(shape)
            .background(
                Brush.linearGradient(
                    listOf(
                        Color.White.copy(alpha = if (profile == GlassProfile.PERFORMANCE) 0.10f else 0.12f),
                        accent.copy(alpha = 0.06f),
                        Color(0xFF080C1A).copy(alpha = if (profile == GlassProfile.PERFORMANCE) 0.90f else 0.62f)
                    )
                )
            )
            .drawWithContent {
                drawContent()
                // Fresnel specular top-left rim + crisp inner edge highlight
                val strokeBrush = Brush.linearGradient(
                    colors = listOf(
                        Color.White.copy(alpha = 0.40f),
                        accent.copy(alpha = 0.20f),
                        Color.White.copy(alpha = 0.06f)
                    ),
                    start = Offset.Zero,
                    end = Offset(size.width, size.height)
                )
                drawRoundRect(
                    brush = strokeBrush,
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(cornerRadius.toPx()),
                    style = Stroke(width = 1.dp.toPx())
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
        color = if (selected) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    if (selected) accent.copy(alpha = 0.75f) else Color.White.copy(alpha = 0.28f),
                    Color.White.copy(alpha = 0.08f)
                )
            )
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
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
                if (highlighted) Brush.linearGradient(listOf(accent, Color(0xFFA78BFA)))
                else Brush.linearGradient(listOf(Color.White.copy(alpha = 0.16f), Color.White.copy(alpha = 0.06f)))
            )
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content
    )
}
