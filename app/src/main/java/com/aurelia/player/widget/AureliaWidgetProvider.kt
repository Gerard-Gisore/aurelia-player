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
import java.io.File
import java.io.FileOutputStream

object WidgetState {
    @Volatile var loaded: Boolean = false
    var trackId: Long = 0L
    var title: String = "Aurelia Music"
    var artist: String = "Tap to play"
    var lyricLine: String = "♪ Synced lyrics will appear here"
    var isPlaying: Boolean = false
    var favorite: Boolean = false
    var shuffle: Boolean = false
    var repeat: Int = 0
    var device: String? = null
    var lyricBlock: String = ""
    var translatedLine: String = ""
    var upNext: String? = null
    var trackUri: String? = null
    var lastArtUri: String? = null
    var cachedArt: Bitmap? = null
    var lastBgKey: String? = null
    var cachedBg: Bitmap? = null
    var offsetMs: Long = 0
    var tab: String? = null
    var tabText: String = ""

    private const val PREFS = "aurelia_widget_state"

    fun save(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("title", title)
                .putString("artist", artist)
                .putString("lyricLine", lyricLine)
                .putString("lyricBlock", lyricBlock)
                .putString("translatedLine", translatedLine)
                .putString("upNext", upNext)
                .putString("trackUri", trackUri)
                .putBoolean("favorite", favorite)
                .putBoolean("shuffle", shuffle)
                .putInt("repeat", repeat)
                .putString("tab", tab)
                .apply()
        }
    }

    fun ensureLoaded(context: Context) {
        if (loaded && !trackUri.isNullOrBlank()) return
        loaded = true
        runCatching {
            val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            p.getString("title", null)?.takeIf { it.isNotBlank() }?.let { title = it }
            p.getString("artist", null)?.takeIf { it.isNotBlank() }?.let { artist = it }
            p.getString("lyricLine", null)?.let { lyricLine = it }
            p.getString("lyricBlock", null)?.let { lyricBlock = it }
            p.getString("translatedLine", null)?.let { translatedLine = it }
            upNext = p.getString("upNext", upNext)
            if (trackUri.isNullOrBlank()) trackUri = p.getString("trackUri", null)
            favorite = p.getBoolean("favorite", favorite)
            shuffle = p.getBoolean("shuffle", shuffle)
            repeat = p.getInt("repeat", repeat)
            tab = p.getString("tab", tab)
        }
    }
}

@Volatile
internal var widgetArtistInk = -1

/**
 * 3D Refractive Liquid Glass Home Screen Widget (v3.48.0).
 * - Persists metadata + rounded cover art + blurred backdrop on disk so artworks NEVER disappear
 *   after the OS reclaims the app process during inactivity.
 * - Optimistically updates widget UI immediately on Play/Pause, Favorite, Shuffle, Repeat taps
 *   before MediaController finishes connecting, eliminating sluggish button lag.
 * - Uses smooth multi-pass box blur matched to the widget's real aspect ratio.
 */
class AureliaWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        WidgetState.ensureLoaded(context)
        ids.forEach { updateSingle(context, manager, it) }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        id: Int,
        options: Bundle
    ) {
        WidgetState.ensureLoaded(context)
        updateSingle(context, manager, id)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val rawAction = intent.action ?: return
        var action = rawAction
        if (rawAction == ACTION_ART_TAP) {
            val prefs = context.getSharedPreferences("aurelia_widget_state", Context.MODE_PRIVATE)
            val now = System.currentTimeMillis()
            val last = prefs.getLong("last_art_tap_ms", 0L)
            if (now - last in 1L..420L) {
                prefs.edit().putLong("last_art_tap_ms", 0L).apply()
                action = ACTION_FAV
            } else {
                prefs.edit().putLong("last_art_tap_ms", now).apply()
                val pendingOpen = goAsync()
                Handler(Looper.getMainLooper()).postDelayed({
                    try {
                        if (prefs.getLong("last_art_tap_ms", 0L) == now) {
                            prefs.edit().putLong("last_art_tap_ms", 0L).apply()
                            runCatching {
                                context.startActivity(
                                    Intent(context, com.aurelia.player.MainActivity::class.java)
                                        .putExtra("open", "player")
                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                )
                            }
                        }
                    } finally {
                        pendingOpen.finish()
                    }
                }, 430L)
                return
            }
        }
        if (action !in COMMANDS) return

        val app = context.applicationContext
        WidgetState.ensureLoaded(app)

        // Optimistic instant UI feedback so buttons feel immediate even after idle sleep
        when (action) {
            ACTION_TOGGLE -> {
                WidgetState.isPlaying = !WidgetState.isPlaying
                WidgetState.save(app)
                runCatching { updateAll(app) }
            }
            ACTION_FAV -> {
                WidgetState.favorite = !WidgetState.favorite
                WidgetState.save(app)
                runCatching { updateAll(app) }
            }
            ACTION_SHUFFLE -> {
                WidgetState.shuffle = !WidgetState.shuffle
                WidgetState.save(app)
                runCatching { updateAll(app) }
            }
            ACTION_REPEAT -> {
                WidgetState.repeat = (WidgetState.repeat + 2) % 3
                WidgetState.save(app)
                runCatching { updateAll(app) }
            }
            TAB_QUEUE, TAB_FAV, TAB_RECENT -> {
                WidgetState.tab = if (action == TAB_QUEUE) null else action
                WidgetState.save(app)
                runCatching { updateAll(app) }
            }
        }

        val pending = goAsync()
        val mainHandler = Handler(Looper.getMainLooper())
        val token = SessionToken(app, ComponentName(app, AureliaPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        future.addListener({
            try {
                val c = future.get()
                when (action) {
                    ACTION_PREV -> c.seekToPrevious()
                    ACTION_NEXT -> c.seekToNext()
                    ACTION_TOGGLE -> {
                        if (c.isPlaying) {
                            c.pause()
                            WidgetState.isPlaying = false
                        } else {
                            c.prepare()
                            c.play()
                            WidgetState.isPlaying = true
                        }
                    }
                    ACTION_SHUFFLE -> {
                        val next = !c.shuffleModeEnabled
                        c.shuffleModeEnabled = next
                        WidgetState.shuffle = next
                    }
                    ACTION_REPEAT -> {
                        val next = (c.repeatMode + 2) % 3
                        c.repeatMode = next
                        WidgetState.repeat = next
                    }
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
                WidgetState.save(app)
            } catch (_: Throwable) {
            } finally {
                mainHandler.postDelayed({
                    runCatching { MediaController.releaseFuture(future) }
                    runCatching { pending.finish() }
                }, 350L)
            }
        }, app.mainExecutor)
    }

    companion object {
        const val ACTION_FAV = "com.aurelia.player.ACTION_WIDGET_FAV"
        const val ACTION_ART_TAP = "com.aurelia.player.ACTION_WIDGET_ART_TAP"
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

        private fun artCacheFile(context: Context) = File(context.cacheDir, "aurelia_widget_art.png")
        private fun bgCacheFile(context: Context) = File(context.cacheDir, "aurelia_widget_bg.png")

        private fun saveBitmapCache(file: File, bmp: Bitmap) {
            runCatching {
                FileOutputStream(file).use { out ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 90, out)
                }
            }
        }

        private fun loadBitmapCache(file: File): Bitmap? =
            runCatching { if (file.exists() && file.length() > 0L) BitmapFactory.decodeFile(file.path) else null }
                .getOrNull()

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
            val small = Bitmap.createScaledBitmap(art, 16, 16, true)
            var best = floatArrayOf(255f, 0.65f, 0.9f)
            var bestScore = 0f
            val hsv = FloatArray(3)
            for (x in 0 until 16) for (y in 0 until 16) {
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

        /** Smooth multi-pass box blur in pure Kotlin (eliminates blocky 20x20 pixelation). */
        private fun smoothBlur(source: Bitmap, radius: Int = 14, passes: Int = 2): Bitmap {
            val w = source.width
            val h = source.height
            val pixels = IntArray(w * h)
            val tmp = IntArray(w * h)
            source.getPixels(pixels, 0, w, 0, 0, w, h)

            val div = radius * 2 + 1
            repeat(passes) {
                for (y in 0 until h) {
                    val row = y * w
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    for (i in -radius..radius) {
                        val c = pixels[row + i.coerceIn(0, w - 1)]
                        rSum += (c ushr 16) and 0xFF
                        gSum += (c ushr 8) and 0xFF
                        bSum += c and 0xFF
                    }
                    for (x in 0 until w) {
                        tmp[row + x] = (0xFF shl 24) or
                            ((rSum / div) shl 16) or
                            ((gSum / div) shl 8) or
                            (bSum / div)
                        val oldC = pixels[row + (x - radius).coerceIn(0, w - 1)]
                        val newC = pixels[row + (x + radius + 1).coerceIn(0, w - 1)]
                        rSum += ((newC ushr 16) and 0xFF) - ((oldC ushr 16) and 0xFF)
                        gSum += ((newC ushr 8) and 0xFF) - ((oldC ushr 8) and 0xFF)
                        bSum += (newC and 0xFF) - (oldC and 0xFF)
                    }
                }
                for (x in 0 until w) {
                    var rSum = 0
                    var gSum = 0
                    var bSum = 0
                    for (i in -radius..radius) {
                        val c = tmp[i.coerceIn(0, h - 1) * w + x]
                        rSum += (c ushr 16) and 0xFF
                        gSum += (c ushr 8) and 0xFF
                        bSum += c and 0xFF
                    }
                    for (y in 0 until h) {
                        pixels[y * w + x] = (0xFF shl 24) or
                            ((rSum / div) shl 16) or
                            ((gSum / div) shl 8) or
                            (bSum / div)
                        val oldC = tmp[(y - radius).coerceIn(0, h - 1) * w + x]
                        val newC = tmp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
                        rSum += ((newC ushr 16) and 0xFF) - ((oldC ushr 16) and 0xFF)
                        gSum += ((newC ushr 8) and 0xFF) - ((oldC ushr 8) and 0xFF)
                        bSum += (newC and 0xFF) - (oldC and 0xFF)
                    }
                }
            }
            return Bitmap.createBitmap(pixels, w, h, Bitmap.Config.ARGB_8888)
        }

        private fun centerCrop(source: Bitmap, targetW: Int, targetH: Int): Bitmap {
            val scale = maxOf(targetW.toFloat() / source.width, targetH.toFloat() / source.height)
            val scaledW = maxOf(1, (source.width * scale).toInt())
            val scaledH = maxOf(1, (source.height * scale).toInt())
            val scaled = Bitmap.createScaledBitmap(source, scaledW, scaledH, true)
            val x = ((scaledW - targetW) / 2).coerceAtLeast(0)
            val y = ((scaledH - targetH) / 2).coerceAtLeast(0)
            return Bitmap.createBitmap(scaled, x, y, minOf(targetW, scaledW - x), minOf(targetH, scaledH - y))
        }

        private fun liquidGlassBackdrop(art: Bitmap?, accent: Int, width: Int, height: Int): Bitmap {
            val out = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val clamp = Shader.TileMode.CLAMP
            val radius = 36f
            val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

            if (art != null) {
                val cropped = centerCrop(art, 128, (128f * height / width).toInt().coerceIn(64, 220))
                val blurred = smoothBlur(cropped, radius = 14, passes = 2)
                val full = Bitmap.createScaledBitmap(blurred, width, height, true)
                paint.shader = BitmapShader(full, clamp, clamp)
                canvas.drawRoundRect(3f, 3f, width - 3f, height - 3f, radius, radius, paint)
                paint.shader = null

                val scrim = Color.argb(
                    126,
                    (Color.red(accent) * 0.22f).toInt(),
                    (Color.green(accent) * 0.22f).toInt(),
                    (Color.blue(accent) * 0.30f).toInt()
                )
                paint.color = scrim
                canvas.drawRoundRect(3f, 3f, width - 3f, height - 3f, radius, radius, paint)
            } else {
                fun dim(f: Float) = Color.argb(
                    178,
                    (Color.red(accent) * f).toInt(),
                    (Color.green(accent) * f).toInt(),
                    (Color.blue(accent) * f).toInt()
                )
                paint.shader = LinearGradient(
                    0f, 0f, width.toFloat(), height.toFloat(),
                    intArrayOf(dim(0.66f), dim(0.34f), dim(0.16f)),
                    null, clamp
                )
                canvas.drawRoundRect(3f, 3f, width - 3f, height - 3f, radius, radius, paint)
            }

            paint.shader = RadialGradient(
                width * 0.25f, height * 0.92f, maxOf(width, height) * 0.55f,
                intArrayOf(Color.argb(62, Color.red(accent), Color.green(accent), 255), Color.TRANSPARENT),
                null, clamp
            )
            canvas.drawRoundRect(3f, 3f, width - 3f, height - 3f, radius, radius, paint)

            paint.shader = RadialGradient(
                width * 0.85f, height * 0.10f, width * 0.60f,
                intArrayOf(0x36FFFFFF, Color.TRANSPARENT),
                null, clamp
            )
            canvas.drawRoundRect(3f, 3f, width - 3f, height - 3f, radius, radius, paint)

            paint.shader = LinearGradient(
                0f, 0f, width * 0.9f, height * 0.52f,
                intArrayOf(0x00FFFFFF, 0x1DFFFFFF, 0x00FFFFFF),
                floatArrayOf(0.12f, 0.44f, 0.76f),
                clamp
            )
            canvas.drawRoundRect(3f, 3f, width - 3f, height - 3f, radius, radius, paint)

            paint.shader = LinearGradient(
                36f, 0f, width - 36f, 0f,
                intArrayOf(0x00FFFFFF, 0xC8FFFFFF.toInt(), 0x60B8EAFF, 0x00FFFFFF),
                floatArrayOf(0f, 0.36f, 0.68f, 1f),
                clamp
            )
            canvas.drawRoundRect(36f, 9f, width - 36f, 14f, 2.5f, 2.5f, paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 8f
            paint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0x55FFFFFF, 0x207D5FFF, 0x00FFFFFF, 0x6632D4FF),
                null, clamp
            )
            canvas.drawRoundRect(7f, 7f, width - 7f, height - 7f, radius - 3f, radius - 3f, paint)

            paint.strokeWidth = 2.4f
            paint.shader = LinearGradient(
                0f, 0f, width.toFloat(), height.toFloat(),
                intArrayOf(0xF0FFFFFF.toInt(), 0x80A890FF.toInt(), 0x5548C9FF, 0xDDFFFFFF.toInt()),
                null, clamp
            )
            canvas.drawRoundRect(3f, 3f, width - 3f, height - 3f, radius, radius, paint)

            return out
        }

        fun updateAll(context: Context) {
            WidgetState.ensureLoaded(context)
            WidgetState.save(context)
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
                val scaled = Bitmap.createScaledBitmap(raw, 200, 200, true)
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
                val cardGlass = ColorStateList.valueOf(shade(0.65f, 0.24f, 114))
                val accentGlass = ColorStateList.valueOf(shade(0.72f, 0.30f, 132))
                listOf(R.id.widget_header, R.id.widget_controls, R.id.widget_tabs, R.id.widget_list)
                    .forEach { views.setColorStateList(it, "setBackgroundTintList", cardGlass) }
                views.setColorStateList(R.id.widget_lyric, "setBackgroundTintList", accentGlass)
            }
        }

        private fun updateSingle(context: Context, manager: AppWidgetManager, widgetId: Int) {
            WidgetState.ensureLoaded(context)
            val views = RemoteViews(context.packageName, R.layout.widget_aurelia)
            val opts = manager.getAppWidgetOptions(widgetId)
            val minWidthDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 280).coerceAtLeast(180)
            val minHeightDp = opts.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 240).coerceAtLeast(110)
            val isCompact = minHeightDp < 140
            val isExpanded = minHeightDp >= 220

            val aspect = minHeightDp.toFloat() / minWidthDp.toFloat()
            val bgW = 360
            val bgH = (bgW * aspect).toInt().coerceIn(220, 560)

            views.setViewVisibility(R.id.widget_lyric, if (isCompact) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_tools, if (isCompact) View.GONE else View.VISIBLE)
            views.setViewVisibility(R.id.widget_tabs, if (isExpanded) View.VISIBLE else View.GONE)
            views.setViewVisibility(R.id.widget_list, if (isExpanded) View.VISIBLE else View.GONE)

            val titleStars = runCatching { com.aurelia.player.ui.SongRatings.get(context, WidgetState.trackId) }.getOrDefault(0)
            val titleDisplay: CharSequence = if (titleStars > 0) {
                android.text.SpannableStringBuilder(WidgetState.title).apply {
                    val start = length
                    append("  ★ $titleStars")
                    setSpan(
                        android.text.style.ForegroundColorSpan(0xFFFBBF24.toInt()),
                        start,
                        length,
                        android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
                    )
                }
            } else {
                WidgetState.title
            }
            views.setTextViewText(R.id.widget_title, titleDisplay)
            val artistText = WidgetState.device?.let { "${WidgetState.artist} • $it" } ?: WidgetState.artist
            views.setTextViewText(R.id.widget_artist, artistText)
            runCatching { com.aurelia.player.media.Countries.load(context) }
            val flagCode = com.aurelia.player.media.Countries.code(WidgetState.artist)
            if (flagCode.length == 2) {
                views.setTextViewText(R.id.widget_flag, com.aurelia.player.media.Countries.flag(flagCode))
                views.setViewVisibility(R.id.widget_flag, android.view.View.VISIBLE)
                views.setOnClickPendingIntent(R.id.widget_flag, open(context, "country:$flagCode", 20))
            } else {
                views.setViewVisibility(R.id.widget_flag, android.view.View.GONE)
            }
            runCatching { com.aurelia.player.ui.SongRatings.ensureLoaded(context) }
            val starVal = runCatching { if (WidgetState.trackId > 0L) com.aurelia.player.ui.SongRatings.get(context, WidgetState.trackId) else 0 }.getOrDefault(0)
            if (starVal > 0) {
                views.setTextViewText(R.id.widget_stars, "★".repeat(starVal.coerceIn(1, 5)))
                views.setViewVisibility(R.id.widget_stars, android.view.View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_stars, android.view.View.GONE)
            }

            val lyricDisplay = if (isExpanded && WidgetState.lyricBlock.isNotBlank()) {
                WidgetState.lyricBlock
            } else {
                WidgetState.lyricLine.ifBlank { "♪ Synced lyrics will appear here" }
            }
            views.setTextViewText(R.id.widget_lyric, lyricDisplay)

            val trLine = WidgetState.translatedLine.trim()
            if (trLine.isNotEmpty() && !isCompact) {
                views.setTextViewText(R.id.widget_lyric_tr, trLine)
                views.setViewVisibility(R.id.widget_lyric_tr, android.view.View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_lyric_tr, android.view.View.GONE)
            }

            val nextUp = WidgetState.upNext?.trim().orEmpty()
            if (isExpanded && nextUp.isNotEmpty()) {
                views.setTextViewText(R.id.widget_up_next, "⏭ NEXT: $nextUp")
                views.setViewVisibility(R.id.widget_up_next, android.view.View.VISIBLE)
            } else {
                views.setViewVisibility(R.id.widget_up_next, android.view.View.GONE)
            }

            views.setImageViewResource(
                R.id.widget_play_pause,
                if (WidgetState.isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play
            )

            // Resolve cover art from memory, embedded/ArtStore, OR disk cache fallback
            val art = loadArt(context, WidgetState.trackUri)
                ?: WidgetState.trackUri?.let {
                    runCatching {
                        BitmapFactory.decodeFile(ArtStore.trackArt(context, it).path)
                            ?.let { b -> Bitmap.createScaledBitmap(b, 200, 200, true) }
                    }.getOrNull()
                }
                ?: loadBitmapCache(artCacheFile(context))

            if (art != null) {
                val rounded = roundedArt(art)
                views.setImageViewBitmap(R.id.widget_art, rounded)
                if (WidgetState.cachedArt == null || WidgetState.lastArtUri != WidgetState.trackUri) {
                    saveBitmapCache(artCacheFile(context), art)
                }
            }

            if (Build.VERSION.SDK_INT >= 31) {
                val side = when {
                    isExpanded -> 60f
                    isCompact -> 46f
                    else -> 52f
                }
                views.setViewLayoutWidth(R.id.widget_art, side, TypedValue.COMPLEX_UNIT_DIP)
                views.setViewLayoutHeight(R.id.widget_art, side, TypedValue.COMPLEX_UNIT_DIP)
            }

            val accent = artColor(context)
            val bgKey = "${WidgetState.trackUri}_${accent}_${bgW}x${bgH}"
            val bg = if (bgKey == WidgetState.lastBgKey && WidgetState.cachedBg != null) {
                WidgetState.cachedBg!!
            } else {
                val generated = liquidGlassBackdrop(art, accent, bgW, bgH)
                WidgetState.lastBgKey = bgKey
                WidgetState.cachedBg = generated
                saveBitmapCache(bgCacheFile(context), generated)
                generated
            }
            views.setImageViewBitmap(R.id.widget_bg, bg)

            val hsv = if (art != null) extractVividHue(art) else floatArrayOf(255f, 0.65f, 0.9f)
            applyAdaptiveGlassTint(views, hsv)

            val accentActive = Color.HSVToColor(255, floatArrayOf(hsv[0], minOf(hsv[1], 0.55f), 1f))
            val titleColor = Color.HSVToColor(255, floatArrayOf(hsv[0], minOf(hsv[1] * 0.20f, 0.14f), 1f))
            val artistColor = Color.HSVToColor(235, floatArrayOf(hsv[0], minOf(hsv[1] * 0.45f, 0.34f), 0.94f))
            val trColor = Color.HSVToColor(228, floatArrayOf(hsv[0], minOf(hsv[1] * 0.55f, 0.42f), 0.97f))
            val upNextHue = (hsv[0] + 42f) % 360f
            val upNextColor = Color.HSVToColor(255, floatArrayOf(upNextHue, 0.60f, 1f))
            views.setTextColor(R.id.widget_badge, accentActive)
            views.setTextColor(R.id.widget_title, titleColor)
            views.setTextColor(R.id.widget_artist, artistColor)
            views.setTextColor(R.id.widget_lyric, 0xF7FFFFFF.toInt())
            views.setTextColor(R.id.widget_lyric_tr, trColor)
            views.setTextColor(R.id.widget_up_next, upNextColor)
            views.setOnClickPendingIntent(R.id.widget_up_next, open(context, "next_story", 21))
            val accentDim = 0x8CFFFFFF.toInt()
            views.setTextViewText(R.id.widget_fav, if (WidgetState.favorite) "♥" else "♡")
            views.setTextColor(R.id.widget_fav, if (WidgetState.favorite) 0xFFFF72C6.toInt() else accentDim)
            views.setTextColor(R.id.widget_shuffle, if (WidgetState.shuffle) accentActive else accentDim)
            views.setTextColor(R.id.widget_repeat, if (WidgetState.repeat == 0) accentDim else accentActive)
            views.setTextViewText(R.id.widget_repeat, if (WidgetState.repeat == 1) "↻1" else "↻")

            views.setOnClickPendingIntent(R.id.widget_root, open(context, "player", 0))
            views.setOnClickPendingIntent(R.id.widget_art, pendingBroadcast(context, ACTION_ART_TAP, 11))
            views.setOnClickPendingIntent(R.id.widget_lyric, open(context, "lyrics", 12))
            views.setOnClickPendingIntent(R.id.widget_lyric_tr, open(context, "lyrics", 13))
            views.setOnClickPendingIntent(R.id.widget_title, open(context, "album", 18))
            views.setOnClickPendingIntent(R.id.widget_artist, open(context, "artist", 19))
            views.setOnClickPendingIntent(R.id.widget_prev, pendingBroadcast(context, ACTION_PREV, 1))
            views.setOnClickPendingIntent(R.id.widget_play_pause, pendingBroadcast(context, ACTION_TOGGLE, 2))
            views.setOnClickPendingIntent(R.id.widget_next, pendingBroadcast(context, ACTION_NEXT, 3))
            views.setOnClickPendingIntent(R.id.widget_fav, pendingBroadcast(context, ACTION_FAV, 4))
            views.setOnClickPendingIntent(R.id.widget_shuffle, pendingBroadcast(context, ACTION_SHUFFLE, 5))
            views.setOnClickPendingIntent(R.id.widget_repeat, pendingBroadcast(context, ACTION_REPEAT, 6))

            views.setOnClickPendingIntent(R.id.widget_tool_eq, open(context, "eq", 14))
            views.setOnClickPendingIntent(R.id.widget_tool_fx, open(context, "fx", 15))
            views.setOnClickPendingIntent(R.id.widget_tool_playlist, open(context, "playlist", 16))
            views.setOnClickPendingIntent(R.id.widget_tool_lyrics, open(context, "lyrics", 17))

            views.setOnClickPendingIntent(R.id.widget_tab_queue, pendingBroadcast(context, TAB_QUEUE, 7))
            views.setOnClickPendingIntent(R.id.widget_tab_fav, pendingBroadcast(context, TAB_FAV, 8))
            views.setOnClickPendingIntent(R.id.widget_tab_recent, pendingBroadcast(context, TAB_RECENT, 9))

            @Suppress("DEPRECATION")
            views.setRemoteAdapter(R.id.widget_list, Intent(context, AureliaWidgetListService::class.java))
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
