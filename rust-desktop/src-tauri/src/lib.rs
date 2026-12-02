mod downloader;
mod engine;
mod sources;
mod updater;

use std::collections::HashMap;
use std::path::PathBuf;
use std::sync::atomic::{AtomicU64, Ordering};
use std::sync::Arc;

use serde::{Deserialize, Serialize};
use tauri::{AppHandle, Emitter, Manager, State};
use tauri_plugin_dialog::DialogExt;
use tauri_plugin_opener::OpenerExt;
use tokio::sync::{Mutex, OnceCell, Semaphore};

use downloader::{Cancel, DlError};
use engine::Engine;
use sources::{SearchResult, Track};

const MAX_PARALLEL: usize = 3;

#[derive(Debug, Clone, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct Settings {
    pub folder: String,
    pub quality: String,
    pub subfolder: bool,
}

#[derive(Clone, Serialize)]
#[serde(rename_all = "camelCase")]
struct DlEvent {
    id: u64,
    track: Option<Track>,
    state: &'static str, // queued | running | done | existed | failed | cancelled
    progress: f32,
    status: String,
    path: Option<String>,
}

static ENGINE: OnceCell<Engine> = OnceCell::const_new();

struct AppState {
    settings: Mutex<Settings>,
    jobs: Mutex<HashMap<u64, Arc<Cancel>>>,
    sem: Arc<Semaphore>,
    next_job: AtomicU64,
    /// Last update found by `check_update`; `install_update` only installs this one.
    update: Mutex<Option<updater::UpdateInfo>>,
}

/// yt-dlp / ffmpeg / deno, prepared once (first call waits for it).
async fn engine(app: &AppHandle) -> &'static Engine {
    ENGINE.get_or_init(|| engine::prepare(app.clone())).await
}

fn settings_path(app: &AppHandle) -> Option<PathBuf> {
    app.path().app_config_dir().ok().map(|d| d.join("settings.json"))
}

fn load_settings(app: &AppHandle) -> Settings {
    let default_folder = app
        .path()
        .audio_dir()
        .or_else(|_| app.path().home_dir())
        .map(|d| d.join("MusicDownloader"))
        .unwrap_or_else(|_| PathBuf::from("MusicDownloader"));
    let default = Settings {
        folder: default_folder.to_string_lossy().to_string(),
        quality: "320".into(),
        subfolder: true,
    };
    settings_path(app)
        .and_then(|p| std::fs::read_to_string(p).ok())
        .and_then(|s| serde_json::from_str(&s).ok())
        .unwrap_or(default)
}

// ------------------------------------------------------------------ commands
#[tauri::command]
async fn engine_info(app: AppHandle) -> String {
    let e = engine(&app).await;
    engine::version(e).await
}

#[tauri::command]
async fn search(app: AppHandle, query: String) -> Result<SearchResult, String> {
    let e = engine(&app).await;
    sources::resolve(e, &query).await
}

#[tauri::command]
async fn get_settings(state: State<'_, AppState>) -> Result<Settings, String> {
    Ok(state.settings.lock().await.clone())
}

#[tauri::command]
async fn set_settings(app: AppHandle, state: State<'_, AppState>, settings: Settings) -> Result<(), String> {
    *state.settings.lock().await = settings.clone();
    if let Some(p) = settings_path(&app) {
        if let Some(dir) = p.parent() {
            let _ = std::fs::create_dir_all(dir);
        }
        let _ = std::fs::write(p, serde_json::to_string_pretty(&settings).unwrap_or_default());
    }
    Ok(())
}

#[tauri::command]
async fn pick_folder(app: AppHandle, current: String) -> Option<String> {
    let (tx, rx) = tokio::sync::oneshot::channel();
    app.dialog()
        .file()
        .set_title("Save MP3 files to…")
        .set_directory(current)
        .pick_folder(move |f| {
            let _ = tx.send(f.and_then(|p| p.into_path().ok()));
        });
    rx.await.ok().flatten().map(|p| p.to_string_lossy().to_string())
}

#[tauri::command]
async fn download(
    app: AppHandle,
    state: State<'_, AppState>,
    tracks: Vec<Track>,
    collection: Option<String>,
) -> Result<(), String> {
    let settings = state.settings.lock().await.clone();
    let mut folder = PathBuf::from(&settings.folder);
    if let (Some(c), true) = (collection, settings.subfolder) {
        folder.push(downloader::safe_filename(&c));
    }

    for track in tracks {
        let id = state.next_job.fetch_add(1, Ordering::Relaxed);
        let cancel = Arc::new(Cancel::default());
        state.jobs.lock().await.insert(id, cancel.clone());
        let _ = app.emit("dl", DlEvent {
            id,
            track: Some(track.clone()),
            state: "queued",
            progress: -1.0,
            status: "Waiting in queue…".into(),
            path: None,
        });

        let app = app.clone();
        let folder = folder.clone();
        let quality = settings.quality.clone();
        let sem = state.sem.clone();
        tauri::async_runtime::spawn(async move {
            let emit = |state: &'static str, progress: f32, status: String, path: Option<String>| {
                let _ = app.emit("dl", DlEvent { id, track: None, state, progress, status, path });
            };
            let _permit = sem.acquire_owned().await;
            let result = if cancel.is_cancelled() {
                Err(DlError::Cancelled)
            } else {
                emit("running", -1.0, "Starting…".into(), None);
                let e = engine(&app).await;
                downloader::download_track(e, &track, &folder, &quality, cancel.clone(), |p, s| {
                    emit("running", p, s, None)
                })
                .await
            };
            match result {
                Ok((path, existed)) => emit(
                    if existed { "existed" } else { "done" },
                    100.0,
                    if existed { "Already in folder ✓".into() } else { "Saved as MP3 ✓".into() },
                    Some(path.to_string_lossy().to_string()),
                ),
                Err(DlError::Cancelled) => emit("cancelled", 0.0, "Cancelled".into(), None),
                Err(DlError::Failed(msg)) => emit("failed", 0.0, format!("Failed: {msg}"), None),
            }
            app.state::<AppState>().jobs.lock().await.remove(&id);
        });
    }
    Ok(())
}

#[tauri::command]
async fn cancel(state: State<'_, AppState>, id: u64) -> Result<(), String> {
    if let Some(c) = state.jobs.lock().await.get(&id) {
        c.cancel();
    }
    Ok(())
}

#[tauri::command]
fn reveal(app: AppHandle, path: String) -> Result<(), String> {
    app.opener().reveal_item_in_dir(path).map_err(|e| e.to_string())
}

#[tauri::command]
fn open_folder(app: AppHandle, path: String) -> Result<(), String> {
    let _ = std::fs::create_dir_all(&path);
    app.opener().open_path(path, None::<&str>).map_err(|e| e.to_string())
}

#[tauri::command]
async fn check_update(app: AppHandle, state: State<'_, AppState>) -> Result<Option<updater::UpdateInfo>, String> {
    let current = app.package_info().version.to_string();
    let found = updater::check(&current).await?;
    *state.update.lock().await = found.clone();
    Ok(found)
}

#[tauri::command]
async fn install_update(app: AppHandle, state: State<'_, AppState>) -> Result<(), String> {
    let info = state.update.lock().await.clone().ok_or("No update to install")?;
    let active = state.jobs.lock().await.len();
    if active > 0 {
        return Err(format!("Wait for the {active} running download(s) to finish first"));
    }
    let installer = updater::download(&app, &info).await?;
    updater::launch_and_exit(&app, installer)
}

#[tauri::command]
fn open_url(app: AppHandle, url: String) -> Result<(), String> {
    app.opener().open_url(url, None::<&str>).map_err(|e| e.to_string())
}

pub fn run() {
    tauri::Builder::default()
        .plugin(tauri_plugin_dialog::init())
        .plugin(tauri_plugin_opener::init())
        .setup(|app| {
            let handle = app.handle().clone();
            app.manage(AppState {
                settings: Mutex::new(load_settings(&handle)),
                jobs: Mutex::new(HashMap::new()),
                sem: Arc::new(Semaphore::new(MAX_PARALLEL)),
                next_job: AtomicU64::new(1),
                update: Mutex::new(None),
            });
            // Prepare yt-dlp / ffmpeg in the background right away.
            tauri::async_runtime::spawn(async move {
                engine(&handle).await;
            });
            Ok(())
        })
        .invoke_handler(tauri::generate_handler![
            engine_info,
            search,
            get_settings,
            set_settings,
            pick_folder,
            download,
            cancel,
            reveal,
            open_folder,
            open_url,
            check_update,
            install_update
        ])
        .run(tauri::generate_context!())
        .expect("error while running MusicDownloader");
}
