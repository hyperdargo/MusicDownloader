"""Background jobs (search + downloads) so the UI never freezes."""
from __future__ import annotations

from pathlib import Path

from PySide6.QtCore import QObject, QRunnable, Signal

from . import sources
from .downloader import Cancelled, download_track


class SearchSignals(QObject):
    finished = Signal(object)      # SearchResult
    failed = Signal(str)


class SearchJob(QRunnable):
    def __init__(self, query: str):
        super().__init__()
        self.query = query
        self.signals = SearchSignals()

    def run(self):
        try:
            self.signals.finished.emit(sources.resolve(self.query))
        except Exception as e:  # noqa: BLE001
            self.signals.failed.emit(str(e) or e.__class__.__name__)


class DownloadSignals(QObject):
    progress = Signal(int, float, str)     # job id, percent (-1 = busy), text
    done = Signal(int, str, bool)          # job id, file path, already existed
    failed = Signal(int, str)
    cancelled = Signal(int)


class DownloadJob(QRunnable):
    def __init__(self, job_id: int, track: sources.Track, folder: Path, quality: str):
        super().__init__()
        self.job_id = job_id
        self.track = track
        self.folder = folder
        self.quality = quality
        self._cancel = False
        self.signals = DownloadSignals()

    def cancel(self):
        self._cancel = True

    def run(self):
        if self._cancel:
            self.signals.cancelled.emit(self.job_id)
            return
        try:
            path, existed = download_track(
                self.track, self.folder, self.quality,
                progress=lambda p, s: self.signals.progress.emit(self.job_id, p, s),
                is_cancelled=lambda: self._cancel,
            )
            self.signals.done.emit(self.job_id, str(path), existed)
        except Cancelled:
            self.signals.cancelled.emit(self.job_id)
        except Exception as e:  # noqa: BLE001
            self.signals.failed.emit(self.job_id, str(e) or e.__class__.__name__)
