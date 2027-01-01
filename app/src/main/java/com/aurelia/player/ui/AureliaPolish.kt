package com.aurelia.player.ui

import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil.compose.AsyncImage
import com.aurelia.player.data.PlaylistEntity
import com.aurelia.player.data.Track
import com.aurelia.player.media.ArtStore
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlineTrackItem
import com.aurelia.player.media.Play
import com.aurelia.player.media.PlayLog
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

// ---- In-app glass notices

object AureliaToast {
    var message by mutableStateOf("")
        private set
    var stamp by mutableIntStateOf(0)
        private set

    fun show(text: String) {
        message = text
        stamp++
    }
}

@Composable
fun ToastHost(modifier: Modifier = Modifier) {
    var visible by remember { mutableStateOf(false) }
    val first = remember { AureliaToast.stamp }
    LaunchedEffect(AureliaToast.stamp) {
        if (AureliaToast.stamp != first) {
            visible = true
            delay(2600)
            visible = false
        }
    }
    if (visible) Box(modifier.fillMaxWidth().statusBarsPadding().padding(16.dp), contentAlignment = Alignment.TopCenter) {
        LiquidGlassPanel(cornerRadius = 24.dp, tier = GlassTier.FLOATING) {
            Text(AureliaToast.message, color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ---- Press feedback: a soft droplet instead of a square highlight

object DropletIndication : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = DropletNode(interactionSource)
    override fun equals(other: Any?) = other === this
    override fun hashCode() = 1
}

private class DropletNode(private val source: InteractionSource) : Modifier.Node(), DrawModifierNode {
    private var at = Offset.Zero
    private val grow = androidx.compose.animation.core.Animatable(0f)
    private val fade = androidx.compose.animation.core.Animatable(0f)

    override fun onAttach() {
        coroutineScope.launch {
            source.interactions.collect { i ->
                when (i) {
                    is PressInteraction.Press -> {
                        at = i.pressPosition
                        launch { fade.snapTo(1f) }
                        launch { grow.snapTo(0.25f); grow.animateTo(1f, androidx.compose.animation.core.tween(380)) { invalidateDraw() } }
                    }
                    is PressInteraction.Release, is PressInteraction.Cancel ->
                        launch { fade.animateTo(0f, androidx.compose.animation.core.tween(320)) { invalidateDraw() } }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (fade.value > 0f) {
            val radius = (minOf(size.minDimension, 160.dp.toPx()) * grow.value).coerceAtLeast(1f)
            drawCircle(
                Brush.radialGradient(listOf(Color.White.copy(alpha = 0.22f * fade.value), Color.Transparent), at, radius),
                radius, at
            )
        }
    }
}

// ---- Backdrop shared by every sheet

@Composable
fun SheetBackdrop(uri: String?) {
    val accent = LocalAdaptiveAccent.current
    Box(Modifier.fillMaxSize().background(AureliaPalette.backgroundBase)) {
        if (uri != null) AsyncImage(
            model = com.aurelia.player.media.EmbeddedArtRequest(uri), contentDescription = null,
            contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize().blur(48.dp), alpha = 0.45f
        )
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
            accent.copy(alpha = 0.28f), AureliaPalette.backgroundBase.copy(alpha = 0.55f),
            AureliaPalette.backgroundBase.copy(alpha = 0.85f)))))
    }
}

@Composable
private fun GlassDialog(onClose: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LiquidGlassPanel(Modifier.widthIn(max = 560.dp).fillMaxWidth(0.92f).heightIn(max = 560.dp).swipeDownToClose(onClose), cornerRadius = 28.dp, tier = GlassTier.FLOATING) {
            Column(Modifier.verticalScroll(rememberScrollState()), content = content)
        }
    }
}

@Composable
private fun ActionLine(label: String, onClick: () -> Unit) {
    Text(label, color = AureliaPalette.inkPrimary, fontSize = 15.sp,
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(12.dp))
}

// ---- Add songs straight from a playlist

@Composable
fun AddSongsSheet(viewModel: PlayerViewModel, playlist: PlaylistEntity, onClose: () -> Unit) {
    val tracks by viewModel.allTracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    val live = playlists.firstOrNull { it.id == playlist.id } ?: playlist
    val inside = live.trackIdsCsv.split(",").mapNotNull { it.toLongOrNull() }.toSet()
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf(emptySet<Long>()) }
    val shown = tracks.filter { it.id !in inside && (query.isBlank() || "${it.title} ${it.artist} ${it.album}".contains(query, true)) }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        LiquidGlassPanel(Modifier.widthIn(max = 560.dp).fillMaxWidth(0.94f).fillMaxHeight(0.85f).swipeDownToClose(onClose), cornerRadius = 28.dp, tier = GlassTier.FLOATING) {
            OutlinedTextField(query, { query = it }, label = { Text("Search songs") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            androidx.compose.foundation.lazy.LazyColumn(Modifier.weight(1f)) {
                items(shown.size) { i ->
                    val t = shown[i]
                    Row(Modifier.fillMaxWidth().clickable { picked = if (t.id in picked) picked - t.id else picked + t.id }.padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        TrackArt(t, size = 42, corner = 10)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                            Text(t.title, color = AureliaPalette.inkPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(t.artist, color = artistInk(), fontSize = 11.sp, maxLines = 1)
                        }
                        Text(if (t.id in picked) "✓" else "+", color = AureliaPalette.inkPrimary, fontSize = 20.sp)
                    }
                }
            }
            LiquidGlassCapsule(selected = true, onClick = {
                viewModel.addMultipleToPlaylist(live, tracks.filter { it.id in picked })
                onClose()
            }) { Text("Add ${picked.size} songs", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold) }
        }
    }
}

// ---- Long-press actions

@Composable
fun TrackActionSheet(viewModel: PlayerViewModel, track: Track, onClose: () -> Unit) {
    val context = LocalContext.current
    val tracks by viewModel.allTracks.collectAsState()
    val playlists by viewModel.playlists.collectAsState()
    var section by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }
    var page by remember { mutableStateOf("main") }
    var editing by remember { mutableStateOf(false) }
    if (editing) TagEditorSheet(viewModel, track) { editing = false }
    val deleter = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) {
        if (it.resultCode == android.app.Activity.RESULT_OK) {
            viewModel.scanLibrary()
            AureliaToast.show("Deleted from device")
        }
        onClose()
    }
    section?.let { (name, list) -> SongListScreen(viewModel, name, list, { section = null }) }

    GlassDialog(onClose) {
        Text(track.title, color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2)
        Text(track.artist, color = artistInk(), fontSize = 13.sp)
        when (page) {
            "playlists" -> {
                if (playlists.isEmpty()) ActionLine("No playlists yet") { page = "main" }
                playlists.forEach { p -> ActionLine(p.name) { viewModel.addToPlaylist(p, track); onClose() } }
            }
            "details" -> {
                listOf("Album" to track.album, "Genre" to track.genre, "Year" to track.year.toString(),
                    "Duration" to "%d:%02d".format(track.durationMs / 60000, track.durationMs / 1000 % 60),
                    "Plays" to track.playCount.toString()).forEach { (k, v) -> ActionLine("$k: $v") { page = "main" } }
            }
            else -> {
                ActionLine("Play next") { viewModel.enqueue(track, true); AureliaToast.show("Playing next"); onClose() }
                ActionLine("Add to queue") { viewModel.enqueue(track, false); AureliaToast.show("Added to queue"); onClose() }
                ActionLine("Add to playlist") { page = "playlists" }
                ActionLine("Go to artist") { openedArtist = track.artist; onClose() }
                ActionLine("Go to album") { section = track.album to tracks.filter { it.album == track.album } }
                ActionLine("Go to genre") { section = track.genre to tracks.filter { it.genre == track.genre } }
                ActionLine("Details") { page = "details" }
                ActionLine("Edit tags") { editing = true }
                ActionLine("Share") {
                    val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("audio/*")
                        .putExtra(android.content.Intent.EXTRA_STREAM, android.net.Uri.parse(track.uri))
                        .addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    runCatching { context.startActivity(android.content.Intent.createChooser(send, "Share song")) }
                    onClose()
                }
                if (android.os.Build.VERSION.SDK_INT >= 30) ActionLine("Delete from device") {
                    runCatching {
                        val request = android.provider.MediaStore.createDeleteRequest(
                            context.contentResolver, listOf(android.net.Uri.parse(track.uri)))
                        deleter.launch(IntentSenderRequest.Builder(request.intentSender).build())
                    }.onFailure { Toast.makeText(context, "Couldn't delete this file", Toast.LENGTH_SHORT).show() }
                }
            }
        }
    }
}

// ---- Featured artists on the player

fun artistsOf(track: Track): List<String> {
    val featured = Regex("(?i)[(\\[](?:feat\\.?|ft\\.?|with)\\s+([^)\\]]+)[)\\]]").find(track.title)?.groupValues?.get(1).orEmpty()
    return "${track.artist}, $featured".split(Regex("(?i)\\s*(?:,|;|/| feat\\.? | ft\\.? )\\s*"))
        .map { it.trim() }.filter { it.isNotBlank() }.distinctBy { it.lowercase() }
}

// ---- Listening statistics

private data class Stats(
    val minutes: Long, val previous: Long, val plays: Int, val tracks: Int, val artists: List<Pair<String, Int>>,
    val albums: List<Pair<String, Int>>, val songs: List<Pair<Track, Int>>, val genres: List<Pair<String, Int>>,
    val grid: List<Long>, val streak: Int, val sessions: List<Long>
)

private const val DAY = 86_400_000L

private fun compute(log: List<Play>, library: List<Track>, days: Int): Stats {
    val now = System.currentTimeMillis()
    val from = if (days == 0) 0L else now - days * DAY
    val period = log.filter { it.at >= from }
    val previous = if (days == 0) 0L else log.filter { it.at >= from - days * DAY && it.at < from }.sumOf { it.ms }
    val byId = library.associateBy { it.id }
    // "All time" counts include plays from before the log existed.
    val counts: Map<Track, Int> = if (days == 0) library.filter { it.playCount > 0 }.associateWith { it.playCount.toInt() }
        else period.groupBy { it.trackId }.mapNotNull { e -> byId[e.key]?.let { it to e.value.size } }.toMap()
    val ms = if (days == 0) counts.entries.sumOf { it.key.durationMs * it.value } else period.sumOf { it.ms }
    fun top(key: (Track) -> String) = counts.entries.groupBy { key(it.key) }
        .map { g -> g.key to g.value.sumOf { it.value } }.sortedByDescending { it.second }
    val grid = MutableList(42) { 0L }
    val c = Calendar.getInstance()
    period.forEach {
        c.timeInMillis = it.at
        val day = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
        grid[day * 6 + c.get(Calendar.HOUR_OF_DAY) / 4] += it.ms
    }
    val offset = java.util.TimeZone.getDefault().getOffset(now).toLong()
    val played = log.map { (it.at + offset) / DAY }.toSet()
    var day = (now + offset) / DAY
    var streak = 0
    while (day in played) { streak++; day-- }
    val sessions = mutableListOf<Long>()
    var lastEnd = 0L
    period.sortedBy { it.at }.forEach {
        if (sessions.isEmpty() || it.at - lastEnd > 600_000) sessions.add(it.ms) else sessions[sessions.lastIndex] += it.ms
        lastEnd = it.at + it.ms
    }
    return Stats(ms / 60_000, previous / 60_000, counts.values.sum(), counts.size, top { it.artist }, top { it.album },
        counts.toList().sortedByDescending { it.second }.take(5),
        top { it.genre }.filter { it.first.isNotBlank() && !it.first.equals("Music", true) && !it.first.contains(",") }.take(4),
        grid, streak, sessions)
}

private fun span(minutes: Long) = if (minutes >= 60) "${minutes / 60}h ${minutes % 60}m" else "${minutes}m"

@Composable
private fun Figure(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(value, color = AureliaPalette.inkPrimary, fontSize = 24.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(label.uppercase(), color = AureliaPalette.inkSecondary, fontSize = 10.sp, letterSpacing = 1.5.sp)
    }
}

@Composable
private fun StatCard(title: String? = null, modifier: Modifier = Modifier.fillMaxWidth(), content: @Composable ColumnScope.() -> Unit) {
    LiquidGlassPanel(modifier, cornerRadius = 26.dp, tier = GlassTier.SURFACE, contentPadding = PaddingValues(18.dp)) {
        if (title != null) {
            Text(title, color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
        }
        content()
    }
}

/** Home card; opens the full statistics screen. */
@Composable
fun StatsCard(viewModel: PlayerViewModel) {
    val tracks by viewModel.allTracks.collectAsState()
    var open by remember { mutableStateOf(false) }
    if (open) StatsSheet(viewModel) { open = false }
    val plays = tracks.sumOf { it.playCount.toLong() }
    if (plays == 0L) return
    val minutes = tracks.sumOf { it.playCount * it.durationMs } / 60_000
    StatCard(null, Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).clickable { open = true }) {
        Text("YOUR LIBRARY", color = LocalAdaptiveAccent.current, fontSize = 11.sp, letterSpacing = 2.sp)
        Text("Listening stats", color = AureliaPalette.inkPrimary, fontSize = 24.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(14.dp))
        Row { Figure("%,d".format(plays), "Plays", Modifier.weight(1f)); Figure(span(minutes), "Listened", Modifier.weight(1f)) }
        Spacer(Modifier.height(14.dp))
        Row {
            Figure(tracks.count { it.playCount > 0 }.toString(), "Explored", Modifier.weight(1f))
            Figure(tracks.maxByOrNull { it.playCount }?.title.orEmpty(), "Top track", Modifier.weight(1f))
        }
    }
}

@Composable
private fun StatsSheet(viewModel: PlayerViewModel, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    val tracks by viewModel.allTracks.collectAsState()
    var days by remember { mutableIntStateOf(30) }
    var section by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }
    var log by remember { mutableStateOf(emptyList<Play>()) }
    LaunchedEffect(Unit) { log = withContext(Dispatchers.IO) { PlayLog.read(context) } }
    val s = remember(log, tracks, days) { compute(log, tracks, days) }
    val accent = LocalAdaptiveAccent.current
    val periodName = when (days) { 7 -> "This week"; 30 -> "This month"; else -> "All time" }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SheetBox(viewModel, onClose) {
            Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Listening stats", color = AureliaPalette.inkPrimary, fontSize = 32.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                Text("$periodName · ${s.tracks} tracks · ${s.artists.size} artists · ${s.albums.size} albums",
                    color = AureliaPalette.inkSecondary, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("Week" to 7, "Month" to 30, "All time" to 0).forEach { (label, value) ->
                        LiquidGlassCapsule(selected = days == value, onClick = { days = value }) {
                            Text(label, color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                StatCard {
                    Text("TOTAL LISTENING · ${periodName.uppercase()}", color = accent, fontSize = 11.sp, letterSpacing = 1.5.sp)
                    Text("${s.minutes} min", color = AureliaPalette.inkPrimary, fontSize = 48.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                    val change = if (s.previous > 0) " · ${(s.minutes - s.previous) * 100 / s.previous}% vs before" else ""
                    Text(span(s.minutes) + change, color = AureliaPalette.inkSecondary)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val topArtistName = s.artists.firstOrNull()?.first
                    var openTopArtist by remember { mutableStateOf<String?>(null) }
                    openTopArtist?.let { name ->
                        val allTracks by viewModel.allTracks.collectAsState()
                        SongListScreen(viewModel, name, allTracks.filter { it.artist == name }, { openTopArtist = null })
                    }
                    StatCard(null, Modifier.weight(1f).height(140.dp).clickable(enabled = topArtistName != null) { openTopArtist = topArtistName }) {
                        Text("🔥", fontSize = 26.sp)
                        Spacer(Modifier.height(12.dp))
                        Figure("${s.streak} days", "In a row")
                    }
                    StatCard(null, Modifier.weight(1f).height(140.dp)) {
                        val top = s.artists.firstOrNull()
                        Box(Modifier.size(48.dp).clip(CircleShape).background(accent.copy(alpha = 0.3f))) {
                            if (top != null) ArtistPhoto(top.first, Modifier.fillMaxSize())
                        }
                        Spacer(Modifier.height(8.dp))
                        Figure(top?.first ?: "—", "Top artist · ${top?.second ?: 0} plays")
                    }
                }
                StatCard("Sessions") {
                    Row {
                        Figure(s.sessions.size.toString(), "Total", Modifier.weight(1f))
                        Figure(span(if (s.sessions.isEmpty()) 0 else s.sessions.average().toLong() / 60_000), "Average", Modifier.weight(1f))
                        Figure(span((s.sessions.maxOrNull() ?: 0L) / 60_000), "Longest", Modifier.weight(1f))
                    }
                }
                StatCard("When you listen") {
                    val max = s.grid.maxOrNull()?.coerceAtLeast(1L) ?: 1L
                    Row { Spacer(Modifier.width(22.dp)); listOf("Night", "Early", "Morn", "Midday", "Eve", "Late").forEach {
                        Text(it, color = AureliaPalette.inkSecondary, fontSize = 9.sp, modifier = Modifier.weight(1f)) } }
                    listOf("M", "T", "W", "T", "F", "S", "S").forEachIndexed { d, name ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(name, color = AureliaPalette.inkSecondary, fontSize = 10.sp, modifier = Modifier.width(22.dp))
                            for (h in 0..5) Box(Modifier.weight(1f).padding(3.dp).height(30.dp).clip(RoundedCornerShape(8.dp))
                                .background(accent.copy(alpha = 0.12f + 0.85f * s.grid[d * 6 + h] / max)))
                        }
                    }
                }
                StatCard("Top songs") {
                    s.songs.forEachIndexed { i, (t, n) ->
                        Row(Modifier.fillMaxWidth().clickable { if (revealedSong != t.id) revealedSong = t.id else viewModel.playTrack(t, s.songs.map { it.first }) }.padding(vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Text("${i + 1}", color = accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(24.dp))
                            TrackArt(t, size = 44, corner = 12)
                            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                Text(t.title, color = AureliaPalette.inkPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(t.artist, color = artistInk(), fontSize = 11.sp, maxLines = 1)
                            }
                            Text("$n", color = AureliaPalette.inkPrimary)
                        }
                        if (revealedSong == t.id) RowActions(viewModel, t) { viewModel.playTrack(t, s.songs.map { it.first }) }
                    }
                }
                StatCard("Top albums") {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        s.albums.take(6).forEach { (album, n) ->
                            val list = tracks.filter { it.album == album }
                            list.firstOrNull()?.let { first ->
                                Column(Modifier.width(130.dp).clickable { section = album to list }) {
                                    TrackArt(first, size = 130, corner = 18)
                                    Text(album, color = AureliaPalette.inkPrimary, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text("$n plays", color = AureliaPalette.inkSecondary, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
                if (s.genres.isNotEmpty()) StatCard("Genres") {
                    val total = s.genres.sumOf { it.second }.coerceAtLeast(1)
                    Row {
                        s.genres.forEach { (genre, n) ->
                            Column(Modifier.weight(1f).clickable { section = genre to tracks.filter { it.genre == genre } },
                                horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(contentAlignment = Alignment.Center) {
                                    CircularProgressIndicator(progress = { n.toFloat() / total }, modifier = Modifier.size(56.dp), color = accent)
                                    Text("$n", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                                Text(genre, color = AureliaPalette.inkSecondary, fontSize = 11.sp, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }
        section?.let { (name, list) -> SongListScreen(viewModel, name, list, { section = null }) }
    }
}

// ---- Extra home rows

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeShelves(viewModel: PlayerViewModel) {
    val tracks by viewModel.allTracks.collectAsState()
    var menu by remember { mutableStateOf<Track?>(null) }
    var section by remember { mutableStateOf<Pair<String, List<Track>>?>(null) }
    menu?.let { TrackActionSheet(viewModel, it) { menu = null } }
    section?.let { (name, list) -> SongListScreen(viewModel, name, list, { section = null }) }

    val played = remember(tracks) { tracks.filter { it.playCount > 0 } }
    if (played.isEmpty()) return
    val recent = played.sortedByDescending { it.lastPlayedAt }
    val cutoff = System.currentTimeMillis() - 14 * DAY
    val topArtists = played.groupBy { it.artist }.entries.sortedByDescending { e -> e.value.sumOf { it.playCount.toLong() } }.map { it.key }.take(12)
    val shelves = listOf(
        "Top Tracks" to played.sortedByDescending { it.playCount }.take(12),
        "Hidden Gems" to tracks.filter { it.playCount <= 1 && it.artist in topArtists }.shuffled().take(12),
        "Forgotten" to played.filter { it.lastPlayedAt < cutoff }.sortedByDescending { it.playCount }.take(12)
    )

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        listOf("Recently Played Artists" to recent.map { it.artist }.distinct().take(12), "Your Top Artists" to topArtists)
            .forEach { (title, names) ->
                Text(title, color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    names.forEach { name ->
                        Column(Modifier.width(84.dp).clickable { openedArtist = name },
                            horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.size(84.dp).clip(CircleShape), contentAlignment = Alignment.Center) {
                                tracks.firstOrNull { it.artist == name }?.let { TrackArt(it, size = 84, corner = 42) }
                                ArtistPhoto(name, Modifier.fillMaxSize())
                            }
                            Text(name, color = AureliaPalette.inkPrimary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        Text("Recently Played Albums", color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            recent.distinctBy { it.album }.take(12).forEach { t ->
                Column(Modifier.width(100.dp).clickable { section = t.album to tracks.filter { it.album == t.album } }) {
                    TrackArt(t, size = 100, corner = 16)
                    Text(t.album, color = AureliaPalette.inkPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
        shelves.filter { it.second.isNotEmpty() }.forEach { (title, list) ->
            Text(title, color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                list.forEach { t ->
                    Column(Modifier.width(100.dp).combinedClickable(onClick = { menuTrack = t }, onLongClick = { menu = t })) {
                        TrackArt(t, size = 100, corner = 16)
                        Text(t.title, color = AureliaPalette.inkPrimary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(t.artist, color = artistInk(), fontSize = 11.sp, maxLines = 1)
                    }
                }
            }
        }
    }
}

// ---- Internet results under a library search

@Composable
fun OnlineSearchResults(query: String, viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val tracks by viewModel.allTracks.collectAsState()
    var results by remember { mutableStateOf(emptyList<OnlineTrackItem>()) }
    LaunchedEffect(query) {
        results = emptyList()
        if (query.trim().length >= 3) {
            delay(500)
            results = withContext(Dispatchers.IO) { ArtStore.search(query.trim()) }
        }
    }
    val missing = remember(results, tracks) { results.filter { viewModel.findLocalMatch(it.artist, it.title) == null } }
    if (missing.isEmpty()) return
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("From the internet", color = AureliaPalette.inkPrimary, fontSize = 17.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp))
        missing.forEach { item ->
            OnlineTrackGlassRow(item = item, inLibrary = false, onClick = { InternetMusicService.openInYtDlp(context, item.artist, item.title) })
        }
    }
}
