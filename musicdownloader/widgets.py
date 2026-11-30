"""Reusable UI pieces: result cards, download cards, thumbnails."""
from __future__ import annotations

from PySide6.QtCore import Qt, Signal, QUrl, QRectF
from PySide6.QtGui import QPainter, QPixmap, QPainterPath, QColor, QFont, QLinearGradient
from PySide6.QtNetwork import QNetworkAccessManager, QNetworkRequest, QNetworkReply
from PySide6.QtWidgets import (
    QCheckBox, QFrame, QHBoxLayout, QLabel, QProgressBar, QPushButton,
    QSizePolicy, QVBoxLayout, QWidget,
)

from .sources import Track, USER_AGENT
from . import theme


def fmt_duration(sec: int | None) -> str:
    if not sec:
        return ""
    h, rem = divmod(int(sec), 3600)
    m, s = divmod(rem, 60)
    return f"{h}:{m:02d}:{s:02d}" if h else f"{m}:{s:02d}"


class ElidedLabel(QLabel):
    """A label that shows '…' instead of stretching the layout."""

    def __init__(self, text: str = "", parent=None):
        super().__init__(parent)
        self._full = text
        self.setSizePolicy(QSizePolicy.Ignored, QSizePolicy.Preferred)
        self.setMinimumWidth(40)
        self.setToolTip(text)
        super().setText(text)

    def setText(self, text: str):  # noqa: N802
        self._full = text
        self.setToolTip(text)
        self._update()

    def resizeEvent(self, e):  # noqa: N802
        super().resizeEvent(e)
        self._update()

    def _update(self):
        super().setText(self.fontMetrics().elidedText(self._full, Qt.ElideRight, max(self.width(), 10)))


# --------------------------------------------------------------------------- #
class ThumbLoader:
    """Loads thumbnails over HTTP once and caches them."""

    def __init__(self):
        self.nam = QNetworkAccessManager()
        self.cache: dict[str, QPixmap] = {}
        self.waiting: dict[str, list] = {}

    def load(self, url: str | None, target: "Thumbnail"):
        if not url:
            return
        if url in self.cache:
            target.set_pixmap(self.cache[url])
            return
        if url in self.waiting:
            self.waiting[url].append(target)
            return
        self.waiting[url] = [target]
        req = QNetworkRequest(QUrl(url))
        req.setRawHeader(b"User-Agent", USER_AGENT.encode())
        reply = self.nam.get(req)
        reply.finished.connect(lambda r=reply, u=url: self._done(r, u))

    def _done(self, reply: QNetworkReply, url: str):
        targets = self.waiting.pop(url, [])
        if reply.error() == QNetworkReply.NoError:
            pm = QPixmap()
            if pm.loadFromData(reply.readAll()):
                self.cache[url] = pm
                for t in targets:
                    try:
                        t.set_pixmap(pm)
                    except RuntimeError:
                        pass  # widget was deleted meanwhile
        reply.deleteLater()


class Thumbnail(QWidget):
    def __init__(self, w: int, h: int, source: str = "youtube", parent=None):
        super().__init__(parent)
        self.setFixedSize(w, h)
        self._pm: QPixmap | None = None
        self._source = source

    def set_pixmap(self, pm: QPixmap):
        self._pm = pm
        self.update()

    def paintEvent(self, _):  # noqa: N802
        p = QPainter(self)
        p.setRenderHint(QPainter.Antialiasing)
        p.setRenderHint(QPainter.SmoothPixmapTransform)
        r = QRectF(self.rect())
        path = QPainterPath()
        path.addRoundedRect(r, 8, 8)
        p.setClipPath(path)
        if self._pm and not self._pm.isNull():
            scaled = self._pm.scaled(self.size(), Qt.KeepAspectRatioByExpanding, Qt.SmoothTransformation)
            x = (scaled.width() - self.width()) // 2
            y = (scaled.height() - self.height()) // 2
            p.drawPixmap(0, 0, scaled, x, y, self.width(), self.height())
        else:
            g = QLinearGradient(0, 0, self.width(), self.height())
            if self._source == "spotify":
                g.setColorAt(0, QColor("#1db954")); g.setColorAt(1, QColor("#0d3d20"))
            else:
                g.setColorAt(0, QColor("#3a3a48")); g.setColorAt(1, QColor("#1c1c24"))
            p.fillRect(r, g)
            p.setPen(QColor(255, 255, 255, 170))
            f = QFont(); f.setPointSize(int(self.height() / 3.2))
            p.setFont(f)
            p.drawText(r, Qt.AlignCenter, "♪")


# --------------------------------------------------------------------------- #
class ResultCard(QFrame):
    download_clicked = Signal(object)   # Track

    def __init__(self, track: Track, thumbs: ThumbLoader, parent=None):
        super().__init__(parent)
        self.track = track
        self.setObjectName("card")
        lay = QHBoxLayout(self)
        lay.setContentsMargins(12, 10, 14, 10)
        lay.setSpacing(14)

        self.check = QCheckBox()
        self.check.setCursor(Qt.PointingHandCursor)
        lay.addWidget(self.check)

        square = track.source == "spotify"
        self.thumb = Thumbnail(64 if square else 112, 64, track.source)
        thumbs.load(track.thumbnail, self.thumb)
        lay.addWidget(self.thumb)

        info = QVBoxLayout()
        info.setSpacing(3)
        title = ElidedLabel(track.title)
        title.setObjectName("trackTitle")
        info.addWidget(title)

        meta_row = QHBoxLayout()
        meta_row.setSpacing(8)
        badge = QLabel("SPOTIFY" if track.source == "spotify" else "YOUTUBE")
        badge.setObjectName("badgeSP" if track.source == "spotify" else "badgeYT")
        meta_row.addWidget(badge)
        parts = [x for x in (track.artist, fmt_duration(track.duration)) if x]
        meta = ElidedLabel("  •  ".join(parts))
        meta.setObjectName("trackMeta")
        meta_row.addWidget(meta, 1)
        info.addLayout(meta_row)
        lay.addLayout(info, 1)

        self.btn = QPushButton("↓  MP3")
        self.btn.setObjectName("rowDownload")
        self.btn.setCursor(Qt.PointingHandCursor)
        self.btn.clicked.connect(lambda: self.download_clicked.emit(self.track))
        lay.addWidget(self.btn)

    def set_state(self, text: str, enabled: bool):
        self.btn.setText(text)
        self.btn.setEnabled(enabled)


# --------------------------------------------------------------------------- #
class DownloadCard(QFrame):
    cancel_clicked = Signal(int)
    open_clicked = Signal(str)

    def __init__(self, job_id: int, track: Track, thumbs: ThumbLoader, parent=None):
        super().__init__(parent)
        self.job_id = job_id
        self.path: str | None = None
        self.finished = False
        self.setObjectName("card")

        lay = QHBoxLayout(self)
        lay.setContentsMargins(10, 10, 10, 10)
        lay.setSpacing(10)
        th = Thumbnail(44, 44, track.source)
        thumbs.load(track.thumbnail, th)
        lay.addWidget(th)

        col = QVBoxLayout()
        col.setSpacing(5)
        self.title = ElidedLabel(track.file_name)
        self.title.setStyleSheet("font-weight:600;")
        col.addWidget(self.title)
        self.bar = QProgressBar()
        self.bar.setTextVisible(False)
        self.bar.setRange(0, 0)
        col.addWidget(self.bar)
        self.status = ElidedLabel("Waiting in queue…")
        self.status.setObjectName("trackMeta")
        col.addWidget(self.status)
        lay.addLayout(col, 1)

        self.action = QPushButton("✕")
        self.action.setObjectName("ghost")
        self.action.setToolTip("Cancel")
        self.action.setCursor(Qt.PointingHandCursor)
        self.action.setFixedWidth(34)
        self.action.clicked.connect(self._on_action)
        lay.addWidget(self.action)

    def _on_action(self):
        if self.finished and self.path:
            self.open_clicked.emit(self.path)
        elif not self.finished:
            self.cancel_clicked.emit(self.job_id)

    def set_progress(self, pct: float, text: str):
        if pct < 0:
            self.bar.setRange(0, 0)
        else:
            self.bar.setRange(0, 100)
            self.bar.setValue(int(pct))
        self.status.setText(text)

    def _finish(self, text: str, color: str, failed: bool = False):
        self.finished = True
        self.bar.setRange(0, 100)
        self.bar.setValue(100)
        if failed:
            self.bar.setObjectName("failed")
            self.bar.setStyleSheet(f"QProgressBar::chunk {{ background: {color}; }}")
        self.status.setText(text)
        self.status.setStyleSheet(f"color: {color};")

    def set_done(self, path: str, existed: bool):
        self.path = path
        self._finish("Already in folder ✓" if existed else "Saved as MP3 ✓", theme.ACCENT)
        self.action.setText("📂")
        self.action.setToolTip("Show in folder")

    def set_failed(self, err: str):
        self._finish(f"Failed: {err}", theme.DANGER, failed=True)
        self.action.hide()

    def set_cancelled(self):
        self._finish("Cancelled", theme.MUTED, failed=True)
        self.action.hide()
