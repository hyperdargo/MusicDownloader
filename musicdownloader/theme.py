BG = "#0e0e12"
SURFACE = "#17171d"
SURFACE_2 = "#202028"
SURFACE_3 = "#2a2a34"
BORDER = "#2c2c36"
TEXT = "#f3f3f6"
MUTED = "#9b9ba8"
ACCENT = "#1ed760"
ACCENT_HOVER = "#3be477"
ACCENT_TEXT = "#06140b"
YT_RED = "#ff4e45"
DANGER = "#ff6b6b"

STYLESHEET = f"""
* {{
    font-family: "Segoe UI", "Inter", "SF Pro Text", "Helvetica Neue", Arial, sans-serif;
    font-size: 13px;
    color: {TEXT};
}}
QMainWindow, QWidget#root {{ background: {BG}; }}
QToolTip {{ background: {SURFACE_3}; color: {TEXT}; border: 1px solid {BORDER}; padding: 4px; }}

QLabel#appTitle {{ font-size: 22px; font-weight: 700; }}
QLabel#appTitleAccent {{ font-size: 22px; font-weight: 700; color: {ACCENT}; }}
QLabel#muted, QLabel#hint {{ color: {MUTED}; }}
QLabel#sectionTitle {{ font-size: 15px; font-weight: 600; }}
QLabel#trackTitle {{ font-size: 14px; font-weight: 600; }}
QLabel#trackMeta {{ color: {MUTED}; font-size: 12px; }}
QLabel#badgeYT {{ color: {YT_RED}; font-size: 11px; font-weight: 700; }}
QLabel#badgeSP {{ color: {ACCENT}; font-size: 11px; font-weight: 700; }}
QLabel#emptyState {{ color: {MUTED}; font-size: 14px; }}

QFrame#panel {{
    background: {SURFACE};
    border: 1px solid {BORDER};
    border-radius: 14px;
}}
QFrame#card {{
    background: {SURFACE_2};
    border-radius: 10px;
}}
QFrame#card:hover {{ background: {SURFACE_3}; }}

QLineEdit#search {{
    background: {SURFACE_2};
    border: 2px solid {BORDER};
    border-radius: 24px;
    padding: 0 20px;
    min-height: 44px;
    font-size: 15px;
    selection-background-color: {ACCENT};
    selection-color: {ACCENT_TEXT};
}}
QLineEdit#search:focus {{ border-color: {ACCENT}; }}

QPushButton {{
    background: {SURFACE_3};
    border: 1px solid {BORDER};
    border-radius: 16px;
    padding: 7px 16px;
    font-weight: 600;
}}
QPushButton:hover {{ background: #34343f; }}
QPushButton:pressed {{ background: #3d3d4a; }}
QPushButton:disabled {{ color: #6a6a75; background: {SURFACE_2}; }}

QPushButton#primary {{
    background: {ACCENT};
    color: {ACCENT_TEXT};
    border: none;
    border-radius: 16px;
    padding: 8px 18px;
}}
QPushButton#primary:hover {{ background: {ACCENT_HOVER}; }}
QPushButton#primary:disabled {{ background: #1f5e36; color: #0b2a16; }}

QPushButton#searchBtn {{
    background: {ACCENT};
    color: {ACCENT_TEXT};
    border: none;
    border-radius: 24px;
    min-height: 48px;
    padding: 0 28px;
    font-size: 15px;
}}
QPushButton#searchBtn:hover {{ background: {ACCENT_HOVER}; }}
QPushButton#searchBtn:disabled {{ background: #1f5e36; color: #0b2a16; }}

QPushButton#rowDownload {{
    background: transparent;
    border: 1.5px solid {ACCENT};
    color: {ACCENT};
    min-width: 96px;
}}
QPushButton#rowDownload:hover {{ background: {ACCENT}; color: {ACCENT_TEXT}; }}
QPushButton#rowDownload:disabled {{ border-color: {BORDER}; color: {MUTED}; background: transparent; }}

QPushButton#ghost {{
    background: transparent;
    border: none;
    color: {MUTED};
    padding: 4px 8px;
}}
QPushButton#ghost:hover {{ color: {TEXT}; }}

QComboBox {{
    background: {SURFACE_3};
    border: 1px solid {BORDER};
    border-radius: 16px;
    padding: 6px 14px;
    min-width: 110px;
}}
QComboBox::drop-down {{ border: none; width: 22px; }}
QComboBox QAbstractItemView {{
    background: {SURFACE_2};
    border: 1px solid {BORDER};
    selection-background-color: {ACCENT};
    selection-color: {ACCENT_TEXT};
    outline: none;
}}

QCheckBox {{ spacing: 8px; }}
QCheckBox::indicator {{
    width: 18px; height: 18px;
    border-radius: 5px;
    border: 1.5px solid #555563;
    background: transparent;
}}
QCheckBox::indicator:hover {{ border-color: {ACCENT}; }}
QCheckBox::indicator:checked {{
    background: {ACCENT};
    border-color: {ACCENT};
}}

QProgressBar {{
    background: {SURFACE_3};
    border: none;
    border-radius: 3px;
    max-height: 6px;
    min-height: 6px;
}}
QProgressBar::chunk {{ background: {ACCENT}; border-radius: 3px; }}
QProgressBar#failed::chunk {{ background: {DANGER}; }}

QScrollArea, QScrollArea > QWidget > QWidget {{ background: transparent; border: none; }}
QScrollBar:vertical {{ background: transparent; width: 10px; margin: 2px; }}
QScrollBar::handle:vertical {{ background: #3a3a46; border-radius: 4px; min-height: 30px; }}
QScrollBar::handle:vertical:hover {{ background: #4a4a58; }}
QScrollBar::add-line, QScrollBar::sub-line, QScrollBar::add-page, QScrollBar::sub-page {{ height: 0; background: none; }}

QSplitter::handle {{ background: transparent; width: 14px; }}
QStatusBar {{ background: {BG}; color: {MUTED}; padding-left: 20px; }}
QStatusBar QLabel {{ color: {MUTED}; }}
QMessageBox {{ background: {SURFACE}; }}
"""
