package com.hyperdargo.musicdownloader.player

import android.content.ComponentName
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/** [index] is the player's item index; the queue list itself is in play order. */
data class QueueEntry(val index: Int, val mediaId: String, val title: String, val artist: String) {
    /** Downloads are MediaStore audio rows, so the id is enough to find the file again. */
    val uri: Uri get() = mediaUri(mediaId)
}

data class PlayerState(
    val queue: List<QueueEntry> = emptyList(),
    val index: Int = -1,
    val isPlaying: Boolean = false,
    val buffering: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val error: String? = null,
) {
    val current: QueueEntry? get() = queue.getOrNull(index)
}

fun mediaUri(mediaId: String): Uri =
    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId.toLong())

fun LocalTrack.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist.ifBlank { null })
            .setAlbumTitle(album)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
    )
    .build()

/**
 * App-wide handle on [PlaybackService]. The UI binds while visible (connect/release);
 * playback itself lives in the service, so it keeps going when the screen is left.
 */
object PlayerConnection {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state

    private var future: ListenableFuture<MediaController>? = null
    private var controller: MediaController? = null
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private var ticker: Job? = null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
    }

    fun connect(ctx: Context) {
        if (future != null) return
        val app = ctx.applicationContext
        val token = SessionToken(app, ComponentName(app, PlaybackService::class.java))
        val f = MediaController.Builder(app, token).buildAsync()
        future = f
        f.addListener({
            if (future !== f) return@addListener   // released / replaced meanwhile (e.g. rotation)
            val c = try {
                f.get()
            } catch (e: Exception) {
                future = null
                pending.clear()
                _state.value = _state.value.copy(error = "Player unavailable: ${e.message}")
                return@addListener
            }
            controller = c
            c.addListener(listener)
            publish(c)
            pending.toList().also { pending.clear() }.forEach { it(c) }
            startTicker()
        }, ContextCompat.getMainExecutor(app))
    }

    fun release() {
        ticker?.cancel()
        ticker = null
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        pending.clear()
    }

    private fun run(ctx: Context, action: (MediaController) -> Unit) {
        val c = controller
        if (c != null) action(c) else {
            pending += action
            connect(ctx)
        }
    }

    /** Replace the queue with [tracks] and start at [start]. */
    fun play(ctx: Context, tracks: List<LocalTrack>, start: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        run(ctx) { c ->
            c.shuffleModeEnabled = shuffle
            c.setMediaItems(tracks.map { it.toMediaItem() }, start.coerceIn(0, tracks.lastIndex), 0L)
            c.prepare()
            c.play()
        }
    }

    fun togglePlay() = controller?.let {
        if (it.isPlaying) it.pause() else {
            when (it.playbackState) {
                Player.STATE_IDLE -> it.prepare()
                Player.STATE_ENDED -> it.seekToDefaultPosition(it.currentTimeline.getFirstWindowIndex(it.shuffleModeEnabled))
                else -> Unit
            }
            it.play()
        }
    }
    fun next() = controller?.seekToNext()
    fun previous() = controller?.seekToPrevious()
    fun seekTo(ms: Long) = controller?.seekTo(ms)
    fun skipTo(index: Int) = controller?.let { it.seekToDefaultPosition(index); it.play() }
    fun toggleShuffle() = controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun cycleRepeat() = controller?.let {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    private fun startTicker() {
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) {
                controller?.let { c ->
                    if (c.isPlaying) _state.value = _state.value.copy(
                        positionMs = c.currentPosition.coerceAtLeast(0),
                        durationMs = c.duration.takeIf { it > 0 } ?: _state.value.durationMs,
                    )
                }
                delay(500)
            }
        }
    }

    /** Item indices in actual play order (differs from insertion order when shuffled). */
    private fun playOrder(p: Player): List<Int> {
        val t = p.currentTimeline
        if (t.isEmpty) return emptyList()
        val out = ArrayList<Int>(t.windowCount)
        var i = t.getFirstWindowIndex(p.shuffleModeEnabled)
        while (i != C.INDEX_UNSET && out.size < t.windowCount) {
            out += i
            i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, p.shuffleModeEnabled)
        }
        return out
    }

    private fun publish(p: Player) {
        val queue = playOrder(p).map { i ->
            val item = p.getMediaItemAt(i)
            QueueEntry(
                index = i,
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
            )
        }
        _state.value = PlayerState(
            queue = queue,
            index = queue.indexOfFirst { it.index == p.currentMediaItemIndex },
            isPlaying = p.isPlaying,
            buffering = p.playbackState == Player.STATE_BUFFERING,
            positionMs = p.currentPosition.coerceAtLeast(0),
            durationMs = p.duration.takeIf { it > 0 } ?: 0,
            shuffle = p.shuffleModeEnabled,
            repeatMode = p.repeatMode,
            error = p.playerError?.let { "Can't play this file: ${it.errorCodeName}" },
        )
    }
}
