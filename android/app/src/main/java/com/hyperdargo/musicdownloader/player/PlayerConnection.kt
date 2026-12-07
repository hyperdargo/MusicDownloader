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
import androidx.media3.common.PlaybackException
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
    val volume: Float = 1f,
    /** Last playback problem ("Skipped …"), cleared by the next user action. */
    val message: String? = null,
) {
    val current: QueueEntry? get() = queue.getOrNull(index)
}

fun mediaUri(mediaId: String): Uri =
    ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId.toLong())

fun SavedTrack.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(mediaId)
    .setUri(mediaUri(mediaId))
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title.ifBlank { "Unknown track" })
            .setArtist(artist.ifBlank { null })
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .build()
    )
    .build()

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
 * Where to go after [current] failed to play, or null when it is the last item
 * (then playback stops on the error instead of looping).
 */
internal fun nextPlayableIndex(current: Int, count: Int): Int? =
    if (count > 1 && current in 0 until count - 1) current + 1 else null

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
    private var appContext: Context? = null
    private var notice: String? = null
    private var lastSavedAt = 0L
    private var lastSavedPosition = -1L
    private var lastErrorSeq = 0L

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = publish(player)
    }

    fun connect(ctx: Context) {
        if (future != null) return
        val app = ctx.applicationContext
        appContext = app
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
                _state.value = _state.value.copy(message = "Player unavailable: ${e.message}")
                return@addListener
            }
            controller = c
            c.addListener(listener)
            lastErrorSeq = c.sessionExtras?.getLong(PlayerExtras.ERROR_SEQ) ?: 0L
            publish(c)
            pending.toList().also { pending.clear() }.forEach { it(c) }
            startTicker()
        }, ContextCompat.getMainExecutor(app))
    }

    fun release() {
        ticker?.cancel()
        ticker = null
        persist(controller, force = true)
        controller?.removeListener(listener)
        future?.let { MediaController.releaseFuture(it) }
        future = null
        controller = null
        appContext = null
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
        notice = null
        run(ctx) { c ->
            c.shuffleModeEnabled = shuffle
            c.setMediaItems(tracks.map { it.toMediaItem() }, start.coerceIn(0, tracks.lastIndex), 0L)
            c.prepare()
            c.play()
        }
    }

    fun togglePlay() = controller?.let {
        notice = null
        if (it.isPlaying) it.pause() else {
            when (it.playbackState) {
                Player.STATE_IDLE -> it.prepare()
                Player.STATE_ENDED -> it.seekToDefaultPosition(it.currentTimeline.getFirstWindowIndex(it.shuffleModeEnabled))
                else -> Unit
            }
            it.play()
        }
    }

    /** Hardware Play/Pause keys, split so a headset's separate buttons both work. */
    fun play() = controller?.let {
        notice = null
        if (it.playbackState == Player.STATE_IDLE) it.prepare()
        if (!it.isPlaying) it.play()
    }

    fun pause() = controller?.pause()

    fun next() = controller?.let { notice = null; it.seekToNext() }
    fun previous() = controller?.let { notice = null; it.seekToPrevious() }
    fun seekTo(ms: Long) = controller?.seekTo(ms)
    fun seekBy(deltaMs: Long) = controller?.let {
        it.seekTo((it.currentPosition + deltaMs).coerceIn(0L, it.duration.coerceAtLeast(0L)))
    }
    fun skipTo(index: Int) = controller?.let { notice = null; it.seekToDefaultPosition(index); it.play() }

    /** In-app volume, independent of the phone's media volume. */
    fun setVolume(volume: Float) = controller?.let { it.volume = volume.coerceIn(0f, 1f) }
    fun volumeStep(delta: Float) = controller?.let { it.volume = (it.volume + delta).coerceIn(0f, 1f) }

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
                    syncErrorNotice()
                    if (c.isPlaying) _state.value = _state.value.copy(
                        positionMs = c.currentPosition.coerceAtLeast(0),
                        durationMs = c.duration.takeIf { it > 0 } ?: _state.value.durationMs,
                    )
                    persist(c)
                }
                delay(500)
            }
        }
    }

    /** Saves every few seconds while playing, and immediately on pause, so a restart resumes here. */
    private fun persist(p: Player?, force: Boolean = false) {
        val ctx = appContext ?: return
        if (p == null || p.mediaItemCount == 0) return
        val now = System.currentTimeMillis()
        val pos = p.currentPosition.coerceAtLeast(0L)
        if (!force && (now - lastSavedAt < 5_000 || (p.isPlaying && pos == lastSavedPosition))) return
        lastSavedAt = now
        lastSavedPosition = pos
        val queue = (0 until p.mediaItemCount).map { i ->
            val item = p.getMediaItemAt(i)
            SavedTrack(
                mediaId = item.mediaId,
                title = item.mediaMetadata.title?.toString().orEmpty(),
                artist = item.mediaMetadata.artist?.toString().orEmpty(),
            )
        }
        PlayerPrefs.save(
            ctx,
            SavedPlayback(
                queue = queue,
                index = p.currentMediaItemIndex.coerceAtLeast(0),
                positionMs = pos,
                shuffle = p.shuffleModeEnabled,
                repeatMode = p.repeatMode,
                volume = p.volume,
            ),
        )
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

    /**
     * The service reports skipped tracks through session extras because a MediaController
     * never receives [PlaybackException]s. A newer sequence number means a new message.
     */
    private fun syncErrorNotice() {
        val extras = controller?.sessionExtras ?: return
        val seq = extras.getLong(PlayerExtras.ERROR_SEQ)
        if (seq <= lastErrorSeq) return
        lastErrorSeq = seq
        val title = extras.getString(PlayerExtras.ERROR_TITLE)?.ifBlank { null } ?: "This file"
        notice = if (extras.getBoolean(PlayerExtras.ERROR_SKIPPED)) {
            "Skipped \u201c$title\u201d \u2014 missing or unreadable"
        } else {
            "Can\u2019t play \u201c$title\u201d \u2014 missing or unreadable"
        }
        _state.value = _state.value.copy(message = notice)
    }

    private fun publish(p: Player) {
        syncErrorNotice()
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
            volume = p.volume,
            message = notice,
        )
    }
}
