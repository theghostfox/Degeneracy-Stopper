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
* **Große Hosts-Listen offline:** Lädt Standard-Hosts-Dateien (z. B. StevenBlack `gambling-porn` mit über 120.000 Domains) im Hintergrund in einen kompakten Index (8 Byte pro Domain) und prüft Domains samt Subdomains. Unterstützt Hosts-, Domain- und einfache Adblock-Listen (`||domain^`).
* **Kategorien & eigene Listen:** Eingebaute Porn- und Gambling-Basislisten einzeln schaltbar; eigene Domains, Keywords, Apps und lokale `.txt`/Hosts-Dateien direkt in der App verwaltbar.
* **Whitelist (Ausnahmen):** Einzelne Domains oder Subdomains gezielt freigeben (überschreibt auch große Hosts-Listen).
* **Kurzvideo-Blocker:** Getrennte Schalter für **YouTube Shorts** (App & Browser), **Instagram Reels** (App & Browser — normale Videos und DMs bleiben nutzbar) sowie **TikTok**; wahlweise als leises Zurückdrücken oder Vollbild-Overlay.
* **Schlupfloch-Schutz:** Optionaler **Inkognito-Blocker**, Sperre für nicht überwachte Zweitbrowser sowie ein konfigurierbarer **In-App-Keyword- & Link-Scan** (z. B. für Reddit, X, Instagram oder Telegram) mit einstellbarem Scan-Intervall (300–2000 ms).

### Interventions-Overlay
* **Vollbild-Unterbrechung** über `TYPE_ACCESSIBILITY_OVERLAY` (keine separate „Über anderen Apps einblenden“-Freigabe erforderlich).
* **Animierter Atem-Kreis** mit frei einstellbarem Countdown (3–60 Sekunden).
* **Kann nicht hängen bleiben:** Der Ausgang ist immer sichtbar. Bei Anrufen und beim Ausschalten des Displays verschwindet das Overlay, spätestens eine Minute nach dem Countdown schließt es sich selbst. Reagiert die App nicht mehr, beendet ein Wächter sie samt Overlay.
* **Personalisierbar:** Eigenes Hintergrundbild aus der Galerie, rotierende „Warum?“-Sätze, Haptik-Stärke (`Aus` / `Leicht` / `Mittel` / `Stark`) und optionaler Warnton.
* **Habit Replacement:** Der Exit-Button kann statt des Homescreens direkt eine produktive Ersatz-App öffnen.

### Zeitpläne & Dashboard
* **Flexible Wochentags-Zeitpläne:** Beliebig viele Regeln mit Tagesauswahl, Unterstützung über Mitternacht (z. B. `22:00–07:00 Uhr`), Presets (`Social Media`, `Video & Streaming`, `Alle Ablenkungen`) und eigenen Apps/Domains pro Regel.
* **Dashboard & lokale Analyse:** Schutz-Status, **Clean-Streak**, Tages-/Wochen-/Gesamtzähler, 24-Stunden-Trigger-Verteilung und lokales Ereignis-Log (deaktivierbar).

### Anti-Bypass, Tarnung & Backup
* **Strikter Modus:** Schützt Android-Einstellungen, Paket-Installer und Uhrzeit-Einstellungen vor schnellem Abschalten oder Umgehen; im Strikten Modus lassen sich Regeln nur verschärfen, nicht lockern.
* **Deinstallationsschutz:** Optionaler `DeviceAdminReceiver` (ohne invasive Admin-Richtlinien).
* **4 wählbare Entsperr-Hürden:** Warte-Timer (30–600 s, bricht bei App-Wechsel ab), 40-Zeichen-Code ohne Copy/Paste, 5 Kopfrechen-Aufgaben (Reset bei Fehler) oder PIN (PBKDF2, mit Pause nach 5 Fehlversuchen).
* **Hard-Lock:** Verriegelt den Strikten Modus optional bis zu einem festen Zeitpunkt (höchstens 30 Tage). Einziger Ausweg ist der Notfall-Stopp.
* **App-Tarnung:** Schaltet Launcher-Name und Icon per `<activity-alias>` optional auf ein dezentes Notiz-Symbol (**„Fokus-Notizen“**) um.
* **JSON-Backup (SAF):** Export und Import aller eigenen Regeln, Zeitpläne und Einstellungen ohne Speicher-Berechtigung (kompatibel mit Backups ab v1).

### Notfall-Stopp (Killswitch)
Schaltet den gesamten Schutz ab, falls etwas schiefgeht: Dienst aus, Strikter Modus und Hard-Lock aufgehoben, Deinstallationsschutz entfernt. Deine Regeln bleiben gespeichert.

| Situation | Absicherung |
| :--- | :--- |
| Normaler Modus | sofort, mit Bestätigung |
| Strikter Modus | Wartezeit 5–60 Minuten (Standard 15) |
| Hard-Lock | Wartezeit immer 60 Minuten |
| Mit Notfallcode | sofort (optional, z. B. bei einer Vertrauensperson hinterlegt) |

**So erreichst du ihn:** in der App, über „Notfall-Stopp“ auf dem Overlay, durch langes Drücken auf das App-Symbol oder als Kachel in den Schnelleinstellungen (einmalig hinzufügen).

**Warum er auch bei Fehlern funktioniert:** Er läuft in einem eigenen Prozess, teilt sich keine Einstellungen mit der App und misst die Wartezeit unabhängig von der Uhrzeit. Reagiert der Dienst nicht auf den Abschaltbefehl, wird er über Android selbst deaktiviert.

**Zusätzliche Sicherungen:**
* Nach 3 Abstürzen in 10 Minuten pausiert der Schutz automatisch für 30 Minuten.
* Launcher, Telefon, Notruf, Tastatur und Systemoberfläche lassen sich nie sperren, auch nicht per Backup oder Zeitplan.
* Updates der App lassen sich auch im Strikten Modus installieren.
* Als letzter Ausweg hilft der **abgesicherte Modus** von Android: Dort laufen keine installierten Apps, auch dieser Blocker nicht.

---

## Unterstützte Browser

Die Erkennung arbeitet dreistufig (direktes Tipp-Event, bekannte Adressleisten-IDs über mehrere Fenster und ein View-ID-unabhängiger Fallback für Compose-Toolbars) und unterstützt ab Werk 30 Browser-Pakete:

| Familie | Unterstützte Browser |
| :--- | :--- |
| **Chromium / Privacy** | Vanadium (GrapheneOS), Cromite, Bromite, Chromium, Chrome (Stable/Beta/Dev/Canary), Brave (Stable/Beta/Nightly), Vivaldi, Kiwi, Microsoft Edge (Stable/Beta) |
| **Gecko / Firefox** | Firefox (Stable/Beta), Fenix, Fennec F-Droid, Firefox Focus/Klar, IronFox, Fennec DOS, Iceraven, Waterfox |
| **Weitere** | Samsung Internet (Stable/Beta), Opera, Opera Mini, DuckDuckGo |

---

## Datenschutz & Berechtigungen

Die App fordert **keine `INTERNET`-Berechtigung** an und enthält keinerlei Tracker, Telemetrie oder Drittanbieter-SDKs. Alle Blocklisten, Zitate, Logs und Backups verbleiben lokal auf dem Gerät. Der Dienst bekommt von Android nur Ereignisse der Apps, die nach deinen Regeln beobachtet werden müssen, und liest keine Passwortfelder.

| Berechtigung / Dienst | Zweck |
| :--- | :--- |
| `BIND_ACCESSIBILITY_SERVICE` | Erkennt aktive Apps, Browser-Adressleisten, Kurzvideo-Feeds und Anti-Bypass-Manipulation; blendet das Overlay ein. |
| `BIND_DEVICE_ADMIN` *(optional)* | Erschwert impulsives Deinstallieren der App. |
| `VIBRATE` | Haptisches Feedback beim Auslösen einer Intervention. |
| `BIND_QUICK_SETTINGS_TILE` *(optional)* | Kachel für den Notfall-Stopp. |
| `<queries>` | Zeigt installierte Apps zur Auswahl an, erkennt fremde Browser sowie Launcher, Telefon und Tastatur (damit sie nie gesperrt werden). |

---

## Installation & Einrichtung

1. **APK herunterladen:** Lade die aktuelle `.apk` rechts unter **Releases** herunter und installiere sie.
2. **Eingeschränkte Einstellungen zulassen (Android 13+ / GrapheneOS):**  
   *Einstellungen → Apps → Degeneracy-Stopper → Drei-Punkte-Menü oben rechts → Eingeschränkte Einstellungen zulassen*.
3. **Akku-Optimierung deaktivieren:**  
   *Einstellungen → Apps → Degeneracy-Stopper → App-Akkuverbrauch → Nicht eingeschränkt*, damit das System den Hintergrund-Service nicht vorzeitig beendet.
4. **Erst testen, dann scharfschalten:**  
   * Im Tab **Übersicht** zuerst die **Bedienungshilfe** einschalten.
   * Mit `example.com` (oder einer eigenen Test-Domain) prüfen, ob Browser-Erkennung und Overlay sauber reagieren.
   * Den **Notfall-Stopp** einmal ausprobieren und die Kachel in den Schnelleinstellungen anlegen.
   * Erst danach **Deinstallationsschutz**, **Strikten Modus** und (nach 1–2 Tagen Alltagstest) optional den **Hard-Lock** aktivieren.

> **Hinweis zu großen Blocklisten:** Du kannst entweder im Tab **Blocken** eine beliebige lokale `.txt`/Hosts-Datei importieren oder beim eigenen Build über GitHub Actions den Schalter `include_stevenblack_hosts` aktivieren.

---

## Selbst bauen (lokal oder via GitHub Actions)

### Voraussetzungen (lokaler Build)
* **JDK 17** (Temurin empfohlen)
* **Gradle 8.9** & Android SDK API 35 (`minSdk 26`, `targetSdk 35`)

```bash
# Debug-APK bauen
gradle assembleDebug

# Signierte Release-APK bauen (erfordert gesetzte Keystore-Umgebungsvariablen)
gradle assembleRelease -PversionCode=1 -PversionName=3.0.0

# Tests und Lint
gradle testDebugUnitTest lintDebug
```

### Automatische Releases per GitHub Actions
Der enthaltene Workflow `.github/workflows/build-apk.yml` baut bei jedem Code-Push auf `main` automatisch eine neue Version, führt vorher Tests und Lint aus und erstellt ein GitHub Release mit fortlaufender Versionsnummer (`APP_BASE_VERSION` aus `gradle.properties` + `github.run_number`). Reine Änderungen an Markdown-Dateien lösen keinen Build aus. Von Hand auf einem anderen Branch gestartet, entsteht eine als Vorabversion markierte Testversion.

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
├── StopperAccessibilityService.kt   # Nimmt Events entgegen und führt Reaktionen aus
├── OverlayManager.kt                # Vollbild-Unterbrechung
├── MainActivity.kt / MainViewModel.kt
├── StopperDeviceAdminReceiver.kt    # Optionaler Deinstallationsschutz
├── engine/                          # Erkennung
│   ├── RuleSnapshot.kt              # Alle Sperr-Entscheidungen (ohne Android, voll testbar)
│   ├── RuleRepository.kt            # Lädt Regeln und Hosts-Listen im Hintergrund
│   ├── ScreenReader.kt              # Begrenzte Suche in sichtbaren Fenstern
│   ├── TamperDetector.kt            # Schutz der Android-Einstellungen
│   └── BrowserCatalog.kt            # Browser und ihre View-IDs
├── safety/                          # Killswitch und Absturzschutz
│   ├── RescueActivity.kt            # Notfall-Stopp im eigenen Prozess
│   ├── RescueStore.kt               # Dateibasierter Zustand und Wartezeit
│   ├── Rescue.kt                    # Abschaltung auf mehreren Wegen
│   ├── RescueTileService.kt         # Kachel in den Schnelleinstellungen
│   ├── CrashGuard.kt                # Automatische Pause bei Abstürzen
│   └── ProtectedPackages.kt         # Apps, die nie gesperrt werden
├── data/                            # Einstellungen, Zeitpläne, Log, Backup, Domains
└── ui/                              # Jetpack Compose
```

---

## Hinweise & Grenzen

* **Browser-Updates:** Da die URL-Erkennung auf der Android-Barrierefreiheits-Struktur basiert, können größere UI-Umbauten einzelner Browser die Erkennung vorübergehend beeinträchtigen (eine Rückfallebene fängt viele Änderungen ab).
* **Kein Hard-Lock vor Alltagstest:** Während eines Hard-Locks hilft nur der Notfall-Stopp mit 60 Minuten Wartezeit. Teste eigene Regeln und Ausnahmen vorher gründlich.
* **Inkognito in Firefox-Browsern:** Private Tabs lassen sich dort nur eingeschränkt erkennen.
* **Lizenz:** *(Hier deine gewünschte Lizenz ergänzen, z. B. MIT oder GPL-3.0, und eine passende `LICENSE`-Datei im Repository anlegen.)*
