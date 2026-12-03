# Degeneracy-Stopper v2.0

Lokaler, 100 % offline-fähiger Android-Blocker auf Basis von `AccessibilityService`, `TYPE_ACCESSIBILITY_OVERLAY` und **Jetpack Compose (Material 3 Dark-First UI)** – ohne VPN-Slot und ohne Tracking.

## Highlights in v2.0
- **Modernes Material-3-Design (4 Tabs):** Dashboard, Blocklisten, Zeitpläne und Einstellungen
- **Dashboard & Analyse:** Schutz-Status, Clean-Streak-Tracker, Wochen-/Tages-Statistik, Peak-Trigger-Uhrzeit & 24h-Balkendiagramm
- **Anpassbares Interventions-Overlay:**
  - Eigenes Hintergrundbild aus der Galerie
  - Rotierende persönliche „Warum?“-Zitate
  - Animierter Atem-Kreis mit frei wählbarem Countdown (3–60 s)
  - Habit Replacement: Exit-Button öffnet optional direkt eine produktive Ersatz-App
  - Konfigurierbare Haptik (Aus/Leicht/Mittel/Stark) & optionaler Warnton
- **Granulare Filter & Blocklisten:**
  - Basis-Kategorien (Porn, Gambling, eingebettete `blocklist.txt`) einzeln umschaltbar
  - Lokale `.txt`/Hosts-Listen direkt vom Handy importieren
  - Whitelist (Ausnahmen) für einzelne Domains/Subdomains
  - **Kurzvideo-Blocker:** YouTube Shorts, Instagram Reels (leises Zurückdrücken oder Overlay) & TikTok
  - **Inkognito-Blocker** für überwachte Browser
  - **Unbekannte Browser automatisch blocken** (schließt Zweitbrowser-Schlupflöcher)
  - Konfigurierbare In-App-Scan-Apps & Scan-Intervall (300–2000 ms)
- **Flexible Zeitpläne:** Mehrere Wochentags-Zeitpläne (auch über Mitternacht) mit Kategorien **und** eigenen Apps/Domains pro Zeitplan
- **Starker Anti-Bypass:**
  - Wählbare Entsperr-Hürde: Warte-Timer (30–600 s), 40-Zeichen-Abtipp-Challenge (Copy/Paste-gesperrt), 5 Kopfrechen-Aufgaben oder SHA-256-PIN
  - **Lock-bis-Datum:** Strikter Modus zeitlich unentsperrbar festsetzen
  - Schutz für Android-Einstellungen, Uhrzeit & Deinstallation (`DeviceAdminReceiver`)
- **App-Tarnung & JSON-Backup:** Optional harmloser Launcher-Name/Icon („System-Notizen“) sowie vollständiger JSON-Export/-Import (v3, kompatibel zu v1/v2)

## APK herunterladen (Versionshistorie)
Jeder Build auf `main` erstellt ein dauerhaftes Release rechts unter **Releases** (`v2.0.1`, `v2.0.2`, …).

### Große StevenBlack Porn- & Gambling-Liste einbinden
- **Automatisch per GitHub Actions:** *Actions → Build & Release Android APK → Run workflow* → **include_stevenblack_hosts** aktivieren.
- **Direkt auf dem Handy:** Im Tab **Blocklisten** eine beliebige `.txt`/Hosts-Datei importieren.
