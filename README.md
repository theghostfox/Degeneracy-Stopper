# Degeneracy-Stopper

Lokaler Open-Source-Website-, App- und Kurzvideo-Blocker für Android — **ohne VPN-Slot, ohne Root und ohne `INTERNET`-Berechtigung**.

Degeneracy-Stopper nutzt den Android-`AccessibilityService` zusammen mit `TYPE_ACCESSIBILITY_OVERLAY`, um problematische Websites, Apps, Suchbegriffe, Inkognito-Tabs und Kurzvideo-Feeds direkt auf dem Gerät abzufangen. Da kein lokales Pseudo-VPN belegt wird, lässt sich die App problemlos parallel zu einem echten VPN (z. B. Mullvad, Proton oder WireGuard) nutzen.

![Platform](https://img.shields.io/badge/Android-8.0%2B%20(API%2026)-3DDC84?style=flat-square&logo=android&logoColor=white)
![UI](https://img.shields.io/badge/UI-Jetpack%20Compose%20%2F%20Material%203-4285F4?style=flat-square)
![Network](https://img.shields.io/badge/INTERNET--Permission-Keine-10B981?style=flat-square)

---

## Warum ohne VPN?

Die meisten Android-Blocker arbeiten über einen lokalen `VpnService`. Das blockiert den einzigen Android-VPN-Slot, sodass kein reguläres VPN mehr parallel laufen kann. Degeneracy-Stopper prüft stattdessen aktiv geöffnete Apps, Browser-Adressleisten und sichtbare UI-Elemente lokal im Arbeitsspeicher — komplett offline und ohne Datenabfluss.

---

## Funktionen

### Filter & Blocklisten
* **Große Hosts-Listen offline:** Lädt Standard-Hosts-Dateien (z. B. StevenBlack `gambling-porn` mit über 120.000 Domains) asynchron im Hintergrund und prüft Domains per Suffix-Lookup im Arbeitsspeicher.
* **Kategorien & eigene Listen:** Eingebaute Porn- und Gambling-Basislisten einzeln schaltbar; eigene Domains, Keywords, Apps und lokale `.txt`/Hosts-Dateien direkt in der App verwaltbar.
* **Whitelist (Ausnahmen):** Einzelne Domains oder Subdomains gezielt freigeben (überschreibt auch große Hosts-Listen).
* **Kurzvideo-Blocker:** Getrennte Schalter für **YouTube Shorts** (App & Browser), **Instagram Reels** (App & Browser — normale Videos und DMs bleiben nutzbar) sowie **TikTok**; wahlweise als leises Zurückdrücken oder Vollbild-Overlay.
* **Schlupfloch-Schutz:** Optionaler **Inkognito-Blocker**, Sperre für nicht überwachte Zweitbrowser sowie ein konfigurierbarer **In-App-Keyword- & Link-Scan** (z. B. für Reddit, X, Instagram oder Telegram) mit einstellbarem Scan-Intervall (300–2000 ms).

### Interventions-Overlay
* **Vollbild-Unterbrechung** über `TYPE_ACCESSIBILITY_OVERLAY` (keine separate „Über anderen Apps einblenden“-Freigabe erforderlich).
* **Animierter Atem-Kreis** mit frei einstellbarem Countdown (3–60 Sekunden).
* **Personalisierbar:** Eigenes Hintergrundbild aus der Galerie, rotierende „Warum?“-Sätze, Haptik-Stärke (`Aus` / `Leicht` / `Mittel` / `Stark`) und optionaler Warnton.
* **Habit Replacement:** Der Exit-Button kann statt des Homescreens direkt eine produktive Ersatz-App öffnen.

### Zeitpläne & Dashboard
* **Flexible Wochentags-Zeitpläne:** Beliebig viele Regeln mit Tagesauswahl, Unterstützung über Mitternacht (z. B. `22:00–07:00 Uhr`), Presets (`Social Media`, `Video & Streaming`, `Alle Ablenkungen`) und eigenen Apps/Domains pro Regel.
* **Dashboard & lokale Analyse:** Schutz-Status, **Clean-Streak**, Tages-/Wochen-/Gesamtzähler, 24-Stunden-Trigger-Verteilung und lokales Ereignis-Log (deaktivierbar).

### Anti-Bypass, Tarnung & Backup
* **Strikter Modus:** Schützt Android-Einstellungen, Paket-Installer und Uhrzeit-Einstellungen vor schnellem Abschalten oder Umgehen; im Strikten Modus lassen sich Regeln nur verschärfen, nicht lockern.
* **Deinstallationsschutz:** Optionaler `DeviceAdminReceiver` (ohne invasive Admin-Richtlinien).
* **4 wählbare Entsperr-Hürden:** Warte-Timer (30–600 s, bricht bei App-Wechsel ab), 40-Zeichen-Code ohne Copy/Paste, 5 Kopfrechen-Aufgaben (Reset bei Fehler) oder SHA-256-gehashte PIN.
* **Lock-bis-Datum (Hard-Lock):** Verriegelt den Strikten Modus optional bis zu einem festen Zeitpunkt (bis zu 30 Tage) ohne Entsperroption.
* **App-Tarnung:** Schaltet Launcher-Name und Icon per `<activity-alias>` optional auf ein dezentes Notiz-Symbol (**„Fokus-Notizen“**) um.
* **JSON-Backup (SAF):** Export und Import aller eigenen Regeln, Zeitpläne und Einstellungen ohne Speicher-Berechtigung (kompatibel mit Backups ab v1).

---

## Unterstützte Browser

Die Erkennung arbeitet dreistufig (direktes Tipp-Event, bekannte Adressleisten-IDs über mehrere Fenster und ein View-ID-unabhängiger Fallback für Compose-Toolbars) und unterstützt ab Werk 25 Browser-Pakete:

| Familie | Unterstützte Browser |
| :--- | :--- |
| **Chromium / Privacy** | Vanadium (GrapheneOS), Cromite, Bromite, Chrome (Stable/Beta/Dev/Canary), Brave (Stable/Beta), Vivaldi, Kiwi, Microsoft Edge |
| **Gecko / Firefox** | Firefox (Stable/Beta), Fenix, Fennec F-Droid, Firefox Focus, IronFox, Fennec DOS, Iceraven, Waterfox |
| **Weitere** | Samsung Internet, Opera, Opera Mini, DuckDuckGo |

---

## Datenschutz & Berechtigungen

Die App fordert **keine `INTERNET`-Berechtigung** an und enthält keinerlei Tracker, Telemetrie oder Drittanbieter-SDKs. Alle Blocklisten, Zitate, Logs und Backups verbleiben lokal auf dem Gerät.

| Berechtigung / Dienst | Zweck |
| :--- | :--- |
| `BIND_ACCESSIBILITY_SERVICE` | Erkennt aktive Apps, Browser-Adressleisten, Kurzvideo-Feeds und Anti-Bypass-Manipulation; blendet das Overlay ein. |
| `BIND_DEVICE_ADMIN` *(optional)* | Erschwert impulsives Deinstallieren der App. |
| `VIBRATE` | Haptisches Feedback beim Auslösen einer Intervention. |
| `<queries>` (`LAUNCHER` / `BROWSABLE`) | Zeigt installierte Apps im Picker an und erkennt fremde Zweitbrowser. |

---

## Installation & Einrichtung

1. **APK herunterladen:** Lade die aktuelle `.apk` rechts unter **Releases** herunter und installiere sie.
2. **Eingeschränkte Einstellungen zulassen (Android 13+ / GrapheneOS):**  
   *Einstellungen → Apps → Degeneracy-Stopper → Drei-Punkte-Menü oben rechts → Eingeschränkte Einstellungen zulassen*.
3. **Akku-Optimierung deaktivieren:**  
   *Einstellungen → Apps → Degeneracy-Stopper → App-Akkuverbrauch → Nicht eingeschränkt*, damit das System den Hintergrund-Service nicht vorzeitig beendet.
4. **Erst testen, dann scharfschalten:**  
   * Im Tab **Dashboard** zuerst **1. Bedienungshilfe aktivieren** einschalten.
   * Mit `example.com` (oder einer eigenen Test-Domain) prüfen, ob Browser-Erkennung und Overlay sauber reagieren.
   * Erst danach **Device Admin**, **Strikter Modus** und (nach 1–2 Tagen Alltagstest) optional **Lock-bis-Datum** aktivieren.

> **Hinweis zu großen Blocklisten:** Du kannst entweder im Tab **Blocklisten** eine beliebige lokale `.txt`/Hosts-Datei importieren oder beim eigenen Build über GitHub Actions den Schalter `include_stevenblack_hosts` aktivieren.

---

## Selbst bauen (lokal oder via GitHub Actions)

### Voraussetzungen (lokaler Build)
* **JDK 17** (Temurin empfohlen)
* **Gradle 8.9** & Android SDK API 35 (`minSdk 26`, `targetSdk 35`)

```bash
# Debug-APK bauen
gradle assembleDebug

# Signierte Release-APK bauen (erfordert gesetzte Keystore-Umgebungsvariablen)
gradle assembleRelease -PversionCode=1 -PversionName=2.1.0
```

### Automatische Releases per GitHub Actions
Der enthaltene Workflow `.github/workflows/build-apk.yml` baut bei jedem Code-Push auf `main` automatisch eine neue Version und erstellt ein GitHub Release mit fortlaufender Versionsnummer (`APP_BASE_VERSION` aus `gradle.properties` + `github.run_number`). Reine Änderungen an Markdown-Dateien lösen keinen Build aus.

* **StevenBlack Hosts beim Build einbinden:** *Actions → Build & Release Android APK → Run workflow* → Option **`include_stevenblack_hosts`** aktivieren.
* **Release-Signierung (für nahtlose Updates):** Hinterlege unter *Settings → Secrets and variables → Actions* diese vier Secrets:
  * `KEYSTORE_BASE64` *(Base64-codierte `.jks`-Datei)*
  * `KEYSTORE_PASSWORD`
  * `KEY_ALIAS`
  * `KEY_PASSWORD`
  *(Ohne gesetzte Secrets baut der Workflow automatisch eine installierbare Debug-APK.)*

---

## Projektstruktur

```text
app/src/main/java/com/example/stopper/
├── MainActivity.kt                  # Compose-Einstieg, Navigation, SAF-Backup & App-Tarnung
├── StopperAccessibilityService.kt   # Browser-, App-, Shorts-, Inkognito- & Anti-Bypass-Engine
├── OverlayManager.kt                # Vollbild-Overlay mit Atem-Kreis, Bild, Haptik & Countdown
├── StopperDeviceAdminReceiver.kt    # Optionaler Deinstallationsschutz
├── data/
│   ├── BlocklistManager.kt          # Asynchrone Hosts-Engine, Suffix-Lookup, Whitelist & Keywords
│   ├── ScheduleManager.kt           # Wochentags- & Mitternachts-Zeitpläne
│   ├── StopperPrefs.kt              # Lokale Einstellungen, PIN-Hash & Streak-Speicher
│   ├── TriggerLogManager.kt         # Lokales Ereignis-Log & 24h-Auswertung
│   ├── BackupManager.kt             # JSON-Export/-Import (v3, kompatibel ab v1)
│   └── Models.kt                    # Datenmodelle & Presets
└── ui/
    ├── theme/Theme.kt               # Material-3 Dark-First Farbschema
    ├── components/CommonComponents.kt
    └── screens/                     # Dashboard, Blocklists, Schedules, Settings, Unlock-Challenges
```

---

## Hinweise & Grenzen

* **Browser-Updates:** Da die URL-Erkennung auf der Android-Barrierefreiheits-Struktur basiert, können größere UI-Umbauten einzelner Browser die Erkennung vorübergehend beeinträchtigen (der eingebaute BFS-Fallback fängt die meisten Änderungen ab).
* **Kein Hard-Lock vor Alltagstest:** Ein aktiviertes **Lock-bis-Datum** verhindert jegliche Notfall-Entsperrung bis zum gewählten Zeitpunkt — teste eigene Regeln und Whitelist-Ausnahmen vorher gründlich.
* **Lizenz:** *(Hier deine gewünschte Lizenz ergänzen, z. B. MIT oder GPL-3.0, und eine passende `LICENSE`-Datei im Repository anlegen.)*
