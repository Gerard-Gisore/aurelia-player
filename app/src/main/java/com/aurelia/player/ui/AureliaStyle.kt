package com.aurelia.player.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.R
import com.aurelia.player.data.Track
import com.aurelia.player.media.Countries
import com.aurelia.player.ui.glass.LiquidGlassButton

@OptIn(ExperimentalTextApi::class)
val DisplayFont = FontFamily(
    listOf(600, 700, 800).map { w ->
        Font(R.font.bricolage, weight = FontWeight(w), variationSettings = FontVariation.Settings(FontVariation.weight(w)))
    }
)
val BodyFont = FontFamily(Font(R.font.plus_jakarta_sans))
val EditorialFont = FontFamily.Serif
val MonoFont = FontFamily(Font(R.font.space_mono))

fun artistInk(): Color = AureliaPalette.accentArtist
fun activeInk(): Color = AureliaPalette.accentQueue

/** Slow ribbons of light behind the glass, giving it something to bend. */
@Composable
fun LiquidChrome() {
    val strength = if (lightMode) 0.55f else 1f
    Canvas(Modifier.fillMaxSize().blur(18.dp)) {
        listOf(
            Triple(0.14f, Color(0xFFBFE6FF), 0.30f), Triple(0.34f, Color(0xFF2F8BFF), 0.38f),
            Triple(0.57f, Color(0xFF59D6E8), 0.30f), Triple(0.73f, Color(0xFFE8F6FF), 0.22f),
            Triple(0.90f, Color(0xFF1F6BE0), 0.34f)
        ).forEachIndexed { i, (y, color, alpha) ->
            val top = size.height * y
            rotate(-18f + i * 3f, Offset(size.width / 2f, top)) {
                drawOval(
                    Brush.horizontalGradient(listOf(Color.Transparent, color.copy(alpha = alpha * strength), Color.Transparent),
                        startX = -size.width * 0.3f, endX = size.width * 1.3f),
                    topLeft = Offset(-size.width * 0.3f, top),
                    size = Size(size.width * 1.6f, size.height * (if (i % 2 == 0) 0.035f else 0.08f))
                )
            }
        }
    }
}

/** The inside of an expanded song row. */
@Composable
fun RowActions(viewModel: PlayerViewModel, track: Track, onPlay: () -> Unit) {
    val context = LocalContext.current
    val delete = rememberDeleteFromDevice(viewModel)
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
            @Composable
            fun Action(label: String, symbol: String, hot: Boolean, onClick: () -> Unit) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    LiquidGlassButton(onClick = onClick, size = 54.dp, highlighted = hot, dome = !hot) {
                        Text(symbol, color = if (hot) Color.White else Color(0xFF12336F), fontSize = 18.sp)
                    }
                    Text(label, color = artistInk(), fontSize = 11.sp)
                }
            }
            Action("Play", "▶", true, onPlay)
            Action("Queue", "+", false) { viewModel.enqueue(track, false) }
            Action(if (track.isFavorite) "Loved" else "Love", if (track.isFavorite) "♥" else "♡", false) {
                viewModel.toggleFavorite(track)
            }
            Action("Share", "↗", false) {
                val send = Intent(Intent.ACTION_SEND).setType("audio/*")
                    .putExtra(Intent.EXTRA_STREAM, Uri.parse(track.uri)).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                runCatching { context.startActivity(Intent.createChooser(send, "Share song")) }
            }
            Action("Delete", "✕", false) { delete(track) }
        }
        val facts = listOf(track.genre, track.year.toString().takeIf { it != "0" }.orEmpty(), Countries.nameOf(track.artist))
            .filter { it.isNotBlank() }.joinToString(" · ")
        if (facts.isNotEmpty()) Text(facts, color = if (lightMode) Color(0xFF9A4F00) else Color(0xFFFFC98B),
            fontSize = 12.sp, fontWeight = FontWeight.Bold)
        Text("Played ${track.playCount} times · tap the song again to play", color = AureliaPalette.inkSecondary,
            fontSize = 10.sp, fontFamily = MonoFont)
    }
}
