package com.hyperdargo.musicdownloader

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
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
                val msg = (e.message ?: "Something went wrong")
                    .lineSequence().firstOrNull { it.contains("ERROR") }?.removePrefix("ERROR: ")
                    ?: e.message ?: "Something went wrong"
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
