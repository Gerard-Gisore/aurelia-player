package com.aurelia.player.ui

import android.content.Context
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.aurelia.player.data.Track
import org.json.JSONArray
import org.json.JSONObject

private val TEXT_RULES = listOf("artist" to "Artist contains", "album" to "Album contains", "genre" to "Genre contains", "title" to "Title contains")
private val NUMBER_RULES = listOf("yearFrom" to "Year from", "yearTo" to "Year to", "minPlays" to "Played at least (times)",
    "idleDays" to "Not played for (days)", "addedDays" to "Added within (days)", "maxMinutes" to "Shorter than (minutes)")
private val SORTS = listOf("random", "most played", "recently added", "title")

/** Evaluated against the live library each time it is opened. */
fun evaluateRules(r: JSONObject, tracks: List<Track>): List<Track> {
    val now = System.currentTimeMillis()
    val day = 86_400_000L
    val checks = mutableListOf<(Track) -> Boolean>()
    fun text(key: String, value: (Track) -> String) {
        val q = r.optString(key).trim()
        if (q.isNotEmpty()) checks.add { value(it).contains(q, true) }
    }
    text("artist") { it.artist }; text("album") { it.album }; text("genre") { it.genre }; text("title") { it.title }
    fun number(key: String, test: (Track, Long) -> Boolean) {
        r.optString(key).trim().toLongOrNull()?.let { n -> checks.add { test(it, n) } }
    }
    number("yearFrom") { t, n -> t.year >= n }
    number("yearTo") { t, n -> t.year in 1..n.toInt() }
    number("minPlays") { t, n -> t.playCount >= n }
    number("idleDays") { t, n -> now - t.lastPlayedAt > n * day }
    // MediaStore dates are usually in seconds
    number("addedDays") { t, n -> now - (if (t.dateAdded < 100_000_000_000L) t.dateAdded * 1000 else t.dateAdded) <= n * day }
    number("maxMinutes") { t, n -> t.durationMs < n * 60_000 }
    if (r.optBoolean("favorites")) checks.add { it.isFavorite }
    val any = r.optBoolean("any")
    val excluded = r.optString("exclude").trim()
    val found = tracks.filter { t ->
        (checks.isEmpty() || if (any) checks.any { it(t) } else checks.all { it(t) }) &&
            (excluded.isEmpty() || !(t.artist.contains(excluded, true) || t.genre.contains(excluded, true)))
    }
    val sorted = when (r.optString("sort")) {
        "most played" -> found.sortedByDescending { it.playCount }
        "recently added" -> found.sortedByDescending { it.dateAdded }
        "title" -> found.sortedBy { it.title.lowercase() }
        else -> found.shuffled()
    }
    return sorted.take(r.optString("limit").toIntOrNull()?.coerceAtLeast(1) ?: 100)
}

@Composable
fun SmartRulesDialog(tracks: List<Track>, onDismiss: () -> Unit) {
    val prefs = LocalContext.current.getSharedPreferences("aurelia_smart_rules", Context.MODE_PRIVATE)
    var saved by remember {
        val a = runCatching { JSONArray(prefs.getString("all", "[]")) }.getOrDefault(JSONArray())
        mutableStateOf(List(a.length()) { a.getJSONObject(it) })
    }
    var editing by remember { mutableStateOf<Int?>(null) }
    var draft by remember { mutableStateOf(mapOf<String, String>()) }
    fun store(list: List<JSONObject>) { saved = list; prefs.edit().putString("all", JSONArray(list).toString()).apply() }
    fun json() = JSONObject().also { o -> draft.forEach { (k, v) -> o.put(k, v) } }
    fun edit(i: Int) {
        val o = saved.getOrNull(i)
        draft = o?.keys()?.asSequence()?.associateWith { o.optString(it) } ?: emptyMap()
        editing = i
    }

    @Composable
    fun field(key: String, label: String) = OutlinedTextField(draft[key].orEmpty(), { draft = draft + (key to it) },
        label = { Text(label) }, singleLine = true, modifier = Modifier.fillMaxWidth())

    @Composable
    fun toggle(key: String, off: String, on: String) =
        TextButton(onClick = { draft = draft + (key to (draft[key] != "true").toString()) }) { Text(if (draft[key] == "true") on else off) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (editing == null) "My smart playlists" else "Rules") },
        confirmButton = {
            if (editing == null) TextButton(onClick = { edit(saved.size) }) { Text("New") }
            else TextButton(onClick = {
                val i = editing ?: return@TextButton
                val o = json().put("name", draft["name"]?.ifBlank { null } ?: "My mix")
                store(if (i < saved.size) saved.mapIndexed { n, old -> if (n == i) o else old } else saved + o)
                editing = null
            }) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = { if (editing == null) onDismiss() else editing = null }) { Text("Back") } },
        text = {
            Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                if (editing == null) {
                    if (saved.isEmpty()) Text("No rules yet. Tap New.")
                    saved.forEachIndexed { i, r ->
                        Row {
                            TextButton(onClick = { openedList = r.optString("name") to evaluateRules(r, tracks); onDismiss() },
                                modifier = Modifier.weight(1f)) { Text(r.optString("name")) }
                            TextButton(onClick = { edit(i) }) { Text("Edit") }
                            TextButton(onClick = { store(saved.filterIndexed { n, _ -> n != i }) }) { Text("✕") }
                        }
                    }
                } else {
                    field("name", "Playlist name")
                    Text("${evaluateRules(json(), tracks).size} songs match")
                    toggle("any", "Match ALL rules", "Match ANY rule")
                    toggle("favorites", "Favorites only: off", "Favorites only: on")
                    TEXT_RULES.forEach { field(it.first, it.second) }
                    NUMBER_RULES.forEach { field(it.first, it.second) }
                    field("exclude", "Exclude artist or genre")
                    TextButton(onClick = { draft = draft + ("sort" to SORTS[(SORTS.indexOf(draft["sort"] ?: "random") + 1) % SORTS.size]) }) {
                        Text("Sort: ${draft["sort"] ?: "random"}")
                    }
                    field("limit", "Maximum songs (default 100)")
                }
            }
        }
    )
}
