package com.aurelia.player.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.data.Track
import com.aurelia.player.media.AureliaMoments
import com.aurelia.player.media.Charts
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlineTrackItem
import com.aurelia.player.ui.components.AureliaGlassDefaults
import com.aurelia.player.ui.components.LiquidGlassCard
import com.aurelia.player.ui.components.liquidTouchRipple
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class OccasionPreset(
    val id: String,
    val label: String,
    val keywords: List<String>,
    val chartGenreId: Int
)

private val OCCASIONS = listOf(
    OccasionPreset("wedding", "Wedding", listOf("love", "wedding", "slow", "r&b", "soul"), 165),
    OccasionPreset("party", "Party", listOf("party", "dance", "afro", "amapiano", "club"), 113),
    OccasionPreset("roadtrip", "Road Trip", listOf("pop", "rock", "afro", "drive", "hits"), 132),
    OccasionPreset("graduation", "Ceremony", listOf("celebrate", "victory", "gospel", "afro", "pop"), 0),
    OccasionPreset("workout", "Workout", listOf("trap", "rap", "hip", "drill", "gym"), 116),
    OccasionPreset("study", "Study", listOf("lofi", "chill", "jazz", "instrumental", "calm"), 129),
    OccasionPreset("worship", "Worship", listOf("gospel", "praise", "worship", "christian"), 98)
)

/**
 * Liquid Glass Events & Ceremonies Mix Builder.
 * Combines Calendar events (via AureliaMoments), local library songs, and live online hits
 * with 1-tap Play Mix (replace queue) and 1-tap Download for missing online tracks.
 */
@Composable
fun EventMixBuilderCard(
    viewModel: PlayerViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val allTracks by viewModel.allTracks.collectAsState()
    var selected by remember { mutableStateOf(OCCASIONS.first()) }
    var onlinePicks by remember { mutableStateOf<List<OnlineTrackItem>>(emptyList()) }
    val calendarMoment = remember { runCatching { AureliaMoments.calendar(context) }.getOrNull() }

    LaunchedEffect(selected.id) {
        onlinePicks = withContext(Dispatchers.IO) {
            runCatching { Charts.genre(context, selected.chartGenreId).take(8) }
                .getOrDefault(emptyList())
        }
    }

    val localMatches = remember(allTracks, selected.id) {
        allTracks.filter { t ->
            val blob = "${t.title} ${t.artist} ${t.genre} ${t.album}".lowercase()
            selected.keywords.any { kw -> blob.contains(kw) }
        }.take(20)
    }

    LiquidGlassCard(
        modifier = modifier.fillMaxWidth(),
        cornerRadius = 24.dp,
        accentColor = AureliaGlassDefaults.VioletAccent,
        contentPadding = PaddingValues(14.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    tint = AureliaGlassDefaults.CyanRim,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = calendarMoment?.title ?: "Events & Ceremonies Mix",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (calendarMoment != null) "Matched from your calendar + online hits"
                        else "Local library + live online hits ready to download",
                        color = Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp
                    )
                }
            }

            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(OCCASIONS) { occ ->
                    val active = occ.id == selected.id
                    LiquidGlassCard(
                        cornerRadius = 16.dp,
                        accentColor = if (active) AureliaGlassDefaults.MagentaGlow else AureliaGlassDefaults.CyanRim.copy(alpha = 0.45f),
                        elevation = if (active) 10.dp else 4.dp,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.liquidTouchRipple(onClick = { selected = occ })
                    ) {
                        Text(
                            text = occ.label,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium
                        )
                    }
                }
            }

            if (localMatches.isNotEmpty()) {
                LiquidGlassCard(
                    cornerRadius = 16.dp,
                    accentColor = AureliaGlassDefaults.CyanRim,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidTouchRipple(onClick = {
                            viewModel.playTrack(localMatches.first(), localMatches, replace = true)
                        })
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Rounded.PlayArrow, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Text(
                            text = "Play ${selected.label} Mix (${localMatches.size} local tracks)",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (onlinePicks.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "Online hits to add (${onlinePicks.size})",
                    color = AureliaGlassDefaults.CyanRim,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
                onlinePicks.take(4).forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                InternetMusicService.openInYtDlp(context, item.artist, item.title)
                            }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                color = Color.White,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.artist,
                                color = Color.White.copy(alpha = 0.70f),
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Icon(
                            imageVector = Icons.Rounded.Download,
                            contentDescription = "Download",
                            tint = AureliaGlassDefaults.CyanRim,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
