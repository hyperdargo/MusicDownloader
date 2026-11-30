package com.hyperdargo.musicdownloader

import android.content.Context
import com.yausername.youtubedl_android.YoutubeDL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

/** App-wide download queue (survives screen rotation and leaving the app). */
object DownloadQueue {
    private const val MAX_PARALLEL = 3

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val semaphore = Semaphore(MAX_PARALLEL)
    private val ids = AtomicLong(1)
    private val jobs = ConcurrentHashMap<Long, Job>()

    private val _items = MutableStateFlow<List<DownloadItem>>(emptyList())
    val items: StateFlow<List<DownloadItem>> = _items

    private fun update(id: Long, f: (DownloadItem) -> DownloadItem) =
        _items.update { list -> list.map { if (it.jobId == id) f(it) else it } }

    fun enqueue(ctx: Context, tracks: List<Track>, quality: String, subfolder: String?) {
        if (tracks.isEmpty()) return
        val app = ctx.applicationContext
        // Newest first; keep the selection order inside one batch.
        val newItems = tracks.map { DownloadItem(ids.getAndIncrement(), it, subfolder) }
        _items.update { newItems + it }
        newItems.forEach { item -> jobs[item.jobId] = launchJob(app, item, quality) }
        DownloadService.start(app)
    }

    private fun launchJob(app: Context, item: DownloadItem, quality: String): Job = scope.launch {
        val id = item.jobId
        try {
            App.instance.ready.await()
            semaphore.withPermit {
                update(id) { it.copy(state = DlState.RUNNING, status = "Starting…") }
                try {
                    val r = Downloader.download(app, item.track, quality, item.subfolder, id) { p, s ->
                        update(id) { if (it.finished) it else it.copy(progress = p, status = s) }
                    }
                    update(id) {
                        it.copy(
                            state = if (r.existed) DlState.EXISTED else DlState.DONE,
                            progress = 100f,
                            status = if (r.existed) "Already in your Music folder ✓" else "Saved as MP3 ✓",
                            uri = r.uri.toString(),
                        )
                    }
                } catch (e: YoutubeDL.CanceledException) {
                    update(id) { it.copy(state = DlState.CANCELLED, status = "Cancelled") }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    val msg = (e.message ?: e.javaClass.simpleName)
                        .lineSequence().firstOrNull { it.contains("ERROR") } ?: e.message ?: "Unknown error"
                    update(id) {
                        it.copy(state = DlState.FAILED, status = "Failed: " + msg.removePrefix("ERROR: ").take(160))
                    }
                }
            }
        } catch (e: CancellationException) {
            update(id) { if (it.finished) it else it.copy(state = DlState.CANCELLED, status = "Cancelled") }
        } catch (e: Exception) {
            update(id) { it.copy(state = DlState.FAILED, status = "Failed: ${e.message}") }
        } finally {
            jobs.remove(id)
        }
    }

    fun cancel(id: Long) {
        try {
            YoutubeDL.getInstance().destroyProcessById(Downloader.processId(id))
        } catch (_: Exception) {
        }
        jobs[id]?.cancel()
        update(id) { if (it.finished) it else it.copy(state = DlState.CANCELLED, status = "Cancelled") }
    }

    fun retry(ctx: Context, item: DownloadItem, quality: String) {
        _items.update { list -> list.filterNot { it.jobId == item.jobId } }
        enqueue(ctx, listOf(item.track), quality, item.subfolder)
    }

    fun clearFinished() = _items.update { list -> list.filterNot { it.finished } }
}
