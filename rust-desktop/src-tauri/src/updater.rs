//! In-app updates from GitHub Releases.
//!
//! The Windows workflow publishes releases tagged `windows-v1.0.<run>` with one
//! `MusicDownloader-Setup-<version>-x64.exe`. We look for a newer tag, download that
//! installer to a temp folder, start it, and quit so it can replace the app.

use std::path::PathBuf;
use std::time::Duration;

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter};

const REPO: &str = "hyperdargo/MusicDownloader";
const TAG_PREFIX: &str = "windows-v";
const USER_AGENT: &str = "MusicDownloader-Desktop-Updater";
/// Installers are tens of MB; anything far beyond that is not ours.
const MAX_INSTALLER_BYTES: u64 = 600 * 1024 * 1024;

#[derive(Debug, Clone, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct UpdateInfo {
    pub current: String,
    pub version: String,
    pub url: String,
    pub size: u64,
    pub page: String,
}

#[derive(Deserialize)]
struct Release {
    tag_name: String,
    html_url: String,
    draft: bool,
    prerelease: bool,
    assets: Vec<Asset>,
}

#[derive(Deserialize)]
struct Asset {
    name: String,
    browser_download_url: String,
    size: u64,
}

/// "1.0.12" -> [1, 0, 12]. Unparsable parts count as 0.
fn parse_version(v: &str) -> Vec<u64> {
    v.trim()
        .trim_start_matches('v')
        .split('.')
        .map(|p| p.parse().unwrap_or(0))
        .collect()
}

fn is_newer(candidate: &str, current: &str) -> bool {
    parse_version(candidate) > parse_version(current)
}

fn client() -> Result<reqwest::Client, String> {
    reqwest::Client::builder()
        .user_agent(USER_AGENT)
        .connect_timeout(Duration::from_secs(15))
        .build()
        .map_err(|e| e.to_string())
}

/// Returns the newest Windows release if it is newer than the running app.
pub async fn check(current: &str) -> Result<Option<UpdateInfo>, String> {
    let url = format!("https://api.github.com/repos/{REPO}/releases?per_page=30");
    let resp = client()?
        .get(url)
        .header("Accept", "application/vnd.github+json")
        .timeout(Duration::from_secs(30))
        .send()
        .await
        .map_err(|e| format!("Could not reach GitHub: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("GitHub returned HTTP {}", resp.status().as_u16()));
    }
    let body = resp.text().await.map_err(|e| e.to_string())?;
    let releases: Vec<Release> = serde_json::from_str(&body).map_err(|e| format!("Unexpected reply from GitHub: {e}"))?;

    let best = releases
        .into_iter()
        .filter(|r| !r.draft && !r.prerelease && r.tag_name.starts_with(TAG_PREFIX))
        .filter_map(|r| {
            let version = r.tag_name[TAG_PREFIX.len()..].to_string();
            let asset = r.assets.into_iter().find(|a| {
                let n = a.name.to_ascii_lowercase();
                n.ends_with(".exe") && n.contains("setup")
            })?;
            Some((version, asset, r.html_url))
        })
        .max_by(|a, b| parse_version(&a.0).cmp(&parse_version(&b.0)));

    Ok(best.and_then(|(version, asset, page)| {
        is_newer(&version, current).then(|| UpdateInfo {
            current: current.to_string(),
            version,
            url: asset.browser_download_url,
            size: asset.size,
            page,
        })
    }))
}

/// Only accept installers from this repository's own release downloads.
fn validate_url(url: &str) -> Result<(), String> {
    let allowed = format!("https://github.com/{REPO}/releases/download/{TAG_PREFIX}");
    if url.starts_with(&allowed) && url.to_ascii_lowercase().ends_with(".exe") {
        Ok(())
    } else {
        Err("Refusing to download an installer from an unexpected address".into())
    }
}

/// Downloads the installer, emitting `update-progress` (0–100), and returns its path.
pub async fn download(app: &AppHandle, info: &UpdateInfo) -> Result<PathBuf, String> {
    validate_url(&info.url)?;
    if info.size == 0 || info.size > MAX_INSTALLER_BYTES {
        return Err("The update file has an unexpected size".into());
    }
    let dir = std::env::temp_dir().join("MusicDownloader-update");
    let _ = tokio::fs::remove_dir_all(&dir).await;
    tokio::fs::create_dir_all(&dir).await.map_err(|e| e.to_string())?;
    let path = dir.join(format!("MusicDownloader-Setup-{}.exe", info.version));

    let mut resp = client()?
        .get(&info.url)
        .send()
        .await
        .map_err(|e| format!("Download failed: {e}"))?;
    if !resp.status().is_success() {
        return Err(format!("Download failed: HTTP {}", resp.status().as_u16()));
    }

    let mut bytes: Vec<u8> = Vec::with_capacity(info.size as usize);
    let mut last_pct = -1i32;
    while let Some(chunk) = resp.chunk().await.map_err(|e| format!("Download failed: {e}"))? {
        bytes.extend_from_slice(&chunk);
        if bytes.len() as u64 > info.size {
            return Err("The update file is larger than GitHub said it would be".into());
        }
        let pct = (bytes.len() as f64 * 100.0 / info.size as f64) as i32;
        if pct != last_pct {
            last_pct = pct;
            let _ = app.emit("update-progress", pct);
        }
    }
    if bytes.len() as u64 != info.size {
        return Err("The update download was incomplete. Try again.".into());
    }
    tokio::fs::write(&path, &bytes).await.map_err(|e| e.to_string())?;
    Ok(path)
}

/// Starts the installer and exits so it can replace the running app.
pub fn launch_and_exit(app: &AppHandle, installer: PathBuf) -> Result<(), String> {
    std::process::Command::new(&installer)
        .spawn()
        .map_err(|e| format!("Could not start the installer: {e}"))?;
    app.exit(0);
    Ok(())
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn compares_versions_numerically() {
        assert!(is_newer("1.0.10", "1.0.9"));
        assert!(is_newer("1.1.0", "1.0.99"));
        assert!(!is_newer("1.0.1", "1.0.1"));
        assert!(!is_newer("1.0.0", "1.0.1"));
    }

    #[test]
    fn only_accepts_this_repos_windows_installers() {
        assert!(validate_url(
            "https://github.com/hyperdargo/MusicDownloader/releases/download/windows-v1.0.2/MusicDownloader-Setup-1.0.2-x64.exe"
        )
        .is_ok());
        assert!(validate_url("https://example.com/MusicDownloader-Setup.exe").is_err());
        assert!(validate_url(
            "https://github.com/someone/else/releases/download/windows-v1.0.2/x.exe"
        )
        .is_err());
        assert!(validate_url(
            "https://github.com/hyperdargo/MusicDownloader/releases/download/windows-v1.0.2/notes.txt"
        )
        .is_err());
    }
}
