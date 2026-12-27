package com.aurelia.player.ui.glass

import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The app's wallpaper, recorded once so glass can bend it. */
val LocalBackdropLayer = staticCompositionLocalOf<GraphicsLayer?> { null }

/** A sheet's own wallpaper; only usable inside the window that recorded it. */
val LocalSheetBackdrop = staticCompositionLocalOf<Pair<GraphicsLayer, android.view.View>?> { null }

fun Modifier.recordBackdrop(layer: GraphicsLayer): Modifier = drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

// A lens: the rim pulls the picture inwards, red and blue by slightly different amounts.
private const val LENS = """
uniform shader content;
uniform float2 size;
uniform float radius;
uniform float bend;
float sd(float2 p) {
    float2 q = abs(p - size * 0.5) - size * 0.5 + radius;
    return length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - radius;
}
half4 main(float2 c) {
    float edge = 1.0 - clamp(-sd(c) / bend, 0.0, 1.0);
    float2 n = float2(sd(c + float2(1.0, 0.0)) - sd(c - float2(1.0, 0.0)),
                      sd(c + float2(0.0, 1.0)) - sd(c - float2(0.0, 1.0)));
    n = n / max(length(n), 0.001);
    float2 off = -n * edge * edge * bend;
    half4 g = content.eval(c + off);
    return half4(content.eval(c + off * 1.25).r, g.g, content.eval(c + off * 0.75).b, g.a);
}
"""

@Composable
fun BoxScope.RefractedBackdrop(layer: GraphicsLayer, cornerRadius: Dp) {
    if (Build.VERSION.SDK_INT >= 33) Lens(layer, cornerRadius)
}

@RequiresApi(33)
@Composable
private fun BoxScope.Lens(layer: GraphicsLayer, cornerRadius: Dp) {
    val shader = remember { RuntimeShader(LENS) }
    var at by remember { mutableStateOf(Offset.Zero) }
    Box(
        Modifier.matchParentSize()
            .onGloballyPositioned { at = it.positionInRoot() }
            .graphicsLayer {
                if (size.width > 0f && size.height > 0f) {
                    shader.setFloatUniform("size", size.width, size.height)
                    shader.setFloatUniform("radius", minOf(cornerRadius.toPx(), size.minDimension / 2f))
                    shader.setFloatUniform("bend", minOf(26.dp.toPx(), size.minDimension / 2f))
                    renderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content")
                        .asComposeRenderEffect()
                }
                clip = true
            }
            .drawBehind { translate(-at.x, -at.y) { drawLayer(layer) } }
    )
}

/** Thickness without bitmaps: tint, bevelled rim, a light streak on top and a caustic glow below. */
fun Modifier.liquid3d(cornerRadius: Dp, accent: Color, light: Boolean, strength: Float, dense: Float): Modifier =
    drawWithContent {
        val r = CornerRadius(minOf(cornerRadius.toPx(), size.minDimension / 2f))
        val blue = Color(0xFF2F7BFF)
        drawRoundRect(
            Brush.linearGradient(
                if (light) listOf(Color(0xFFF4FAFF).copy(alpha = dense), Color(0xFFA9D1FF).copy(alpha = dense),
                    Color(0xFF7DB4FF).copy(alpha = dense))
                else listOf(Color(0xFF3E86D8).copy(alpha = dense), Color(0xFF12336F).copy(alpha = dense),
                    Color(0xFF0B1F55).copy(alpha = dense)),
                Offset.Zero, Offset(size.width, size.height)
            ), cornerRadius = r
        )
        if (strength > 0f) {
            // Inner depth: light gathers along the bottom edge.
            drawRoundRect(
                Brush.verticalGradient(0f to Color.White.copy(alpha = 0.16f * strength), 0.3f to Color.Transparent,
                    0.7f to Color.Transparent, 1f to accent.copy(alpha = 0.34f * strength)),
                cornerRadius = r
            )
        }
        drawContent()
        if (strength > 0f) {
            val streak = 3.dp.toPx()
            drawRoundRect(
                Brush.horizontalGradient(listOf(Color.Transparent, Color.White.copy(alpha = 0.55f * strength), Color.Transparent),
                    startX = size.width * 0.06f, endX = size.width * 0.62f),
                topLeft = Offset(size.width * 0.06f, streak), size = Size(size.width * 0.56f, streak),
                cornerRadius = CornerRadius(streak)
            )
            val wide = 5.dp.toPx()
            drawRoundRect(
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.28f * strength), Color.Transparent,
                    blue.copy(alpha = 0.34f * strength)), Offset.Zero, Offset(size.width, size.height)),
                cornerRadius = r, style = Stroke(wide)
            )
            drawRoundRect(
                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.95f * strength), (if (light) blue.copy(alpha = 0.55f) else Color(0xFF96D7FF).copy(alpha = 0.22f)),
                    (if (light) Color(0xFF1F6BFF) else Color(0xFF96F0FF)).copy(alpha = 0.85f * strength)), Offset.Zero, Offset(size.width, size.height)),
                cornerRadius = r, style = Stroke(1.5.dp.toPx())
            )
        }
    }
