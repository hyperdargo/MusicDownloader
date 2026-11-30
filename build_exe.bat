@echo off
REM Builds a standalone dist\MusicDownloader\MusicDownloader.exe (no Python needed to run it)
cd /d "%~dp0"
if not exist .venv ( py -3 -m venv .venv )
.venv\Scripts\python -m pip install -r requirements.txt pyinstaller
.venv\Scripts\pyinstaller --noconfirm --windowed --name MusicDownloader --collect-all imageio_ffmpeg main.py
echo.
echo Done: dist\MusicDownloader\MusicDownloader.exe
pause
