package com.hyperdargo.musicdownloader

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File

/** Saves finished MP3s into the phone's public Music/MusicDownloader folder. */
object Storage {
    const val ROOT = "MusicDownloader"
    val displayPath: String get() = "Music/$ROOT"

    private fun relativePath(sub: String?) =
        Environment.DIRECTORY_MUSIC + "/" + ROOT + (sub?.let { "/$it" } ?: "") + "/"

    @Suppress("DEPRECATION")
    private fun legacyDir(sub: String?): File {
        var dir = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC), ROOT)
        if (sub != null) dir = File(dir, sub)
        return dir
    }

    fun find(ctx: Context, displayName: String, sub: String?): Uri? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val f = File(legacyDir(sub), displayName)
            return if (f.exists()) Uri.fromFile(f) else null
        }
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        ctx.contentResolver.query(
            collection,
            arrayOf(MediaStore.Audio.Media._ID),
            "${MediaStore.Audio.Media.DISPLAY_NAME}=? AND ${MediaStore.Audio.Media.RELATIVE_PATH}=?",
            arrayOf(displayName, relativePath(sub)),
            null,
        )?.use { c ->
            if (c.moveToFirst()) return ContentUris.withAppendedId(collection, c.getLong(0))
        }
        return null
    }

    fun save(ctx: Context, src: File, displayName: String, sub: String?): Uri {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            val dir = legacyDir(sub).apply { mkdirs() }
            val dest = File(dir, displayName)
            src.copyTo(dest, overwrite = true)
            MediaScannerConnection.scanFile(ctx, arrayOf(dest.absolutePath), arrayOf("audio/mpeg"), null)
            return Uri.fromFile(dest)
        }
        val resolver = ctx.contentResolver
        val collection = MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, displayName)
            put(MediaStore.Audio.Media.MIME_TYPE, "audio/mpeg")
            put(MediaStore.Audio.Media.RELATIVE_PATH, relativePath(sub))
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = resolver.insert(collection, values) ?: error("Could not create file in Music folder")
        try {
            resolver.openOutputStream(uri)?.use { out -> src.inputStream().use { it.copyTo(out) } }
                ?: error("Could not write file")
            values.clear()
            values.put(MediaStore.Audio.Media.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            return uri
        } catch (e: Exception) {
            resolver.delete(uri, null, null)
            throw e
        }
    }

    /** Returns a content:// Uri that other apps (music players) can open. */
    fun playableUri(ctx: Context, uri: Uri, onReady: (Uri?) -> Unit) {
        if (uri.scheme != "file") {
            onReady(uri); return
        }
        MediaScannerConnection.scanFile(ctx, arrayOf(uri.path), arrayOf("audio/mpeg")) { _, u -> onReady(u) }
    }
}
