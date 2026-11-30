package com.hyperdargo.musicdownloader

import java.util.concurrent.atomic.AtomicLong

enum class Source { YOUTUBE, SPOTIFY }

data class Track(
    val title: String,
    val artist: String = "",
    val durationSec: Int? = null,
    val url: String? = null,          // direct YouTube URL (if known)
    val thumbnail: String? = null,
    val album: String? = null,
    val source: Source = Source.YOUTUBE,
    val id: Long = nextId(),
) {
    val fileName: String
        get() = if (source == Source.SPOTIFY && artist.isNotBlank()) "$artist - $title" else title

    /** What we search on YouTube when there is no direct URL (Spotify tracks). */
    val youtubeQuery: String
        get() = "$artist - $title audio".trim(' ', '-')

    companion object {
        private val counter = AtomicLong(1)
        fun nextId(): Long = counter.getAndIncrement()
    }
}

data class SearchResult(
    val title: String,
    val tracks: List<Track>,
    val collection: String? = null,   // playlist / album name
)

enum class DlState { QUEUED, RUNNING, DONE, EXISTED, FAILED, CANCELLED }

data class DownloadItem(
    val jobId: Long,
    val track: Track,
    val subfolder: String?,
    val state: DlState = DlState.QUEUED,
    val progress: Float = -1f,        // 0..100, or -1 = busy / unknown
    val status: String = "Waiting in queue…",
    val uri: String? = null,
) {
    val finished: Boolean
        get() = state == DlState.DONE || state == DlState.EXISTED ||
            state == DlState.FAILED || state == DlState.CANCELLED
    val succeeded: Boolean
        get() = state == DlState.DONE || state == DlState.EXISTED
}

fun safeFileName(name: String, maxLen: Int = 150): String {
    val cleaned = name
        .replace(Regex("[<>:\"/\\\\|?*\\x00-\\x1f]"), "")
        .replace(Regex("\\s+"), " ")
        .trim(' ', '.')
    return cleaned.take(maxLen).trimEnd(' ', '.').ifEmpty { "track" }
}

fun formatDuration(sec: Int?): String {
    if (sec == null || sec <= 0) return ""
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}
