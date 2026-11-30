//! Finding music: YouTube search, YouTube links and Spotify links.

use std::sync::atomic::{AtomicU64, Ordering};

use once_cell::sync::Lazy;
use regex::Regex;
use serde::{Deserialize, Serialize};
use serde_json::Value;

use crate::engine::Engine;

static NEXT_ID: AtomicU64 = AtomicU64::new(1);

pub const USER_AGENT: &str = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 \
     (KHTML, like Gecko) Chrome/124.0 Safari/537.36";

static SPOTIFY_RE: Lazy<Regex> = Lazy::new(|| {
    Regex::new(r"(?:open\.spotify\.com/(?:intl-[\w-]+/)?|spotify:)(track|album|playlist)[/:]([A-Za-z0-9]+)")
        .unwrap()
});
static URL_RE: Lazy<Regex> = Lazy::new(|| Regex::new(r"https?://\S+").unwrap());
static NEXT_DATA_RE: Lazy<Regex> =
    Lazy::new(|| Regex::new(r#"(?s)<script id="__NEXT_DATA__"[^>]*>(.*?)</script>"#).unwrap());
static WS_RE: Lazy<Regex> = Lazy::new(|| Regex::new(r"\s+").unwrap());

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Track {
    pub id: u64,
    pub title: String,
    pub artist: String,
    pub duration: Option<u32>,
    pub url: Option<String>,
    pub thumbnail: Option<String>,
    pub album: Option<String>,
    pub source: String, // "youtube" | "spotify"
}

impl Track {
    fn new(title: String, artist: String, source: &str) -> Self {
        Track {
            id: NEXT_ID.fetch_add(1, Ordering::Relaxed),
            title,
            artist,
            duration: None,
            url: None,
            thumbnail: None,
            album: None,
            source: source.into(),
        }
    }

    pub fn file_name(&self) -> String {
        if self.source == "spotify" && !self.artist.is_empty() {
            format!("{} - {}", self.artist, self.title)
        } else {
            self.title.clone()
        }
    }

    pub fn youtube_query(&self) -> String {
        format!("{} - {} audio", self.artist, self.title)
            .trim_matches(|c| c == ' ' || c == '-')
            .to_string()
    }
}

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct SearchResult {
    pub title: String,
    pub tracks: Vec<Track>,
    pub collection: Option<String>,
}

pub async fn resolve(engine: &Engine, input: &str) -> Result<SearchResult, String> {
    let text = input.trim();
    if text.is_empty() {
        return Err("Type a song name or paste a link".into());
    }
    if let Some(c) = SPOTIFY_RE.captures(text) {
        return spotify(&c[1], &c[2]).await;
    }
    if let Some(m) = URL_RE.find(text) {
        return youtube_url(engine, m.as_str()).await;
    }
    youtube_search(engine, text).await
}

// ----------------------------------------------------------------- YouTube
async fn yt_json(engine: &Engine, target: &str) -> Result<Value, String> {
    let out = engine
        .ytdlp()
        .args(["--flat-playlist", "-J", "--no-warnings", "--", target])
        .output()
        .await
        .map_err(|e| format!("Could not start yt-dlp: {e}"))?;
    if !out.status.success() {
        return Err(error_line(&String::from_utf8_lossy(&out.stderr)));
    }
    serde_json::from_slice(&out.stdout).map_err(|e| format!("Unexpected yt-dlp output: {e}"))
}

pub fn error_line(stderr: &str) -> String {
    stderr
        .lines()
        .rev()
        .find(|l| l.contains("ERROR"))
        .or_else(|| stderr.lines().rev().find(|l| !l.trim().is_empty()))
        .unwrap_or("Unknown error")
        .replace("ERROR: ", "")
        .chars()
        .take(220)
        .collect()
}

async fn youtube_search(engine: &Engine, q: &str) -> Result<SearchResult, String> {
    let info = yt_json(engine, &format!("ytsearch25:{q}")).await?;
    Ok(SearchResult {
        title: format!("Results for “{q}”"),
        tracks: entries(&info),
        collection: None,
    })
}

async fn youtube_url(engine: &Engine, url: &str) -> Result<SearchResult, String> {
    let info = yt_json(engine, url).await?;
    if info.get("entries").map(Value::is_array).unwrap_or(false) {
        let name = s(&info, "title");
        let name = if name.is_empty() { "Playlist".to_string() } else { name };
        return Ok(SearchResult {
            title: format!("Playlist: {name}"),
            tracks: entries(&info),
            collection: Some(name),
        });
    }
    let title = s(&info, "title");
    Ok(SearchResult {
        title: if title.is_empty() { "Video".into() } else { title },
        tracks: entry_to_track(&info).into_iter().collect(),
        collection: None,
    })
}

fn s(v: &Value, key: &str) -> String {
    v.get(key).and_then(Value::as_str).unwrap_or("").to_string()
}

fn entries(info: &Value) -> Vec<Track> {
    info.get("entries")
        .and_then(Value::as_array)
        .map(|a| a.iter().filter_map(entry_to_track).collect())
        .unwrap_or_default()
}

fn entry_to_track(e: &Value) -> Option<Track> {
    let title = s(e, "title");
    if title.is_empty() || title == "[Private video]" || title == "[Deleted video]" {
        return None;
    }
    let id = s(e, "id");
    let mut url = s(e, "webpage_url");
    if url.is_empty() {
        url = s(e, "url");
    }
    let is_yt = s(e, "ie_key").to_lowercase().contains("youtube")
        || s(e, "extractor").to_lowercase().contains("youtube")
        || url.contains("youtu");
    if !url.starts_with("http") && !id.is_empty() {
        url = format!("https://www.youtube.com/watch?v={id}");
    }
    let thumb = if is_yt && !id.is_empty() {
        Some(format!("https://i.ytimg.com/vi/{id}/mqdefault.jpg"))
    } else if !s(e, "thumbnail").is_empty() {
        Some(s(e, "thumbnail"))
    } else {
        e.get("thumbnails")
            .and_then(Value::as_array)
            .and_then(|a| a.last())
            .map(|t| s(t, "url"))
            .filter(|u| !u.is_empty())
    };
    let mut artist = s(e, "channel");
    if artist.is_empty() {
        artist = s(e, "uploader");
    }
    let mut t = Track::new(title, artist, "youtube");
    t.duration = e.get("duration").and_then(Value::as_f64).map(|d| d as u32);
    t.url = Some(url);
    t.thumbnail = thumb;
    Some(t)
}

// ----------------------------------------------------------------- Spotify
fn clean(s: &str) -> String {
    WS_RE.replace_all(&s.replace('\u{a0}', " "), " ").trim().to_string()
}

fn find_key<'a>(v: &'a Value, key: &str) -> Option<&'a Value> {
    match v {
        Value::Object(m) => {
            if let Some(x) = m.get(key).filter(|x| !x.is_null()) {
                return Some(x);
            }
            m.values().find_map(|x| find_key(x, key))
        }
        Value::Array(a) => a.iter().find_map(|x| find_key(x, key)),
        _ => None,
    }
}

fn cover(entity: &Value) -> Option<String> {
    let list = entity
        .pointer("/coverArt/sources")
        .or_else(|| entity.pointer("/visualIdentity/image"))?
        .as_array()?;
    let width = |i: &Value| {
        i.get("maxWidth")
            .or_else(|| i.get("width"))
            .and_then(Value::as_u64)
            .unwrap_or(0)
    };
    let mut imgs: Vec<&Value> = list.iter().collect();
    imgs.sort_by_key(|i| width(i));
    imgs.iter()
        .find(|i| width(i) >= 64)
        .or(imgs.first())
        .map(|i| s(i, "url"))
        .filter(|u| !u.is_empty())
}

/// Reads the public Spotify embed page (no login / API key needed).
async fn spotify(kind: &str, sid: &str) -> Result<SearchResult, String> {
    let client = reqwest::Client::builder()
        .user_agent(USER_AGENT)
        .timeout(std::time::Duration::from_secs(25))
        .build()
        .map_err(|e| e.to_string())?;
    let resp = client
        .get(format!("https://open.spotify.com/embed/{kind}/{sid}"))
        .header("Accept-Language", "en")
        .send()
        .await
        .map_err(|e| format!("Could not reach Spotify: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("Spotify returned HTTP {}", resp.status().as_u16()));
    }
    let html = resp.text().await.map_err(|e| e.to_string())?;
    let json = NEXT_DATA_RE
        .captures(&html)
        .ok_or("Could not read this Spotify link (page format changed?)")?;
    let data: Value = serde_json::from_str(&json[1]).map_err(|e| e.to_string())?;
    let entity = find_key(&data, "entity").ok_or("Spotify item not found – is the link public?")?;

    let mut name = clean(&s(entity, "name"));
    if name.is_empty() {
        name = clean(&s(entity, "title"));
    }
    if name.is_empty() {
        name = "Spotify".into();
    }
    let cover = cover(entity);
    let ms = |v: &Value| v.get("duration").and_then(Value::as_u64).map(|d| (d / 1000) as u32);

    if kind == "track" {
        let mut artists = entity
            .get("artists")
            .and_then(Value::as_array)
            .map(|a| a.iter().map(|x| clean(&s(x, "name"))).collect::<Vec<_>>().join(", "))
            .unwrap_or_default();
        if artists.is_empty() {
            artists = clean(&s(entity, "subtitle"));
        }
        let mut t = Track::new(name.clone(), artists, "spotify");
        t.duration = ms(entity);
        t.thumbnail = cover;
        return Ok(SearchResult {
            title: format!("Spotify track: {name}"),
            tracks: vec![t],
            collection: None,
        });
    }

    let tracks = entity
        .get("trackList")
        .and_then(Value::as_array)
        .map(|list| {
            list.iter()
                .filter_map(|it| {
                    let title = clean(&s(it, "title"));
                    if title.is_empty() {
                        return None;
                    }
                    let mut t = Track::new(title, clean(&s(it, "subtitle")), "spotify");
                    t.duration = ms(it);
                    t.thumbnail = cover.clone();
                    if kind == "album" {
                        t.album = Some(name.clone());
                    }
                    Some(t)
                })
                .collect()
        })
        .unwrap_or_default();

    Ok(SearchResult {
        title: format!("Spotify {kind}: {name}"),
        tracks,
        collection: Some(name),
    })
}
