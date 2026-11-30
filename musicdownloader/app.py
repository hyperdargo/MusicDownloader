"""Main window."""
from __future__ import annotations

import subprocess
import sys
from itertools import count
from pathlib import Path

from PySide6.QtCore import Qt, QSettings, QThreadPool, QUrl, QTimer
from PySide6.QtGui import QDesktopServices, QIcon, QPixmap, QPainter, QColor, QFont
from PySide6.QtWidgets import (
    QApplication, QCheckBox, QComboBox, QFileDialog, QFrame, QHBoxLayout, QLabel,
    QLineEdit, QMainWindow, QPushButton, QScrollArea, QSplitter, QVBoxLayout, QWidget,
)

from . import theme, __version__
from .downloader import safe_filename
from .sources import SearchResult, Track
from .widgets import DownloadCard, ElidedLabel, ResultCard, ThumbLoader
from .workers import DownloadJob, SearchJob

QUALITIES = [("320 kbps (best)", "320"), ("256 kbps", "256"), ("192 kbps", "192"), ("128 kbps (small)", "128")]
MAX_PARALLEL = 3


def app_icon() -> QIcon:
    pm = QPixmap(128, 128)
    pm.fill(Qt.transparent)
    p = QPainter(pm)
    p.setRenderHint(QPainter.Antialiasing)
    p.setBrush(QColor(theme.ACCENT))
    p.setPen(Qt.NoPen)
    p.drawRoundedRect(4, 4, 120, 120, 30, 30)
    p.setPen(QColor(theme.ACCENT_TEXT))
    f = QFont(); f.setPixelSize(80); f.setBold(True)
    p.setFont(f)
    p.drawText(pm.rect(), Qt.AlignCenter, "♫")
    p.end()
    return QIcon(pm)


def scroll_list() -> tuple[QScrollArea, QVBoxLayout]:
    area = QScrollArea()
    area.setWidgetResizable(True)
    area.setHorizontalScrollBarPolicy(Qt.ScrollBarAlwaysOff)
    inner = QWidget()
    lay = QVBoxLayout(inner)
    lay.setContentsMargins(0, 0, 6, 0)
    lay.setSpacing(8)
    lay.addStretch(1)
    area.setWidget(inner)
    return area, lay


class MainWindow(QMainWindow):
    def __init__(self):
        super().__init__()
        self.settings = QSettings("MusicDownloader", "MusicDownloader")
        self.search_pool = QThreadPool()
        self.search_pool.setMaxThreadCount(1)
        self.dl_pool = QThreadPool()
        self.dl_pool.setMaxThreadCount(MAX_PARALLEL)
        self.thumbs = ThumbLoader()
        self.job_ids = count(1)
        self.jobs: dict[int, tuple[DownloadJob, DownloadCard, ResultCard | None]] = {}
        self.result_cards: list[ResultCard] = []
        self.current: SearchResult | None = None
        self._search_job: SearchJob | None = None

        default_dir = Path.home() / "Music" / "MusicDownloader"
        self.folder = Path(self.settings.value("folder", str(default_dir)))

        self.setWindowTitle("MusicDownloader")
        self.setWindowIcon(app_icon())
        self.resize(1180, 760)
        self.setMinimumSize(860, 560)
        self._build()
        self._refresh_counts()

    # ------------------------------------------------------------------ UI
    def _build(self):
        root = QWidget(objectName="root")
        self.setCentralWidget(root)
        outer = QVBoxLayout(root)
        outer.setContentsMargins(24, 20, 24, 12)
        outer.setSpacing(16)

        # Header -------------------------------------------------------
        head = QHBoxLayout()
        head.setSpacing(10)
        t1 = QLabel("♫ Music", objectName="appTitleAccent")
        t2 = QLabel("Downloader", objectName="appTitle")
        head.addWidget(t1)
        head.addWidget(t2)
        head.addSpacing(6)
        head.addWidget(QLabel(f"v{__version__} · always MP3", objectName="muted"))
        head.addStretch(1)

        head.addWidget(QLabel("Quality", objectName="muted"))
        self.quality = QComboBox()
        for label, val in QUALITIES:
            self.quality.addItem(label, val)
        saved_q = self.settings.value("quality", "320")
        self.quality.setCurrentIndex(max(0, [v for _, v in QUALITIES].index(saved_q) if saved_q in [v for _, v in QUALITIES] else 0))
        self.quality.currentIndexChanged.connect(lambda: self.settings.setValue("quality", self.quality.currentData()))
        head.addWidget(self.quality)
        head.addSpacing(8)

        self.folder_btn = QPushButton()
        self.folder_btn.setCursor(Qt.PointingHandCursor)
        self.folder_btn.setToolTip("Choose where MP3 files are saved")
        self.folder_btn.clicked.connect(self.choose_folder)
        self.folder_btn.setMaximumWidth(320)
        head.addWidget(self.folder_btn)
        open_btn = QPushButton("Open folder")
        open_btn.setCursor(Qt.PointingHandCursor)
        open_btn.clicked.connect(lambda: self._open_path(self.folder))
        head.addWidget(open_btn)
        outer.addLayout(head)
        self._update_folder_label()

        # Search -------------------------------------------------------
        srow = QHBoxLayout()
        srow.setSpacing(10)
        self.search = QLineEdit(objectName="search")
        self.search.setPlaceholderText("🔍  Search a song or artist — or paste a YouTube / Spotify link (song, playlist, album)")
        self.search.returnPressed.connect(self.do_search)
        self.search.setClearButtonEnabled(True)
        srow.addWidget(self.search, 1)
        self.search_btn = QPushButton("Search", objectName="searchBtn")
        self.search_btn.setCursor(Qt.PointingHandCursor)
        self.search_btn.clicked.connect(self.do_search)
        srow.addWidget(self.search_btn)
        outer.addLayout(srow)

        # Body ---------------------------------------------------------
        split = QSplitter(Qt.Horizontal)
        split.setChildrenCollapsible(False)

        # Results panel
        res = QFrame(objectName="panel")
        rl = QVBoxLayout(res)
        rl.setContentsMargins(16, 14, 10, 14)
        rl.setSpacing(10)
        rh = QHBoxLayout()
        self.results_title = ElidedLabel("Discover music")
        self.results_title.setObjectName("sectionTitle")
        rh.addWidget(self.results_title, 1)
        self.select_all = QCheckBox("Select all")
        self.select_all.setCursor(Qt.PointingHandCursor)
        self.select_all.toggled.connect(self._toggle_all)
        rh.addWidget(self.select_all)
        self.dl_selected = QPushButton("Download selected", objectName="primary")
        self.dl_selected.setCursor(Qt.PointingHandCursor)
        self.dl_selected.clicked.connect(self.download_selected)
        rh.addWidget(self.dl_selected)
        rh.addSpacing(6)
        rl.addLayout(rh)

        self.subfolder = QCheckBox("Save playlists / albums in their own folder")
        self.subfolder.setChecked(self.settings.value("subfolder", "true") == "true")
        self.subfolder.toggled.connect(lambda v: self.settings.setValue("subfolder", "true" if v else "false"))
        self.subfolder.setObjectName("muted")
        self.subfolder.hide()
        rl.addWidget(self.subfolder)

        self.results_area, self.results_lay = scroll_list()
        rl.addWidget(self.results_area, 1)
        self.empty = QLabel(
            "Search for any song, or paste a link:\n\n"
            "•  youtube.com/watch?v=…   (one song)\n"
            "•  youtube.com/playlist?list=…   (whole playlist)\n"
            "•  open.spotify.com/track | album | playlist/…\n\n"
            "Everything is saved as MP3 with cover art.",
            objectName="emptyState",
        )
        self.empty.setAlignment(Qt.AlignCenter)
        self.results_lay.insertWidget(0, self.empty, 0, Qt.AlignCenter)
        split.addWidget(res)

        # Downloads panel
        dl = QFrame(objectName="panel")
        dlay = QVBoxLayout(dl)
        dlay.setContentsMargins(16, 14, 10, 14)
        dlay.setSpacing(10)
        dh = QHBoxLayout()
        self.dl_title = QLabel("Downloads", objectName="sectionTitle")
        dh.addWidget(self.dl_title, 1)
        clear = QPushButton("Clear finished", objectName="ghost")
        clear.setCursor(Qt.PointingHandCursor)
        clear.clicked.connect(self.clear_finished)
        dh.addWidget(clear)
        dlay.addLayout(dh)
        self.dl_area, self.dl_lay = scroll_list()
        dlay.addWidget(self.dl_area, 1)
        self.dl_empty = QLabel("Nothing downloading yet", objectName="emptyState")
        self.dl_empty.setAlignment(Qt.AlignCenter)
        self.dl_lay.insertWidget(0, self.dl_empty, 0, Qt.AlignCenter)
        split.addWidget(dl)

        split.setStretchFactor(0, 3)
        split.setStretchFactor(1, 2)
        split.setSizes([700, 420])
        outer.addWidget(split, 1)

        self.status = QLabel("Ready")
        self.statusBar().addWidget(self.status, 1)
        self.statusBar().setSizeGripEnabled(False)

    def _update_folder_label(self):
        p = str(self.folder)
        short = p if len(p) < 38 else "…" + p[-36:]
        self.folder_btn.setText(f"📁  {short}")

    # ------------------------------------------------------------ actions
    def choose_folder(self):
        d = QFileDialog.getExistingDirectory(self, "Save MP3 files to…", str(self.folder))
        if d:
            self.folder = Path(d)
            self.settings.setValue("folder", d)
            self._update_folder_label()

    def do_search(self):
        q = self.search.text().strip()
        if not q or self._search_job:
            return
        self.search_btn.setEnabled(False)
        self.search_btn.setText("Searching…")
        self.status.setText(f"Looking up “{q}”…")
        job = SearchJob(q)
        job.signals.finished.connect(self._on_results)
        job.signals.failed.connect(self._on_search_failed)
        self._search_job = job
        self.search_pool.start(job)

    def _search_done(self):
        self._search_job = None
        self.search_btn.setEnabled(True)
        self.search_btn.setText("Search")

    def _on_search_failed(self, err: str):
        self._search_done()
        self.status.setText(f"⚠  {err}")

    def _on_results(self, result: SearchResult):
        self._search_done()
        self.current = result
        for c in self.result_cards:
            c.deleteLater()
        self.result_cards.clear()
        self.empty.setVisible(not result.tracks)
        if not result.tracks:
            self.empty.setText("No results. Try different words or another link.")
        self.select_all.blockSignals(True)
        self.select_all.setChecked(False)
        self.select_all.blockSignals(False)
        self.subfolder.setVisible(bool(result.collection))

        for i, t in enumerate(result.tracks):
            card = ResultCard(t, self.thumbs)
            card.download_clicked.connect(self.download_one)
            card.check.toggled.connect(self._refresh_counts)
            self.results_lay.insertWidget(self.results_lay.count() - 1, card)
            self.result_cards.append(card)
        self.results_title.setText(f"{result.title}  ·  {len(result.tracks)} songs")
        self.results_area.verticalScrollBar().setValue(0)
        self._refresh_counts()
        self.status.setText(f"Found {len(result.tracks)} songs")

    def _toggle_all(self, on: bool):
        for c in self.result_cards:
            c.check.blockSignals(True)
            c.check.setChecked(on)
            c.check.blockSignals(False)
        self._refresh_counts()

    def _refresh_counts(self, *_):
        n = sum(c.check.isChecked() for c in self.result_cards)
        self.dl_selected.setText(f"Download selected ({n})" if n else "Download selected")
        self.dl_selected.setEnabled(n > 0)

    def _target_folder(self) -> Path:
        if self.current and self.current.collection and self.subfolder.isChecked():
            return self.folder / safe_filename(self.current.collection)
        return self.folder

    def download_selected(self):
        cards = [c for c in self.result_cards if c.check.isChecked() and c.btn.isEnabled()]
        for c in cards:
            self._queue(c.track, c)
            c.check.setChecked(False)
        self.select_all.blockSignals(True)
        self.select_all.setChecked(False)
        self.select_all.blockSignals(False)
        self._refresh_counts()

    def download_one(self, track: Track):
        card = next((c for c in self.result_cards if c.track is track), None)
        self._queue(track, card)

    def _queue(self, track: Track, card: ResultCard | None):
        jid = next(self.job_ids)
        job = DownloadJob(jid, track, self._target_folder(), self.quality.currentData())
        dcard = DownloadCard(jid, track, self.thumbs)
        dcard.cancel_clicked.connect(self._cancel)
        dcard.open_clicked.connect(lambda p: self._open_path(Path(p), select=True))
        self.dl_lay.insertWidget(0, dcard)
        self.dl_empty.hide()
        job.signals.progress.connect(self._on_progress)
        job.signals.done.connect(self._on_done)
        job.signals.failed.connect(self._on_failed)
        job.signals.cancelled.connect(self._on_cancelled)
        self.jobs[jid] = (job, dcard, card)
        if card:
            card.set_state("Queued", False)
        self.dl_pool.start(job)
        self._update_dl_title()

    def _cancel(self, jid: int):
        if jid in self.jobs:
            self.jobs[jid][0].cancel()
            self.jobs[jid][1].set_progress(-1, "Cancelling…")

    # ----------------------------------------------------------- signals
    def _on_progress(self, jid: int, pct: float, text: str):
        if jid in self.jobs:
            _, dcard, card = self.jobs[jid]
            dcard.set_progress(pct, text)
            if card:
                card.set_state(f"{int(pct)}%" if pct >= 0 else "Working…", False)

    def _on_done(self, jid: int, path: str, existed: bool):
        if jid in self.jobs:
            _, dcard, card = self.jobs[jid]
            dcard.set_done(path, existed)
            if card:
                card.set_state("✓ Saved", False)
            self.status.setText(f"Saved {Path(path).name}")
        self._update_dl_title()

    def _on_failed(self, jid: int, err: str):
        if jid in self.jobs:
            _, dcard, card = self.jobs[jid]
            dcard.set_failed(err)
            if card:
                card.set_state("↻  Retry", True)
        self._update_dl_title()

    def _on_cancelled(self, jid: int):
        if jid in self.jobs:
            _, dcard, card = self.jobs[jid]
            dcard.set_cancelled()
            if card:
                card.set_state("↓  MP3", True)
        self._update_dl_title()

    def _update_dl_title(self):
        active = sum(not d.finished for _, d, _ in self.jobs.values())
        done = sum(d.finished and d.path is not None for _, d, _ in self.jobs.values())
        bits = []
        if active:
            bits.append(f"{active} active")
        if done:
            bits.append(f"{done} done")
        self.dl_title.setText("Downloads" + (f"  ·  {', '.join(bits)}" if bits else ""))

    def clear_finished(self):
        for jid in [j for j, (_, d, _) in self.jobs.items() if d.finished]:
            self.jobs.pop(jid)[1].deleteLater()
        self.dl_empty.setVisible(not self.jobs)
        self._update_dl_title()

    # ------------------------------------------------------------- misc
    def _open_path(self, path: Path, select: bool = False):
        path.mkdir(parents=True, exist_ok=True) if not select else None
        if select and path.exists():
            if sys.platform == "win32":
                subprocess.Popen(["explorer", "/select,", str(path)])
                return
            if sys.platform == "darwin":
                subprocess.Popen(["open", "-R", str(path)])
                return
            path = path.parent
        QDesktopServices.openUrl(QUrl.fromLocalFile(str(path)))

    def closeEvent(self, e):  # noqa: N802
        for job, _, _ in self.jobs.values():
            job.cancel()
        self.dl_pool.clear()
        super().closeEvent(e)


def main():
    QApplication.setHighDpiScaleFactorRoundingPolicy(Qt.HighDpiScaleFactorRoundingPolicy.PassThrough)
    app = QApplication(sys.argv)
    app.setApplicationName("MusicDownloader")
    app.setStyle("Fusion")
    app.setStyleSheet(theme.STYLESHEET)
    win = MainWindow()
    win.show()
    # Prepare ffmpeg in the background on first start so the first download is quick.
    QTimer.singleShot(300, _warm_ffmpeg)
    sys.exit(app.exec())


def _warm_ffmpeg():
    from PySide6.QtCore import QRunnable

    class _W(QRunnable):
        def run(self):
            try:
                from .downloader import find_ffmpeg
                find_ffmpeg()
            except Exception:
                pass
    QThreadPool.globalInstance().start(_W())
