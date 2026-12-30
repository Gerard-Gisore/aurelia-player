package com.aurelia.player.media

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.aurelia.player.MainActivity
import java.util.Calendar

class AureliaNotifier : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val slot = intent.getStringExtra("kind") ?: return
        val name = context.getSharedPreferences("aurelia_ui_prefs_v33", 0).getString("user_name", "").orEmpty()

        if (slot == "hits") {
            val title = "Fresh Hits & New Drops"
            val text = if (name.isBlank()) "Tap to explore today's newly updated hits."
                else "$name, today's fresh hits and new drops are ready."
            post(context, 64, title, text, "recs", autoPlay = false)
            return
        }

        // On weekends and special dates the morning and evening calls use that day's mix.
        val moment = AureliaMoments.calendar(context)?.takeIf { slot != "evening" }
            ?: AureliaMoments.special()?.takeIf { slot != "afternoon" }
            ?: AureliaMoments.of(slot, context)
        val line = if (name.isBlank()) moment.call.replaceFirstChar { it.uppercase() } else "$name, ${moment.call}"
        val notifId = when (slot) {
            "morning" -> 61
            "afternoon" -> 62
            "evening" -> 63
            else -> 65
        }
        post(context, notifId, moment.title, line, "moment:" + moment.key, autoPlay = true)
    }

    companion object {
        fun post(
            context: Context,
            id: Int,
            title: String,
            text: String,
            open: String,
            autoPlay: Boolean = open.startsWith("moment:")
        ) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(
                NotificationChannel("aurelia_updates", "Updates", NotificationManager.IMPORTANCE_DEFAULT)
            )
            val tap = PendingIntent.getActivity(
                context,
                id,
                Intent(context, MainActivity::class.java)
                    .putExtra("open", open)
                    .putExtra("autoplay", autoPlay)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP
                    ),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            runCatching {
                manager.notify(
                    id,
                    NotificationCompat.Builder(context, "aurelia_updates")
                        .setSmallIcon(android.R.drawable.ic_popup_reminder)
                        .setContentTitle(title)
                        .setContentText(text)
                        .setContentIntent(tap)
                        .setAutoCancel(true)
                        .build()
                )
            }
        }

        /** Daily reminders: Morning (7:00), Fresh Hits & Drops (10:00), Afternoon (13:00), Evening (18:00). */
        fun schedule(context: Context) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            listOf(
                Triple(71, 7, "morning"),
                Triple(74, 10, "hits"),
                Triple(72, 13, "afternoon"),
                Triple(73, 18, "evening")
            ).forEach { (code, hour, kind) ->
                val at = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, 0)
                    set(Calendar.SECOND, 0)
                    if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
                }.timeInMillis
                val pi = PendingIntent.getBroadcast(
                    context,
                    code,
                    Intent(context, AureliaNotifier::class.java).putExtra("kind", kind),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                alarms.setInexactRepeating(AlarmManager.RTC_WAKEUP, at, AlarmManager.INTERVAL_DAY, pi)
            }
        }
    }
}
