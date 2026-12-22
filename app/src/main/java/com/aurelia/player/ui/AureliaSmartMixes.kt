package com.aurelia.player.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.LiquidGlassCapsule

/** Built live from the library and listening stats on every tap. */
@Composable
fun SmartMixes(viewModel: PlayerViewModel) {
    val tracks by viewModel.tracks.collectAsState()
    val timer by viewModel.sleepMinutes.collectAsState()
    val day = 86_400_000L
    val mixes: List<Pair<String, () -> List<Track>>> = listOf(
        "Daily mix" to { tracks.shuffled(java.util.Random(System.currentTimeMillis() / day)).take(30) },
        "Favorites" to { tracks.filter { it.isFavorite }.shuffled() },
        "Most played" to { tracks.filter { it.playCount > 0 }.sortedByDescending { it.playCount }.take(50) },
        "Recently played" to { tracks.filter { it.lastPlayedAt > 0 }.sortedByDescending { it.lastPlayedAt }.take(50) },
        "Never played" to { tracks.filter { it.playCount == 0 }.shuffled().take(50) },
        "Forgotten favorites" to { tracks.filter { it.isFavorite && System.currentTimeMillis() - it.lastPlayedAt > 30 * day } },
        "Recently added" to { tracks.sortedByDescending { it.dateAdded }.take(50) },
        "Short tracks" to { tracks.filter { it.durationMs < 180_000 }.shuffled() },
        "Long tracks" to { tracks.filter { it.durationMs > 360_000 }.shuffled() }
    )
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 14.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        LiquidGlassCapsule(selected = timer > 0, onClick = { viewModel.cycleSleepTimer() }) {
            Text(if (timer > 0) "Sleep in $timer min" else "Sleep timer", color = Ink)
        }
        mixes.forEach { (name, build) ->
            LiquidGlassCapsule(selected = false, onClick = {
                val list = build()
                if (list.isNotEmpty()) viewModel.playTrack(list.first(), list)
            }) { Text(name, color = Ink) }
        }
    }
}
