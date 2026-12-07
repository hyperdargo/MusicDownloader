package com.hyperdargo.musicdownloader.player

import android.app.PendingIntent
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.hyperdargo.musicdownloader.MainActivity

/**
 * Plays downloaded MP3s in the background. Media3 provides the media notification,
 * lock-screen / Bluetooth controls, audio focus and "pause when headphones unplug".
 */
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null
    private val failures = PlaybackFailureGuard()
    private var errorSeq = System.currentTimeMillis()

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        attachErrorRecovery(player)
        restoreLastSession(player)
        // Request code differs from DownloadService's (0) so the extras aren't overwritten.
        val openApp = PendingIntent.getActivity(
            this, 1,
            Intent(this, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra(MainActivity.EXTRA_OPEN_PLAYER, true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(openApp)
            .setCallback(ResolveLocalUris)
            .build()
    }

    /**
     * One missing or corrupt file is skipped; a whole queue of them stops instead of
     * looping. This lives in the service so it also works with the app UI closed.
     */
    private fun attachErrorRecovery(player: ExoPlayer) {
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                val stop = failures.record(player.mediaItemCount)
                val title = player.currentMediaItem?.mediaMetadata?.title?.toString()?.ifBlank { null }
                    ?: "This file"
                publishError(title, skipped = !stop && player.nextMediaItemIndex != C.INDEX_UNSET)
                if (stop) {
                    player.pause()
                    return
                }
                val next = player.nextMediaItemIndex
                if (next == C.INDEX_UNSET) {
                    player.pause()
                } else {
                    player.seekTo(next, 0L)
                    player.prepare()
                    player.play()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY && player.isPlaying) failures.reset()
            }
        })
    }

    /** Controllers send items by id; point each one back at its file in MediaStore. */
    private object ResolveLocalUris : MediaSession.Callback {
        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
        ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
            mediaItems.mapNotNull { item ->
                when {
                    item.localConfiguration != null -> item
                    item.mediaId.toLongOrNull() != null -> item.buildUpon().setUri(mediaUri(item.mediaId)).build()
                    else -> null
                }
            }.toMutableList()
        )

        /** Headset play after the app was killed resumes where the listener left off. */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val player = mediaSession.player
            val items = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    items,
                    player.currentMediaItemIndex.coerceAtLeast(0),
                    player.currentPosition.coerceAtLeast(0L),
                ),
            )
        }
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    /** Bring back the queue and position from last time, paused — no surprise audio on launch. */
    private fun restoreLastSession(player: ExoPlayer) {
        val saved = PlayerPrefs.load(this) ?: return
        player.setMediaItems(saved.queue.map { it.toMediaItem() }, saved.index, saved.positionMs)
        player.shuffleModeEnabled = saved.shuffle
        player.repeatMode = saved.repeatMode
        player.volume = saved.volume
        player.prepare()
    }

    /** Save where we were, so reopening the app resumes the same song. */
    private fun persist(player: Player?) {
        if (player == null || player.mediaItemCount == 0) return
        val queue = (0 until player.mediaItemCount).map { i ->
            val item = player.getMediaItemAt(i)
            SavedTrack(
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
            )
        }
        PlayerPrefs.save(
            this,
            SavedPlayback(
                queue = queue,
                index = player.currentMediaItemIndex.coerceAtLeast(0),
                positionMs = player.currentPosition.coerceAtLeast(0L),
                shuffle = player.shuffleModeEnabled,
                repeatMode = player.repeatMode,
                volume = player.volume,
            ),
        )
    }

    /** The UI reads these extras; controllers never see [PlaybackException] directly. */
    private fun publishError(title: String, skipped: Boolean) {
        errorSeq++
        session?.setSessionExtras(
            Bundle().apply {
                putLong(PlayerExtras.ERROR_SEQ, errorSeq)
                putString(PlayerExtras.ERROR_TITLE, title)
                putBoolean(PlayerExtras.ERROR_SKIPPED, skipped)
            },
        )
    }

    /** Swiping the app away while paused stops the service; while playing, music keeps going. */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        persist(player)
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            persist(player)
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }
}
