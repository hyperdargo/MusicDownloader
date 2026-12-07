package com.hyperdargo.musicdownloader.player

import android.content.Context
import android.content.SharedPreferences
import androidx.media3.common.Player

/** One queued song, persisted so the queue survives the app being closed. */
data class SavedTrack(val mediaId: String, val title: String, val artist: String)

/** Where the listener was: queue, track, position and the player's own switches. */
data class SavedPlayback(
    val queue: List<SavedTrack>,
    val index: Int,
    val positionMs: Long,
    val shuffle: Boolean,
    val repeatMode: Int,
    val volume: Float,
)

/**
 * Queue <-> text, kept free of Android so it can be unit-tested. One song per line,
 * fields separated by tabs. Backslashes, tabs and newlines are escaped.
 */
internal object QueueCodec {

    fun encode(queue: List<SavedTrack>): String = queue.joinToString("\n") { t ->
        listOf(t.mediaId, t.title, t.artist).joinToString("\t") { escape(it) }
    }

    fun decode(raw: String?): List<SavedTrack> {
        if (raw.isNullOrBlank()) return emptyList()
        return raw.split('\n').mapNotNull { line ->
            if (line.isBlank()) return@mapNotNull null
            val parts = line.split('\t')
            val id = parts.getOrNull(0)?.let(::unescape)?.trim().orEmpty()
            if (id.isEmpty()) null else SavedTrack(
                mediaId = id,
                title = parts.getOrNull(1)?.let(::unescape).orEmpty(),
                artist = parts.getOrNull(2)?.let(::unescape).orEmpty(),
            )
        }
    }

    private fun escape(s: String): String = s
        .replace("\\", "\\\\")
        .replace("\t", "\\t")
        .replace("\n", "\\n")
        .replace("\r", "")

    private fun unescape(s: String): String {
        val out = StringBuilder(s.length)
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c == '\\' && i + 1 < s.length) {
                when (s[i + 1]) {
                    'n' -> out.append('\n')
                    't' -> out.append('\t')
                    '\\' -> out.append('\\')
                    else -> out.append(s[i + 1])
                }
                i += 2
            } else {
                out.append(c)
                i++
            }
        }
        return out.toString()
    }
}

/**
 * Remembers the last queue and position across app restarts, so reopening the app
 * shows the same song where it was left. Kept tiny: ids + titles, no artwork.
 */
object PlayerPrefs {

    private const val FILE = "player_state"
    private const val K_QUEUE = "queue"
    private const val K_INDEX = "index"
    private const val K_POSITION = "position"
    private const val K_SHUFFLE = "shuffle"
    private const val K_REPEAT = "repeat"
    private const val K_VOLUME = "volume"

    private val Context.prefs: SharedPreferences
        get() = applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun load(ctx: Context): SavedPlayback? {
        val p = ctx.prefs
        val queue = QueueCodec.decode(p.getString(K_QUEUE, null))
        if (queue.isEmpty()) return null
        return SavedPlayback(
            queue = queue,
            index = p.getInt(K_INDEX, 0).coerceIn(0, queue.lastIndex),
            positionMs = p.getLong(K_POSITION, 0L).coerceAtLeast(0L),
            shuffle = p.getBoolean(K_SHUFFLE, false),
            repeatMode = p.getInt(K_REPEAT, Player.REPEAT_MODE_OFF)
                .coerceIn(Player.REPEAT_MODE_OFF, Player.REPEAT_MODE_ONE),
            volume = p.getFloat(K_VOLUME, 1f).coerceIn(0f, 1f),
        )
    }

    fun save(ctx: Context, saved: SavedPlayback) {
        if (saved.queue.isEmpty()) {
            clear(ctx)
            return
        }
        ctx.prefs.edit()
            .putString(K_QUEUE, QueueCodec.encode(saved.queue))
            .putInt(K_INDEX, saved.index.coerceIn(0, saved.queue.lastIndex))
            .putLong(K_POSITION, saved.positionMs.coerceAtLeast(0L))
            .putBoolean(K_SHUFFLE, saved.shuffle)
            .putInt(K_REPEAT, saved.repeatMode)
            .putFloat(K_VOLUME, saved.volume.coerceIn(0f, 1f))
            .apply()
    }

    fun clear(ctx: Context) {
        ctx.prefs.edit().clear().apply()
    }
}
