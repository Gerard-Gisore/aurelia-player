package com.aurelia.player.ui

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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aurelia.player.ui.glass.GlassTier
import com.aurelia.player.ui.glass.LiquidGlassButton
import com.aurelia.player.ui.glass.LiquidGlassCapsule
import com.aurelia.player.ui.glass.LiquidGlassDivider
import com.aurelia.player.ui.glass.LiquidGlassPanel
import com.aurelia.player.ui.glass.LocalAdaptiveAccent

/**
 * Premium Gemini AI DJ interface styled natively inside Aurelia's Liquid Glass system.
 * Renders rich assistant bubbles, embedded artwork song cards, playlist actions, and EQ shortcuts.
 */
@Composable
fun AiDjScreen(viewModel: PlayerViewModel, onOpenPlayer: () -> Unit) {
    val messages by viewModel.aiMessages.collectAsState()
    val thinking by viewModel.aiThinking.collectAsState()
    val tracks by viewModel.allTracks.collectAsState()
    val accent = LocalAdaptiveAccent.current
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size, thinking) {
        if (messages.isNotEmpty()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        com.aurelia.player.ui.components.AiAssistantAuraOverlay(
            active = true,
            modifier = Modifier.fillMaxSize()
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp, vertical = 10.dp)
        ) {
        // Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = if (lightMode) 0.16f else 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.AutoAwesome, null, tint = accent, modifier = Modifier.size(19.dp))
                }
                Column {
                    Text("Aurelia AI DJ", color = AureliaPalette.inkPrimary, fontSize = 20.sp, fontFamily = DisplayFont, fontWeight = FontWeight.ExtraBold)
                    Text("Powered by Gemini • ${tracks.size} local tracks", color = AureliaPalette.inkTertiary, fontSize = 11.sp)
                }
            }
            if (messages.size > 1) {
                LiquidGlassButton(onClick = { viewModel.clearAiHistory() }, size = 36.dp) {
                    Icon(Icons.Rounded.DeleteSweep, "Clear chat", tint = AureliaPalette.inkSecondary, modifier = Modifier.size(18.dp))
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Quick Prompt Pills
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item {
                LiquidGlassCapsule(selected = true, onClick = { viewModel.autoOrganizeLibraryWithAi() }) {
                    Icon(Icons.Rounded.Layers, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(14.dp))
                    Text("Auto-Organize", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
            items(
                listOf(
                    "For Right Now" to "Recommend the best songs from my library for this exact time of day.",
                    "Discover New" to "Recommend 5 great songs outside my library that match my taste and explain why.",
                    "About This Song" to "Tell me the story, genre, mood, and ideal EQ preset for the currently playing track.",
                    "EQ Tune" to "Suggest the best equalizer preset and bass boost settings for my library's main genres."
                )
            ) { (label, prompt) ->
                LiquidGlassCapsule(selected = false, onClick = { viewModel.askAi(prompt) }) {
                    Text(label, color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        // Conversation Feed
        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(vertical = 4.dp)
        ) {
            items(messages, key = { it.id }) { msg ->
                val isUser = msg.isUser
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    LiquidGlassPanel(
                        modifier = Modifier.widthIn(max = 310.dp).fillMaxWidth(if (isUser) 0.82f else 0.96f),
                        cornerRadius = if (isUser) 20.dp else 22.dp,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        tier = if (isUser) GlassTier.FLOATING else GlassTier.SURFACE
                    ) {
                        if (!isUser) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Icon(Icons.Rounded.AutoAwesome, null, tint = accent, modifier = Modifier.size(13.dp))
                                Text("Aurelia AI", color = accent, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                            }
                            Spacer(Modifier.height(6.dp))
                        }

                        // Structured line-by-line rendering for headings & bullets
                        msg.text.lines().forEach { line ->
                            val trimmed = line.trim()
                            when {
                                trimmed.isEmpty() -> Spacer(Modifier.height(4.dp))
                                trimmed.startsWith("#") -> {
                                    Text(
                                        trimmed.trimStart('#', ' '),
                                        color = AureliaPalette.inkPrimary,
                                        fontSize = 14.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(top = 4.dp, bottom = 2.dp)
                                    )
                                }
                                trimmed.startsWith("•") || trimmed.startsWith("- ") -> {
                                    Text(
                                        "• ${trimmed.removePrefix("•").removePrefix("-").trim()}",
                                        color = AureliaPalette.inkPrimary,
                                        fontSize = 13.5.sp,
                                        lineHeight = 19.sp,
                                        modifier = Modifier.padding(start = 4.dp, top = 1.dp)
                                    )
                                }
                                else -> {
                                    Text(
                                        trimmed,
                                        color = AureliaPalette.inkPrimary,
                                        fontSize = 13.5.sp,
                                        lineHeight = 19.5.sp
                                    )
                                }
                            }
                        }

                        // Embedded Recommended Song Cards
                        if (msg.recommendedIds.isNotEmpty()) {
                            val recTracks = remember(tracks, msg.recommendedIds) {
                                msg.recommendedIds.mapNotNull { id -> tracks.find { it.id == id } }
                            }
                            if (recTracks.isNotEmpty()) {
                                Spacer(Modifier.height(10.dp))
                                LiquidGlassDivider()
                                Spacer(Modifier.height(8.dp))
                                recTracks.take(4).forEach { rt ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(12.dp))
                                            .clickable { menuTrack = rt }
                                            .padding(vertical = 4.dp, horizontal = 2.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        TrackArt(rt, size = 38, corner = 9)
                                        Column(Modifier.weight(1f)) {
                                            Text(rt.title, color = AureliaPalette.inkPrimary, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(rt.artist, color = AureliaPalette.inkSecondary, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        }
                                        Icon(Icons.Rounded.PlayArrow, null, tint = accent, modifier = Modifier.size(18.dp))
                                    }
                                }
                                if (recTracks.size > 4) {
                                    Text(
                                        "+${recTracks.size - 4} more recommended tracks",
                                        color = AureliaPalette.inkTertiary,
                                        fontSize = 11.sp,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LiquidGlassCapsule(
                                        selected = true,
                                        onClick = { viewModel.playTrack(recTracks.first(), recTracks, replace = true); onOpenPlayer() },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.PlayArrow, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(15.dp))
                                        Text("Play ${recTracks.size}", color = AureliaPalette.inkPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    LiquidGlassCapsule(
                                        selected = false,
                                        onClick = {
                                            viewModel.createPlaylist(
                                                msg.suggestedPlaylistName ?: "AI Pick",
                                                recTracks.map { it.id },
                                                "ai",
                                                "Curated by Aurelia AI DJ"
                                            )
                                        },
                                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                    ) {
                                        Icon(Icons.Rounded.BookmarkAdd, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(14.dp))
                                        Text("Save Playlist", color = AureliaPalette.inkPrimary, fontSize = 12.sp)
                                    }
                                }
                            }
                        }

                        // Optional quick EQ suggestion pill when AI mentions EQ presets
                        val lower = msg.text.lowercase()
                        val matchedPreset = BUILT_IN_EQ_PRESETS.firstOrNull {
                            !isUser && it.name != "Flat" && lower.contains(it.name.lowercase()) && (lower.contains("eq") || lower.contains("preset"))
                        }
                        if (matchedPreset != null) {
                            Spacer(Modifier.height(8.dp))
                            LiquidGlassCapsule(
                                selected = false,
                                onClick = { viewModel.applyEqPreset(matchedPreset) },
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Icon(Icons.Rounded.GraphicEq, null, tint = accent, modifier = Modifier.size(14.dp))
                                Text("Apply ${matchedPreset.name} EQ", color = accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            if (thinking) {
                item {
                    Row(
                        modifier = Modifier.padding(start = 6.dp, top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(color = accent, modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Text("Aurelia AI is thinking…", color = AureliaPalette.inkSecondary, fontSize = 12.5.sp)
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Composer Bar
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                placeholder = { Text(if (thinking) "Thinking…" else "Ask for moods, songs, or EQ…", color = AureliaPalette.inkTertiary) },
                singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = AureliaPalette.inkPrimary,
                    unfocusedTextColor = AureliaPalette.inkPrimary,
                    focusedBorderColor = accent,
                    unfocusedBorderColor = AureliaPalette.divider,
                    focusedContainerColor = if (lightMode) Color.White.copy(0.65f) else Color.White.copy(0.06f),
                    unfocusedContainerColor = if (lightMode) Color.White.copy(0.50f) else Color.White.copy(0.05f)
                ),
                modifier = Modifier.weight(1f)
            )
            LiquidGlassButton(
                onClick = {
                    if (input.isNotBlank() && !thinking) {
                        viewModel.askAi(input)
                        input = ""
                    }
                },
                size = 48.dp,
                highlighted = input.isNotBlank()
            ) {
                Icon(
                    Icons.Rounded.Send,
                    "Send",
                    tint = if (input.isNotBlank()) Color(0xFF0A1729) else AureliaPalette.inkSecondary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
    }
}
