package com.hyperdargo.musicdownloader.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hyperdargo.musicdownloader.MainViewModel
import com.hyperdargo.musicdownloader.Storage
import com.hyperdargo.musicdownloader.formatDuration
import com.hyperdargo.musicdownloader.player.LocalTrack
import com.hyperdargo.musicdownloader.player.PlayerConnection
import com.hyperdargo.musicdownloader.player.formatBytes

/** Everything already downloaded to this phone — plays without internet. */
@Composable
fun LibraryTab(vm: MainViewModel) {
    val library by vm.library.collectAsStateWithLifecycle()
    val player by PlayerConnection.state.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { vm.refreshLibrary() }

    val tracks = library
    if (tracks == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = Accent) }
        return
    }
    if (tracks.isEmpty()) {
        EmptyLibrary(onRefresh = vm::refreshLibrary); return
    }

    val playingId = player.current?.mediaId
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        item(key = "head") {
            LibraryHeader(
                count = tracks.size,
                totalBytes = tracks.sumOf { it.sizeBytes },
                onPlay = { vm.play(tracks) },
                onShuffle = { vm.play(tracks, shuffle = true) },
                onRefresh = vm::refreshLibrary,
            )
        }
        itemsIndexed(tracks, key = { _, t -> t.id }) { i, t ->
            LibraryRow(t, playing = t.id.toString() == playingId) { vm.play(tracks, i) }
        }
    }
}

@Composable
private fun LibraryHeader(
    count: Int,
    totalBytes: Long,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onRefresh: () -> Unit,
) {
    Column(Modifier.padding(start = 4.dp, top = 4.dp, bottom = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("Library", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    "$count songs · ${formatBytes(totalBytes)} · ${Storage.displayPath} · plays offline",
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
            }
            IconButton(onClick = onRefresh) { Icon(Icons.Filled.Refresh, "Rescan library", tint = Muted) }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                onClick = onPlay,
                colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = MaterialTheme.colorScheme.onPrimary),
            ) {
                Icon(Icons.Filled.PlayArrow, null)
                Spacer(Modifier.width(6.dp))
                Text("Play all", fontWeight = FontWeight.SemiBold)
            }
            FilledTonalButton(
                onClick = onShuffle,
                colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF16402A), contentColor = Accent),
            ) {
                Icon(Icons.Filled.Shuffle, null)
                Spacer(Modifier.width(6.dp))
                Text("Shuffle", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun LibraryRow(t: LocalTrack, playing: Boolean, onClick: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = if (playing) Color(0xFF1B2E23) else Surface1),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackArt(t.uri, 48.dp, 8.dp, maxPx = 144)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    t.title, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                    color = if (playing) Accent else Color.Unspecified,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OfflineChip()
                    val meta = listOfNotNull(
                        t.artist.ifBlank { null },
                        t.folder,
                        formatDuration((t.durationMs / 1000).toInt()).ifBlank { null },
                    )
                    if (meta.isNotEmpty()) {
                        Text(
                            "  " + meta.joinToString("  •  "), color = Muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            Icon(
                if (playing) Icons.Filled.GraphicEq else Icons.Filled.PlayArrow,
                if (playing) "Now playing" else "Play", tint = Accent,
            )
        }
    }
}

@Composable
private fun EmptyLibrary(onRefresh: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Icon(Icons.Filled.LibraryMusic, null, tint = Muted, modifier = Modifier.size(56.dp))
        Spacer(Modifier.height(12.dp))
        Text("No downloaded songs yet", fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.height(6.dp))
        Text(
            "Songs you download show up here and play without internet.",
            color = Muted, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodyMedium,
        )
        Spacer(Modifier.height(14.dp))
        FilledTonalButton(
            onClick = onRefresh,
            colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFF16402A), contentColor = Accent),
        ) {
            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Rescan", fontWeight = FontWeight.SemiBold)
        }
    }
}
