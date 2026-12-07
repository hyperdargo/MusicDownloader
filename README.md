<div align="center">

<img src="docs/logo.svg" width="110" alt="MusicDownloader logo"/>

# MusicDownloader

**Search any song, or paste a YouTube or Spotify link, and save it as an MP3 with cover art and tags.**

<p>
  <img src="https://img.shields.io/badge/Rust-Tauri%202-000000?style=for-the-badge&logo=rust&logoColor=white" alt="Rust + Tauri"/>
  <img src="https://img.shields.io/badge/Kotlin-Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white" alt="Kotlin + Compose"/>
  <img src="https://img.shields.io/badge/Python-PySide6-3776AB?style=for-the-badge&logo=python&logoColor=white" alt="Python + PySide6"/>
  <img src="https://img.shields.io/badge/Output-MP3-1ED760?style=for-the-badge&logo=musicbrainz&logoColor=black" alt="MP3"/>
  <img src="https://img.shields.io/badge/License-MIT-f5c542?style=for-the-badge" alt="MIT License"/>
</p>
<p>
  <a href="https://github.com/hyperdargo/MusicDownloader/actions/workflows/windows-desktop.yml"><img src="https://github.com/hyperdargo/MusicDownloader/actions/workflows/windows-desktop.yml/badge.svg" alt="Windows build"/></a>
  <a href="https://github.com/hyperdargo/MusicDownloader/actions/workflows/android.yml"><img src="https://github.com/hyperdargo/MusicDownloader/actions/workflows/android.yml/badge.svg" alt="Android build"/></a>
</p>
<p>
  <img src="https://img.shields.io/badge/Windows-0078D6?style=flat-square&logo=windows&logoColor=white" alt="Windows"/>
  <img src="https://img.shields.io/badge/macOS-000000?style=flat-square&logo=apple&logoColor=white" alt="macOS"/>
  <img src="https://img.shields.io/badge/Linux-FCC624?style=flat-square&logo=linux&logoColor=black" alt="Linux"/>
  <img src="https://img.shields.io/badge/Android-3DDC84?style=flat-square&logo=android&logoColor=white" alt="Android"/>
  <img src="https://img.shields.io/badge/Rust-000000?style=flat-square&logo=rust&logoColor=white" alt="Rust"/>
  <img src="https://img.shields.io/badge/YouTube-FF0000?style=flat-square&logo=youtube&logoColor=white" alt="YouTube"/>
  <img src="https://img.shields.io/badge/Spotify-1DB954?style=flat-square&logo=spotify&logoColor=white" alt="Spotify"/>
</p>

[Download](#%EF%B8%8F-download) •
[Features](#-features) •
[Windows (Rust)](#-windows-installer-rust) •
[Android](#-android-app) •
[Python](#-python-app-windows--macos--linux) •
[How to use](#-how-to-use) •
[How it works](#%EF%B8%8F-how-it-works) •
[Build](#-build-a-standalone-exe-python-version) •
[FAQ](#-faq--troubleshooting)

<br/>

<img src="docs/rust-desktop.png" alt="MusicDownloader screenshot" width="900"/>

</div>

---

## ⬇️ Download

There are **three apps** with the same features. Pick the one for your device:

<table>
<tr>
<th width="33%">🪟 Windows</th>
<th width="33%">📱 Android</th>
<th width="33%">🐍 Windows / macOS / Linux</th>
</tr>
<tr>
<td align="center" valign="top">
<b>Rust desktop app</b><br/><sub>Recommended for Windows</sub><br/><br/>
<a href="https://github.com/hyperdargo/MusicDownloader/releases?q=windows&expanded=true"><img src="https://img.shields.io/badge/Download-.exe%20Installer-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Windows installer"/></a>
<br/><br/><sub>Normal installer, no admin needed.<br/>yt-dlp, ffmpeg and deno included.</sub>
</td>
<td align="center" valign="top">
<b>Android app</b><br/><sub>Android 8.0+</sub><br/><br/>
<a href="https://github.com/hyperdargo/MusicDownloader/releases/latest/download/MusicDownloader-arm64-v8a.apk"><img src="https://img.shields.io/badge/Download-APK-3DDC84?style=for-the-badge&logo=android&logoColor=white" alt="Android APK"/></a>
<br/><br/><sub>Share links from YouTube / Spotify<br/>straight into the app.</sub>
</td>
<td align="center" valign="top">
<b>Python app</b><br/><sub>Runs anywhere Python runs</sub><br/><br/>
<a href="#-quick-start"><img src="https://img.shields.io/badge/Run-from%20source-3776AB?style=for-the-badge&logo=python&logoColor=white" alt="Python"/></a>
<br/><br/><sub>Double-click <code>run.bat</code> / <code>run.sh</code>.</sub>
</td>
</tr>
</table>

> [!TIP]
> On Windows, if SmartScreen shows *"Windows protected your PC"*, click **More info → Run anyway**. The installer isn't code-signed.
> On Android, allow **Install unknown apps** when asked.

---

## ✨ Features

<table>
<tr>
<td width="50%" valign="top">

### 🔍 Find music
- Search YouTube by **song name or artist**
- Paste a **YouTube video** or **playlist** link
- Paste a **Spotify track, album or playlist** link
- Results show the thumbnail, artist or channel, and length

</td>
<td width="50%" valign="top">

### ⬇️ Download
- Download **one song**, the ones you **select**, or a **whole playlist**
- **3 downloads at once**, each with live progress and speed
- **Cancel** any download, or **retry** one that failed
- Songs **already in the folder are skipped**

</td>
</tr>
<tr>
<td width="50%" valign="top">

### 🎧 Always MP3
- Every file is converted to **MP3**
- Choose **320 / 256 / 192 / 128 kbps**
- **Cover art** embedded in the file
- **Title, artist and album** tags written for you

</td>
<td width="50%" valign="top">

### 🗂️ Organised
- Choose any **save folder** (the app remembers it)
- Playlists and albums can go into **their own subfolder**
- Clean file names such as `Artist - Title.mp3`
- **📂 Show in folder** button for every finished download

</td>
</tr>
</table>

> [!TIP]
> **You don't need to install ffmpeg.** If ffmpeg isn't already on your computer, the app uses a copy bundled with the `imageio-ffmpeg` Python package.

---

## 🪟 Windows installer (Rust)

A native Windows version written in **Rust** with **[Tauri](https://tauri.app)** is in [`rust-desktop/`](rust-desktop). It comes as a normal `.exe` installer and needs no Python.

<p>
  <a href="https://github.com/hyperdargo/MusicDownloader/releases?q=windows&expanded=true">
    <img src="https://img.shields.io/badge/Download-Windows%20Installer-0078D6?style=for-the-badge&logo=windows&logoColor=white" alt="Download Windows installer"/>
  </a>
</p>

1. Open **[Releases](https://github.com/hyperdargo/MusicDownloader/releases?q=windows&expanded=true)** and download **`MusicDownloader-Setup-…-x64.exe`** from the newest **🪟 Windows** release.
2. Run it. It installs for your user account (no admin needed) and adds Start-menu and desktop shortcuts.
3. If SmartScreen shows *"Windows protected your PC"*, click **More info → Run anyway**. The installer isn't code-signed.

**Why use the Rust version?**
- ⚡ **Small and fast**: a native Rust backend with the system WebView2. No Python runtime.
- 📦 **Everything is included**: yt-dlp, ffmpeg and deno (the JavaScript runtime yt-dlp needs for YouTube).
- 🔄 **yt-dlp updates itself** once a day.
- Same features as the Python app: search, YouTube and Spotify links, MP3 with cover art and tags, quality setting, three parallel downloads, cancel and retry, and playlist subfolders.

<details>
<summary><b>Build it yourself</b></summary>

You need [Rust](https://rustup.rs), [Node.js](https://nodejs.org) and, on Windows, the WebView2 runtime (already on Windows 10/11).

```bash
cd rust-desktop
npm install
# put yt-dlp.exe, ffmpeg.exe, ffprobe.exe, deno.exe into src-tauri/bin/
npx tauri build          # installer → src-tauri/target/release/bundle/nsis/
npx tauri dev            # run in development mode (uses yt-dlp/ffmpeg from PATH)
```

GitHub Actions builds the installer automatically ([`.github/workflows/windows-desktop.yml`](.github/workflows/windows-desktop.yml)).
</details>

---

## 📱 Android app

There's also a native Android app in [`android/`](android), built with Kotlin and Jetpack Compose. It works the same way as the desktop app: search, paste a YouTube or Spotify link, and save as MP3 with cover art.

<p>
  <a href="https://github.com/hyperdargo/MusicDownloader/releases/latest">
    <img src="https://img.shields.io/badge/Download-APK-1ED760?style=for-the-badge&logo=android&logoColor=black" alt="Download APK"/>
  </a>
</p>

1. Open **[Releases → latest](https://github.com/hyperdargo/MusicDownloader/releases/latest)** on your phone.
2. Download **`MusicDownloader-arm64-v8a.apk`**, which fits almost every phone. `universal` works on any phone but is a bigger download.
3. Open the file and allow **Install unknown apps** if Android asks. Android 8.0 or newer is required.

**Android extras:**
- 📤 **Share to download**: in the YouTube or Spotify app, tap **Share → MusicDownloader** and the song or playlist opens in the app.
- 🔔 **Downloads keep running in the background**, with a progress notification.
- 📂 **Files are saved to `Music/MusicDownloader`**, so they show up in any music player.
- 🔄 **The download engine updates itself** once a day, so it keeps up with YouTube changes.
- 🎧 **Built-in player**: library, queue, seek, next/previous, shuffle, repeat, volume, a now-playing sheet, and headset/lock-screen/media-key controls. It remembers the song and position, and keeps playing in the background.
- 📴 **Plays offline**: the Library tab lists every downloaded MP3 with its folder and total size, and plays them with no connection. A missing or corrupt file is skipped with a message instead of stopping the queue.

> [!NOTE]
> GitHub Actions builds the APK automatically ([`.github/workflows/android.yml`](.github/workflows/android.yml)) on every change to `android/`. To build it yourself, open `android/` in Android Studio, or run `./gradlew assembleRelease`.

---

## 🐍 Python app (Windows / macOS / Linux)

<img src="docs/screenshot.png" alt="Python desktop app" width="760"/>

You need **[Python 3.10 or newer](https://www.python.org/downloads/)**. On Windows, tick **"Add Python to PATH"** during install.

```bash
git clone https://github.com/hyperdargo/MusicDownloader.git
cd MusicDownloader
```

| OS | Start the app |
|---|---|
| 🪟 **Windows** | Double-click **`run.bat`** |
| 🍎 **macOS** / 🐧 **Linux** | Run **`./run.sh`** |

The first start creates a private virtual environment (`.venv`) and installs everything, which takes about a minute. Each later start also updates **yt-dlp** so downloads keep working when YouTube changes.

<details>
<summary><b>Manual setup (for developers)</b></summary>

```bash
python -m venv .venv
# Windows:  .venv\Scripts\activate
# mac/Linux: source .venv/bin/activate
pip install -r requirements.txt
python main.py          # or: python -m musicdownloader
```

</details>

---

## 🎵 How to use

1. **Type a song or artist name**, or **paste a link**, then press <kbd>Enter</kbd>.
2. Click **`↓ MP3`** on a song to download it, or tick several songs (or **Select all**) and click **Download selected**.
3. Watch progress in the **Downloads** panel on the right.
4. Click **📂** on a finished download to open its folder.

**Links you can paste:**

| Source | Example | What you get |
|---|---|---|
| YouTube video | `https://www.youtube.com/watch?v=…` · `https://youtu.be/…` | That song |
| YouTube Music | `https://music.youtube.com/watch?v=…` | That song |
| YouTube playlist | `https://www.youtube.com/playlist?list=…` | Every song in the playlist |
| Spotify track | `https://open.spotify.com/track/…` | That song |
| Spotify album | `https://open.spotify.com/album/…` | Every song on the album |
| Spotify playlist | `https://open.spotify.com/playlist/…` | Every song in the playlist |

**Settings** (top bar, saved between runs):
- 🎚️ **Quality**: 320 kbps is the default and gives the best sound. 128 kbps gives the smallest files.
- 📁 **Save folder**: defaults to `~/Music/MusicDownloader`.

---

## ⚙️ How it works

```mermaid
flowchart LR
    A([🔍 Search text / link]) --> B{What is it?}
    B -- song name --> C[YouTube search]
    B -- YouTube link --> D[Video / playlist info]
    B -- Spotify link --> E[Read public Spotify<br/>embed page → song list]
    E --> F[Find each song<br/>on YouTube]
    C --> G[⬇️ Download best audio<br/>with yt-dlp]
    D --> G
    F --> G
    G --> H[🎛️ ffmpeg → MP3<br/>chosen bitrate]
    H --> I[🖼️ Embed cover art<br/>🏷️ Write tags]
    I --> J([💾 Artist - Title.mp3])
```

- **Spotify** only provides the song list (title, artist, album). Spotify audio is DRM-protected, so the app searches YouTube for `Artist - Title`, downloads the best match, and tags the MP3 with the Spotify details. No Spotify account or API key is needed.
- **All network work runs in background threads**, so the window never freezes.

---

## 📦 Build a standalone `.exe` (Python version)

On Windows, double-click **`build_exe.bat`**. It uses PyInstaller to create:

```
dist\MusicDownloader\MusicDownloader.exe
```

Zip the `dist\MusicDownloader` folder and share it. It runs on Windows without Python installed.

---

## 🗂️ Project structure

```
MusicDownloader/
├── main.py                  # Entry point
├── run.bat / run.sh         # One-click launchers (set up the venv on first start)
├── build_exe.bat            # Build a standalone Windows .exe
├── requirements.txt
├── docs/                    # Logo + screenshot
├── rust-desktop/            # 🪟 Rust + Tauri desktop app (Windows installer)
│   ├── ui/                  # HTML / CSS / JS interface
│   └── src-tauri/src/       # Rust: engine.rs, sources.rs, downloader.rs, lib.rs
├── android/                 # 📱 Android app (Kotlin + Jetpack Compose)
│   └── app/src/main/java/com/hyperdargo/musicdownloader/
│       ├── ui/MainScreen.kt # Search, downloads & settings screens
│       ├── Sources.kt       # YouTube / Spotify lookup
│       ├── Downloader.kt    # yt-dlp + ffmpeg → MP3
│       ├── DownloadQueue.kt # Parallel download queue
│       └── DownloadService.kt # Background downloads + notification
└── musicdownloader/
    ├── app.py               # Main window & app logic
    ├── widgets.py           # Result cards, download cards, thumbnails
    ├── workers.py           # Background search & download jobs
    ├── sources.py           # YouTube search/links + Spotify link reader
    ├── downloader.py        # yt-dlp + ffmpeg → MP3, tags, cover art
    └── theme.py             # Dark theme
```

**Windows (Rust):** Rust · Tauri 2 · Tokio · reqwest · id3 · yt-dlp · ffmpeg · deno

**Android:** Kotlin · Jetpack Compose · Material 3 · [youtubedl-android](https://github.com/JunkFood02/youtubedl-android) · Coil · OkHttp

**Desktop built with:** [PySide6](https://doc.qt.io/qtforpython/) · [yt-dlp](https://github.com/yt-dlp/yt-dlp) · [ffmpeg](https://ffmpeg.org/) via [imageio-ffmpeg](https://github.com/imageio/imageio-ffmpeg) · [mutagen](https://github.com/quodlibet/mutagen) · [requests](https://requests.readthedocs.io/)

---

## ❓ FAQ / Troubleshooting

<details>
<summary><b>Downloads suddenly fail with "Sign in to confirm", "HTTP 403" or similar</b></summary>

YouTube changes often. Update yt-dlp:

```bash
pip install -U yt-dlp
```

`run.bat` and `run.sh` already do this every time the app starts.
</details>

<details>
<summary><b>A Spotify song downloaded the wrong version</b></summary>

Spotify songs are matched on YouTube by `Artist - Title`, which is usually right but not always. Search for the song by name in the app and pick the exact video you want.
</details>

<details>
<summary><b>My Spotify playlist only shows about 100 songs</b></summary>

The app reads Spotify's public embed page, which lists up to about 100 songs. For bigger playlists, split them into smaller ones, or use a YouTube playlist instead.
</details>

<details>
<summary><b>"ffmpeg not found" or "MP3 file was not created"</b></summary>

Reinstall the bundled ffmpeg with `pip install -U imageio-ffmpeg`, or install ffmpeg on your system (`winget install ffmpeg`, `brew install ffmpeg` or `sudo apt install ffmpeg`).
</details>

<details>
<summary><b>The app window doesn't open on Linux</b></summary>

Install the Qt system libraries, for example `sudo apt install libegl1 libxkbcommon0 libxcb-cursor0`.
</details>

---

## 🛣️ Roadmap

- [ ] Built-in audio preview before downloading
- [ ] Download history
- [ ] Light theme
- [ ] Optional formats (M4A / FLAC / OPUS)

---

## ⚖️ Disclaimer

This project is for **personal and educational use**. Only download content you have the right to download, and respect the Terms of Service of YouTube and Spotify and the copyright laws in your country. The authors are not responsible for how this software is used.

## 📄 License

Released under the [MIT License](LICENSE).

<div align="center">
<br/>
Made with 💚 by <a href="https://github.com/hyperdargo">hyperdargo</a>
<br/><br/>
⭐ <b>If you like it, give the repo a star!</b> ⭐
</div>
