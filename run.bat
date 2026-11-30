@echo off
cd /d "%~dp0"
if not exist .venv (
    echo First start: setting up, this takes a minute...
    py -3 -m venv .venv || python -m venv .venv
    .venv\Scripts\python -m pip install --upgrade pip
    .venv\Scripts\python -m pip install -r requirements.txt
)
.venv\Scripts\python -m pip install -q --upgrade yt-dlp
start "" .venv\Scripts\pythonw main.py
