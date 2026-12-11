# DroidBridge Pro — Fire TV ADB-Tool (Android-App & Browser-Extension)

Komplette Überarbeitung in Version **3.0.0**: Die Android-App ist jetzt ein funktionsgleicher
Nachbau von **Easy Fire Tools** — Apps auf den Fire TV sideloaden, Dateien übertragen, Apps
verwalten und Aufgaben beenden, Screenshots/Videos erstellen und den Fire TV fernbedienen,
alles per WLAN-ADB direkt vom Handy, ohne PC.

## Inhalt

| Ordner | Beschreibung |
|---|---|
| `android-app/` | Die Android-App (Kotlin + Jetpack Compose). Details: [android-app/README.md](android-app/README.md) |
| `chrome-extension/` | Manifest-V3-Extension für **Chrome und Opera** (Konfiguration, Skripte, Bereinigungs-Erinnerung). Details: [chrome-extension/README.md](chrome-extension/README.md) |
| `.github/workflows/` | Baut APK + Extension-ZIP; veröffentlicht bei Tags ein Release |

## Schnellstart

1. Am Fire TV: **ADB-Debugging** + **Apps aus unbekannten Quellen** aktivieren
   (*Einstellungen → Mein Fire TV → Entwickleroptionen*; ggf. 7× auf den Gerätenamen unter *Info* drücken).
2. Android-App installieren, Handy und Fire TV im selben WLAN.
3. In der App auf dem Tab **Verbinden** die IP eintippen (oder *Netzwerk scannen*) und **Mit Fire TV verbinden** tippen.
4. Den **„Zulassen“-Dialog am Fire TV** mit der Fernbedienung bestätigen.

Danach: Tab **Sideload** → App wählen → auf dem Fire TV installieren. Fertig.

## Build (lokal)

```bash
cd android-app
./gradlew testDebugUnitTest assembleDebug
# APK: android-app/app/build/outputs/apk/debug/app-debug.apk (debug-signiert, direkt installierbar)
```

Benötigt JDK 17 + Android SDK 35. Für eine offiziell signierte Release-APK einen
Signing-Key in `android-app/app/build.gradle.kts` eintragen.

## Release-Downloads (GitHub)

Nach einem Push baut GitHub Actions die APK und die Extension-ZIP
(**Chrome/Opera-kompatibel**, Manifest V3) und stellt sie als Workflow-Artefakte bereit.
Beim Pushen eines Tags `v*` (z. B. `v3.0.0`) wird zusätzlich ein GitHub-Release mit beiden Dateien erstellt:

- `DroidBridge-Pro-v3.0.0.apk` (Debug-signierte Build-APK zum Sideloaden)
- `DroidBridge-Pro-Chrome-Opera-Extension-MV3.zip`

## Browser-Extension in Opera laden

`opera://extensions` → *Entwicklermodus* an → *Entpackte Erweiterung laden* → Ordner `chrome-extension` wählen.
Details: [chrome-extension/README.md](chrome-extension/README.md)
