# DroidBridge Pro — Browser-Extension (Manifest V3, Chrome & Opera)

Companion-Extension für WLAN-ADB-Konfiguration, Speicherbereinigung und Schnell-Skripte.
Läuft in **Google Chrome** und **Opera** (inkl. Opera Neon/GX) — sie nutzt nur Standard-APIs
der Manifest-V3-Plattform (`chrome.storage`, `chrome.alarms`, `chrome.notifications`),
die Opera wie Chrome unterstützt. Es gibt keine browser-spezifischen Eigenheiten und
keine Abhängigkeit von der Chrome Web Store-spezifischen „side panel“-API.

## Enthaltene Dateien

| Datei | Zweck |
|---|---|
| `manifest.json` | Manifest V3, Icons (16/32/48/128), `options_ui` |
| `popup.html` / `popup.js` / `style.css` | Klick auf das Toolbar-Icon: Gerät, `adb connect`-Befehl, Skripte, Status |
| `options.html` / `options.js` | Einstellungen: Fire-TV-IP, Port, Bezeichnung, Bereinigungs-Intervall |
| `background.js` | Service Worker: Standardwerte pflegen, Bereinigungs-Alarm planen, Benachrichtigung |
| `icons/icon16.png` … `icon128.png` | Plug-Symbol in Orange (#F57C00) |

## Installation in Opera

1. Opera öffnen → `opera://extensions` aufrufen.
2. Oben rechts **„Entwicklermodus“** aktivieren.
3. **„Entpackte Erweiterung laden“** → Ordner `chrome-extension` auswählen.
4. Das DroidBridge-Symbol erscheint in der Toolbar (ggf. über das Puzzle-Icon oben rechts anheften).
5. Auf das Symbol klicken → **„Einstellungen öffnen“** → Fire-TV-IP und Port eintragen und speichern.

Alternativ: Release-ZIP herunterladen, entpacken und wie oben Schritt 3 den entpackten Ordner laden.

> Hinweis: Opera lädt MV3-Extensions lokal wie Chrome. Es ist kein Opera-Add-ons-Konto nötig.
> Die eigentliche ADB-Verbindung zum Fire TV baut die Android-App auf — die Extension verwaltet
> Konfiguration, Skriptliste und die Bereinigungs-Erinnerung.

## Installation in Chrome

1. Chrome öffnen → `chrome://extensions`.
2. **„Entwicklermodus“** aktivieren.
3. **„Entpackte Erweiterung laden“** → Ordner `chrome-extension` auswählen.
