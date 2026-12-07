package com.hyperdargo.musicdownloader.ui

import android.content.res.Configuration
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import com.hyperdargo.musicdownloader.formatDuration
import com.hyperdargo.musicdownloader.player.PlayerConnection
import com.hyperdargo.musicdownloader.player.PlayerState
import kotlin.math.roundToInt

private fun fmt(ms: Long) = formatDuration((ms / 1000).toInt()).ifEmpty { "0:00" }

// --------------------------------------------------------------------------- Mini player
@Composable
fun MiniPlayer(s: PlayerState, onExpand: () -> Unit) {
    val cur = s.current ?: return
    Column(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp)
            .clip(RoundedCornerShape(14.dp)).background(Surface2).clickable(onClick = onExpand),
    ) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            TrackArt(cur.uri, 44.dp, 8.dp, maxPx = 128)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(cur.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.SemiBold,
                    style = MaterialTheme.typography.bodyMedium)
                Text(
                    s.message ?: cur.artist.ifBlank { "Offline · on this phone" },
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = if (s.message != null) Danger else Muted,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            PlayPauseButton(s, size = 40, onAccent = false)
            IconButton(onClick = { PlayerConnection.next() }) { Icon(Icons.Filled.SkipNext, "Next") }
        }
        val p = if (s.durationMs > 0) (s.positionMs.toFloat() / s.durationMs).coerceIn(0f, 1f) else 0f
        LinearProgressIndicator(
            progress = { p }, modifier = Modifier.fillMaxWidth().height(2.dp),
            color = Accent, trackColor = Surface3, drawStopIndicator = {},
        )
    }
}

@Composable
private fun PlayPauseButton(s: PlayerState, size: Int, onAccent: Boolean) {
    Box(
        Modifier.size(size.dp).clip(CircleShape)
            .background(if (onAccent) Accent else Color.Transparent)
            .clickable { PlayerConnection.togglePlay() },
        contentAlignment = Alignment.Center,
    ) {
        val tint = if (onAccent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
        if (s.buffering) CircularProgressIndicator(Modifier.size((size / 2).dp), color = tint, strokeWidth = 2.dp)
        else Icon(
            if (s.isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
            if (s.isPlaying) "Pause" else "Play",
            tint = tint, modifier = Modifier.size((size * 0.55f).dp),
        )
    }
}

// --------------------------------------------------------------------------- Full player
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingSheet(s: PlayerState, onDismiss: () -> Unit) {
    if (s.current == null) return
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Surface1,
    ) {
        val focus = remember { FocusRequester() }
        val hasKeyboard = LocalConfiguration.current.keyboard != Configuration.KEYBOARD_NOKEYS
        LaunchedEffect(Unit) { focus.requestFocus() }
        LazyColumn(
            Modifier.fillMaxWidth().fillMaxHeight(0.96f)
                .focusRequester(focus).focusable()
                .onPreviewKeyEvent(::handlePlayerKey),
            contentPadding = PaddingValues(start = 24.dp, end = 24.dp, bottom = 32.dp),
        ) {
            item(key = "head") { NowPlayingHeader(s) }
            if (s.queue.size > 1) {
                item(key = "upnext") {
                    Text(
                        "Up next · ${s.queue.size} songs", style = MaterialTheme.typography.titleSmall,
                        color = Accent, modifier = Modifier.padding(top = 28.dp, bottom = 8.dp),
                    )
                }
                itemsIndexed(s.queue, key = { i, e -> "q$i-${e.mediaId}" }) { i, e ->
                    QueueRow(e.title, e.artist, e.uri, playing = i == s.index) { PlayerConnection.skipTo(e.index) }
                }
            }
            if (hasKeyboard) {
                item(key = "keys") {
                    Text(
                        "Keyboard: Space play/pause · ←/→ 5 s · ↑/↓ volume · N/P next/previous · S shuffle · R repeat",
                        color = Muted, fontSize = 11.sp, textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth().padding(top = 20.dp),
                    )
                }
            }
        }
    }
}

/** Hardware-keyboard and headset controls while the player is open. */
private fun handlePlayerKey(e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    return when (e.key) {
        Key.Spacebar, Key.MediaPlayPause -> { PlayerConnection.togglePlay(); true }
        Key.DirectionLeft -> { PlayerConnection.seekBy(-5_000); true }
        Key.DirectionRight -> { PlayerConnection.seekBy(5_000); true }
        Key.DirectionUp -> { PlayerConnection.volumeStep(0.05f); true }
        Key.DirectionDown -> { PlayerConnection.volumeStep(-0.05f); true }
        Key.MediaNext -> { PlayerConnection.next(); true }
        Key.MediaPrevious -> { PlayerConnection.previous(); true }
        Key.N -> { PlayerConnection.next(); true }
        Key.P -> { PlayerConnection.previous(); true }
        Key.S -> { PlayerConnection.toggleShuffle(); true }
        Key.R -> { PlayerConnection.cycleRepeat(); true }
        else -> false
    }
}

@Composable
private fun NowPlayingHeader(s: PlayerState) {
    val cur = s.current ?: return
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Spacer(Modifier.height(8.dp))
        TrackArt(cur.uri, size = null, corner = 20.dp, maxPx = 1024, modifier = Modifier.aspectRatio(1f))
        Spacer(Modifier.height(24.dp))
        Text(
            cur.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(4.dp))
        Text(cur.artist.ifBlank { "Unknown artist" }, color = Muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.height(6.dp))
        OfflineChip()
        s.message?.let {
            Spacer(Modifier.height(8.dp))
            Text(it, color = Danger, style = MaterialTheme.typography.bodySmall, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(12.dp))
        SeekBar(s)
        Spacer(Modifier.height(4.dp))
        VolumeBar(s)
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { PlayerConnection.toggleShuffle() }) {
                Icon(Icons.Filled.Shuffle, "Shuffle", tint = if (s.shuffle) Accent else Muted)
            }
            IconButton(onClick = { PlayerConnection.previous() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipPrevious, "Previous", modifier = Modifier.size(36.dp))
            }
            PlayPauseButton(s, size = 72, onAccent = true)
            IconButton(onClick = { PlayerConnection.next() }, modifier = Modifier.size(56.dp)) {
                Icon(Icons.Filled.SkipNext, "Next", modifier = Modifier.size(36.dp))
            }
            IconButton(onClick = { PlayerConnection.cycleRepeat() }) {
                Icon(
                    if (s.repeatMode == Player.REPEAT_MODE_ONE) Icons.Filled.RepeatOne else Icons.Filled.Repeat,
                    "Repeat", tint = if (s.repeatMode == Player.REPEAT_MODE_OFF) Muted else Accent,
                )
            }
        }
    }
}

@Composable
private fun VolumeBar(s: PlayerState) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Icon(
            if (s.volume == 0f) Icons.Filled.VolumeOff else Icons.Filled.VolumeUp,
            contentDescription = "Volume",
            tint = Muted,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(8.dp))
        Slider(
            value = s.volume,
            onValueChange = { PlayerConnection.setVolume(it) },
            modifier = Modifier.weight(1f),
            colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Surface3),
        )
        Spacer(Modifier.width(8.dp))
        Text("${(s.volume * 100).roundToInt()}%", color = Muted, fontSize = 12.sp, modifier = Modifier.width(40.dp))
    }
}

@Composable
private fun SeekBar(s: PlayerState) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val dur = s.durationMs.coerceAtLeast(1)
    val value = dragging ?: (s.positionMs.toFloat() / dur).coerceIn(0f, 1f)
    Slider(
        value = value,
        onValueChange = { dragging = it },
        onValueChangeFinished = {
            dragging?.let { PlayerConnection.seekTo((it * dur).toLong()) }
            dragging = null
        },
        enabled = s.durationMs > 0,
        colors = SliderDefaults.colors(thumbColor = Accent, activeTrackColor = Accent, inactiveTrackColor = Surface3),
    )
    Row(Modifier.fillMaxWidth()) {
        Text(fmt((value * dur).toLong()), color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
        Text(fmt(s.durationMs), color = Muted, fontSize = 12.sp)
    }
}

@Composable
fun OfflineChip() {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF16402A)).padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.DownloadDone, null, tint = Accent, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(4.dp))
        Text("Offline", color = Accent, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun QueueRow(title: String, artist: String, uri: android.net.Uri, playing: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TrackArt(uri, 40.dp, 6.dp, maxPx = 128)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (playing) Accent else Color.Unspecified,
                fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium)
            if (artist.isNotBlank()) Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis, color = Muted,
                style = MaterialTheme.typography.bodySmall)
        }
        if (playing) Icon(Icons.Filled.GraphicEq, "Now playing", tint = Accent, modifier = Modifier.size(20.dp))
    }
}
