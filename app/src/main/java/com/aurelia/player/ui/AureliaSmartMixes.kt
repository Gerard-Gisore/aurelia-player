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
    var rules by remember { mutableStateOf(false) }
    if (rules) SmartRulesDialog(tracks) { rules = false }
    var opened by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }
    opened?.let { (name, list) ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { opened = null },
            title = { Text("$name (${list.size})") },
            confirmButton = { androidx.compose.material3.TextButton(onClick = {
                list.firstOrNull()?.let { viewModel.playTrack(it, list) }; opened = null }) { Text("Play all") } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { opened = null }) { Text("Close") } },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list.size) { i ->
                        val t = list[i]
                        androidx.compose.material3.TextButton(onClick = { viewModel.playTrack(t, list); opened = null }) {
                            Text("${t.title} • ${t.artist}", maxLines = 1, modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        )
    }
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
        LiquidGlassCapsule(selected = false, onClick = { rules = true }) { Text("My rules", color = Ink) }
        mixes.forEach { (name, build) ->
            LiquidGlassCapsule(selected = false, onClick = {
                opened = name to build()
            }) { Text(name, color = Ink) }
        }
    }
}
