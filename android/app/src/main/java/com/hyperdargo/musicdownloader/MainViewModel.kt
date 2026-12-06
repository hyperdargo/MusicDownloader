package com.hyperdargo.musicdownloader

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import android.content.ContentUris
import android.net.Uri
import com.hyperdargo.musicdownloader.player.LocalLibrary
import com.hyperdargo.musicdownloader.player.LocalTrack
import com.hyperdargo.musicdownloader.player.PlayerConnection
import kotlinx.coroutines.withContext

data class SearchUi(
    val loading: Boolean = false,
    val result: SearchResult? = null,
    val error: String? = null,
)

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val prefs = app.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val query = MutableStateFlow("")

    private val _search = MutableStateFlow(SearchUi())
    val search: StateFlow<SearchUi> = _search

    private val _selected = MutableStateFlow<Set<Long>>(emptySet())
    val selected: StateFlow<Set<Long>> = _selected

    private val _quality = MutableStateFlow(prefs.getString("quality", "320") ?: "320")
    val quality: StateFlow<String> = _quality

    private val _subfolder = MutableStateFlow(prefs.getBoolean("subfolder", true))
    val subfolder: StateFlow<Boolean> = _subfolder

    val prepStatus: StateFlow<String?> = App.instance.prepStatus

    private var searchJob: Job? = null

    // ------------------------------------------------------------------ offline library
    private val _library = MutableStateFlow<List<LocalTrack>?>(null)   // null = not loaded yet
    val library: StateFlow<List<LocalTrack>?> = _library
    private var libraryJob: Job? = null

    init {
        // Re-scan whenever another download finishes, so new songs show up as playable.
        viewModelScope.launch {
            DownloadQueue.items
                .map { list -> list.count { it.succeeded } }
                .distinctUntilChanged()
                .collect { refreshLibrary() }
        }
    }

    fun refreshLibrary() {
        libraryJob?.cancel()
        libraryJob = viewModelScope.launch { _library.value = LocalLibrary.load(getApplication()) }
    }

    fun play(tracks: List<LocalTrack>, start: Int = 0, shuffle: Boolean = false) =
        PlayerConnection.play(getApplication(), tracks, start, shuffle)

    /** Play a just-finished download in-app, with the rest of the library queued after it. */
    fun playDownloaded(uri: Uri, onMissing: () -> Unit) {
        viewModelScope.launch {
            val all = LocalLibrary.load(getApplication()).also { _library.value = it }
            val id = runCatching { ContentUris.parseId(uri) }.getOrNull()
            val start = all.indexOfFirst { it.id == id }
            if (start >= 0) play(all, start) else onMissing()
        }
    }

    fun runSearch(text: String = query.value) {
        val q = text.trim()
        if (q.isEmpty()) return
        query.value = q
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            _search.value = _search.value.copy(loading = true, error = null)
            try {
                App.instance.ready.await()
                val r = withContext(Dispatchers.IO) { Sources.resolve(q) }
                _selected.value = emptySet()
                _search.value = SearchUi(result = r)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = YouTubeCookies.friendlyError(e)
                _search.value = _search.value.copy(loading = false, error = msg.take(200))
            }
        }
    }

    fun toggle(id: Long) {
        _selected.value = _selected.value.let { if (id in it) it - id else it + id }
    }

    fun toggleAll() {
        val all = _search.value.result?.tracks?.map { it.id }?.toSet() ?: return
        _selected.value = if (_selected.value.containsAll(all)) emptySet() else all
    }

    private fun currentSubfolder(): String? {
        val c = _search.value.result?.collection
        return if (c != null && _subfolder.value) safeFileName(c) else null
    }

    fun download(tracks: List<Track>) {
        DownloadQueue.enqueue(getApplication(), tracks, _quality.value, currentSubfolder())
    }

    fun downloadSelected() {
        val sel = _selected.value
        val tracks = _search.value.result?.tracks?.filter { it.id in sel }.orEmpty()
        download(tracks)
        _selected.value = emptySet()
    }

    fun retry(item: DownloadItem) = DownloadQueue.retry(getApplication(), item, _quality.value)
    fun cancel(item: DownloadItem) = DownloadQueue.cancel(item.jobId)
    fun clearFinished() = DownloadQueue.clearFinished()

    fun setQuality(q: String) {
        _quality.value = q
        prefs.edit().putString("quality", q).apply()
    }

    fun setSubfolder(on: Boolean) {
        _subfolder.value = on
        prefs.edit().putBoolean("subfolder", on).apply()
    }
}
