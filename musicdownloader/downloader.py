"""Downloading a track and converting it to MP3."""
from __future__ import annotations

import os
import re
import shutil
import sys
from pathlib import Path
from typing import Callable

import yt_dlp

from .sources import Track


class Cancelled(Exception):
    pass


def safe_filename(name: str, max_len: int = 150) -> str:
    name = re.sub(r'[<>:"/\\|?*\x00-\x1f]', "", name)
    name = re.sub(r"\s+", " ", name).strip(" .")
    return (name[:max_len].rstrip(" .")) or "track"


def _app_dir() -> Path:
    if sys.platform == "win32":
        base = Path(os.environ.get("LOCALAPPDATA", Path.home()))
    elif sys.platform == "darwin":
        base = Path.home() / "Library" / "Application Support"
    else:
        base = Path(os.environ.get("XDG_DATA_HOME", Path.home() / ".local" / "share"))
    d = base / "MusicDownloader"
    d.mkdir(parents=True, exist_ok=True)
    return d


_ffmpeg_cache: str | None = None


def find_ffmpeg() -> str:
    """Return a folder containing an `ffmpeg` executable.

    Uses the system ffmpeg if installed, otherwise the copy bundled with the
    `imageio-ffmpeg` package (copied once as plain `ffmpeg` so yt-dlp finds it).
    """
    global _ffmpeg_cache
    if _ffmpeg_cache:
        return _ffmpeg_cache
    system = shutil.which("ffmpeg")
    if system:
        _ffmpeg_cache = str(Path(system).parent)
        return _ffmpeg_cache

    import imageio_ffmpeg
    src = Path(imageio_ffmpeg.get_ffmpeg_exe())
    dest_dir = _app_dir() / "ffmpeg"
    dest_dir.mkdir(exist_ok=True)
    dest = dest_dir / ("ffmpeg.exe" if sys.platform == "win32" else "ffmpeg")
    if not dest.exists() or dest.stat().st_size != src.stat().st_size:
        shutil.copy2(src, dest)
        dest.chmod(0o755)
    _ffmpeg_cache = str(dest_dir)
    return _ffmpeg_cache


def _tag(path: Path, track: Track) -> None:
    """Write clean ID3 tags (used for Spotify tracks, whose YouTube match has a messy title)."""
    try:
        from mutagen.easyid3 import EasyID3
        from mutagen.id3 import ID3NoHeaderError
        try:
            tags = EasyID3(path)
        except ID3NoHeaderError:
            tags = EasyID3()
        tags["title"] = track.title
        if track.artist:
            tags["artist"] = track.artist
        if track.album:
            tags["album"] = track.album
        tags.save(path)
    except Exception:
        pass  # tags are nice-to-have


ProgressCb = Callable[[float, str], None]   # (0..100 or -1 for busy, status text)


def download_track(
    track: Track,
    folder: Path,
    quality: str = "320",
    progress: ProgressCb | None = None,
    is_cancelled: Callable[[], bool] = lambda: False,
) -> tuple[Path, bool]:
    """Download `track` as MP3 into `folder`. Returns (path, already_existed)."""
    progress = progress or (lambda p, s: None)
    folder.mkdir(parents=True, exist_ok=True)
    name = safe_filename(track.file_name)
    target = folder / f"{name}.mp3"
    if target.exists():
        return target, True

    source = track.url or f"ytsearch1:{track.youtube_query}"

    def on_progress(d):
        if is_cancelled():
            raise Cancelled()
        if d["status"] == "downloading":
            total = d.get("total_bytes") or d.get("total_bytes_estimate")
            done = d.get("downloaded_bytes") or 0
            if total:
                pct = done / total * 100
                speed = d.get("speed")
                sp = f" · {speed / 1024 / 1024:.1f} MB/s" if speed else ""
                progress(min(pct, 99.0), f"Downloading {pct:.0f}%{sp}")
            else:
                progress(-1, "Downloading…")
        elif d["status"] == "finished":
            progress(-1, "Converting to MP3…")

    def on_pp(d):
        if is_cancelled():
            raise Cancelled()
        if d["status"] == "started":
            pp = d.get("postprocessor", "")
            label = {
                "ExtractAudio": "Converting to MP3…",
                "EmbedThumbnail": "Adding cover art…",
                "FFmpegMetadata": "Writing tags…",
                "Metadata": "Writing tags…",
            }.get(pp)
            if label:
                progress(-1, label)

    opts = {
        "format": "bestaudio/best",
        "outtmpl": str(folder / f"{name.replace('%', '%%')}.%(ext)s"),
        "noplaylist": True,
        "quiet": True,
        "no_warnings": True,
        "noprogress": True,
        "writethumbnail": True,
        "ffmpeg_location": find_ffmpeg(),
        "progress_hooks": [on_progress],
        "postprocessor_hooks": [on_pp],
        "postprocessors": [
            {"key": "FFmpegExtractAudio", "preferredcodec": "mp3", "preferredquality": quality},
            {"key": "FFmpegThumbnailsConvertor", "format": "jpg", "when": "before_dl"},
            {"key": "FFmpegMetadata", "add_metadata": True},
            {"key": "EmbedThumbnail"},
        ],
    }

    progress(-1, "Finding audio…" if not track.url else "Starting…")
    try:
        with yt_dlp.YoutubeDL(opts) as ydl:
            ydl.download([source])
    except yt_dlp.utils.DownloadError as e:
        if isinstance(getattr(e, "exc_info", [None, None])[1], Cancelled):
            raise Cancelled() from None
        _cleanup(folder, name)
        msg = str(e).replace("ERROR: ", "")
        raise RuntimeError(msg.split("\n")[0][:200]) from None
    except Cancelled:
        _cleanup(folder, name)
        raise

    if not target.exists():
        raise RuntimeError("MP3 file was not created (ffmpeg problem?)")
    if track.source == "spotify":
        _tag(target, track)
    progress(100, "Done")
    return target, False


def _cleanup(folder: Path, name: str) -> None:
    for p in folder.glob(f"{glob_escape(name)}.*"):
        if p.suffix.lower() != ".mp3" or p.name.endswith(".temp.mp3"):
            try:
                p.unlink()
            except OSError:
                pass


def glob_escape(s: str) -> str:
    return re.sub(r"([\[\]*?])", r"[\1]", s)
