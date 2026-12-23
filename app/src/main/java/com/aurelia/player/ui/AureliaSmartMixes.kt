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
import com.aurelia.player.ui.glass.LiquidGlassCapsule

/** Built live from the library and listening stats on every tap. */
@Composable
fun SmartMixes(viewModel: PlayerViewModel) {
    val tracks by viewModel.tracks.collectAsState()
    val timer by viewModel.sleepMinutes.collectAsState()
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
        mixes.forEach { (name, build) ->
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
