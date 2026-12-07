package com.hyperdargo.musicdownloader.player

import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import com.hyperdargo.musicdownloader.Storage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One MP3 the app saved to Music/MusicDownloader — playable without network. */
data class LocalTrack(
    val id: Long,
    val uri: Uri,
    val title: String,
    val artist: String,
    val album: String?,
    val durationMs: Long,
    val folder: String?,      // playlist / album sub-folder, null = root
    val dateAdded: Long,
    val sizeBytes: Long,
)

/**
 * Finds everything the app downloaded by asking MediaStore for files under
 * Music/MusicDownloader. Files are read in place — nothing is moved or copied.
 */
object LocalLibrary {

    suspend fun load(ctx: Context): List<LocalTrack> = withContext(Dispatchers.IO) {
        try {
            query(ctx, rootSelection())
        } catch (e: SecurityException) {
            emptyList() // storage permission not granted yet
        }
    }

    /** The track behind a MediaStore id, e.g. a download that the scan has not seen yet. */
    suspend fun find(ctx: Context, id: Long): LocalTrack? = withContext(Dispatchers.IO) {
        try {
            query(ctx, "${MediaStore.Audio.Media._ID} = ?" to arrayOf(id.toString())).firstOrNull()
        } catch (e: SecurityException) {
            null
        }
    }

    private fun rootSelection(): Pair<String, Array<String>> {
        val modern = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
        @Suppress("DEPRECATION")
        val pathCol = if (modern) MediaStore.Audio.Media.RELATIVE_PATH else MediaStore.Audio.Media.DATA
        return if (modern) {
            "$pathCol LIKE ?" to arrayOf("${rootRelativePath()}%")
        } else {
            "$pathCol LIKE ?" to arrayOf("%/${rootRelativePath()}%")
        }
    }

    private fun query(ctx: Context, where: Pair<String, Array<String>>): List<LocalTrack> {
        val collection = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val (selection, args) = where
        @Suppress("DEPRECATION")
        val pathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) MediaStore.Audio.Media.RELATIVE_PATH
        else MediaStore.Audio.Media.DATA
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.DATE_ADDED,
            MediaStore.Audio.Media.DISPLAY_NAME,
            pathCol,
            MediaStore.Audio.Media.SIZE,
        )
        val out = mutableListOf<LocalTrack>()
        ctx.contentResolver.query(
            collection, projection, selection, args,
            "${MediaStore.Audio.Media.DATE_ADDED} DESC",
        )?.use { c ->
            while (c.moveToNext()) out += c.toTrack(collection)
        }
        return out
    }

    private fun Cursor.toTrack(collection: Uri): LocalTrack {
        val id = getLong(0)
        val displayName = getString(6).orEmpty()
        return LocalTrack(
            id = id,
            uri = ContentUris.withAppendedId(collection, id),
            title = getString(1)?.takeIf { it.isNotBlank() } ?: displayName.substringBeforeLast('.'),
            artist = cleanArtist(getString(2)),
            album = getString(3)?.takeIf { it.isNotBlank() },
            durationMs = getLong(4),
            folder = folderOf(getString(7).orEmpty()),
            dateAdded = getLong(5),
            sizeBytes = getLong(8).coerceAtLeast(0L),
        )
    }

    private fun rootRelativePath() = "Music/${Storage.ROOT}/"

    /** MediaStore reports "<unknown>" when a file has no artist tag. */
    internal fun cleanArtist(raw: String?): String =
        raw?.takeIf { it.isNotBlank() && it != MediaStore.UNKNOWN_STRING }.orEmpty()

    /**
     * Sub-folder name below Music/MusicDownloader, or null for the root.
     * Accepts a RELATIVE_PATH ("Music/MusicDownloader/Mix/") or a full DATA path
     * ("/storage/emulated/0/Music/MusicDownloader/Mix/song.mp3").
     */
    internal fun folderOf(path: String): String? {
        val marker = "Music/${Storage.ROOT}/"
        val i = path.indexOf(marker)
        if (i < 0) return null
        val rest = path.substring(i + marker.length)
        val slash = rest.indexOf('/')
        return if (slash <= 0) null else rest.substring(0, slash)
    }
}
