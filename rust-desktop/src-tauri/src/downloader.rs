//! Downloading one track with yt-dlp and converting it to MP3.

use std::path::{Path, PathBuf};
use std::sync::atomic::{AtomicBool, Ordering};
use std::sync::Arc;

use once_cell::sync::Lazy;
use regex::Regex;
use tokio::io::{AsyncBufReadExt, AsyncReadExt, BufReader};
use tokio::process::Child;
use tokio::sync::Notify;

use crate::engine::Engine;
use crate::sources::{error_line, Track};

static BAD_CHARS: Lazy<Regex> = Lazy::new(|| Regex::new(r#"[<>:"/\\|?*\x00-\x1f]"#).unwrap());
static WS: Lazy<Regex> = Lazy::new(|| Regex::new(r"\s+").unwrap());

pub fn safe_filename(name: &str) -> String {
    let s = BAD_CHARS.replace_all(name, "");
    let s = WS.replace_all(&s, " ");
    let s: String = s.trim_matches(|c| c == ' ' || c == '.').chars().take(150).collect();
    let s = s.trim_end_matches(|c| c == ' ' || c == '.').to_string();
    if s.is_empty() {
        "track".into()
    } else {
        s
    }
}

#[derive(Default)]
pub struct Cancel {
    flag: AtomicBool,
    notify: Notify,
}

impl Cancel {
    pub fn cancel(&self) {
        self.flag.store(true, Ordering::SeqCst);
        self.notify.notify_one();
    }
    pub fn is_cancelled(&self) -> bool {
        self.flag.load(Ordering::SeqCst)
    }
}

pub enum DlError {
    Cancelled,
    Failed(String),
}

impl From<std::io::Error> for DlError {
    fn from(e: std::io::Error) -> Self {
        DlError::Failed(e.to_string())
    }
}

async fn kill_tree(child: &mut Child) {
    #[cfg(windows)]
    if let Some(pid) = child.id() {
        // yt-dlp starts ffmpeg as a child process – kill the whole tree.
        let _ = crate::engine::command("taskkill")
            .args(["/PID", &pid.to_string(), "/T", "/F"])
            .output()
            .await;
    }
    let _ = child.kill().await;
}

fn num(s: &str) -> Option<f64> {
    s.parse::<f64>().ok().filter(|v| *v > 0.0)
}

pub async fn download_track(
    engine: &Engine,
    track: &Track,
    folder: &Path,
    quality: &str,
    cancel: Arc<Cancel>,
    mut on: impl FnMut(f32, String),
) -> Result<(PathBuf, bool), DlError> {
    let name = safe_filename(&track.file_name());
    let target = folder.join(format!("{name}.mp3"));
    if target.exists() {
        return Ok((target, true));
    }
    tokio::fs::create_dir_all(folder).await?;

    let source = track
        .url
        .clone()
        .unwrap_or_else(|| format!("ytsearch1:{}", track.youtube_query()));
    let template = folder.join(format!("{}.%(ext)s", name.replace('%', "%%")));

    let mut cmd = engine.ytdlp();
    cmd.args(["-f", "bestaudio/best", "-x", "--audio-format", "mp3"])
        .arg("--audio-quality")
        .arg(format!("{quality}K"))
        .args([
            "--embed-thumbnail",
            "--convert-thumbnails",
            "jpg",
            "--add-metadata",
            "--no-playlist",
            "--no-mtime",
            "--newline",
            "--progress-template",
            "download:[PROG] %(progress.downloaded_bytes)s %(progress.total_bytes)s \
             %(progress.total_bytes_estimate)s %(progress.speed)s",
            "-o",
        ])
        .arg(&template)
        .arg("--")
        .arg(&source)
        .stdout(std::process::Stdio::piped())
        .stderr(std::process::Stdio::piped());

    on(-1.0, if track.url.is_none() { "Finding audio…".into() } else { "Starting…".into() });
    let mut child = cmd
        .spawn()
        .map_err(|e| DlError::Failed(format!("Could not start yt-dlp: {e}")))?;

    let mut stderr = child.stderr.take().expect("stderr");
    let err_task = tokio::spawn(async move {
        let mut buf = String::new();
        let _ = stderr.read_to_string(&mut buf).await;
        buf
    });

    let mut lines = BufReader::new(child.stdout.take().expect("stdout")).lines();
    loop {
        tokio::select! {
            line = lines.next_line() => {
                let Ok(Some(line)) = line else { break };
                if let Some(rest) = line.strip_prefix("[PROG] ") {
                    let p: Vec<&str> = rest.split_whitespace().collect();
                    let done = p.first().and_then(|s| num(s));
                    let total = p.get(1).and_then(|s| num(s)).or_else(|| p.get(2).and_then(|s| num(s)));
                    let speed = p.get(3).and_then(|s| num(s));
                    match (done, total) {
                        (Some(d), Some(t)) => {
                            let pct = (d / t * 100.0).min(99.0) as f32;
                            let sp = speed.map(|s| format!(" · {:.1} MB/s", s / 1_048_576.0)).unwrap_or_default();
                            on(pct, format!("Downloading {pct:.0}%{sp}"));
                        }
                        _ => on(-1.0, "Downloading…".into()),
                    }
                } else if line.contains("[ExtractAudio]") {
                    on(-1.0, "Converting to MP3…".into());
                } else if line.contains("[EmbedThumbnail]") {
                    on(-1.0, "Adding cover art…".into());
                } else if line.contains("[Metadata]") {
                    on(-1.0, "Writing tags…".into());
                }
            }
            _ = cancel.notify.notified() => {
                kill_tree(&mut child).await;
                cleanup(folder, &name, true).await;
                return Err(DlError::Cancelled);
            }
        }
    }

    let status = child.wait().await?;
    let err = err_task.await.unwrap_or_default();
    if cancel.is_cancelled() {
        cleanup(folder, &name, true).await;
        return Err(DlError::Cancelled);
    }
    if !status.success() {
        cleanup(folder, &name, false).await;
        return Err(DlError::Failed(error_line(&err)));
    }
    if !target.exists() {
        cleanup(folder, &name, false).await;
        return Err(DlError::Failed("MP3 file was not created (ffmpeg problem?)".into()));
    }
    if track.source == "spotify" {
        write_tags(&target, track);
    }
    on(100.0, "Done".into());
    Ok((target, false))
}

/// Clean ID3 tags for Spotify tracks (their YouTube match usually has a messy title).
fn write_tags(path: &Path, track: &Track) {
    use id3::{Tag, TagLike, Version};
    let mut tag = Tag::read_from_path(path).unwrap_or_else(|_| Tag::new());
    tag.set_title(&track.title);
    if !track.artist.is_empty() {
        tag.set_artist(&track.artist);
    }
    if let Some(album) = &track.album {
        tag.set_album(album);
    }
    let _ = tag.write_to_path(path, Version::Id3v24);
}

/// Remove leftovers (partial downloads, thumbnails) after a failure.
async fn cleanup(folder: &Path, name: &str, including_mp3: bool) {
    let prefix = format!("{name}.");
    let Ok(mut rd) = tokio::fs::read_dir(folder).await else { return };
    while let Ok(Some(e)) = rd.next_entry().await {
        let fname = e.file_name().to_string_lossy().to_string();
        if fname.starts_with(&prefix) && (including_mp3 || !fname.ends_with(".mp3")) {
            let _ = tokio::fs::remove_file(e.path()).await;
        }
    }
}
