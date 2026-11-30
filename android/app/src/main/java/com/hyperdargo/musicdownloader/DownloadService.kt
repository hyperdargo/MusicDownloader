package com.hyperdargo.musicdownloader

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/** Keeps downloads running while the app is in the background, with a progress notification. */
class DownloadService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var watcher: Job? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        ServiceCompat.startForeground(this, NOTIF_ID, build(DownloadQueue.items.value), type)

        if (watcher == null) {
            watcher = scope.launch {
                DownloadQueue.items.collect { list ->
                    if (list.none { !it.finished }) {
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        showSummary(list)
                        stopSelf()
                    } else {
                        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, build(list))
                    }
                }
            }
        }
        return START_NOT_STICKY
    }

    private fun openAppIntent(): PendingIntent = PendingIntent.getActivity(
        this, 0,
        Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun build(list: List<DownloadItem>): Notification {
        val active = list.filter { !it.finished }
        val running = active.firstOrNull { it.state == DlState.RUNNING }
        val b = NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle(if (active.size == 1) "Downloading 1 song" else "Downloading ${active.size} songs")
            .setContentText(running?.let { "${it.track.fileName} · ${it.status}" } ?: "Waiting…")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(openAppIntent())
        if (running != null && running.progress >= 0) b.setProgress(100, running.progress.toInt(), false)
        else b.setProgress(0, 0, true)
        return b.build()
    }

    private fun showSummary(list: List<DownloadItem>) {
        val ok = list.count { it.succeeded }
        val failed = list.count { it.state == DlState.FAILED }
        if (ok == 0 && failed == 0) return
        val text = buildString {
            append("$ok saved to ${Storage.displayPath}")
            if (failed > 0) append(" · $failed failed")
        }
        val n = NotificationCompat.Builder(this, App.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_music)
            .setContentTitle("Downloads finished")
            .setContentText(text)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent())
            .build()
        getSystemService(NotificationManager::class.java).notify(SUMMARY_ID, n)
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val NOTIF_ID = 1
        private const val SUMMARY_ID = 2

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, DownloadService::class.java))
            } catch (_: Exception) {
                // e.g. not allowed from background – downloads still run while the app is open
            }
        }
    }
}
