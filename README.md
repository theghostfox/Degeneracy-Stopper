# DegenerateStopper

Lokaler Android-Blocker auf Basis von `AccessibilityService` und `TYPE_ACCESSIBILITY_OVERLAY` – komplett offline, ohne VPN-Slot und ohne Drittbibliotheken.

## Funktionen
- **Website- & Suchbegriff-Blocker** für 11 gängige Android-Browser (Chrome, Brave, Firefox, Edge, Samsung Internet, Opera, DuckDuckGo, Vivaldi, Kiwi u. a.) inkl. Inkognito-Modus
- **App-Blocker & In-App-Scan** für ausgewählte Apps und Social-Media-In-App-Browser
- **Mehrere Zeitpläne mit Wochentagen** (z. B. Fokus-Zeit Mo–Fr 09:00–17:00 Uhr und Nacht-Modus 22:00–07:00 Uhr über Mitternacht)
- **Vollbild-Intervention** mit haptischem Feedback, Tageszähler und Atem-Countdown
- **Anti-Bypass & Strikter Modus**: Sperrt Manipulation in Android-Einstellungen, Uhrzeit-Einstellungen und Paket-Installer; Deinstallationsschutz per `DeviceAdminReceiver`; 120-Sekunden-Notfall-Entsperrung
- **In-App-Editor & JSON-Backup** (Export/Import via Android Storage Access Framework)

## APK herunterladen (Versionshistorie)
Jeder Build auf `main` erzeugt automatisch ein eigenes Release unter **Releases** (rechts im Repository), inklusive aufsteigender Versionsnummer (`v1.0.1`, `v1.0.2`, ...). Änderungen an `README.md` lösen keinen unnötigen Build aus.

### Große Porn- & Gambling-Blockliste aktivieren
Du hast zwei Möglichkeiten:
1. **Per Klick in GitHub Actions:** Öffne *Actions → Build & Release Android APK → Run workflow* und aktiviere **Aktuelle StevenBlack gambling-porn Hosts-Liste automatisch einbinden**.
2. **Manuell:** Ersetze `app/src/main/assets/blocklist.txt` im Repository durch eine eigene Hosts- oder Domain-Liste.

## Optional: Eigene APK-Signierung für nahtlose Updates
Ohne hinterlegten Keystore baut der Workflow automatisch eine installierbare Debug-APK. Wenn du neue Versionen später direkt über bestehende Installationen updaten möchtest (ohne vorheriges Deinstallieren), hinterlege unter **Settings → Secrets and variables → Actions** diese vier Repository-Secrets:
- `KEYSTORE_BASE64` (Base64-codierte `.jks`-Datei)
- `KEYSTORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Sobald alle vier Secrets gesetzt sind, wechselt der Workflow automatisch auf signierte Release-APKs.

## Einrichtung auf dem Android-Handy
1. APK aus dem gewünschten **Release** herunterladen und installieren.
2. **Android 13+ Freigabe:** *Einstellungen → Apps → DegenerateStopper → Drei-Punkte-Menü oben rechts → Eingeschränkte Einstellungen zulassen*.
3. **Akku-Optimierung deaktivieren:** *Einstellungen → Apps → DegenerateStopper → Akku → Nicht eingeschränkt*.
4. In der App zuerst **1. Bedienungshilfe aktivieren** und mit `example.com` in Chrome testen.
5. Erst nach erfolgreichem Test **2. Deinstallationsschutz** und **3. Strikter Modus** aktivieren.
