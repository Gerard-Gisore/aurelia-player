package com.aurelia.player.media

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.aurelia.player.MainActivity
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Reliable, Doze-aware notifications & update publisher for Aurelia (v3.85.0).
 * - Daily mixes (Morning 07:00, Afternoon 13:00, Evening 18:00)
 * - Fresh Hits & New Drops (10:00)
 * - Weekend & Event Mixes (Sat/Sun 09:00 & special dates 11:00)
 * Every notification deep-links straight into that mix/section with autoplay = true.
 */
class AureliaNotifier : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == Intent.ACTION_BOOT_COMPLETED || action == Intent.ACTION_MY_PACKAGE_REPLACED) {
            schedule(context)
            return
        }

        val slot = intent.getStringExtra("kind") ?: return
        val name = userDisplayName(context)
        val prefix = if (name.isBlank()) "" else "$name, "

        when (slot) {
            "hits" -> {
                val title = "Fresh Hits & New Drops"
                val text = "${prefix}today's fresh hits and new drops are ready — tap to play now."
                post(context, ID_HITS, title, text, "recs", autoPlay = true)
                rescheduleSlot(context, 74, 10, "hits")
            }
            "events" -> {
                val cal = AureliaMoments.calendar(context) ?: AureliaMoments.special()
                if (cal != null) {
                    val title = cal.title
                    val text = "${prefix}come and vibe on ${cal.title.lowercase()} — tap to open and play."
                    post(context, ID_EVENTS, title, text, "moment:${cal.key}", autoPlay = true)
                } else {
                    val dow = Calendar.getInstance().get(Calendar.DAY_OF_WEEK)
                    val isWeekend = dow == Calendar.FRIDAY || dow == Calendar.SATURDAY || dow == Calendar.SUNDAY
                    if (isWeekend) {
                        val title = "Weekend Mixes"
                        val text = "${prefix}come and vibe on the weekend mixes — tap to open and play."
                        post(context, ID_EVENTS, title, text, "moment:weekend", autoPlay = true)
                    } else {
                        val title = "Event & Mood Mix"
                        val text = "${prefix}a fresh curated event mix is waiting — tap to listen."
                        post(context, ID_EVENTS, title, text, "recs", autoPlay = true)
                    }
                }
                rescheduleSlot(context, 75, 11, "events")
            }
            else -> {
                val moment = AureliaMoments.calendar(context)?.takeIf { slot != "evening" }
                    ?: AureliaMoments.special()?.takeIf { slot != "afternoon" }
                    ?: AureliaMoments.of(slot, context)
                val line = if (name.isBlank()) {
                    "${moment.call.replaceFirstChar { it.uppercase() }} — tap to play."
                } else {
                    "$name, ${moment.call} — tap to play."
                }
                val (notifId, reqCode, hour) = when (slot) {
                    "morning" -> Triple(ID_MORNING, 71, 7)
                    "afternoon" -> Triple(ID_AFTERNOON, 72, 13)
                    "evening" -> Triple(ID_EVENING, 73, 18)
                    else -> Triple(ID_CUSTOM, 76, 16)
                }
                post(context, notifId, moment.title, line, "moment:${moment.key}", autoPlay = true)
                if (reqCode in listOf(71, 72, 73)) {
                    rescheduleSlot(context, reqCode, hour, slot)
                }
            }
        }
    }

    companion object {
        const val CHANNEL_ID = "aurelia_updates"
        const val EXTRA_OPEN = "open"
        const val EXTRA_AUTOPLAY = "autoplay"

        private const val PREFS_NOTIFY = "aurelia_notify_dedupe"
        private const val ID_MORNING = 61
        private const val ID_AFTERNOON = 62
        private const val ID_EVENING = 63
        private const val ID_HITS = 64
        private const val ID_EVENTS = 65
        private const val ID_CUSTOM = 66

        private fun userDisplayName(context: Context): String =
            context.getSharedPreferences("aurelia_ui_prefs_v33", 0)
                .getString("user_name", "")
                .orEmpty()
                .trim()

        private fun hasNotificationPermission(context: Context): Boolean {
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            } else true
        }

        private fun ensureChannel(manager: NotificationManager) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Mixes & Updates",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Daily mixes, weekend mixes, event mixes, fresh drops, and app updates."
                enableVibration(true)
            }
            manager.createNotificationChannel(ch)
        }

        fun post(
            context: Context,
            id: Int,
            title: String,
            text: String,
            open: String,
            autoPlay: Boolean = true
        ) {
            if (!hasNotificationPermission(context)) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            ensureChannel(manager)

            val launchIntent = Intent(context, MainActivity::class.java)
                .putExtra(EXTRA_OPEN, open)
                .putExtra(EXTRA_AUTOPLAY, autoPlay)
                .addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP
                )

            val tap = PendingIntent.getActivity(
                context,
                id,
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            runCatching {
                val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_media_play)
                    .setContentTitle(title)
                    .setContentText(text)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_RECOMMENDATION)
                    .setContentIntent(tap)
                    .addAction(android.R.drawable.ic_media_play, "Play now", tap)
                    .setAutoCancel(true)
                manager.notify(id, builder.build())
            }
        }

        /**
         * Publish a live update notification (e.g., new daily mix, weekend mix, event mix, or app drop).
         * Deduped once per day per [key] so users never get spammed.
         */
        fun publishUpdateOnceToday(
            context: Context,
            key: String,
            title: String,
            message: String,
            open: String,
            autoPlay: Boolean = true
        ) {
            val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
            val prefs = context.getSharedPreferences(PREFS_NOTIFY, 0)
            val stampKey = "sent_$key"
            if (prefs.getString(stampKey, null) == today) return
            val name = userDisplayName(context)
            val body = if (name.isBlank() || message.startsWith(name)) message else "$name, $message"
            val id = 100 + (key.hashCode() and 0x7FFF) % 500
            post(context, id, title, body, open, autoPlay = autoPlay)
            prefs.edit().putString(stampKey, today).apply()
        }

        private fun rescheduleSlot(context: Context, requestCode: Int, hour: Int, kind: String) {
            val alarms = context.getSystemService(AlarmManager::class.java) ?: return
            val at = Calendar.getInstance().apply {
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= System.currentTimeMillis() + 60_000L) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }.timeInMillis

            val pi = PendingIntent.getBroadcast(
                context,
                requestCode,
                Intent(context, AureliaNotifier::class.java).putExtra("kind", kind),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            runCatching {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
            }.onFailure {
                runCatching {
                    alarms.setInexactRepeating(AlarmManager.RTC_WAKEUP, at, AlarmManager.INTERVAL_DAY, pi)
                }
            }
        }

        /**
         * Daily & event reminders:
         * - 07:00 Morning Mix
         * - 10:00 Fresh Hits & New Drops
         * - 11:00 Weekend & Event Mixes
         * - 13:00 Afternoon Mix
         * - 18:00 Evening Mix
         */
        fun schedule(context: Context) {
            rescheduleSlot(context, 71, 7, "morning")
            rescheduleSlot(context, 74, 10, "hits")
            rescheduleSlot(context, 75, 11, "events")
            rescheduleSlot(context, 72, 13, "afternoon")
            rescheduleSlot(context, 73, 18, "evening")
        }
    }
}
