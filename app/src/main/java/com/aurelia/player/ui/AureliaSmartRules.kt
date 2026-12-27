package com.aurelia.player.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aurelia.player.data.Track
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent
import org.json.JSONArray
import org.json.JSONObject

private val TEXT_RULES = listOf(
    "artist" to "Artist contains",
    "album" to "Album contains",
    "genre" to "Genre contains",
    "title" to "Title contains",
    "country" to "Country (e.g. Nigeria, Canada)"
)
private val NUMBER_RULES = listOf(
    "yearFrom" to "Year from",
    "yearTo" to "Year to",
    "minPlays" to "Played at least (times)",
    "idleDays" to "Not played for (days)",
    "addedDays" to "Added within (days)",
    "maxMinutes" to "Shorter than (minutes)"
)
private val SORTS = listOf("random", "most played", "recently added", "title")

/** Evaluated against the live library each time it is opened. */
fun evaluateRules(r: JSONObject, tracks: List<Track>): List<Track> {
    val now = System.currentTimeMillis()
    val day = 86_400_000L
    val checks = mutableListOf<(Track) -> Boolean>()
    fun text(key: String, value: (Track) -> String) {
        val q = r.optString(key).trim()
        // "The Weeknd, bruno mars" means either one; matching ignores case.
        val wanted = q.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
        if (wanted.isNotEmpty()) checks.add { t -> wanted.any { value(t).contains(it, true) } }
    }
    text("artist") { it.artist }
    text("album") { it.album }
    text("genre") { it.genre }
    text("title") { it.title }
    text("country") { com.aurelia.player.media.Countries.nameOf(it.artist) }
    fun number(key: String, test: (Track, Long) -> Boolean) {
        r.optString(key).trim().toLongOrNull()?.let { n -> checks.add { test(it, n) } }
    }
    number("yearFrom") { t, n -> t.year >= n }
    number("yearTo") { t, n -> t.year in 1..n.toInt() }
    number("minPlays") { t, n -> t.playCount >= n }
    number("idleDays") { t, n -> now - t.lastPlayedAt > n * day }
    number("addedDays") { t, n ->
        now - (if (t.dateAdded < 100_000_000_000L) t.dateAdded * 1000 else t.dateAdded) <= n * day
    }
    number("maxMinutes") { t, n -> t.durationMs < n * 60_000 }
    if (r.optBoolean("favorites")) checks.add { it.isFavorite }
    val any = r.optBoolean("any")
    val excluded = r.optString("exclude").trim()
    val found = tracks.filter { t ->
        (checks.isEmpty() || if (any) checks.any { it(t) } else checks.all { it(t) }) &&
            excluded.split(",", ";").map { it.trim() }.filter { it.isNotEmpty() }
                .none { t.artist.contains(it, true) || t.genre.contains(it, true) }
    }
    val sorted = when (r.optString("sort")) {
        "most played" -> found.sortedByDescending { it.playCount }
        "recently added" -> found.sortedByDescending { it.dateAdded }
        "title" -> found.sortedBy { it.title.lowercase() }
        else -> found.shuffled()
    }
    val limit = r.optString("limit").toIntOrNull() ?: 0
    return if (limit > 0) sorted.take(limit) else sorted
}

@Composable
fun SmartRulesDialog(tracks: List<Track>, onDismiss: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("aurelia_smart_rules", Context.MODE_PRIVATE)
    val accent = LocalAdaptiveAccent.current
    var saved by remember {
        val a = runCatching { JSONArray(prefs.getString("all", "[]")) }.getOrDefault(JSONArray())
        mutableStateOf(List(a.length()) { a.getJSONObject(it) })
    }
    var editing by remember { mutableStateOf<Int?>(null) }
    var draft by remember { mutableStateOf(mapOf<String, String>()) }

    fun store(list: List<JSONObject>) {
        saved = list
        prefs.edit().putString("all", JSONArray(list).toString()).apply()
    }
    fun json() = JSONObject().also { o -> draft.forEach { (k, v) -> o.put(k, v) } }
    fun edit(i: Int) {
        val o = saved.getOrNull(i)
        draft = o?.keys()?.asSequence()?.associateWith { o.optString(it) } ?: emptyMap()
        editing = i
    }

    @Composable
    fun glassField(key: String, label: String) = OutlinedTextField(
        value = draft[key].orEmpty(),
        onValueChange = { draft = draft + (key to it) },
        label = { Text(label, color = AureliaPalette.inkSecondary) },
        singleLine = true,
        shape = RoundedCornerShape(16.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = accent,
            unfocusedBorderColor = AureliaPalette.divider,
            focusedTextColor = AureliaPalette.inkPrimary,
            unfocusedTextColor = AureliaPalette.inkPrimary
        ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .swipeDownToClose(onDismiss)
                .background(androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(accent.copy(alpha = 0.32f), AureliaPalette.backgroundBase)))
                .background(AureliaPalette.backgroundBase.copy(alpha = 0.35f))
                .systemBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    LiquidGlassButton(onClick = { if (editing == null) onDismiss() else editing = null }, size = 40.dp) {
                        Icon(Icons.Rounded.ArrowBack, "Back", tint = AureliaPalette.inkPrimary, modifier = Modifier.size(20.dp))
                    }
                    Text(
                        text = if (editing == null) "Smart Rules" else "Edit Rule",
                        color = AureliaPalette.inkPrimary,
                        fontSize = 21.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                if (editing == null) {
                    LiquidGlassCapsule(selected = true, onClick = { edit(saved.size) }) {
                        Icon(Icons.Rounded.Add, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                        Text("New", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                } else {
                    LiquidGlassCapsule(selected = true, onClick = {
                        val i = editing ?: return@LiquidGlassCapsule
                        val o = json().put("name", draft["name"]?.ifBlank { null } ?: "My Mix")
                        store(if (i < saved.size) saved.mapIndexed { n, old -> if (n == i) o else old } else saved + o)
                        editing = null
                    }) {
                        Text("Save", color = AureliaPalette.inkPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            Column(
                modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (editing == null) {
                    if (saved.isEmpty()) {
                        LiquidGlassPanel(
                            modifier = Modifier.fillMaxWidth(),
                            tier = GlassTier.SUBTLE,
                            contentPadding = PaddingValues(24.dp)
                        ) {
                            Icon(Icons.Rounded.AutoAwesome, null, tint = accent, modifier = Modifier.size(28.dp))
                            Spacer(Modifier.height(8.dp))
                            Text("No custom smart rules yet", color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                            Text(
                                "Build dynamic playlists by artist, genre, year, play count, favorites, or duration.",
                                color = AureliaPalette.inkSecondary,
                                fontSize = 13.sp
                            )
                        }
                    } else {
                        saved.forEachIndexed { i, r ->
                            val matches = evaluateRules(r, tracks)
                            LiquidGlassPanel(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        openedPlaylistMeta = OpenedPlaylistData(
                                            name = r.optString("name", "Smart Mix"),
                                            tracks = matches,
                                            description = "Generated live from your custom rule",
                                            categoryBadge = "Smart Rule"
                                        )
                                        onDismiss()
                                    },
                                cornerRadius = 20.dp,
                                tier = GlassTier.SURFACE
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f)) {
                                        Text(r.optString("name", "Smart Mix"), color = AureliaPalette.inkPrimary, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                        Text("${matches.size} matching tracks • Sort: ${r.optString("sort", "random")}", color = AureliaPalette.inkSecondary, fontSize = 12.sp)
                                    }
                                    IconButton(onClick = { edit(i) }) {
                                        Icon(Icons.Rounded.Edit, "Edit", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(19.dp))
                                    }
                                    IconButton(onClick = { store(saved.filterIndexed { n, _ -> n != i }) }) {
                                        Icon(Icons.Rounded.DeleteOutline, "Delete", tint = AureliaPalette.favorite, modifier = Modifier.size(19.dp))
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val matchCount = evaluateRules(json(), tracks).size
                    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, tier = GlassTier.SURFACE) {
                        Text("$matchCount tracks match right now", color = accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(6.dp))
                        glassField("name", "Playlist name")
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Match ANY rule (otherwise ALL)", color = AureliaPalette.inkPrimary, fontSize = 13.5.sp)
                            Switch(checked = draft["any"] == "true", onCheckedChange = { draft = draft + ("any" to it.toString()) })
                        }
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Favorites only", color = AureliaPalette.inkPrimary, fontSize = 13.5.sp)
                            Switch(checked = draft["favorites"] == "true", onCheckedChange = { draft = draft + ("favorites" to it.toString()) })
                        }
                    }
                    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, tier = GlassTier.SUBTLE) {
                        Text("Text Filters", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        TEXT_RULES.forEach { glassField(it.first, it.second) }
                        glassField("exclude", "Exclude artist or genre")
                    }
                    LiquidGlassPanel(modifier = Modifier.fillMaxWidth(), cornerRadius = 20.dp, tier = GlassTier.SUBTLE) {
                        Text("Numbers & Order", color = AureliaPalette.inkPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                        NUMBER_RULES.forEach { glassField(it.first, it.second) }
                        Spacer(Modifier.height(6.dp))
                        LiquidGlassCapsule(
                            selected = false,
                            onClick = {
                                val next = SORTS[(SORTS.indexOf(draft["sort"] ?: "random") + 1) % SORTS.size]
                                draft = draft + ("sort" to next)
                            }
                        ) {
                            Text("Sort: ${draft["sort"] ?: "random"}", color = AureliaPalette.inkPrimary, fontSize = 13.sp)
                        }
                        glassField("limit", "Maximum songs (default 100)")
                    }
                }
            }
        }
    }
}
