package com.hyperdargo.musicdownloader

import android.content.Context
import android.net.Uri
import com.mpatric.mp3agic.ID3v24Tag
import com.mpatric.mp3agic.Mp3File
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import java.io.File

data class SaveResult(val uri: Uri, val existed: Boolean)

/** Downloads one track with yt-dlp and converts it to MP3 with ffmpeg. */
object Downloader {

    fun processId(jobId: Long) = "job-$jobId"

    /** Blocking – call from a background thread. */
    fun download(
        ctx: Context,
        track: Track,
        quality: String,
        subfolder: String?,
        jobId: Long,
        onProgress: (Float, String) -> Unit,
    ): SaveResult {
        val name = safeFileName(track.fileName)
        val displayName = "$name.mp3"
        Storage.find(ctx, displayName, subfolder)?.let { return SaveResult(it, true) }

        val tmp = File(ctx.cacheDir, "dl/$jobId").apply { deleteRecursively(); mkdirs() }
        try {
            val source = track.url ?: "ytsearch1:${track.youtubeQuery}"
            val req = YoutubeDLRequest(source)
                .addOption("-f", "bestaudio/best")
                .addOption("-x")
                .addOption("--audio-format", "mp3")
                .addOption("--audio-quality", "${quality}K")
                .addOption("--embed-thumbnail")
                .addOption("--convert-thumbnails", "jpg")
                .addOption("--add-metadata")
                .addOption("--no-playlist")
                .addOption("--no-mtime")
                .addOption("--no-warnings")
                .addOption("-o", "${tmp.absolutePath}/audio.%(ext)s")
            YouTubeCookies.apply(ctx, req, tmp)

            onProgress(-1f, if (track.url == null) "Finding audio…" else "Starting…")
            YoutubeDL.getInstance().execute(req, processId(jobId)) { progress, _, line ->
                when {
                    line.contains("[ExtractAudio]") -> onProgress(-1f, "Converting to MP3…")
                    line.contains("[EmbedThumbnail]") -> onProgress(-1f, "Adding cover art…")
                    line.contains("[Metadata]") -> onProgress(-1f, "Writing tags…")
                    line.startsWith("[download]") && progress > 0f ->
                        onProgress(progress.coerceAtMost(99f), "Downloading ${progress.toInt()}%")
                }
            }

            var mp3 = tmp.listFiles()?.firstOrNull { it.extension.equals("mp3", true) }
                ?: error("MP3 file was not created")
            if (track.source == Source.SPOTIFY) mp3 = tag(mp3, track)

            onProgress(-1f, "Saving…")
            val uri = Storage.save(ctx, mp3, displayName, subfolder)
            return SaveResult(uri, false)
        } finally {
            tmp.deleteRecursively()
        }
    }

    /** Clean ID3 tags for Spotify tracks (their YouTube match usually has a messy title). */
    private fun tag(file: File, track: Track): File = try {
        val mp3 = Mp3File(file.path)
        val tag = if (mp3.hasId3v2Tag()) mp3.id3v2Tag else ID3v24Tag().also { mp3.id3v2Tag = it }
        tag.title = track.title
        if (track.artist.isNotBlank()) tag.artist = track.artist
        track.album?.let { tag.album = it }
        val out = File(file.parentFile, "tagged.mp3")
        mp3.save(out.path)
        out
    } catch (e: Exception) {
        file
    }
}
