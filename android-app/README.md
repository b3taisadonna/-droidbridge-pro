# DroidBridge Pro — Android-App (v3.0.0)

Komplette Überarbeitung als Funktionsclone von **Easy Fire Tools** (de.agondev.easyfiretools):
Fire TV / Android TV aus der Ferne verwalten — per WLAN-ADB (Port 5555), ohne PC.

## Funktionen (1:1 wie Easy Fire Tools)

| Easy-Fire-Tools-Funktion | Umsetzung in DroidBridge Pro |
|---|---|
| Mit Fire TV verbinden (Stecker-Button, IP in den Einstellungen) | Tab **Verbinden**: IP + Port, Verbinden/Trennen, Geräteinfo, Neu starten, Aufwecken |
| Netzwerkscan (Scan-Button oben) | **Netzwerk scannen**: durchsucht das eigene /24-WLAN nach adbd-Geräten auf Port 5555, Tippen zum Verbinden |
| Apps sideloaden | Tab **Sideload**: Apps dieses Handys (mit Icon, Größe, Suche) oder APK-Datei wählen → wird per ADB gepusht und mit `pm install -r` installiert |
| Dateimanager (Push/Pull, Ordner verwalten) | Tab **Dateien**: Verzeichnisse durchsuchen, hochladen, herunterladen (nach `Download/DroidBridge`), neuer Ordner, umbenennen, löschen |
| Apps deinstallieren | Tab **Apps**: installierte Apps auf dem TV listen, starten, beenden, Daten löschen, deinstallieren (auch System-Apps einblendbar) |
| Task-Manager | Tab **Apps → Laufende Aufgaben**: Prozesse (`ps -A`) listen und beenden, alle Caches leeren (`pm trim-caches`) |
| Screenshots erstellen | Tab **Aufzeichnen**: `screencap` → Vorschau, Galerie (`Bilder/DroidBridge`), Teilen/Öffnen |
| Videos aufnehmen | Tab **Aufzeichnen**: `screenrecord` mit Zeitlimit + Bitrate → wird heruntergeladen (`Download/DroidBridge`), Abspielen/Teilen |
| Einstellungen (FireTV-IP, Autoconnect, Hinweisdialoge, Temp-Datei löschen) | Zahnrad-Button: Bestätigungsdialoge, ADB-Hinweise, Autoconnect, Temp-APK löschen, Video-Bitrate |

Zusätzlich (wie bei vielen Easy-Fire-Tools-Nutzern üblich): Fernbedienung mit D-Pad,
Home/Zurück/Menü, Media-Tasten, Texteingabe und Touchpad (Tippen/Wischen) auf dem Tab *Aufzeichnen*.

## Voraussetzungen auf dem Fire TV

1. *Einstellungen → Mein Fire TV → Entwickleroptionen*: **ADB-Debugging** und **Apps aus unbekannten Quellen** aktivieren.
   (Fehlt der Menüpunkt: unter *Info* 7× auf den Gerätenamen drücken.)
2. Handy und Fire TV im **selben WLAN**.
3. In der App: *Verbinden* → IP eintippen oder *Netzwerk scannen* → **Mit Fire TV verbinden**.
   Beim ersten Mal erscheint am TV ein Dialog **„Zulassen“** — mit der Fernbedienung bestätigen
   (ggf. „Immer zulassen“ anhaken). Danach merkt sich der Fire TV den Schlüssel der App.

## Build

Erfordert JDK 17 und Android SDK (Platform 35).

```bash
cd android-app
./gradlew testDebugUnitTest assembleDebug   # APK: app/build/outputs/apk/debug/app-debug.apk
./gradlew assembleRelease                   # APK: app/build/outputs/apk/release/app-release-unsigned.apk
```

> Der lokale Build-Output `app-debug.apk` ist mit dem Debug-Key signiert und direkt installierbar.
> Für eine signierte Release-APK muss ein Signing-Key in `app/build.gradle.kts` hinterlegt werden.

## Technik

- **ADB-Protokoll**: [libadb-android](https://github.com/MuntashirAkon/libadb-android) (JitPack) —
  RSA-Schlüsselpaar + selbstsigniertes Zertifikat werden einmalig erzeugt und im app-internen
  Speicher abgelegt (BouncyCastle, `bcpkix`), dadurch muss der „Zulassen“-Dialog nur einmal bestätigt werden.
- **Sync-Protokoll** (`sync:`-Service für Push/Pull/List/Stat): eigene Implementierung in
  `adb/SyncClient.kt`, durch JVM-Unit-Tests abgesichert.
- **Shell**: eine persistente interaktive Shell mit Sentinel-Auswertung (echte Exit-Codes,
  keine EOF-Trickserei) in `adb/AdbRepository.kt`.
- **Netzwerk-Erkennung**: rohe ADB-`CNXN`-Probes auf Port 5555 (`adb/NetworkScanner.kt`).
- UI: Jetpack Compose / Material 3 (Deutsch), Orange-Farbschema wie das Original.

## Projektstruktur

```
app/src/main/java/de/droidbridge/pro/adb/
  MainActivity.kt          – Navigation (5 Tabs), Theme, Transfer-Dialog
  adb/
    DroidBridgeAdbManager.kt – libadb-Anbindung, Schlüssel/Zertifikat
    AdbRepository.kt         – Connect, Shell, Pakete, Tasks, Dateien, Install, Screenshot/Video, Remote-Input
    SyncClient.kt            – sync:-Protokoll (STAT/LIST/RECV/SEND)
    NetworkScanner.kt        – /24-Scan auf Port 5555
  data/
    Models.kt, Parsers.kt, SettingsStore.kt, LocalFiles.kt
  ui/
    MainViewModel.kt, ConnectScreen.kt, SideloadScreen.kt, FilesScreen.kt,
    AppsScreen.kt, MediaScreen.kt, SettingsScreen.kt, Components.kt
app/src/test/...           – Parser-, Sync- und Scanner-Tests
```
