package com.example.stopper.engine

/**
 * Erkennt, ob in den Android-Einstellungen gerade der Blocker selbst abgeschaltet werden soll.
 *
 * Bewusst eng gefasst: Eine bloße Nennung der App (z. B. in der App-Liste) oder ein Menüpunkt
 * „Datum & Uhrzeit“ sperrt nichts. Auch das Installieren eines Updates bleibt immer möglich.
 */
class TamperDetector(ownNames: Collection<String>, private val languageSupported: Boolean) {

    private val names = ownNames.map { it.lowercase() }

    fun isTampering(titles: Collection<String>, texts: Collection<String>): Boolean {
        val lowerTitles = titles.map { it.trim().lowercase() }
        if (lowerTitles.any { it in dateTimeTitles }) return true
        if (lowerTitles.any { title -> names.any { title.contains(it) } }) return true

        val lowerTexts = texts.map { it.lowercase() }
        val mentionsUs = lowerTexts.any { text -> names.any { text.contains(it) } }
        if (!mentionsUs) return false
        // In nicht hinterlegten Sprachen lässt sich der Zweck der Seite nicht erkennen: lieber schützen.
        if (!languageSupported) return true
        return lowerTexts.any { text -> dangerousActions.any { text.contains(it) } }
    }

    companion object {
        val SUPPORTED_LANGUAGES = setOf("de", "en")

        val INSTALLER_PACKAGES = setOf(
            "com.android.packageinstaller",
            "com.google.android.packageinstaller"
        )

        /** Einstellungs- und Installer-Apps, in denen der Schutz ausgehebelt werden könnte. */
        val SETTINGS_PACKAGES = INSTALLER_PACKAGES + setOf(
            "com.android.settings",
            "com.samsung.accessibility"
        )

        private val dateTimeTitles = setOf(
            "datum & uhrzeit", "datum und uhrzeit", "date & time", "date and time"
        )

        private val dangerousActions = listOf(
            "deinstallieren", "uninstall",
            "stopp erzwingen", "beenden erzwingen", "force stop",
            "deaktivieren", "deactivate",
            "speicherinhalt löschen", "daten löschen", "clear storage", "clear data"
        )
    }
}
