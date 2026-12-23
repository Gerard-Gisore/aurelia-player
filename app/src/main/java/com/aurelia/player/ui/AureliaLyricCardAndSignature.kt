package com.aurelia.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent

/** One sleek optical Liquid Glass pill of live synced lyrics; takes no space when none are active. */
@Composable
fun FloatingLyricCard(
    track: Track,
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val lines by viewModel.lyricsLines.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val offset by viewModel.lyricsOffsetMs.collectAsState()
    val accent = LocalAdaptiveAccent.current
    val adjPos = (pos - offset).coerceAtLeast(0L)
    val line = lines.lastOrNull { adjPos >= it.timeMs }?.text?.ifBlank { null } ?: return

    LiquidGlassPanel(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        cornerRadius = 50.dp,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 7.dp),
        tier = GlassTier.FLOATING
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(Icons.Rounded.Lyrics, null, tint = accent, modifier = Modifier.size(13.dp))
            Text(
                text = line,
                color = AureliaPalette.inkPrimary,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
fun GerardDevSignature(modifier: Modifier = Modifier) {
    val shift by rememberInfiniteTransition(label = "sig").animateFloat(
        0f, 600f,
        infiniteRepeatable(tween(3400, easing = LinearEasing), RepeatMode.Reverse),
        label = "shine"
    )
    Text(
        text = "GerardDev",
        modifier = modifier.padding(8.dp),
        style = TextStyle(
            brush = Brush.linearGradient(
                listOf(Color(0xFF6EC6FF), Color.White, Color(0xFFB388FF)),
                start = Offset(shift, 0f),
                end = Offset(shift + 220f, 80f)
            ),
            fontSize = 26.sp,
            fontFamily = FontFamily.Cursive,
            fontWeight = FontWeight.Bold
        )
    )
}
