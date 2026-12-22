package com.aurelia.player.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import com.aurelia.player.data.Track
import kotlinx.coroutines.launch

@Composable
fun FloatingLyricCard(track: Track, viewModel: PlayerViewModel, modifier: Modifier = Modifier) {
    val lines by viewModel.lyricsLines.collectAsState()
    val pos by viewModel.positionMs.collectAsState()
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var info by remember { mutableStateOf<String?>(null) }
    val line = lines.lastOrNull { pos >= it.timeMs }?.text
    val shape = RoundedCornerShape(22.dp)

    Column(
        modifier.fillMaxWidth().clip(shape)
            .background(Brush.verticalGradient(listOf(shade(0x553A6EA8), shade(0xCC0A1630))))
            .border(1.dp, Brush.linearGradient(listOf(Color(0x99FFFFFF), Color(0x11FFFFFF), Color(0x55FFFFFF))), shape)
            .padding(horizontal = 14.dp, vertical = 6.dp)
    ) {
        if (line != null) Text(line, color = Ink, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        val device by viewModel.device.collectAsState()
        device?.let {
            val pulse by rememberInfiniteTransition(label = "dev").animateFloat(0.35f, 1f,
                infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "pulse")
            Text("🎧 $it", color = Ink.copy(alpha = pulse), fontSize = 12.sp)
        }
        Row {
            fun open(name: String, q: String) { title = name; info = "Loading..."; scope.launch { info = viewModel.about(q) } }
            TextButton(onClick = { open(track.artist, track.artist + " musician") }, modifier = Modifier.weight(1f)) {
                Text("Artist", color = Ink)
            }
            TextButton(onClick = { open(track.album, track.album + " " + track.artist + " album") }, modifier = Modifier.weight(1f)) {
                Text("Album", color = Ink)
            }
        }
    }
    info?.let { text ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { info = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Column(Modifier.fillMaxSize().background(shade(0xF20A142E)).systemBarsPadding().padding(22.dp)) {
                TextButton(onClick = { info = null }) { Text("← Back", color = Ink) }
                Text(title, color = Ink, fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(14.dp))
                Text(text, Modifier.verticalScroll(rememberScrollState()), color = Ink, fontSize = 16.sp, lineHeight = 25.sp)
            }
        }
    }
}

@Composable
fun GerardDevSignature(modifier: Modifier = Modifier) {
    val shift by rememberInfiniteTransition(label = "sig").animateFloat(
        0f, 600f, infiniteRepeatable(tween(3200, easing = LinearEasing), RepeatMode.Reverse), label = "shine"
    )
    Text(
        "GerardDev", modifier.padding(8.dp),
        style = TextStyle(
            brush = Brush.linearGradient(listOf(Color(0xFF6EC6FF), Color.White, Color(0xFFB388FF)),
                start = androidx.compose.ui.geometry.Offset(shift, 0f),
                end = androidx.compose.ui.geometry.Offset(shift + 220f, 80f)),
            fontSize = 26.sp, fontFamily = FontFamily.Cursive, fontWeight = FontWeight.Bold
        )
    )
}
