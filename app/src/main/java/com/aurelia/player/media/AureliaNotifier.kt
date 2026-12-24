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
        if (intent.getStringExtra("kind") == "afternoon")
            post(context, 62, "Your afternoon mix is ready", "Tap to play it", "afternoon")
        else post(context, 61, "Today's recommendations", "Gems picked from your listening", "recs")
    }

    companion object {
        fun post(context: Context, id: Int, title: String, text: String, open: String) {
            val manager = context.getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(NotificationChannel("aurelia_updates", "Updates", NotificationManager.IMPORTANCE_DEFAULT))
            val tap = PendingIntent.getActivity(context, id,
                Intent(context, MainActivity::class.java).putExtra("open", open)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
            runCatching {
                manager.notify(id, NotificationCompat.Builder(context, "aurelia_updates")
                    .setSmallIcon(android.R.drawable.ic_popup_reminder).setContentTitle(title).setContentText(text)
                    .setContentIntent(tap).setAutoCancel(true).build())
            }
        }

        /** Inexact daily reminders at 9:00 and 14:00; re-armed each time the app opens. */
        fun schedule(context: Context) {
            val alarms = context.getSystemService(AlarmManager::class.java)
            listOf(Triple(71, 9, "recs"), Triple(72, 14, "afternoon")).forEach { (code, hour, kind) ->
                val at = Calendar.getInstance().apply {
                    set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
                    if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
                }.timeInMillis
                val pi = PendingIntent.getBroadcast(context, code,
                    Intent(context, AureliaNotifier::class.java).putExtra("kind", kind),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                alarms.setInexactRepeating(AlarmManager.RTC_WAKEUP, at, AlarmManager.INTERVAL_DAY, pi)
            }
        }
    }
}
