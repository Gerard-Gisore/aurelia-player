package com.aurelia.player.overlay

import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.aurelia.player.widget.WidgetState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class AureliaEmoOverlayService : Service() {
    private var windowManager: WindowManager? = null
    private var floatingView: EmoFloatingView? = null
    private var params: WindowManager.LayoutParams? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return
        }
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val prefs = getSharedPreferences("aurelia_emo_v1", Context.MODE_PRIVATE)
        val scale = prefs.getFloat("size_scale", 1.0f).coerceIn(0.7f, 1.35f)
        val sizePx = (resources.displayMetrics.density * 88f * scale).toInt()

        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val lp = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            type,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = prefs.getInt("sys_x", 24)
            y = prefs.getInt("sys_y", 420)
        }
        params = lp

        val view = EmoFloatingView(this)
        view.setOnTouchListener(object : View.OnTouchListener {
            private var startX = 0
            private var startY = 0
            private var touchX = 0f
            private var touchY = 0f
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> {
                        startX = lp.x
                        startY = lp.y
                        touchX = e.rawX
                        touchY = e.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        lp.x = startX + (e.rawX - touchX).toInt()
                        lp.y = startY + (e.rawY - touchY).toInt()
                        runCatching { windowManager?.updateViewLayout(view, lp) }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        prefs.edit().putInt("sys_x", lp.x).putInt("sys_y", lp.y).apply()
                        return true
                    }
                }
                return false
            }
        })
        floatingView = view
        runCatching { windowManager?.addView(view, lp) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!shouldShow(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        return START_STICKY
    }

    override fun onDestroy() {
        floatingView?.let { v ->
            v.stop()
            runCatching { windowManager?.removeView(v) }
        }
        floatingView = null
        super.onDestroy()
    }

    companion object {
        private fun shouldShow(context: Context): Boolean {
            val prefs = context.getSharedPreferences("aurelia_emo_v1", Context.MODE_PRIVATE)
            val enabled = prefs.getBoolean("enabled", true)
            val overApps = prefs.getBoolean("show_other_apps", false)
            return enabled && overApps && Settings.canDrawOverlays(context) && WidgetState.isPlaying
        }

        fun sync(context: Context) {
            val intent = Intent(context, AureliaEmoOverlayService::class.java)
            if (shouldShow(context)) {
                runCatching { context.startService(intent) }
            } else {
                runCatching { context.stopService(intent) }
            }
        }
    }
}

private class EmoFloatingView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val handler = Handler(Looper.getMainLooper())
    private var tick = 0f
    private var running = true

    private val frame = object : Runnable {
        override fun run() {
            if (!running) return
            if (!WidgetState.isPlaying) {
                AureliaEmoOverlayService.sync(context)
                return
            }
            tick += 0.08f
            invalidate()
            handler.postDelayed(this, 33L)
        }
    }

    init {
        handler.post(frame)
    }

    fun stop() {
        running = false
        handler.removeCallbacks(frame)
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val cx = w / 2f
        val beat = ((sin(tick * 2.2f) + 1f) * 0.5f)
        val title = WidgetState.title.lowercase()
        val isRain = listOf("rain", "storm", "cry", "pain", "broken", "sorry").any { it in title }
        val isLove = listOf("love", "heart", "baby", "kiss", "forever").any { it in title }
        val isSad = listOf("sad", "lonely", "alone", "miss", "bye", "hurt").any { it in title }

        val eyeHex = when {
            isLove -> Color.parseColor("#FF6CA8")
            isRain -> Color.parseColor("#60A5FA")
            isSad -> Color.parseColor("#7CB7E8")
            else -> Color.parseColor("#4CF2FF")
        }

        val sit = isRain || isSad
        val bounceY = if (sit) h * 0.04f + beat * h * 0.015f else -beat * h * 0.065f
        val tilt = if (sit) -8f + beat * 3f else (beat - 0.5f) * 12f

        // Shadow & hoverboard
        paint.style = Paint.Style.FILL
        paint.shader = null
        paint.color = Color.argb(65, 0, 0, 0)
        canvas.drawOval(RectF(cx - w * 0.34f, h * 0.855f, cx + w * 0.34f, h * 0.93f), paint)

        val bTop = h * 0.77f
        paint.shader = LinearGradient(0f, bTop, 0f, bTop + h * 0.11f, Color.WHITE, Color.parseColor("#DCE5F2"), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(RectF(cx - w * 0.39f, bTop, cx + w * 0.39f, bTop + h * 0.11f), h * 0.055f, h * 0.055f, paint)
        paint.shader = null

        // Feet
        paint.color = Color.parseColor("#F7FAFF")
        canvas.drawRoundRect(RectF(cx - w * 0.25f, bTop - h * 0.06f, cx - w * 0.05f, bTop + h * 0.015f), w * 0.03f, w * 0.03f, paint)
        canvas.drawRoundRect(RectF(cx + w * 0.05f, bTop - h * 0.06f, cx + w * 0.25f, bTop + h * 0.015f), w * 0.03f, w * 0.03f, paint)

        // Head group
        canvas.save()
        val headY = h * 0.42f + bounceY + (if (sit) h * 0.06f else 0f)
        canvas.rotate(tilt, cx, headY)

        val hw = w * 0.56f
        val hh = h * 0.40f
        val hl = cx - hw / 2f
        val ht = headY - hh / 2f

        // Headband
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = w * 0.045f
        paint.strokeCap = Paint.Cap.ROUND
        paint.color = Color.parseColor("#F8FBFF")
        canvas.drawArc(RectF(cx - w * 0.34f, ht - h * 0.09f, cx + w * 0.34f, ht + h * 0.33f), 190f, 160f, false, paint)

        // Head body
        paint.style = Paint.Style.FILL
        paint.shader = LinearGradient(0f, ht, 0f, ht + hh, Color.WHITE, Color.parseColor("#E3EBF6"), Shader.TileMode.CLAMP)
        canvas.drawRoundRect(RectF(hl, ht, hl + hw, ht + hh), w * 0.13f, w * 0.13f, paint)
        paint.shader = null

        // Visor
        val pad = w * 0.045f
        paint.color = Color.parseColor("#0B0F17")
        canvas.drawRoundRect(RectF(hl + pad, ht + pad, hl + hw - pad, ht + hh - pad), w * 0.085f, w * 0.085f, paint)

        // Eyes
        paint.color = eyeHex
        val ey = headY
        val lx = cx - hw * 0.17f
        val rx = cx + hw * 0.17f
        if (isLove) {
            listOf(lx, rx).forEach { ex ->
                val r = w * 0.055f
                val path = Path().apply {
                    moveTo(ex, ey + r * 0.65f)
                    cubicTo(ex - r * 1.1f, ey, ex - r * 0.8f, ey - r * 0.9f, ex, ey - r * 0.3f)
                    cubicTo(ex + r * 0.8f, ey - r * 0.9f, ex + r * 1.1f, ey, ex, ey + r * 0.65f)
                    close()
                }
                canvas.drawPath(path, paint)
            }
        } else {
            val ew = w * 0.065f
            val eh = if (sit) h * 0.032f else h * 0.055f
            canvas.drawRoundRect(RectF(lx - ew, ey - eh, lx + ew, ey + eh), w * 0.03f, w * 0.03f, paint)
            canvas.drawRoundRect(RectF(rx - ew, ey - eh, rx + ew, ey + eh), w * 0.03f, w * 0.03f, paint)
        }
        canvas.restore()

        // Rain animation when emotional/rainy
        if (isRain) {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = w * 0.018f
            paint.color = Color.argb(205, 147, 197, 253)
            for (i in 0..7) {
                val rxx = w * (0.12f + i * 0.10f)
                val ryy = ((tick * 0.35f + i * 0.27f) % 1f) * h * 0.9f
                canvas.drawLine(rxx, ryy, rxx - w * 0.025f, ryy + h * 0.09f, paint)
            }
        }
    }
}
