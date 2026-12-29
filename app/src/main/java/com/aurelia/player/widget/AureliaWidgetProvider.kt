package com.aurelia.player.widget

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.aurelia.player.audio.AureliaPlaybackService
import com.aurelia.player.media.ArtStore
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
    var offsetMs: Long = 0
    var tab: String? = null
    var tabText: String = ""
}

@Volatile internal var widgetArtistInk = -1

class AureliaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateSingle(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: android.os.Bundle) {
        updateSingle(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in COMMANDS) return
        // Goes through the media session, so it works even after the app was closed or killed.
        val app = context.applicationContext
        val pending = goAsync()
        val token = SessionToken(app, ComponentName(app, AureliaPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            runCatching {
                val c = future.get()
                when (action) {
                    ACTION_PREV -> c.seekToPrevious()
                    ACTION_NEXT -> c.seekToNext()
                    ACTION_TOGGLE -> if (c.isPlaying) c.pause() else { c.prepare(); c.play() }
                    ACTION_SHUFFLE -> c.shuffleModeEnabled = !c.shuffleModeEnabled
                    ACTION_REPEAT -> c.repeatMode = (c.repeatMode + 2) % 3
                    ACTION_FAV -> c.sendCustomCommand(SessionCommand("aurelia.FAVORITE", Bundle.EMPTY), Bundle.EMPTY)
                    ACTION_PLAY -> c.sendCustomCommand(SessionCommand("aurelia.PLAY", Bundle.EMPTY),
                        Bundle().apply { putString("track", intent.getStringExtra("track")) })
                    else -> c.sendCustomCommand(SessionCommand("aurelia.TAB", Bundle.EMPTY), Bundle().apply { putString("tab", action) })
                }
            }
            Handler(Looper.getMainLooper()).postDelayed({
                MediaController.releaseFuture(future)
                pending.finish()
            }, 2000)
        }, app.mainExecutor)
    }

    companion object {
        const val ACTION_FAV = "com.aurelia.player.ACTION_WIDGET_FAV"
        const val ACTION_SHUFFLE = "com.aurelia.player.ACTION_WIDGET_SHUFFLE"
        const val ACTION_REPEAT = "com.aurelia.player.ACTION_WIDGET_REPEAT"
        const val ACTION_PREV = "com.aurelia.player.ACTION_WIDGET_PREV"
        const val ACTION_TOGGLE = "com.aurelia.player.ACTION_WIDGET_TOGGLE"
        const val ACTION_NEXT = "com.aurelia.player.ACTION_WIDGET_NEXT"

        const val TAB_QUEUE = "com.aurelia.player.TAB_QUEUE"
        const val TAB_FAV = "com.aurelia.player.TAB_FAV"
        const val TAB_RECENT = "com.aurelia.player.TAB_RECENT"
        private val COMMANDS = setOf(ACTION_PREV, ACTION_TOGGLE, ACTION_NEXT, ACTION_FAV, ACTION_SHUFFLE, ACTION_REPEAT,
            TAB_QUEUE, TAB_FAV, TAB_RECENT, ACTION_PLAY)

        private fun open(context: Context, where: String, code: Int) = PendingIntent.getActivity(
            context, code,
            Intent(context, MainActivity::class.java).putExtra("open", where)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        const val ACTION_PLAY = "com.aurelia.player.PLAY_ITEM"

        fun refreshList(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AureliaWidgetProvider::class.java))
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        }

        private var colorFor: String? = null
        private var color = 0xFF1C2A44.toInt()

        private fun artColor(context: Context): Int {
            val uri = WidgetState.trackUri ?: return color
            if (uri == colorFor) return color
            colorFor = uri
            val art = loadArt(context, uri) ?: BitmapFactory.decodeFile(ArtStore.trackArt(context, uri).path)
            color = art?.let { Bitmap.createScaledBitmap(it, 1, 1, true).getPixel(0, 0) } ?: 0xFF1C2A44.toInt()
            return color
        }

        /** Rounded, artwork-tinted pane, darkened so white text stays readable. */
        private fun glass(base: Int): Bitmap {
            val out = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            fun dim(f: Float) = android.graphics.Color.argb(248, (android.graphics.Color.red(base) * f).toInt(),
                (android.graphics.Color.green(base) * f).toInt(), (android.graphics.Color.blue(base) * f).toInt())
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            val clamp = android.graphics.Shader.TileMode.CLAMP
            fun line(colors: IntArray) = android.graphics.LinearGradient(0f, 0f, 360f, 360f, colors, null, clamp)
            paint.shader = line(intArrayOf(dim(0.62f), dim(0.38f), dim(0.22f)))
            canvas.drawRoundRect(4f, 4f, 356f, 356f, 52f, 52f, paint)
            // Caustic light pooling at the bottom, then the wet streak along the top.
            paint.shader = android.graphics.RadialGradient(180f, 380f, 220f, 0x22FFFFFF, 0, clamp)
            canvas.drawRoundRect(4f, 4f, 356f, 356f, 52f, 52f, paint)
            paint.shader = android.graphics.LinearGradient(30f, 0f, 230f, 0f, intArrayOf(0, 0xB0FFFFFF.toInt(), 0), null, clamp)
            canvas.drawRoundRect(30f, 12f, 230f, 20f, 4f, 4f, paint)
            paint.style = android.graphics.Paint.Style.STROKE
            paint.strokeWidth = 12f
            paint.shader = line(intArrayOf(0x55FFFFFF, 0x00FFFFFF, 0x662F7BFF))
            canvas.drawRoundRect(9f, 9f, 351f, 351f, 48f, 48f, paint)
            paint.strokeWidth = 3f
            paint.shader = line(intArrayOf(0xF2FFFFFF.toInt(), 0x3396D7FF, 0xE096F0FF.toInt()))
            canvas.drawRoundRect(4f, 4f, 356f, 356f, 52f, 52f, paint)
            return out
        }

        /** Blurred artwork filling the card, darkened so white text stays readable. */
        private fun backdrop(art: Bitmap): Bitmap {
            val out = Bitmap.createBitmap(360, 360, Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(out)
            val small = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(art, 48, 48, true), 12, 12, true)
            val soft = Bitmap.createScaledBitmap(Bitmap.createScaledBitmap(small, 48, 48, true), 360, 360, true)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG or android.graphics.Paint.FILTER_BITMAP_FLAG)
            paint.shader = android.graphics.BitmapShader(soft, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            canvas.drawRoundRect(0f, 0f, 360f, 360f, 40f, 40f, paint)
            paint.shader = null
            paint.color = 0x8C000000.toInt()
            canvas.drawRoundRect(0f, 0f, 360f, 360f, 40f, 40f, paint)
            return out
        }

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

        /** Square crop with the same soft corners as the glass panel. */
        private fun rounded(source: Bitmap): Bitmap {
            val side = minOf(source.width, source.height)
            val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
            val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
            paint.shader = android.graphics.BitmapShader(square, android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP)
            android.graphics.Canvas(out).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), side * 0.2f, side * 0.2f, paint)
            return out
        }

        /** Colours text and glass from the most vivid tone in the cover; panels stay dark so text is readable. */
        private fun tint(views: RemoteViews, art: Bitmap) {
            val small = Bitmap.createScaledBitmap(art, 12, 12, true)
            var best = floatArrayOf(0f, 0f, 0f)
            val hsv = FloatArray(3)
            for (x in 0 until 12) for (y in 0 until 12) {
                android.graphics.Color.colorToHSV(small.getPixel(x, y), hsv)
                if (hsv[1] * hsv[2] > best[1] * best[2]) best = hsv.copyOf()
            }
            fun shade(s: Float, v: Float, alpha: Int = 255) =
                android.graphics.Color.HSVToColor(alpha, floatArrayOf(best[0], minOf(best[1], s), v))
            widgetArtistInk = shade(0.5f, 1f)
            views.setTextColor(R.id.widget_title, shade(0.22f, 1f))
            views.setTextColor(R.id.widget_artist, widgetArtistInk)
            views.setTextColor(R.id.widget_lyric, shade(0.12f, 1f))
            listOf(R.id.widget_tab_queue, R.id.widget_tab_fav, R.id.widget_tab_recent).forEach {
                views.setTextColor(it, shade(0.35f, 1f))
            }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val glass = android.content.res.ColorStateList.valueOf(shade(0.8f, 0.34f, 0))
                listOf(R.id.widget_header, R.id.widget_lyric, R.id.widget_controls, R.id.widget_tabs, R.id.widget_list)
                    .forEach { views.setColorStateList(it, "setBackgroundTintList", glass) }
            }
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
            (loadArt(context, WidgetState.trackUri) ?: WidgetState.trackUri?.let {
                BitmapFactory.decodeFile(ArtStore.trackArt(context, it).path)?.let { b -> Bitmap.createScaledBitmap(b, 180, 180, true) }
            })?.let { views.setImageViewBitmap(R.id.widget_art, rounded(it)); tint(views, it) }
            if (android.os.Build.VERSION.SDK_INT >= 31) {
                val tall = manager.getAppWidgetOptions(widgetId).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT) >= 220
                val side = if (tall) 96f else 50f
                views.setViewLayoutWidth(R.id.widget_art, side, android.util.TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_art, side, android.util.TypedValue.COMPLEX_UNIT_DIP)
            }

            val openIntent = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, openIntent)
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

            views.setOnClickPendingIntent(R.id.widget_art, open(context, "player", 11))
            views.setOnClickPendingIntent(R.id.widget_lyric, open(context, "lyrics", 12))
            views.setOnClickPendingIntent(R.id.widget_tab_queue, pendingBroadcast(context, TAB_QUEUE, 7))
            views.setOnClickPendingIntent(R.id.widget_tab_fav, pendingBroadcast(context, TAB_FAV, 8))
            views.setOnClickPendingIntent(R.id.widget_tab_recent, pendingBroadcast(context, TAB_RECENT, 9))

            val cover = loadArt(context, WidgetState.trackUri) ?: WidgetState.trackUri?.let { BitmapFactory.decodeFile(ArtStore.trackArt(context, it).path) }
            views.setImageViewBitmap(R.id.widget_bg, cover?.let { backdrop(it) } ?: glass(artColor(context)))
            listOf(R.id.widget_title, R.id.widget_artist, R.id.widget_lyric, R.id.widget_tab_queue, R.id.widget_tab_fav, R.id.widget_tab_recent)
                .forEach { views.setTextColor(it, android.graphics.Color.WHITE) }
            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_list, Intent(context, AureliaWidgetListService::class.java))
            views.setPendingIntentTemplate(R.id.widget_list, PendingIntent.getBroadcast(context, 13,
                Intent(context, AureliaWidgetProvider::class.java).setAction(ACTION_PLAY),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE))
            listOf(R.id.widget_tab_queue to TAB_QUEUE, R.id.widget_tab_fav to TAB_FAV, R.id.widget_tab_recent to TAB_RECENT)
                .forEach { (view, tab) ->
                    val on = (WidgetState.tab ?: TAB_QUEUE) == tab
                    views.setInt(view, "setBackgroundColor", if (on) 0x55FFFFFF else 0)
                }
            manager.updateAppWidget(widgetId, views)
        }
    }
}
