package com.aurelia.player.ui

import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.aurelia.player.media.InAppStreamResolver
import com.aurelia.player.media.InternetMusicService
import com.aurelia.player.media.OnlineTrackItem
import com.aurelia.player.ui.components.LiquidGlassCard
import com.aurelia.player.ui.components.liquidTouchRipple

/**
 * Plays online audio tracks and music videos directly inside Aurelia using Media3 ExoPlayer
 * and InAppStreamResolver, without leaving the app for YouTube or Spotify.
 */
object AureliaPreviewBridge {
    var onStartPreview: (() -> Unit)? = null
    var onStopPreview: (() -> Unit)? = null
}

@Composable
fun InAppMediaDialog(
    item: OnlineTrackItem,
    initialVideoMode: Boolean,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var videoMode by remember(item.id) { mutableStateOf(initialVideoMode) }
    var streamUrl by remember(item.id, videoMode) { mutableStateOf<String?>(null) }
    var loading by remember(item.id, videoMode) { mutableStateOf(true) }
    var errorMsg by remember(item.id, videoMode) { mutableStateOf<String?>(null) }

    val exoPlayer = remember(context) {
        ExoPlayer.Builder(context).build().apply {
            // Takes audio focus, so the library player pauses instead of playing on top.
            setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                    .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                true
            )
            setHandleAudioBecomingNoisy(true)
            playWhenReady = true
        }
    }

    var attempt by remember(item.id) { mutableStateOf(0) }
    var volume by remember { mutableStateOf(1f) }

    DisposableEffect(exoPlayer) {
        AureliaPreviewBridge.onStartPreview?.invoke()
        onDispose {
            exoPlayer.release()
            AureliaPreviewBridge.onStopPreview?.invoke()
        }
    }

    DisposableEffect(exoPlayer, item.id, videoMode) {
        val listener = object : androidx.media3.common.Player.Listener {
            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                errorMsg = "Playback failed (${error.errorCodeName}). Tap to retry."
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(item.id, videoMode, attempt) {
        loading = true
        errorMsg = null
        streamUrl = null
        val (resolved, reason) = if (videoMode) {
            InAppStreamResolver.resolveVideoStreamWithReason(context, item.artist, item.title, item.id)
        } else {
            InAppStreamResolver.resolveAudioStreamWithReason(context, item.artist, item.title, item.id)
        }
        loading = false
        if (resolved.isNullOrBlank()) {
            errorMsg = reason ?: "Could not resolve an in-app stream right now."
        } else {
            streamUrl = resolved
            exoPlayer.setMediaItem(MediaItem.fromUri(resolved))
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        LiquidGlassCard(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            cornerRadius = 26.dp
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(item.title, color = AureliaPalette.inkPrimary, fontSize = 16.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(item.artist, color = AureliaPalette.inkSecondary, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Icon(
                        Icons.Rounded.Close,
                        "Close player",
                        tint = AureliaPalette.inkSecondary,
                        modifier = Modifier.size(24.dp).clickable { onDismiss() }
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(16f / 9f)
                        .clip(RoundedCornerShape(18.dp))
                        .background(Color(0xFF0A1020)),
                    contentAlignment = Alignment.Center
                ) {
                    if (videoMode && streamUrl != null) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = true
                                    layoutParams = FrameLayout.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                }
                            },
                            update = { view -> view.player = exoPlayer },
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        if (!item.artworkUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = item.artworkUrl,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        Box(
                            modifier = Modifier.fillMaxSize().background(Color(0x66060B16)),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                loading -> Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    CircularProgressIndicator(strokeWidth = 2.5.dp, color = Color.White, modifier = Modifier.size(30.dp))
                                    Text(
                                        if (videoMode) "Loading video stream…" else "Loading audio stream…",
                                        color = Color.White,
                                        fontSize = 12.sp
                                    )
                                }
                                errorMsg != null -> Text(errorMsg.orEmpty(), color = Color(0xFFFFB4B4), fontSize = 11.5.sp,
                                    modifier = Modifier.clickable { attempt++ }.padding(12.dp))
                                else -> AndroidView(
                                    factory = { ctx ->
                                        PlayerView(ctx).apply {
                                            player = exoPlayer
                                            useController = true
                                            controllerShowTimeoutMs = 0
                                            layoutParams = FrameLayout.LayoutParams(
                                                ViewGroup.LayoutParams.MATCH_PARENT,
                                                ViewGroup.LayoutParams.MATCH_PARENT
                                            )
                                        }
                                    },
                                    update = { view -> view.player = exoPlayer },
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                    }
                }

                if (!loading && !videoMode) {
                    com.aurelia.player.media.TrackResolver.cached(item.artist, item.title)?.let {
                        Text(it.label, color = AureliaPalette.inkSecondary, fontSize = 11.sp)
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Volume", color = AureliaPalette.inkSecondary, fontSize = 11.sp)
                    Spacer(Modifier.size(8.dp))
                    androidx.compose.material3.Slider(
                        value = volume,
                        onValueChange = { volume = it; exoPlayer.volume = it },
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    LiquidGlassCard(
                        modifier = Modifier.weight(1f).liquidTouchRipple(onClick = { videoMode = !videoMode }),
                        cornerRadius = 14.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (videoMode) Icons.Rounded.MusicNote else Icons.Rounded.PlayCircleOutline,
                                null,
                                tint = AureliaPalette.inkPrimary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                if (videoMode) "Audio" else "Video",
                                maxLines = 1,
                                softWrap = false,
                                color = AureliaPalette.inkPrimary,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                    LiquidGlassCard(
                        modifier = Modifier.weight(1f).liquidTouchRipple(onClick = {
                            InternetMusicService.openInYtDlp(context, item.artist, item.title)
                        }),
                        cornerRadius = 14.dp
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Download, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.size(6.dp))
                            Text("Save", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
                        }
                    }
                    if (errorMsg != null) {
                        LiquidGlassCard(
                            modifier = Modifier.weight(1f).liquidTouchRipple(onClick = {
                                InternetMusicService.openVideoOnYouTube(context, item.artist, item.title, item.id)
                            }),
                            cornerRadius = 14.dp
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 10.dp),
                                horizontalArrangement = Arrangement.Center,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.OpenInNew, null, tint = AureliaPalette.inkPrimary, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.size(6.dp))
                                Text("YT", color = AureliaPalette.inkPrimary, fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }
    }
}
