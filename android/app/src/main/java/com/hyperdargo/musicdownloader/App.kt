package com.hyperdargo.musicdownloader

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class App : Application() {

    /** Completes once yt-dlp + ffmpeg are unpacked and ready. */
    val ready = CompletableDeferred<Unit>()

    /** Shown in the UI while preparing (null = ready). */
    val prepStatus = MutableStateFlow<String?>("Getting things ready…")

    override fun onCreate() {
        super.onCreate()
        instance = this
        YouTubeCookies.init(this)
        createNotificationChannel()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                YoutubeDL.getInstance().init(this@App)
                FFmpeg.getInstance().init(this@App)
            } catch (e: Exception) {
                prepStatus.value = "Setup failed: ${e.message}"
                ready.completeExceptionally(e)
                return@launch
            }
            updateYtDlpIfDue()
            prepStatus.value = null
            ready.complete(Unit)
        }
    }

    /** YouTube changes often – refresh yt-dlp at most once a day. */
    private fun updateYtDlpIfDue() {
        val prefs = getSharedPreferences("app", MODE_PRIVATE)
        val last = prefs.getLong("ytdlp_updated", 0)
        if (System.currentTimeMillis() - last < 24L * 3600 * 1000) return
        prepStatus.value = "Updating downloader engine…"
        try {
            YoutubeDL.getInstance().updateYoutubeDL(this, YoutubeDL.UpdateChannel.STABLE)
            prefs.edit().putLong("ytdlp_updated", System.currentTimeMillis()).apply()
        } catch (_: Exception) {
            // offline or GitHub unreachable – the bundled version still works
        }
    }

    private fun createNotificationChannel() {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ID, "Downloads", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Shows download progress"
            }
        )
    }

    companion object {
        const val CHANNEL_ID = "downloads"
        lateinit var instance: App
            private set
    }
}
