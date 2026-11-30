//! Locates (and keeps up to date) the bundled yt-dlp, ffmpeg and deno binaries.

use std::path::{Path, PathBuf};
use std::time::{Duration, SystemTime};

use tauri::{AppHandle, Emitter, Manager};
use tokio::process::Command;

#[derive(Debug, Clone)]
pub struct Engine {
    pub ytdlp: PathBuf,
    pub ffmpeg_dir: Option<PathBuf>,
    pub deno: Option<PathBuf>,
}

pub fn exe(name: &str) -> String {
    if cfg!(windows) {
        format!("{name}.exe")
    } else {
        name.to_string()
    }
}

/// A `Command` that never flashes a console window on Windows.
pub fn command(program: impl AsRef<std::ffi::OsStr>) -> Command {
    #[allow(unused_mut)]
    let mut c = Command::new(program);
    #[cfg(windows)]
    {
        const CREATE_NO_WINDOW: u32 = 0x0800_0000;
        c.creation_flags(CREATE_NO_WINDOW);
    }
    c.kill_on_drop(true);
    c
}

impl Engine {
    /// Base yt-dlp command with ffmpeg + JavaScript runtime wired up.
    pub fn ytdlp(&self) -> Command {
        let mut c = command(&self.ytdlp);
        if let Some(dir) = &self.ffmpeg_dir {
            c.arg("--ffmpeg-location").arg(dir);
        }
        if let Some(deno) = &self.deno {
            c.arg("--js-runtimes").arg(format!("deno:{}", deno.display()));
        }
        c.arg("--no-colors");
        c
    }
}

fn status(app: &AppHandle, msg: Option<&str>) {
    let _ = app.emit("engine-status", msg.map(|s| s.to_string()));
}

pub async fn prepare(app: AppHandle) -> Engine {
    status(&app, Some("Getting things ready…"));
    let res_bin = app
        .path()
        .resource_dir()
        .ok()
        .map(|d| d.join("bin"))
        .filter(|d| d.is_dir());

    let bundled = |name: &str| {
        res_bin
            .as_ref()
            .map(|d| d.join(exe(name)))
            .filter(|p| p.is_file())
    };

    let data = app
        .path()
        .app_local_data_dir()
        .unwrap_or_else(|_| std::env::temp_dir().join("MusicDownloader"))
        .join("engine");
    let _ = tokio::fs::create_dir_all(&data).await;

    // yt-dlp is copied to a writable folder so it can update itself.
    let ytdlp = match bundled("yt-dlp") {
        Some(src) => {
            let dst = data.join(exe("yt-dlp"));
            if !dst.exists() {
                let _ = tokio::fs::copy(&src, &dst).await;
            }
            if dst.exists() {
                maybe_update(&app, &dst, &data).await;
                dst
            } else {
                src
            }
        }
        None => PathBuf::from(exe("yt-dlp")), // dev mode: use the one on PATH
    };

    let engine = Engine {
        ytdlp,
        ffmpeg_dir: bundled("ffmpeg").and_then(|p| p.parent().map(Path::to_path_buf)),
        deno: bundled("deno"),
    };
    status(&app, None);
    engine
}

/// YouTube changes often – run `yt-dlp -U` at most once a day.
async fn maybe_update(app: &AppHandle, ytdlp: &Path, data: &Path) {
    let stamp = data.join("last-update");
    let fresh = std::fs::metadata(&stamp)
        .and_then(|m| m.modified())
        .ok()
        .and_then(|t| SystemTime::now().duration_since(t).ok())
        .map(|age| age < Duration::from_secs(24 * 3600))
        .unwrap_or(false);
    if fresh {
        return;
    }
    status(app, Some("Updating downloader engine…"));
    let run = command(ytdlp).arg("-U").output();
    if let Ok(Ok(out)) = tokio::time::timeout(Duration::from_secs(90), run).await {
        if out.status.success() {
            let _ = std::fs::write(&stamp, b"ok");
        }
    }
}

pub async fn version(engine: &Engine) -> String {
    match command(&engine.ytdlp).arg("--version").output().await {
        Ok(o) if o.status.success() => String::from_utf8_lossy(&o.stdout).trim().to_string(),
        _ => "not found".into(),
    }
}
