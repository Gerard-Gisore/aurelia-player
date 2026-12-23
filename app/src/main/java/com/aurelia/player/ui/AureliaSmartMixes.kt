package com.aurelia.player.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.LiquidGlassCapsule

/** Dynamic smart mixes built live from the user's library and listening stats. */
fun buildSmartMixes(tracks: List<Track>): List<Pair<String, () -> List<Track>>> {
    val now = System.currentTimeMillis()
    val day = 86_400_000L
    return listOf(
        "Favorites" to { tracks.filter { it.isFavorite } },
        "Most Played" to { tracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(30) },
        "Forgotten Gems" to {
            tracks.filter { it.lastPlayedAt > 0L && now - it.lastPlayedAt > 14 * day }
                .ifEmpty { tracks.filter { it.playCount == 0 } }
                .shuffled()
                .take(30)
        },
        "Recently Added" to { tracks.sortedByDescending { it.dateAdded }.take(30) },
        "Quick Hits" to { tracks.filter { it.durationMs in 1..210_000L }.shuffled().take(30) },
        "Deep Cuts" to { tracks.filter { it.durationMs >= 270_000L }.shuffled().take(30) }
    )
}

/** Built live from the library and listening stats on every tap. */
@Composable
fun SmartMixes(viewModel: PlayerViewModel) {
    val tracks by viewModel.tracks.collectAsState()
    val timer by viewModel.sleepMinutes.collectAsState()
    val smartMixes = remember(tracks) { buildSmartMixes(tracks) }
    var rules by remember { mutableStateOf(false) }
    if (rules) SmartRulesDialog(tracks) { rules = false }
    Row(
        Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        LiquidGlassCapsule(selected = timer > 0, onClick = { viewModel.cycleSleepTimer() }) {
            Text(if (timer > 0) "Sleep in $timer min" else "Sleep timer", color = AureliaPalette.inkPrimary, fontSize = 12.sp)
        }
        LiquidGlassCapsule(selected = false, onClick = { rules = true }) {
            Text("My rules", color = AureliaPalette.inkPrimary, fontSize = 12.sp)
        }
        smartMixes.forEach { (name, build) ->
            LiquidGlassCapsule(selected = false, onClick = {
                openedPlaylistMeta = OpenedPlaylistData(
                    name = name,
                    tracks = build(),
                    description = "Generated live from your library",
                    categoryBadge = "Smart Mix"
                )
            }) {
                Text(name, color = AureliaPalette.inkPrimary, fontSize = 12.sp)
            }
        }
    }
}
