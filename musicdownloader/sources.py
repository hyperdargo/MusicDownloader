"""Finding music: YouTube search, YouTube links and Spotify links."""
from __future__ import annotations

import json
import re
from dataclasses import dataclass, field
from itertools import count

import requests
import yt_dlp

_ids = count(1)

USER_AGENT = (
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
    "(KHTML, like Gecko) Chrome/124.0 Safari/537.36"
)

SPOTIFY_RE = re.compile(
    r"(?:open\.spotify\.com/(?:intl-[\w-]+/)?|spotify:)(track|album|playlist)[/:]([A-Za-z0-9]+)"
)
URL_RE = re.compile(r"^https?://", re.I)


@dataclass
class Track:
    title: str
    artist: str = ""
    duration: int | None = None          # seconds
    url: str | None = None               # direct YouTube URL (if known)
    thumbnail: str | None = None
    album: str | None = None
    source: str = "youtube"              # "youtube" | "spotify"
    uid: int = field(default_factory=lambda: next(_ids))

    @property
    def file_name(self) -> str:
        if self.source == "spotify" and self.artist:
            return f"{self.artist} - {self.title}"
        return self.title

    @property
    def youtube_query(self) -> str:
        """What we search on YouTube when we have no direct URL (Spotify tracks)."""
        return f"{self.artist} - {self.title} audio".strip(" -")


@dataclass
class SearchResult:
    title: str                 # e.g. "Results for 'xyz'" or the playlist name
    tracks: list[Track]
    collection: str | None = None   # playlist / album name (used for sub-folders)


# --------------------------------------------------------------------------- #
# YouTube
# --------------------------------------------------------------------------- #
def _ydl(**extra) -> yt_dlp.YoutubeDL:
    opts = {"quiet": True, "no_warnings": True, "skip_download": True}
    opts.update(extra)
    return yt_dlp.YoutubeDL(opts)


def _entry_to_track(e: dict) -> Track | None:
    if not e:
        return None
    title = e.get("title") or ""
    if not title or title in ("[Private video]", "[Deleted video]"):
        return None
    vid = e.get("id")
    url = e.get("webpage_url") or e.get("url")
    if vid and (not url or not url.startswith("http")):
        url = f"https://www.youtube.com/watch?v={vid}"
    thumb = f"https://i.ytimg.com/vi/{vid}/mqdefault.jpg" if vid else None
    if not thumb and e.get("thumbnails"):
        thumb = e["thumbnails"][-1].get("url")
    dur = e.get("duration")
    return Track(
        title=title,
        artist=e.get("channel") or e.get("uploader") or "",
        duration=int(dur) if dur else None,
        url=url,
        thumbnail=thumb,
        source="youtube",
    )


def search_youtube(query: str, limit: int = 25) -> SearchResult:
    with _ydl(extract_flat=True) as ydl:
        info = ydl.extract_info(f"ytsearch{limit}:{query}", download=False)
    tracks = [t for t in map(_entry_to_track, info.get("entries") or []) if t]
    return SearchResult(f"Results for “{query}”", tracks)


def fetch_youtube_url(url: str) -> SearchResult:
    with _ydl(extract_flat="in_playlist") as ydl:
        info = ydl.extract_info(url, download=False)
    if info.get("entries") is not None:
        tracks = [t for t in map(_entry_to_track, info["entries"]) if t]
        name = info.get("title") or "Playlist"
        return SearchResult(f"Playlist: {name}", tracks, collection=name)
    t = _entry_to_track(info)
    return SearchResult(info.get("title") or "Video", [t] if t else [])


# --------------------------------------------------------------------------- #
# Spotify (metadata only – audio is matched on YouTube)
# --------------------------------------------------------------------------- #
def _find_key(obj, key):
    if isinstance(obj, dict):
        if key in obj:
            return obj[key]
        for v in obj.values():
            r = _find_key(v, key)
            if r is not None:
                return r
    elif isinstance(obj, list):
        for v in obj:
            r = _find_key(v, key)
            if r is not None:
                return r
    return None


def _clean(s: str) -> str:
    return re.sub(r"\s+", " ", (s or "").replace("\xa0", " ")).strip()


def _cover(entity: dict) -> str | None:
    for path in (("coverArt", "sources"), ("visualIdentity", "image")):
        node = entity
        for p in path:
            node = node.get(p) if isinstance(node, dict) else None
        if isinstance(node, list) and node:
            # pick the smallest image that is >= 64px, else the first
            imgs = sorted(node, key=lambda i: i.get("maxWidth") or i.get("width") or 0)
            for i in imgs:
                if (i.get("maxWidth") or i.get("width") or 0) >= 64:
                    return i.get("url")
            return imgs[0].get("url")
    return None


def fetch_spotify(kind: str, sid: str) -> SearchResult:
    """Read the public Spotify embed page (no login / API key needed)."""
    r = requests.get(
        f"https://open.spotify.com/embed/{kind}/{sid}",
        headers={"User-Agent": USER_AGENT, "Accept-Language": "en"},
        timeout=20,
    )
    r.raise_for_status()
    m = re.search(r'<script id="__NEXT_DATA__"[^>]*>(.*?)</script>', r.text, re.S)
    if not m:
        raise RuntimeError("Could not read this Spotify link (page format changed?)")
    entity = _find_key(json.loads(m.group(1)), "entity")
    if not entity:
        raise RuntimeError("Spotify item not found – is the link public?")

    name = _clean(entity.get("name") or entity.get("title") or "Spotify")
    cover = _cover(entity)

    if kind == "track":
        artists = ", ".join(_clean(a.get("name", "")) for a in entity.get("artists") or [])
        if not artists:
            artists = _clean(entity.get("subtitle", ""))
        dur = entity.get("duration")
        t = Track(title=name, artist=artists, duration=dur // 1000 if dur else None,
                  thumbnail=cover, source="spotify")
        return SearchResult(f"Spotify track: {name}", [t])

    tracks = []
    for it in entity.get("trackList") or []:
        title = _clean(it.get("title", ""))
        if not title:
            continue
        dur = it.get("duration")
        tracks.append(Track(
            title=title,
            artist=_clean(it.get("subtitle", "")),
            duration=dur // 1000 if dur else None,
            thumbnail=cover,
            album=name if kind == "album" else None,
            source="spotify",
        ))
    return SearchResult(f"Spotify {kind}: {name}", tracks, collection=name)


# --------------------------------------------------------------------------- #
def resolve(text: str) -> SearchResult:
    text = text.strip()
    if not text:
        raise ValueError("Type a song name or paste a link")
    m = SPOTIFY_RE.search(text)
    if m:
        return fetch_spotify(m.group(1), m.group(2))
    if URL_RE.match(text):
        return fetch_youtube_url(text)
    return search_youtube(text)
