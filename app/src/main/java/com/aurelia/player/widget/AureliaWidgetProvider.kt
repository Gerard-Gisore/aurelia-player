package com.aurelia.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.RemoteViews
import com.aurelia.player.MainActivity
import com.aurelia.player.R

object WidgetState {
    var title: String = "Aurelia Player"
    var artist: String = "Tap to play"
    var lyricLine: String = "♪ Synced lyrics will appear here"
    var isPlaying: Boolean = false
    var favorite: Boolean = false
    var shuffle: Boolean = false
    var repeat: Int = 0
    var device: String? = null
    var lyricBlock: String = ""
    var upNext: String? = null
    var trackUri: String? = null
    var lastArtUri: String? = null
    var cachedArt: Bitmap? = null
    var onAction: ((String) -> Unit)? = null
}

class AureliaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateSingle(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        updateSingle(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_PREV, ACTION_TOGGLE, ACTION_NEXT, ACTION_FAV, ACTION_SHUFFLE, ACTION_REPEAT -> WidgetState.onAction?.invoke(intent.action!!)
        }
    }

    companion object {
        const val ACTION_FAV = "com.aurelia.player.ACTION_WIDGET_FAV"
        const val ACTION_SHUFFLE = "com.aurelia.player.ACTION_WIDGET_SHUFFLE"
        const val ACTION_REPEAT = "com.aurelia.player.ACTION_WIDGET_REPEAT"
        const val ACTION_PREV = "com.aurelia.player.ACTION_WIDGET_PREV"
        const val ACTION_TOGGLE = "com.aurelia.player.ACTION_WIDGET_TOGGLE"
        const val ACTION_NEXT = "com.aurelia.player.ACTION_WIDGET_NEXT"

        fun updateAll(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AureliaWidgetProvider::class.java))
            if (ids.isEmpty()) return
            ids.forEach { updateSingle(context, mgr, it) }
        }

        private fun loadArt(context: Context, uriStr: String?): Bitmap? {
            if (uriStr.isNullOrBlank()) return null
            if (uriStr == WidgetState.lastArtUri && WidgetState.cachedArt != null) return WidgetState.cachedArt
            val retriever = MediaMetadataRetriever()
            return try {
                retriever.setDataSource(context, Uri.parse(uriStr))
                val bytes = retriever.embeddedPicture ?: return null
                val raw = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
                val scaled = Bitmap.createScaledBitmap(raw, 180, 180, true)
                WidgetState.lastArtUri = uriStr
                WidgetState.cachedArt = scaled
                scaled
            } catch (_: Throwable) {
                null
            } finally {
                runCatching { retriever.release() }
            }
        }

        private fun pendingBroadcast(context: Context, action: String, reqCode: Int): PendingIntent {
            val intent = Intent(context, AureliaWidgetProvider::class.java).apply { this.action = action }
            return PendingIntent.getBroadcast(
                context, reqCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun updateSingle(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_aurelia)
            views.setTextViewText(R.id.widget_title, WidgetState.title)
            views.setTextViewText(R.id.widget_artist, WidgetState.artist)
            views.setTextViewText(R.id.widget_lyric, WidgetState.lyricLine.ifBlank { "♪ ..." })
            views.setImageViewResource(
                R.id.widget_play_pause,
                if (WidgetState.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )
            loadArt(context, WidgetState.trackUri)?.let { views.setImageViewBitmap(R.id.widget_art, it) }

            val openPlayerIntent = PendingIntent.getActivity(
                context, 10,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("aurelia_target_screen", "player")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val openLyricsIntent = PendingIntent.getActivity(
                context, 11,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("aurelia_target_screen", "lyrics")
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openPlayerIntent)
            views.setOnClickPendingIntent(R.id.widget_art, openPlayerIntent)
            views.setOnClickPendingIntent(R.id.widget_lyric, openLyricsIntent)
            views.setOnClickPendingIntent(R.id.widget_prev, pendingBroadcast(context, ACTION_PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_play_pause, pendingBroadcast(context, ACTION_TOGGLE, 2))
            views.setOnClickPendingIntent(R.id.widget_next, pendingBroadcast(context, ACTION_NEXT, 3))

            val large = manager.getAppWidgetOptions(widgetId).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= 220
            if (large && WidgetState.lyricBlock.isNotBlank()) views.setTextViewText(R.id.widget_lyric,
                WidgetState.lyricBlock + (WidgetState.upNext?.let { "\nUp next: $it" } ?: ""))
            WidgetState.device?.let { views.setTextViewText(R.id.widget_artist, "${WidgetState.artist} • 🎧 $it") }
            views.setTextViewText(R.id.widget_fav, if (WidgetState.favorite) "♥" else "♡")
            views.setOnClickPendingIntent(R.id.widget_fav, pendingBroadcast(context, ACTION_FAV, 4))
            views.setOnClickPendingIntent(R.id.widget_shuffle, pendingBroadcast(context, ACTION_SHUFFLE, 5))
            views.setOnClickPendingIntent(R.id.widget_repeat, pendingBroadcast(context, ACTION_REPEAT, 6))

            val on = 0xFF6EC6FF.toInt()
            val off = 0x80FFFFFF.toInt()
            views.setTextColor(R.id.widget_shuffle, if (WidgetState.shuffle) on else off)
            views.setTextColor(R.id.widget_repeat, if (WidgetState.repeat == 0) off else on)
            views.setTextViewText(R.id.widget_repeat, if (WidgetState.repeat == 1) "↻1" else "↻")

            manager.updateAppWidget(widgetId, views)
        }
    }
}
