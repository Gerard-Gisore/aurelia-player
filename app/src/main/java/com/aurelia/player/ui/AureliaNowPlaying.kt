package com.aurelia.player.ui

import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.aurelia.player.R
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.*
import kotlin.math.roundToInt

private fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
private fun Glyph(res: Int, size: Int, onClick: () -> Unit, lit: Boolean = false, dim: Boolean = false) {
    LiquidGlassButton(onClick = onClick, size = size.dp, highlighted = lit) {
        Icon(painterResource(res), null, Modifier.size((size * 0.42f).dp),
            tint = if (lit) Color(0xFF0A1A33) else Ink.copy(alpha = if (dim) 0.45f else 1f))
    }
}

@Composable
fun AureliaNowPlaying(track: Track, viewModel: PlayerViewModel, onClose: () -> Unit, onOpenQueue: () -> Unit, onMore: () -> Unit) {
    val playing by viewModel.isPlaying.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val dur by viewModel.durationMs.collectAsState()
    val shuffle by viewModel.shuffleEnabled.collectAsState()
    val repeat by viewModel.repeatMode.collectAsState()
    val lines by viewModel.lyricsLines.collectAsState()
    var drag by remember { mutableStateOf<Float?>(null) }
    val accent = LocalAdaptiveAccent.current
    val line = lines.lastOrNull { pos >= it.timeMs }?.text.orEmpty()

    Column(
        Modifier.fillMaxSize().background(shade(0xFF07122B))
            .background(Brush.verticalGradient(listOf(accent.copy(0.55f), accent.copy(0.12f), Color.Transparent)))
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}
            .systemBarsPadding().padding(horizontal = 22.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            TextButton(onClick = onClose) { Text("⌄ Close", color = Ink) }
            TextButton(onClick = onMore) { Text("More options", color = Ink) }
        }
        // Artwork takes whatever height is left, so nothing gets cut off on smaller screens
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().swipeSkip(viewModel), contentAlignment = Alignment.Center) {
            val side = minOf(maxWidth, maxHeight).value.toInt()
            TrackArt(track, size = side, corner = 32)
        }
        Spacer(Modifier.height(12.dp))
        Text(line, color = Ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, minLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        LiquidGlassPanel(Modifier.fillMaxWidth(), cornerRadius = 30.dp) {
            Text(track.title, color = Ink, fontSize = 21.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(track.artist, color = Ink.copy(0.75f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            GlassSeek(drag ?: if (dur > 0) (pos.toFloat() / dur).coerceIn(0f, 1f) else 0f,
                onDrag = { drag = it },
                onDone = { drag?.let { viewModel.seekTo((it * dur).toLong()) }; drag = null })
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(time(pos), color = Ink.copy(0.7f), fontSize = 12.sp)
                Text(time(dur), color = Ink.copy(0.7f), fontSize = 12.sp)
            }
            Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_aurelia_prev, 58, { viewModel.previous() })
                Glyph(if (playing) R.drawable.ic_aurelia_pause else R.drawable.ic_aurelia_play, 78, { viewModel.togglePlayPause() }, lit = true)
                Glyph(R.drawable.ic_aurelia_next, 58, { viewModel.next() })
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                Glyph(if (shuffle) R.drawable.ic_aurelia_shuffle_on else R.drawable.ic_aurelia_shuffle_off, 44, { viewModel.toggleShuffle() }, dim = !shuffle)
                Glyph(if (track.isFavorite) R.drawable.ic_aurelia_fav_on else R.drawable.ic_aurelia_fav_off, 44, { viewModel.toggleFavorite(track) })
                Glyph(when (repeat) { 0 -> R.drawable.ic_aurelia_repeat_off; 1 -> R.drawable.ic_aurelia_repeat_one; else -> R.drawable.ic_aurelia_repeat_all }, 44, { viewModel.cycleRepeat() }, dim = repeat == 0)
            }
        }
        Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            LiquidGlassCapsule(selected = false, onClick = onOpenQueue) { Text("Queue", color = Ink) }
            LiquidGlassCapsule(selected = false, onClick = { menuTrack = track }) { Text("Add to…", color = Ink) }
        }
    }
}

@Composable
fun AureliaQueue(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val queue by viewModel.queue.collectAsState()
    val current by viewModel.currentTrack.collectAsState()
    Column(Modifier.fillMaxSize().background(shade(0xFF07122B)).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Up Next (${queue.size})", Modifier.weight(1f), color = Ink, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            TextButton(onClick = onClose) { Text("Close", color = Ink) }
        }
        Row(Modifier.padding(horizontal = 6.dp)) {
            TextButton(onClick = { viewModel.createPlaylist("Saved queue", queue.map { it.id }) }) { Text("Save as playlist", color = Ink) }
            TextButton(onClick = { viewModel.clearUpcoming() }) { Text("Clear upcoming", color = Ink) }
        }
        Text("Tap to play • swipe to remove • drag ≡ to move", Modifier.padding(horizontal = 18.dp), color = Ink.copy(0.6f), fontSize = 12.sp)
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
            items(queue.size) { i ->
                val t = queue.getOrNull(i) ?: return@items
                var x by remember(t.id, i) { mutableStateOf(0f) }
                var y by remember(t.id, i) { mutableStateOf(0f) }
                Row(
                    Modifier.fillMaxWidth().height(62.dp)
                        .graphicsLayerOffset(x, y)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (t.id == current?.id) Ink.copy(0.16f) else Color.Transparent)
                        .pointerInput(i, queue) {
                            detectHorizontalDragGestures(
                                onDragEnd = { if (kotlin.math.abs(x) > size.width / 3) viewModel.removeFromQueue(i); x = 0f },
                                onDragCancel = { x = 0f }
                            ) { _, d -> x += d }
                        }
                        .clickable { viewModel.playTrack(t, queue) }
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TrackArt(t, size = 46, corner = 12)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(t.title, color = Ink, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold)
                        Text(t.artist, color = Ink.copy(0.65f), maxLines = 1, fontSize = 12.sp)
                    }
                    Text("≡", color = Ink.copy(0.7f), fontSize = 26.sp, modifier = Modifier.pointerInput(i, queue) {
                        detectVerticalDragGestures(
                            onDragEnd = {
                                val to = (i + (y / 62.dp.toPx()).roundToInt()).coerceIn(0, queue.lastIndex)
                                y = 0f
                                if (to != i) viewModel.moveQueueItem(i, to)
                            },
                            onDragCancel = { y = 0f }
                        ) { change, d -> change.consume(); y += d }
                    }.padding(12.dp))
                }
            }
        }
    }
}

private fun Modifier.graphicsLayerOffset(x: Float, y: Float) =
    this.then(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) })

/** Slim glass track with a round knob. Tap or drag to seek. */
@Composable
private fun GlassSeek(value: Float, onDrag: (Float) -> Unit, onDone: () -> Unit) {
    val drag by rememberUpdatedState(onDrag)
    val done by rememberUpdatedState(onDone)
    val ink = Ink
    Canvas(
        Modifier.fillMaxWidth().height(34.dp)
            .pointerInput(Unit) {
                detectTapGestures { drag(it.x / size.width); done() }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(onDragEnd = { done() }, onDragCancel = { done() }) { change, _ ->
                    drag((change.position.x / size.width).coerceIn(0f, 1f))
                }
            }
    ) {
        val y = center.y
        val x = size.width * value
        val w = 6.dp.toPx()
        drawLine(ink.copy(alpha = 0.22f), Offset(0f, y), Offset(size.width, y), w, StrokeCap.Round)
        drawLine(ink, Offset(0f, y), Offset(x, y), w, StrokeCap.Round)
        drawCircle(ink.copy(alpha = 0.25f), 13.dp.toPx(), Offset(x, y))
        drawCircle(ink, 7.dp.toPx(), Offset(x, y))
    }
}
