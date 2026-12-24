package com.aurelia.player.ui

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.ui.glass.*
import kotlin.math.roundToInt

private fun formatDurationCompact(ms: Long): String {
    val totalMin = (ms / 60_000L).coerceAtLeast(0L)
    val h = totalMin / 60L
    val m = totalMin % 60L
    return if (h > 0) "${h}h ${m}m" else "${m}m"
}

/** Transparent Liquid Glass Listening Statistics screen. */
@Composable
fun AureliaStatsSheet(
    viewModel: PlayerViewModel,
    onClose: () -> Unit
) {
    val stats by viewModel.listeningStats.collectAsState()
    val accent = LocalAdaptiveAccent.current
    var dragY by remember { mutableFloatStateOf(0f) }
    val smoothY by animateFloatAsState(dragY, spring(stiffness = Spring.StiffnessMediumLow), label = "statsDrag")

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0x99040A16))
            .offset { IntOffset(0, smoothY.roundToInt().coerceAtLeast(0)) }
    ) {
        LiquidGlassPanel(
            modifier = Modifier
                .fillMaxSize()
                .systemBarsPadding()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            cornerRadius = 30.dp,
            contentPadding = PaddingValues(16.dp),
            tier = GlassTier.PROMINENT
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(Unit) {
                        detectVerticalDragGestures(
                            onDragStart = { dragY = 0f },
                            onVerticalDrag = { _, d -> dragY = (dragY + d).coerceAtLeast(0f) },
                            onDragEnd = {
                                if (dragY > 140f) onClose()
                                dragY = 0f
                            },
                            onDragCancel = { dragY = 0f }
                        )
                    }
                    .clickable(onClick = onClose)
                    .padding(vertical = 8.dp),
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.width(46.dp).height(4.5.dp).clip(CircleShape).background(AureliaPalette.inkPrimary.copy(alpha = 0.42f)))
            }

            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Listening Statistics", color = AureliaPalette.inkPrimary, fontSize = 24.sp, fontWeight = FontWeight.ExtraBold)
                Text("Real playback events recorded on your device", color = AureliaPalette.inkSecondary, fontSize = 12.sp)

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("Today", formatDurationCompact(stats.todayListeningMs), Modifier.weight(1f))
                    StatTile("7 Days", formatDurationCompact(stats.weekListeningMs), Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatTile("30 Days", formatDurationCompact(stats.monthListeningMs), Modifier.weight(1f))
                    StatTile("Total Plays", "${stats.totalPlays}", Modifier.weight(1f))
                }

                if (stats.topArtists.isNotEmpty()) {
                    StatBarCard("Top Artists", stats.topArtists, accent)
                }
                if (stats.topGenres.isNotEmpty()) {
                    StatBarCard("Favorite Genres", stats.topGenres, accent)
                }
                if (stats.topSongs.isNotEmpty()) {
                    StatBarCard("Most Played Songs", stats.topSongs, accent)
                }
                if (stats.totalPlays == 0) {
                    LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 20.dp, tier = GlassTier.SUBTLE) {
                        Text(
                            "Listen to tracks for at least 25 seconds and your trends will appear here automatically.",
                            color = AureliaPalette.inkSecondary,
                            fontSize = 13.sp
                        )
                    }
                }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
}

@Composable
private fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    LiquidGlassPanel(modifier = modifier, cornerRadius = 20.dp, contentPadding = PaddingValues(14.dp), tier = GlassTier.SURFACE) {
        Text(label, color = AureliaPalette.inkSecondary, fontSize = 11.5.sp)
        Spacer(Modifier.height(4.dp))
        Text(value, color = AureliaPalette.inkPrimary, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun StatBarCard(title: String, items: List<Pair<String, Int>>, accent: Color) {
    val maxVal = (items.maxOfOrNull { it.second } ?: 1).coerceAtLeast(1)
    LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 22.dp, contentPadding = PaddingValues(14.dp), tier = GlassTier.SURFACE) {
        Text(title, color = AureliaPalette.inkPrimary, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(10.dp))
        items.forEach { (label, count) ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(label, color = AureliaPalette.inkPrimary, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("$count", color = AureliaPalette.inkSecondary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                }
                Spacer(Modifier.height(4.dp))
                Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(AureliaPalette.inkPrimary.copy(alpha = 0.12f))) {
                    Box(
                        Modifier
                            .fillMaxWidth((count.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f))
                            .height(6.dp)
                            .clip(CircleShape)
                            .background(accent)
                    )
                }
            }
        }
    }
}
