package com.hyperdargo.musicdownloader.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Reads the cover art embedded in downloaded MP3s (yt-dlp --embed-thumbnail). Offline. */
object EmbeddedArt {
    private val cache = object : LruCache<String, Bitmap>(24 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.byteCount
    }
    private val missing = HashSet<String>()
    // A few decodes at a time keeps fast scrolling smooth.
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val decoder = Dispatchers.IO.limitedParallelism(3)

    suspend fun load(ctx: Context, uri: Uri, maxPx: Int): ImageBitmap? {
        val key = "$uri@$maxPx"
        cache.get(key)?.let { return it.asImageBitmap() }
        if (synchronized(missing) { key in missing }) return null
        val bmp = withContext(decoder) {
            ensureActive()   // row scrolled away while waiting
            decode(ctx, uri, maxPx)
        }
        if (bmp != null) cache.put(key, bmp)   // only "no embedded art" is remembered, not errors
        return bmp?.asImageBitmap()
    }

    private fun decode(ctx: Context, uri: Uri, maxPx: Int): Bitmap? {
        val mmr = MediaMetadataRetriever()
        return try {
            mmr.setDataSource(ctx, uri)
            val bytes = mmr.embeddedPicture ?: return null.also { synchronized(missing) { missing += "$uri@$maxPx" } }
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / (sample * 2) >= maxPx && bounds.outHeight / (sample * 2) >= maxPx) sample *= 2
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
        } catch (_: Exception) {
            null
        } finally {
            runCatching { mmr.release() }
        }
    }
}

/** Square cover art for a local track, with the app's gradient placeholder underneath. */
@Composable
fun TrackArt(uri: Uri?, size: Dp?, corner: Dp, maxPx: Int = 256, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val art by produceState<ImageBitmap?>(null, uri, maxPx) {
        value = uri?.let { EmbeddedArt.load(ctx, it, maxPx) }
    }
    val sized = if (size != null) modifier.size(size) else modifier.fillMaxWidth()
    Box(
        sized.clip(RoundedCornerShape(corner))
            .background(Brush.linearGradient(listOf(Color(0xFF3A3A48), Color(0xFF1C1C24)))),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.6f))
        art?.let {
            Image(it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        }
    }
}
