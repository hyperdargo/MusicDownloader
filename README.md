# ♫ MusicDownloader

A desktop app for finding music and saving it as **MP3**. You can search by song or artist, or paste a link to a YouTube video or playlist, or a Spotify track, album or playlist.

![screenshot](docs/screenshot.png)

## Features

- **Search** YouTube by song name or artist, with thumbnails, channel and duration
- **Paste a link**:
  - YouTube video (`youtube.com/watch?v=…`, `youtu.be/…`, `music.youtube.com/…`)
  - YouTube playlist (`youtube.com/playlist?list=…`)
  - Spotify track, album or playlist (`open.spotify.com/…`). Spotify only provides the song list. The app finds each song on YouTube and downloads it from there.
- **Every download is saved as MP3**, with cover art and title, artist and album tags
- **Quality setting**: 320, 256, 192 or 128 kbps
- **Download one song, a selection, or a whole playlist.** Three downloads run at a time, each with its own progress bar and a cancel button.
- **Playlists and albums can go into their own subfolder**
- **Songs already in the folder are skipped**
- Your save folder and quality choice are remembered between runs
- **No ffmpeg install needed.** If ffmpeg isn't on your system, the app uses the copy bundled with `imageio-ffmpeg`.

## Run it

You need **Python 3.10 or newer** ([python.org](https://www.python.org/downloads/). On Windows, tick *"Add Python to PATH"* during install).

**Windows:** double-click `run.bat`.
**macOS / Linux:** run `./run.sh`.

The first start creates a `.venv` and installs the dependencies, which takes about a minute. Each later start also updates `yt-dlp` so downloads keep working when YouTube changes.

To run it manually:

```bash
pip install -r requirements.txt
python main.py
```

Files are saved to `Music/MusicDownloader` in your home folder by default. Click the 📁 button to change the folder.

## Build a standalone .exe (Windows)

Double-click `build_exe.bat`. It creates `dist\MusicDownloader\MusicDownloader.exe`, which runs without Python installed.

## Project layout

```
main.py                       entry point
musicdownloader/
  app.py                      main window
  widgets.py                  result cards, download cards, thumbnails
  workers.py                  background search and download jobs
  sources.py                  YouTube search and links, Spotify link reading
  downloader.py               yt-dlp + ffmpeg → MP3, tags, cover art
  theme.py                    dark theme
```

## Notes

- Spotify links are read from Spotify's public embed page, so no account or API key is needed. Very large playlists may only show their first ~100 songs.
- A Spotify song is matched by searching YouTube for "Artist - Title". The match is usually right, but not always.
- If downloads start failing, update yt-dlp with `pip install -U yt-dlp`. `run.bat` and `run.sh` already do this on every start.
- Only download music you have the right to download, and respect YouTube's and Spotify's terms and your local copyright laws.
