package com.aurelia.player.ui
import com.aurelia.player.ui.glass.LiquidGlassSectionHeader
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.Spacer

import androidx.compose.foundation.combinedClickable
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aurelia.player.data.Track
import com.aurelia.player.media.BioStore
import com.aurelia.player.media.Charts
import com.aurelia.player.media.Countries
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlineMix
import com.aurelia.player.media.OnlineTrackItem
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
private fun Title(text: String) = Text(text, color = AureliaPalette.inkPrimary, fontSize = 18.sp, fontWeight = FontWeight.Bold)

@Composable
private fun Chip(text: String, onClick: () -> Unit) = LiquidGlassCapsule(selected = false, onClick = onClick) {
    Text(text, color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
}

@Composable
private fun FullScreen(viewModel: PlayerViewModel, onClose: () -> Unit, body: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        SheetBox(viewModel, onClose) {
            Column(Modifier.fillMaxSize().statusBarsPadding().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp), content = body)
        }
    }
}

@Composable
private fun About(text: String) {
    var open by remember(text) { mutableStateOf(false) }
    LiquidGlassPanel(Modifier.fillMaxWidth().clickable { open = !open }, tier = GlassTier.SURFACE) {
        Text(text, color = AureliaPalette.inkSecondary, fontSize = 13.sp,
            maxLines = if (open) Int.MAX_VALUE else 5, overflow = TextOverflow.Ellipsis)
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun LocalRows(list: List<Track>, viewModel: PlayerViewModel) {
    var expanded by remember { mutableStateOf(0L) }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Play all next" to true, "Add all to queue" to false).forEach { (label, next) ->
            LiquidGlassCapsule(selected = false, onClick = { viewModel.enqueueMultiple(list, next = next) }) {
                Text(label, color = AureliaPalette.inkPrimary, fontSize = 13.sp)
            }
        }
    }
    list.forEach { t ->
        Row(Modifier.fillMaxWidth().combinedClickable(onLongClick = { menuTrack = t }) { if (expanded != t.id) expanded = t.id else viewModel.playTrack(t, list) }
            .padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackArt(t, size = 46, corner = 12)
            Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                Text(t.title, color = AureliaPalette.inkPrimary, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(t.artist, color = artistInk(), fontSize = 12.sp, maxLines = 1)
            }
        }
        if (expanded == t.id) RowActions(viewModel, t) { viewModel.playTrack(t, list) }
    }
}

@Composable
private fun Suggestions(items: List<OnlineTrackItem>, viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val library by viewModel.allTracks.collectAsState()
    val missing = remember(items, library) { items.filter { viewModel.findLocalMatch(it.artist, it.title) == null } }
    if (missing.isEmpty()) return
    Title("Recommended for you")
    missing.forEach { item ->
        OnlineTrackGlassRow(item = item, inLibrary = false,
            onClick = { InternetMusicService.openInYtDlp(context, item.artist, item.title) })
    }
}

/** Shown under any song list: the story of the album or artist, then songs in the same style. */
@Composable
fun SectionAbout(viewModel: PlayerViewModel, list: List<Track>) {
    if (list.isEmpty()) return
    var about by remember(list) { mutableStateOf("") }
    LaunchedEffect(list) {
        val first = list.first()
        about = when {
            list.all { it.album == first.album } -> viewModel.about("${first.album} | ${first.artist} album")
            list.all { it.artist == first.artist } -> viewModel.about("${first.artist} musician")
            first.genre.isNotBlank() && list.all { it.genre == first.genre } -> viewModel.about("${first.genre} genre")
            else -> ""
        }
    }
    if (about.isNotBlank() && about != BioStore.NONE) About(about)
}

@Composable
fun SectionExtras(viewModel: PlayerViewModel, list: List<Track>) {
    if (list.isEmpty()) return
    val online by viewModel.isOnline.collectAsState()
    val lead = remember(list) { list.groupingBy { it.artist }.eachCount().maxByOrNull { it.value }!!.key }
    var recs by remember(list) { mutableStateOf(emptyList<OnlineTrackItem>()) }
    LaunchedEffect(list, online) {
        val first = list.first()
        recs = viewModel.fetchSimilarSongs(lead, "")
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 12.dp)) {
        Suggestions(recs.take(15), viewModel)
    }
}

/** Artwork, facts and biography for one song. */
@Composable
fun StorySheet(viewModel: PlayerViewModel, track: Track, onClose: () -> Unit) {
    var artist by remember(track.id) { mutableStateOf("") }
    var album by remember(track.id) { mutableStateOf("") }
    LaunchedEffect(track.id) {
        artist = viewModel.about("${track.artist} musician")
        album = viewModel.about("${track.album} | ${track.artist} album")
    }
    FullScreen(viewModel, onClose) {
        Box(Modifier.align(Alignment.CenterHorizontally)) { TrackArt(track, size = 240, corner = 28) }
        Text(track.title, color = AureliaPalette.inkPrimary, fontSize = 26.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
        val facts = listOf(track.artist, track.album, track.genre, track.year.toString().takeIf { it != "0" }.orEmpty(),
            Countries.nameOf(track.artist)).filter { it.isNotBlank() }
        Text(facts.joinToString(" · "), color = artistInk(), fontSize = 13.sp)
        Title("The artist")
        About(artist.ifBlank { "Loading…" })
        Title("The album")
        About(album.ifBlank { "Loading…" })
    }
}

@Composable
fun GenreCharts(viewModel: PlayerViewModel) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var opened by remember { mutableStateOf<OnlineMix?>(null) }
    opened?.let { MixSheet(it, viewModel) { opened = null } }
    Title("Charts by genre")
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Charts.GENRES.forEach { (name, id) ->
            Chip(name) {
                scope.launch {
                    val tracks = withContext(Dispatchers.IO) { Charts.genre(context, id) }
                    if (tracks.isEmpty()) AureliaToast.show("Connect to the internet to load charts")
                    else opened = OnlineMix("$name chart", tracks)
                }
            }
        }
    }
}

@Composable
fun CountriesSection(viewModel: PlayerViewModel) {
    val context = LocalContext.current.applicationContext
    val tracks by viewModel.allTracks.collectAsState()
    val online by viewModel.isOnline.collectAsState()
    var found by remember { mutableIntStateOf(0) }
    var opened by remember { mutableStateOf<String?>(null) }
    var q by remember { mutableStateOf("") }
    var region by remember { mutableStateOf("All") }
    var limit by remember { mutableIntStateOf(24) }
    val regions = remember { listOf("All", "Africa", "Europe", "Americas", "Asia", "Oceania") }
    LaunchedEffect(tracks.size, online) {
        Countries.load(context)
        if (online) tracks.map { it.artist }.distinct().filterNot { Countries.known(it) }.forEach {
            withContext(Dispatchers.IO) { Countries.lookUp(context, it) }; found++; delay(1100)
        }
    }
    val groups = remember(tracks, found) {
        tracks.groupBy { Countries.code(it.artist) }.filterKeys { it.isNotBlank() }.entries.sortedByDescending { it.value.size }
    }
    val libCodes = remember(groups) { groups.map { it.key.uppercase() }.toSet() }
    val allWorld = remember { Countries.allWorldCodes() }
    val explore = remember(allWorld, libCodes, q, region) {
        val ql = q.trim().lowercase()
        allWorld.filter { c -> c !in libCodes && (region == "All" || Countries.regionOf(c) == region) &&
            (ql.isBlank() || Countries.name(c).lowercase().contains(ql) || c.lowercase() == ql) }
    }
    opened?.let { code -> CountrySheet(viewModel, code, groups.firstOrNull { it.key.equals(code, true) }?.value.orEmpty()) { opened = null } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (groups.isNotEmpty()) {
            LiquidGlassSectionHeader("Your Library Countries", accent = AureliaPalette.accentSection)
            groups.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { (code, songs) ->
                        LiquidGlassPanel(Modifier.weight(1f).clickable { opened = code }, tier = GlassTier.SURFACE) {
                            Text(Countries.flag(code), fontSize = 48.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                            Text(Countries.name(code), color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontWeight = FontWeight.Bold, maxLines = 1)
                            Text("${songs.size} songs", color = AureliaPalette.accentQueue, fontFamily = MonoFont, fontSize = 11.sp)
                        }
                    }; if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        LiquidGlassSectionHeader("Explore Worldwide (${explore.size})", accent = AureliaPalette.accentMeta)
        OutlinedTextField(q, { q = it }, singleLine = true, placeholder = { Text("Search any country…", fontFamily = BodyFont, fontSize = 13.sp) }, shape = RoundedCornerShape(18.dp), modifier = Modifier.fillMaxWidth())
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(regions) { r ->
                LiquidGlassCapsule(selected = region == r, onClick = { region = r; limit = 24 }) {
                    Text(r, color = if (region == r) AureliaPalette.accentAction else AureliaPalette.inkPrimary, fontFamily = BodyFont, fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        val shown = if (q.isNotBlank()) explore else explore.take(limit)
        shown.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { code ->
                    LiquidGlassPanel(Modifier.weight(1f).clickable { opened = code }, tier = GlassTier.SURFACE) {
                        Text(Countries.flag(code), fontSize = 44.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
                        Text(Countries.name(code), color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontWeight = FontWeight.Bold, maxLines = 1)
                        Text("Explore · ${Countries.regionOf(code)}", color = AureliaPalette.accentMeta, fontFamily = MonoFont, fontSize = 10.5.sp, maxLines = 1)
                    }
                }; if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (q.isBlank() && explore.size > limit) {
            LiquidGlassCapsule(selected = false, onClick = { limit += 36 }, modifier = Modifier.fillMaxWidth()) {
                Text("Show more countries (${explore.size - limit} left)", color = AureliaPalette.accentAction, fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 13.sp)
            }
        }
    }
}

@Composable
private fun CountrySheet(viewModel: PlayerViewModel, code: String, songs: List<Track>, onClose: () -> Unit) {
    val context = LocalContext.current.applicationContext
    var history by remember { mutableStateOf("Loading…") }
    var top by remember { mutableStateOf(emptyList<OnlineTrackItem>()) }
    var tick by remember { mutableIntStateOf(0) }
    var loading by remember { mutableStateOf(false) }
    LaunchedEffect(code, tick) {
        if (tick == 0) history = withContext(Dispatchers.IO) { Countries.history(context, code) }
        loading = true; top = withContext(Dispatchers.IO) { Charts.country(context, code, force = tick > 0) }; loading = false
    }
    FullScreen(viewModel, onClose) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
            Column(Modifier.weight(1f)) {
                Text("${Countries.flag(code)}  ${Countries.name(code)}", color = AureliaPalette.inkPrimary, fontSize = 26.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                Text(if (songs.isNotEmpty()) "${songs.size} in library · ${Countries.regionOf(code)}" else "Worldwide Explorer · Live Chart",
                    color = if (songs.isNotEmpty()) AureliaPalette.accentQueue else AureliaPalette.accentMeta, fontFamily = MonoFont, fontSize = 11.sp)
            }
            LiquidGlassCapsule(selected = false, onClick = { if (!loading) tick++ }) {
                Text(if (loading) "…" else "↻ Refresh", color = AureliaPalette.accentAction, fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 12.sp)
            }
        }
        if (songs.isNotEmpty()) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                LiquidGlassCapsule(selected = true, onClick = { viewModel.playTrack(songs.first(), songs, replace = true) }, modifier = Modifier.weight(1f)) {
                    Text("▶  Play (${songs.size})", color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                }
                LiquidGlassCapsule(selected = false, onClick = { val m = songs.shuffled(); viewModel.playTrack(m.first(), m, replace = true) }, modifier = Modifier.weight(1f)) {
                    Text("⇄  Shuffle", color = AureliaPalette.inkPrimary, fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
        About(history)
        if (songs.isNotEmpty()) { Title("In your library"); LocalRows(songs.take(60), viewModel) }
        if (top.isNotEmpty()) { Title("Top artists there"); Text(top.map { it.artist }.distinct().take(10).joinToString(" · "), color = AureliaPalette.accentArtist, fontFamily = BodyFont, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        else if (loading) { Text("Fetching latest trending songs…", color = AureliaPalette.inkSecondary, fontFamily = BodyFont, fontSize = 13.sp) }
        Suggestions(top, viewModel)
    }
}

// ---- Playlists and lyrics that other players can read

fun exportPlaylist(context: Context, name: String, list: List<Track>) {
    if (android.os.Build.VERSION.SDK_INT < 29) {
        AureliaToast.show("Export needs Android 10 or newer")
        return
    }
    val text = "#EXTM3U\n" + list.joinToString("") { "#EXTINF:${it.durationMs / 1000},${it.artist} - ${it.title}\n${it.uri}\n" }
    runCatching {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, "${name.replace(Regex("[^\\w\\- ]"), "_")}.m3u")
            put(MediaStore.MediaColumns.MIME_TYPE, "audio/x-mpegurl")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/Aurelia")
        }
        val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)!!
        context.contentResolver.openOutputStream(uri)!!.use { it.write(text.toByteArray()) }
    }.onSuccess { AureliaToast.show("Saved to Download/Aurelia") }
        .onFailure { AureliaToast.show("Couldn't export the playlist") }
}

@Composable
fun PlaylistImport(viewModel: PlayerViewModel) {
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) runCatching {
            val lines = context.contentResolver.openInputStream(uri)!!.bufferedReader().use { it.readLines() }
            val ids = lines.filter { it.startsWith("#EXTINF") }.mapNotNull { line ->
                val label = line.substringAfter(",")
                viewModel.findLocalMatch(label.substringBefore(" - "), label.substringAfter(" - "))?.id
            }
            if (ids.isEmpty()) AureliaToast.show("None of those songs are in your library")
            else viewModel.createPlaylist("Imported playlist", ids.distinct())
        }.onFailure { AureliaToast.show("Couldn't read that playlist") }
    }
    Chip("Import playlist (.m3u)") { picker.launch(arrayOf("*/*")) }
}

/** Writes .lrc files named after each song file; choose the folder your music is in. */
@Composable
fun LyricsExport(viewModel: PlayerViewModel) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    val tracks by viewModel.allTracks.collectAsState()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { tree: Uri? ->
        if (tree != null) scope.launch {
            val lyrics = viewModel.cachedLyrics()
            val written = withContext(Dispatchers.IO) {
                val parent = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
                tracks.count { t ->
                    val raw = lyrics[t.id] ?: return@count false
                    runCatching {
                        val file = context.contentResolver.query(Uri.parse(t.uri),
                            arrayOf(MediaStore.MediaColumns.DISPLAY_NAME), null, null, null)
                            ?.use { if (it.moveToFirst()) it.getString(0) else null }!!
                        val doc = DocumentsContract.createDocument(context.contentResolver, parent,
                            "application/octet-stream", file.substringBeforeLast('.') + ".lrc")!!
                        context.contentResolver.openOutputStream(doc)!!.use { it.write(raw.toByteArray()) }
                    }.isSuccess
                }
            }
            AureliaToast.show("Saved $written lyrics files")
        }
    }
    Chip("Save lyrics as .lrc files") { picker.launch(null) }
}
