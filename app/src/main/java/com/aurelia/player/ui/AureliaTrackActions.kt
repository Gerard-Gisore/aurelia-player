package com.aurelia.player.ui

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import com.aurelia.player.data.Track

var menuTrack by mutableStateOf<Track?>(null)
var openedList by mutableStateOf<Pair<String, List<Track>>?>(null)

/** Swipe left for the next song, right for the previous one. */
fun Modifier.swipeSkip(viewModel: PlayerViewModel): Modifier = pointerInput(Unit) {
    var total = 0f
    detectHorizontalDragGestures(
        onDragStart = { total = 0f },
        onDragEnd = { if (total < -120f) viewModel.next() else if (total > 120f) viewModel.previous() }
    ) { _, amount -> total += amount }
}

@Composable
fun TrackMenu(viewModel: PlayerViewModel) {
    openedList?.let { (name, list) ->
        AlertDialog(
            onDismissRequest = { openedList = null },
            title = { Text("$name (${list.size})") },
            confirmButton = { TextButton(onClick = { list.firstOrNull()?.let { viewModel.playTrack(it, list) }; openedList = null }) { Text("Play all") } },
            dismissButton = { TextButton(onClick = { openedList = null }) { Text("Close") } },
            text = {
                androidx.compose.foundation.lazy.LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(list.size) { i ->
                        TextButton(onClick = { viewModel.playTrack(list[i], list); openedList = null }) {
                            Text("${list[i].title} • ${list[i].artist}", Modifier.fillMaxWidth(), maxLines = 1)
                        }
                    }
                }
            }
        )
    }
    val track = menuTrack ?: return
    val playlists by viewModel.playlists.collectAsState()
    fun done(action: () -> Unit) { action(); menuTrack = null }
    AlertDialog(
        onDismissRequest = { menuTrack = null },
        title = { Text(track.title, maxLines = 2) },
        confirmButton = { TextButton(onClick = { menuTrack = null }) { Text("Close") } },
        text = {
            Column(Modifier.heightIn(max = 400.dp).verticalScroll(rememberScrollState())) {
                TextButton(onClick = { done { viewModel.enqueue(track, true) } }) { Text("Play next") }
                TextButton(onClick = { done { viewModel.enqueue(track, false) } }) { Text("Add to queue") }
                TextButton(onClick = { done { viewModel.toggleFavorite(track) } }) { Text("Favorite / unfavorite") }
                playlists.forEach { pl ->
                    TextButton(onClick = { done { viewModel.addToPlaylist(pl, track) } }) { Text("Add to " + pl.name) }
                }
                TextButton(onClick = { done { viewModel.createPlaylist(track.title + " mix", listOf(track.id)) } }) { Text("New playlist with this song") }
            }
        }
    )
}
