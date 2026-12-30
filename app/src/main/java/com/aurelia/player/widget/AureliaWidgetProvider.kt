package com.aurelia.player.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.aurelia.player.MainActivity
import com.aurelia.player.R
import com.aurelia.player.audio.AureliaPlaybackService
import com.aurelia.player.media.ArtStore

object WidgetState {
    var title: String = "Aurelia Music"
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
    var lastBgKey: String? = null
    var cachedBg: Bitmap? = null
    var offsetMs: Long = 0
    var tab: String? = null
    var tabText: String = ""
}

@Volatile
internal var widgetArtistInk = -1

/**
 * 3D Refractive Liquid Glass Home Screen Widget.
 * - Uses multi-pass layered refractive glass Canvas rendering (blurred artwork depth,
 *   caustic light pools, chromatic edge dispersion, wet top specular streak, metallic rim bevel).
 * - Preserves adaptive vivid album-art ink colors (fixed the previous Color.WHITE overwrite bug
 *   and alpha = 0 glass tint bug).
 * - Dynamically adapts between Compact / Medium / Expanded layouts on resize.
 * - Uses AureliaWidgetQueueService to match AndroidManifest.xml.
 */
class AureliaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { updateSingle(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle
    ) {
        updateSingle(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val action = intent.action ?: return
        if (action !in COMMANDS) return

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
                    ACTION_TOGGLE -> if (c.isPlaying) c.pause() else {
                        c.prepare()
                        c.play()
                    }
                    ACTION_SHUFFLE -> c.shuffleModeEnabled = !c.shuffleModeEnabled
                    ACTION_REPEAT -> c.repeatMode = (c.repeatMode + 2) % 3
                    ACTION_FAV -> c.sendCustomCommand(
                        SessionCommand("aurelia.FAVORITE", Bundle.EMPTY),
                        Bundle.EMPTY
                    )
                    ACTION_PLAY -> c.sendCustomCommand(
                        SessionCommand("aurelia.PLAY", Bundle.EMPTY),
                        Bundle().apply { putString("track", intent.getStringExtra("track")) }
                    )
                    else -> c.sendCustomCommand(
                        SessionCommand("aurelia.TAB", Bundle.EMPTY),
                        Bundle().apply { putString("tab", action) }
                    )
                }
            }
            Handler(Looper.getMainLooper()).postDelayed({
                runCatching { MediaController.releaseFuture(future) }
                runCatching { pending.finish() }
            }, 1500L)
        }, app.mainExecutor)
    }

    companion object {
        const val ACTION_FAV = "com.aurelia.player.ACTION_WIDGET_FAV"
        const val ACTION_SHUFFLE = "com.aurelia.player.ACTION_WIDGET_SHUFFLE"
        const val ACTION_REPEAT = "com.aurelia.player.ACTION_WIDGET_REPEAT"
        const val ACTION_PREV = "com.aurelia.player.ACTION_WIDGET_PREV"
        const val ACTION_TOGGLE = "com.aurelia.player.ACTION_WIDGET_TOGGLE"
        const val ACTION_NEXT = "com.aurelia.player.ACTION_WIDGET_NEXT"
        const val ACTION_PLAY = "com.aurelia.player.PLAY_ITEM"

        const val TAB_QUEUE = "com.aurelia.player.TAB_QUEUE"
        const val TAB_FAV = "com.aurelia.player.TAB_FAV"
        const val TAB_RECENT = "com.aurelia.player.TAB_RECENT"

        private val COMMANDS = setOf(
            ACTION_PREV, ACTION_TOGGLE, ACTION_NEXT, ACTION_FAV,
            ACTION_SHUFFLE, ACTION_REPEAT, TAB_QUEUE, TAB_FAV, TAB_RECENT, ACTION_PLAY
        )

        private fun open(context: Context, where: String, code: Int) = PendingIntent.getActivity(
            context,
            code,
            Intent(context, MainActivity::class.java)
                .putExtra("open", where)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        fun refreshList(context: Context) {
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, AureliaWidgetProvider::class.java))
            if (ids.isEmpty()) return
            @Suppress("DEPRECATION")
            mgr.notifyAppWidgetViewDataChanged(ids, R.id.widget_list)
        }

        private var colorFor: String? = null
        private var color = 0xFF281D52.toInt()

        private fun extractVividHue(art: Bitmap): FloatArray {
            val small = Bitmap.createScaledBitmap(art, 12, 12, true)
            var best = floatArrayOf(255f, 0.65f, 0.9f)
            var bestScore = 0f
            val hsv = FloatArray(3)
            for (x in 0 until 12) for (y in 0 until 12) {
                Color.colorToHSV(small.getPixel(x, y), hsv)
                val score = hsv[1] * hsv[2]
                if (score > bestScore) {
                    bestScore = score
                    best = hsv.copyOf()
                }
            }
            return best
        }

        private fun artColor(context: Context): Int {
            val uri = WidgetState.trackUri ?: return color
            if (uri == colorFor) return color
            colorFor = uri
            val art = loadArt(context, uri) ?: runCatching {
                BitmapFactory.decodeFile(ArtStore.trackArt(context, uri).path)
            }.getOrNull()
            color = art?.let {
                val hsv = extractVividHue(it)
                Color.HSVToColor(255, floatArrayOf(hsv[0], hsv[1].coerceAtMost(0.85f), 0.65f))
            } ?: 0xFF281D52.toInt()
            return color
        }

        /**
         * True layered 3D refractive Liquid Glass background:
         * 1) Blurred album-art depth (or deep obsidian-violet fallback gradient)
         * 2) Dark refractive scrim so lyrics & track titles stay crisp
         * 3) Bottom caustic light pool & angled internal sheen
         * 4) Top wet specular refraction streak
         * 5) Chromatic dual-layer metallic rim bevel (white/cyan/violet)
         */
        private fun liquidGlassBackdrop(art: Bitmap?, accent: Int, width: Int = 360, height: Int = 360): Bitmap {
            val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val clamp = Shader.TileMode.CLAMP
            val radius = 52f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            // Base depth layer
            if (art != null) {
                val tiny = Bitmap.createScaledBitmap(art, 20, 20, true)
                val soft = Bitmap.createScaledBitmap(tiny, width, height, true)
                paint.shader = BitmapShader(soft, clamp, clamp)
                canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, radius, radius, paint)
                paint.shader = null
                // Frosted tint scrim
                val tintDark = Color.argb(
                    178,
                    (Color.red(accent) * 0.24f).toInt(),
                    (Color.green(accent) * 0.24f).toInt(),
                    (Color.blue(accent) * 0.30f).toInt()
                )
                paint.color = tintDark
                canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, radius, radius, paint)
            } else {
                fun dim(f: Float) = Color.argb(
                    236,
                    (Color.red(accent) * f).toInt(),
                    (Color.green(accent) * f).toInt(),
                    (Color.blue(accent) * f).toInt()
                )
                paint.shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(dim(0.68f), dim(0.36f), dim(0.18f)),
                    null, clamp
                )
                canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, radius, radius, paint)
            }

            // Internal caustic lens bloom (bottom-left + top-right)
            paint.shader = RadialGradient(
                width * 0.28f, height * 0.92f, width * 0.65f,
                intArrayOf(Color.argb(66, Color.red(accent), Color.green(accent), 255), Color.TRANSPARENT),
                null, clamp
            )
            canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, radius, radius, paint)

            paint.shader = RadialGradient(
                width * 0.85f, height * 0.12f, width * 0.55f,
                intArrayOf(0x3DFFFFFF, Color.TRANSPARENT),
                null, clamp
            )
            canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, radius, radius, paint)

            // Diagonal refractive sheen band
            paint.shader = LinearGradient(
                0f, 0f, width * 0.9f, height * 0.55f,
                intArrayOf(0x00FFFFFF, 0x22FFFFFF, 0x00FFFFFF),
                floatArrayOf(0.1f, 0.42f, 0.72f),
                clamp
            )
            canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, radius, radius, paint)

            // Top wet specular highlight streak
            paint.shader = LinearGradient(
                28f, 0f, width - 28f, 0f,
                intArrayOf(0x00FFFFFF, 0xCCFFFFFF.toInt(), 0x66B8EAFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.35f, 0.68f, 1f),
                clamp
            )
            canvas.drawRoundRect(28f, 10f, width - 28f, 16f, 3f, 3f, paint)

            // Inner chromatic refraction rim (thick soft glow)
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 10f
            paint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0x66FFFFFF, 0x227D5FFF, 0x00FFFFFF, 0x7732D4FF),
                null, clamp
            )
            canvas.drawRoundRect(9f, 9f, width - 9f, height - 9f, radius - 4f, radius - 4f, paint)

            // Crisp metallic outer edge highlight
            paint.strokeWidth = 2.5f
            paint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0xF5FFFFFF.toInt(), 0x88A890FF.toInt(), 0x5548C9FF, 0xE6FFFFFF.toInt()),
                null, clamp
            )
            canvas.drawRoundRect(4f, 4f, width - 4f, height - 4f, radius, radius, paint)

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
            if (uriStr == WidgetState.lastArtUri && WidgetState.cachedArt != null) {
                return WidgetState.cachedArt
            }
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
            val intent = Intent(context, AureliaWidgetProvider::class.java).apply {
                this.action = action
            }
            return PendingIntent.getBroadcast(
                context,
                reqCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        /** Square crop with soft rounded glass corners and thin luminous rim. */
        private fun roundedArt(source: Bitmap): Bitmap {
            val side = minOf(source.width, source.height)
            val square = Bitmap.createBitmap(
                source,
                (source.width - side) / 2,
                (source.height - side) / 2,
                side,
                side
            )
            val out = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val r = side * 0.22f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            paint.shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            canvas.drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), r, r, paint)

            // Crisp metallic inner rim on cover art
            paint.shader = LinearGradient(
                0f, 0f, side.toFloat(), side.toFloat(),
                intArrayOf(0xCCFFFFFF.toInt(), 0x33B09CFF, 0x9970E1FF.toInt()),
                null, Shader.TileMode.CLAMP
            )
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 3f
            canvas.drawRoundRect(1.5f, 1.5f, side - 1.5f, side - 1.5f, r, r, paint)
            return out
        }

        /**
         * Adaptive album-art tinting for both text inks and layered glass panels.
         * Fixed the previous alpha = 0 bug (now uses real translucent glass alpha).
         */
        private fun applyAdaptiveGlassTint(views: RemoteViews, bestHsv: FloatArray) {
            fun shade(s: Float, v: Float, alpha: Int = 255) =
                Color.HSVToColor(alpha, floatArrayOf(bestHsv[0], minOf(bestHsv[1], s), v))

            val titleInk = shade(0.14f, 1f)
            val artistInk = shade(0.45f, 0.98f)
            val lyricInk = shade(0.10f, 1f)
            val tabInk = shade(0.28f, 0.98f)
            widgetArtistInk = artistInk

            views.setTextColor(R.id.widget_title, titleInk)
            views.setTextColor(R.id.widget_artist, artistInk)
            views.setTextColor(R.id.widget_lyric, lyricInk)
            views.setTextColor(R.id.widget_badge, shade(0.42f, 0.96f))
            listOf(R.id.widget_tab_queue, R.id.widget_tab_fav, R.id.widget_tab_recent).forEach {
                views.setTextColor(it, tabInk)
            }

            if (Build.VERSION.SDK_INT >= 31) {
                val cardGlass = ColorStateList.valueOf(shade(0.65f, 0.28f, 168))
                val accentGlass = ColorStateList.valueOf(shade(0.72f, 0.34f, 185))
                listOf(R.id.widget_header, R.id.widget_controls, R.id.widget_tabs, R.id.widget_list)
                    .forEach { views.setColorStateList(it, "setBackgroundTintList", cardGlass) }
                views.setColorStateList(R.id.widget_lyric, "setBackgroundTintList", accentGlass)
            }
        }

        private fun updateSingle(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val views = RemoteViews(context.packageName, R.layout.widget_aurelia)
            val opts = manager.getAppWidgetOptions(widgetId)
            val minHeightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 180)
            val isCompact = minHeightDp < 140
            val isExpanded = minHeightDp >= 220

            // Responsive expand/collapse sections so every size stays readable and usable
            views.setViewVisibility(R.id.widget_lyric, if (isCompact) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_tools, if (isCompact) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_tabs, if (isExpanded) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_list, if (isExpanded) View.VISIBLE else View.GONE)

            views.setTextViewText(R.id.widget_title, WidgetState.title)
            val artistText = WidgetState.device?.let { "${WidgetState.artist} • $it" } ?: WidgetState.artist
            views.setTextViewText(R.id.widget_artist, artistText)

            val lyricDisplay = if (isExpanded && WidgetState.lyricBlock.isNotBlank()) {
                WidgetState.lyricBlock + (WidgetState.upNext?.let { "\nUp next: $it" } ?: "")
            } else {
                WidgetState.lyricLine.ifBlank { "♪ Synced lyrics will appear here" }
            }
            views.setTextViewText(R.id.widget_lyric, lyricDisplay)

            views.setImageViewResource(
                R.id.widget_play_pause,
                if (WidgetState.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )

            val art = loadArt(context, WidgetState.trackUri) ?: WidgetState.trackUri?.let {
                runCatching {
                    BitmapFactory.decodeFile(ArtStore.trackArt(context, it).path)
                        ?.let { b -> Bitmap.createScaledBitmap(b, 180, 180, true) }
                }.getOrNull()
            }

            if (art != null) {
                views.setImageViewBitmap(R.id.widget_art, roundedArt(art))
            }

            if (Build.VERSION.SDK_INT >= 31) {
                val side = when {
                    isExpanded -> 64f
                    isCompact -> 46f
                    else -> 54f
                }
                views.setViewLayoutWidth(R.id.widget_art, side, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_art, side, TypedValue.COMPLEX_UNIT_DIP)
            }

            // Cached 3D refractive Liquid Glass backdrop per track URI
            val accent = artColor(context)
            val bgKey = "${WidgetState.trackUri}_$accent"
            val bg = if (bgKey == WidgetState.lastBgKey && WidgetState.cachedBg != null) {
                WidgetState.cachedBg!!
            } else {
                liquidGlassBackdrop(art, accent).also {
                    WidgetState.lastBgKey = bgKey
                    WidgetState.cachedBg = it
                }
            }
            views.setImageViewBitmap(R.id.widget_bg, bg)

            // Apply adaptive vivid colors AFTER setting backdrop (no longer overwritten by Color.WHITE!)
            val hsv = if (art != null) extractVividHue(art) else floatArrayOf(255f, 0.65f, 0.9f)
            applyAdaptiveGlassTint(views, hsv)

            val accentActive = Color.HSVToColor(255, floatArrayOf(hsv[0], minOf(hsv[1], 0.55f), 1f))
            val accentDim = 0x8CFFFFFF.toInt()
            views.setTextViewText(R.id.widget_fav, if (WidgetState.favorite) "♥" else "♡")
            views.setTextColor(R.id.widget_fav, if (WidgetState.favorite) 0xFFFF72C6.toInt() else accentDim)
            views.setTextColor(R.id.widget_shuffle, if (WidgetState.shuffle) accentActive else accentDim)
            views.setTextColor(R.id.widget_repeat, if (WidgetState.repeat == 0) accentDim else accentActive)
            views.setTextViewText(R.id.widget_repeat, if (WidgetState.repeat == 1) "↻1" else "↻")

            // Transport & favorite actions
            views.setOnClickPendingIntent(R.id.widget_root, open(context, "player", 0))
            views.setOnClickPendingIntent(R.id.widget_art, open(context, "player", 11))
            views.setOnClickPendingIntent(R.id.widget_lyric, open(context, "lyrics", 12))
            views.setOnClickPendingIntent(R.id.widget_prev, pendingBroadcast(context, ACTION_PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_play_pause, pendingBroadcast(context, ACTION_TOGGLE, 2))
            views.setOnClickPendingIntent(R.id.widget_next, pendingBroadcast(context, ACTION_NEXT, 3))
            views.setOnClickPendingIntent(R.id.widget_fav, pendingBroadcast(context, ACTION_FAV, 4))
            views.setOnClickPendingIntent(R.id.widget_shuffle, pendingBroadcast(context, ACTION_SHUFFLE, 5))
            views.setOnClickPendingIntent(R.id.widget_repeat, pendingBroadcast(context, ACTION_REPEAT, 6))

            // Audio tools & quick actions (deep-linked into the app's Liquid Glass screens)
            views.setOnClickPendingIntent(R.id.widget_tool_eq, open(context, "eq", 14))
            views.setOnClickPendingIntent(R.id.widget_tool_fx, open(context, "fx", 15))
            views.setOnClickPendingIntent(R.id.widget_tool_playlist, open(context, "playlist", 16))
            views.setOnClickPendingIntent(R.id.widget_tool_lyrics, open(context, "lyrics", 17))

            // Tabs & Queue/Favorites/Recent RemoteViews list
            views.setOnClickPendingIntent(R.id.widget_tab_queue, pendingBroadcast(context, TAB_QUEUE, 7))
            views.setOnClickPendingIntent(R.id.widget_tab_fav, pendingBroadcast(context, TAB_FAV, 8))
            views.setOnClickPendingIntent(R.id.widget_tab_recent, pendingBroadcast(context, TAB_RECENT, 9))

            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_list, Intent(context, AureliaWidgetQueueService::class.java))
            views.setPendingIntentTemplate(
                R.id.widget_list,
                PendingIntent.getBroadcast(
                    context,
                    13,
                    Intent(context, AureliaWidgetProvider::class.java).setAction(ACTION_PLAY),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                )
            )

            val activeTabBg = Color.HSVToColor(95, floatArrayOf(hsv[0], minOf(hsv[1], 0.55f), 0.9f))
            listOf(
                R.id.widget_tab_queue to TAB_QUEUE,
                R.id.widget_tab_fav to TAB_FAV,
                R.id.widget_tab_recent to TAB_RECENT
            ).forEach { (view, tab) ->
                val isSelected = (WidgetState.tab ?: TAB_QUEUE) == tab
                views.setInt(view, "setBackgroundColor", if (isSelected) activeTabBg else Color.TRANSPARENT)
            }

            manager.updateAppWidget(widgetId, views)
        }
    }
}
