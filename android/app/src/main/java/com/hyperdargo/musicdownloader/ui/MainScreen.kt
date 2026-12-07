package com.hyperdargo.musicdownloader.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.DownloadDone
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.hyperdargo.musicdownloader.DlState
import com.hyperdargo.musicdownloader.DownloadItem
import com.hyperdargo.musicdownloader.DownloadQueue
import com.hyperdargo.musicdownloader.MainViewModel
import com.hyperdargo.musicdownloader.Source
import com.hyperdargo.musicdownloader.Storage
import com.hyperdargo.musicdownloader.Track
import com.hyperdargo.musicdownloader.YouTubeCookies
import com.hyperdargo.musicdownloader.formatDuration
import com.hyperdargo.musicdownloader.player.PlayerConnection
import com.hyperdargo.musicdownloader.player.formatBytes
import com.hyperdargo.musicdownloader.player.libraryKey
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.compose.ui.platform.LocalContext

private val QUALITIES = listOf(
    "320" to "320 kbps · best quality",
    "256" to "256 kbps",
    "192" to "192 kbps",
    "128" to "128 kbps · smallest files",
)

/** Headset, Bluetooth and TV-remote media keys work anywhere in the app. */
private fun handleMediaKey(e: KeyEvent): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    return when (e.key) {
        Key.MediaPlayPause -> { PlayerConnection.togglePlay(); true }
        Key.MediaPlay -> { PlayerConnection.play(); true }
        Key.MediaPause -> { PlayerConnection.pause(); true }
        Key.MediaNext -> { PlayerConnection.next(); true }
        Key.MediaPrevious -> { PlayerConnection.previous(); true }
        Key.MediaRewind -> { PlayerConnection.seekBy(-10_000); true }
        Key.MediaFastForward -> { PlayerConnection.seekBy(10_000); true }
        else -> false
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(vm: MainViewModel, onOpen: (String) -> Unit, openPlayer: MutableStateFlow<Boolean>) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var showSettings by remember { mutableStateOf(false) }
    val player by PlayerConnection.state.collectAsStateWithLifecycle()
    val showPlayer by openPlayer.collectAsStateWithLifecycle()
    val downloads by DownloadQueue.items.collectAsStateWithLifecycle()
    val active = downloads.count { !it.finished }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("♫ Music", color = Accent, fontWeight = FontWeight.Bold)
                        Text(" Downloader", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    IconButton(onClick = { showSettings = true }) {
                        Icon(Icons.Outlined.Settings, contentDescription = "Settings")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
          Column(Modifier.background(Surface1)) {
            MiniPlayer(player, onExpand = { openPlayer.value = true })
            NavigationBar(containerColor = Surface1) {
                val itemColors = NavigationBarItemDefaults.colors(
                    selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                    indicatorColor = Accent,
                )
                NavigationBarItem(
                    selected = tab == 0, onClick = { tab = 0 }, colors = itemColors,
                    icon = { Icon(Icons.Filled.Search, null) }, label = { Text("Search") },
                )
                NavigationBarItem(
                    selected = tab == 1, onClick = { tab = 1 }, colors = itemColors,
                    icon = {
                        BadgedBox(badge = { if (active > 0) Badge { Text("$active") } }) {
                            Icon(Icons.Filled.Download, null)
                        }
                    },
                    label = { Text("Downloads") },
                )
                NavigationBarItem(
                    selected = tab == 2, onClick = { tab = 2 }, colors = itemColors,
                    icon = { Icon(Icons.Filled.LibraryMusic, null) }, label = { Text("Library") },
                )
            }
          }
        },
    ) { pad ->
        Box(Modifier.padding(pad).fillMaxSize().onPreviewKeyEvent(::handleMediaKey)) {
            when (tab) {
                0 -> SearchTab(vm, onShowDownloads = { tab = 1 })
                1 -> DownloadsTab(vm, downloads, onOpen)
                else -> LibraryTab(vm)
            }
        }
    }

    if (showPlayer && player.current != null) NowPlayingSheet(player) { openPlayer.value = false }

    if (showSettings) SettingsSheet(vm) { showSettings = false }
    UpdateDialog()
}

// --------------------------------------------------------------------------- Search
@Composable
private fun SearchTab(vm: MainViewModel, onShowDownloads: () -> Unit) {
    val query by vm.query.collectAsStateWithLifecycle()
    val s by vm.search.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val prep by vm.prepStatus.collectAsStateWithLifecycle()
    val downloads by DownloadQueue.items.collectAsStateWithLifecycle()
    val downloaded by vm.downloaded.collectAsStateWithLifecycle()
    val byTrack = remember(downloads) { downloads.groupBy { it.track.id }.mapValues { it.value.first() } }
    val focus = LocalFocusManager.current
    val clipboard = LocalClipboardManager.current

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            OutlinedTextField(
                value = query,
                onValueChange = { vm.query.value = it },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                placeholder = { Text("Song, artist, or YouTube / Spotify link", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (query.isNotEmpty()) {
                        IconButton(onClick = { vm.query.value = "" }) { Icon(Icons.Filled.Close, "Clear") }
                    } else {
                        IconButton(onClick = {
                            clipboard.getText()?.text?.takeIf { it.isNotBlank() }?.let {
                                focus.clearFocus(); vm.runSearch(it)
                            }
                        }) { Icon(Icons.Filled.ContentPaste, "Paste link") }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(28.dp),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { focus.clearFocus(); vm.runSearch() }),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = Surface2,
                    unfocusedContainerColor = Surface2,
                    unfocusedBorderColor = Color.Transparent,
                    focusedBorderColor = Accent,
                    cursorColor = Accent,
                ),
            )

            if (s.loading || prep != null) {
                LinearProgressIndicator(
                    Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 4.dp).clip(RoundedCornerShape(2.dp)),
                    color = Accent, trackColor = Surface3,
                )
                prep?.let {
                    Text(
                        "$it (first start can take a minute)",
                        style = MaterialTheme.typography.bodySmall, color = Muted,
                        modifier = Modifier.padding(horizontal = 24.dp),
                    )
                }
            }

            s.error?.let { ErrorBanner(it) }

            val result = s.result
            if (result == null) {
                EmptySearch()
                return@Column
            }

            Row(
                Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        result.title, style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Text("${result.tracks.size} songs", style = MaterialTheme.typography.bodySmall, color = Muted)
                }
                if (result.tracks.size > 1) {
                    val all = result.tracks.isNotEmpty() && selected.size == result.tracks.size
                    TextButton(onClick = vm::toggleAll) { Text(if (all) "Unselect all" else "Select all", color = Accent) }
                }
            }

            if (result.tracks.isEmpty()) {
                Text(
                    "No results. Try different words or another link.",
                    color = Muted, modifier = Modifier.padding(24.dp),
                )
            }

            LazyColumn(
                Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(result.tracks, key = { it.id }) { t ->
                    ResultRow(
                        track = t,
                        checked = t.id in selected,
                        dl = byTrack[t.id],
                        onDevice = libraryKey(t.fileName) in downloaded,
                        onCheck = { vm.toggle(t.id) },
                        onDownload = { vm.download(listOf(t)) },
                        onPlayDevice = { vm.playDownloadedTrack(t) },
                    )
                }
            }
        }

        AnimatedVisibility(
            visible = selected.isNotEmpty(),
            enter = scaleIn() + fadeIn(), exit = scaleOut() + fadeOut(),
            modifier = Modifier.align(Alignment.BottomEnd).padding(20.dp),
        ) {
            ExtendedFloatingActionButton(
                onClick = { vm.downloadSelected(); onShowDownloads() },
                containerColor = Accent,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                icon = { Icon(Icons.Filled.Download, null) },
                text = { Text("Download ${selected.size} as MP3", fontWeight = FontWeight.SemiBold) },
            )
        }
    }
}

@Composable
private fun EmptySearch() {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            Modifier.size(88.dp).clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(listOf(Color(0xFF3BE477), AccentDark))),
            contentAlignment = Alignment.Center,
        ) {
            Icon(Icons.Filled.LibraryMusic, null, tint = Color(0xFF06140B), modifier = Modifier.size(44.dp))
        }
        Spacer(Modifier.height(20.dp))
        Text("Find your music", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Text(
            "Search any song or artist, or paste a link:",
            color = Muted, textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(14.dp))
        listOf(
            "▶  YouTube video or playlist",
            "●  Spotify track, album or playlist",
            "↗  Or tap Share → MusicDownloader in YouTube / Spotify",
        ).forEach {
            Text(it, color = Muted, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 3.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("Everything is saved as MP3 with cover art.", color = Accent, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ErrorBanner(msg: String) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF3A1C1F)),
        shape = RoundedCornerShape(12.dp),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.ErrorOutline, null, tint = Danger)
            Spacer(Modifier.width(10.dp))
            Text(msg, color = Color(0xFFFFC9C9), style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
            if (YouTubeCookies.isBotCheck(msg)) {
                val ctx = LocalContext.current
                TextButton(onClick = { openYouTubeSignIn(ctx) }) { Text("Sign in", color = Accent) }
            }
        }
    }
}

@Composable
private fun Thumb(url: String?, source: Source, width: Dp, height: Dp) {
    Box(
        Modifier.size(width, height).clip(RoundedCornerShape(8.dp))
            .background(
                if (source == Source.SPOTIFY) Brush.linearGradient(listOf(Color(0xFF1DB954), Color(0xFF0D3D20)))
                else Brush.linearGradient(listOf(Color(0xFF3A3A48), Color(0xFF1C1C24)))
            ),
        contentAlignment = Alignment.Center,
    ) {
        Icon(Icons.Filled.MusicNote, null, tint = Color.White.copy(alpha = 0.6f))
        if (url != null) {
            AsyncImage(
                model = url, contentDescription = null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun SourceBadge(source: Source) {
    Text(
        if (source == Source.SPOTIFY) "SPOTIFY" else "YOUTUBE",
        color = if (source == Source.SPOTIFY) Accent else YtRed,
        fontSize = 10.sp, fontWeight = FontWeight.Bold,
    )
}

@Composable
private fun ResultRow(
    track: Track,
    checked: Boolean,
    dl: DownloadItem?,
    onDevice: Boolean,
    onCheck: () -> Unit,
    onDownload: () -> Unit,
    onPlayDevice: () -> Unit,
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = if (checked) Color(0xFF1B2E23) else Surface1),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().clickable(onClick = onCheck),
    ) {
        Row(Modifier.padding(start = 2.dp, end = 10.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Checkbox(
                checked = checked, onCheckedChange = { onCheck() },
                colors = CheckboxDefaults.colors(checkedColor = Accent, checkmarkColor = Color(0xFF06140B)),
            )
            val square = track.source == Source.SPOTIFY
            Thumb(track.thumbnail, track.source, if (square) 52.dp else 84.dp, 52.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    track.title, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold, lineHeight = 19.sp,
                )
                Spacer(Modifier.height(3.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SourceBadge(track.source)
                    if (onDevice) {
                        Spacer(Modifier.width(6.dp))
                        DownloadedChip()
                    }
                    val meta = listOf(track.artist, formatDuration(track.durationSec)).filter { it.isNotBlank() }
                    if (meta.isNotEmpty()) {
                        Text(
                            "  " + meta.joinToString("  •  "), color = Muted, maxLines = 1,
                            overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
            Spacer(Modifier.width(6.dp))
            RowAction(dl, onDevice, onDownload, onPlayDevice)
        }
    }
}

@Composable
private fun RowAction(dl: DownloadItem?, onDevice: Boolean, onDownload: () -> Unit, onPlayDevice: () -> Unit) {
    Box(Modifier.size(44.dp), contentAlignment = Alignment.Center) {
        when (dl?.state) {
            DlState.QUEUED -> CircularProgressIndicator(Modifier.size(26.dp), color = Muted, strokeWidth = 3.dp)
            DlState.RUNNING ->
                if (dl.progress >= 0) CircularProgressIndicator(
                    progress = { dl.progress / 100f }, modifier = Modifier.size(28.dp),
                    color = Accent, trackColor = Surface3, strokeWidth = 3.dp,
                )
                else CircularProgressIndicator(Modifier.size(28.dp), color = Accent, strokeWidth = 3.dp)
            DlState.DONE, DlState.EXISTED ->
                Icon(Icons.Filled.CheckCircle, "Saved", tint = Accent, modifier = Modifier.size(30.dp))
            else -> FilledTonalIconButton(
                onClick = if (onDevice) onPlayDevice else onDownload,
                colors = IconButtonDefaults.filledTonalIconButtonColors(
                    containerColor = Color(0xFF16402A), contentColor = Accent,
                ),
            ) {
                Icon(
                    when {
                        onDevice -> Icons.Filled.PlayArrow
                        dl?.state == DlState.FAILED -> Icons.Filled.Refresh
                        else -> Icons.Filled.Download
                    },
                    if (onDevice) "Play downloaded" else "Download MP3",
                )
            }
        }
    }
}

/** Small badge on a search result that is already saved on the phone. */
@Composable
private fun DownloadedChip() {
    Row(
        Modifier.clip(RoundedCornerShape(50)).background(Color(0xFF16402A)).padding(horizontal = 6.dp, vertical = 1.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.DownloadDone, null, tint = Accent, modifier = Modifier.size(10.dp))
        Spacer(Modifier.width(3.dp))
        Text("Downloaded", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
    }
}

// --------------------------------------------------------------------------- Downloads
@Composable
private fun DownloadsTab(vm: MainViewModel, downloads: List<DownloadItem>, onOpen: (String) -> Unit) {
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                val active = downloads.count { !it.finished }
                val done = downloads.count { it.succeeded }
                Text("Downloads", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(
                    listOfNotNull(
                        if (active > 0) "$active active" else null,
                        if (done > 0) "$done done" else null,
                        "saved to ${Storage.displayPath}",
                    ).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = Muted,
                )
            }
            if (downloads.any { it.finished }) {
                TextButton(onClick = vm::clearFinished) { Text("Clear finished", color = Muted) }
            }
        }

        if (downloads.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(Icons.Outlined.DownloadDone, null, tint = Muted, modifier = Modifier.size(56.dp))
                Spacer(Modifier.height(12.dp))
                Text("Nothing downloading yet", color = Muted)
            }
            return@Column
        }

        LazyColumn(
            Modifier.fillMaxSize(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(downloads, key = { it.jobId }) { d ->
                DownloadRow(d, onCancel = { vm.cancel(d) }, onRetry = { vm.retry(d) }, onOpen = { d.uri?.let(onOpen) })
            }
        }
    }
}

@Composable
private fun DownloadRow(d: DownloadItem, onCancel: () -> Unit, onRetry: () -> Unit, onOpen: () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = Surface1),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth().clickable(enabled = d.succeeded, onClick = onOpen),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Thumb(d.track.thumbnail, d.track.source, 48.dp, 48.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    d.track.fileName, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.bodyMedium,
                )
                Spacer(Modifier.height(6.dp))
                val barMod = Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp))
                when {
                    d.state == DlState.RUNNING && d.progress >= 0 ->
                        LinearProgressIndicator(progress = { d.progress / 100f }, modifier = barMod, color = Accent, trackColor = Surface3)
                    !d.finished ->
                        LinearProgressIndicator(barMod, color = if (d.state == DlState.QUEUED) Muted else Accent, trackColor = Surface3)
                    else ->
                        LinearProgressIndicator(
                            progress = { 1f }, modifier = barMod, trackColor = Surface3,
                            color = when (d.state) {
                                DlState.FAILED -> Danger
                                DlState.CANCELLED -> Muted
                                else -> Accent
                            },
                        )
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    d.status, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodySmall,
                    color = when (d.state) {
                        DlState.DONE, DlState.EXISTED -> Accent
                        DlState.FAILED -> Danger
                        else -> Muted
                    },
                )
            }
            Spacer(Modifier.width(4.dp))
            when {
                !d.finished -> IconButton(onClick = onCancel) { Icon(Icons.Filled.Close, "Cancel", tint = Muted) }
                d.succeeded -> IconButton(onClick = onOpen) { Icon(Icons.Filled.PlayArrow, "Play", tint = Accent) }
                else -> IconButton(onClick = onRetry) { Icon(Icons.Filled.Refresh, "Retry", tint = Muted) }
            }
        }
    }
}

// --------------------------------------------------------------------------- Settings
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(vm: MainViewModel, onDismiss: () -> Unit) {
    val quality by vm.quality.collectAsStateWithLifecycle()
    val subfolder by vm.subfolder.collectAsStateWithLifecycle()
    val library by vm.library.collectAsStateWithLifecycle()
    ModalBottomSheet(onDismissRequest = onDismiss, containerColor = Surface1) {
        Column(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 32.dp)) {
            Text("Settings", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(16.dp))
            Text("MP3 quality", style = MaterialTheme.typography.titleSmall, color = Accent)
            QUALITIES.forEach { (value, label) ->
                Row(
                    Modifier.fillMaxWidth()
                        .selectable(selected = quality == value, role = Role.RadioButton) { vm.setQuality(value) }
                        .padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = quality == value, onClick = null)
                    Spacer(Modifier.width(12.dp))
                    Text(label)
                }
            }
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Surface3)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Playlist folders")
                    Text(
                        "Save playlists & albums in their own sub-folder",
                        style = MaterialTheme.typography.bodySmall, color = Muted,
                    )
                }
                Switch(checked = subfolder, onCheckedChange = vm::setSubfolder)
            }
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Surface3)
            YouTubeSignInSection()
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Surface3)
            AppUpdateSection()
            HorizontalDivider(Modifier.padding(vertical = 14.dp), color = Surface3)
            Text("Files are saved to", style = MaterialTheme.typography.bodySmall, color = Muted)
            Text(Storage.displayPath, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(4.dp))
            val lib = library
            Text(
                if (lib == null) "Scanning…"
                else "${lib.size} songs · ${formatBytes(lib.sumOf { it.sizeBytes })} on this phone",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "They appear in any music player and play without internet.",
                style = MaterialTheme.typography.bodySmall, color = Muted,
            )
        }
    }
}
