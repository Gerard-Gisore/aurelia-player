package com.aurelia.player.media

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import kotlinx.coroutines.*

class AureliaDownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        ServiceCompat.startForeground(
            this, ID, notification("Preparing download…", 0),
            if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
        watcher?.cancel()
        watcher = scope.launch {
            while (isActive) {
                val active = YtDlpDownloadManager.tasks.value.filter {
                    it.status == DownloadStatus.QUEUED || it.status == DownloadStatus.DOWNLOADING ||
                        it.status == DownloadStatus.CONVERTING
                }
                if (active.isEmpty()) break
                val current = active.firstOrNull { it.status != DownloadStatus.QUEUED } ?: active.first()
                manager.notify(ID, notification("${active.size} left · ${current.label}", current.percent.toInt()))
                delay(700)
            }
            ServiceCompat.stopForeground(this@AureliaDownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun notification(text: String, percent: Int): Notification =
        NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Aurelia downloads")
            .setContentText(text)
            .setProgress(100, percent, percent == 0)
            .setOnlyAlertOnce(true)
            .setOngoing(true)
            .build()

    /** Android 15 caps dataSync services at 6 hours a day. */
    override fun onTimeout(startId: Int, fgsType: Int) {
        YtDlpDownloadManager.pauseAll()
        stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private companion object {
        const val CHANNEL = "aurelia_downloads"
        const val ID = 4207
    }
}
