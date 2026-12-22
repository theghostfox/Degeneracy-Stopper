package com.example.stopper

import com.example.stopper.data.SchedulePreset
import com.example.stopper.data.ScheduleRule
import com.example.stopper.data.TriggerCategory
import com.example.stopper.engine.BrowserCatalog
import com.example.stopper.engine.RuleSnapshot
import com.example.stopper.engine.TamperDetector
import com.example.stopper.engine.Verdict
import java.time.DayOfWeek
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RuleSnapshotTest {

    // Montag, 10 Uhr
    private val monday = LocalDateTime.of(2026, 12, 21, 10, 0)

    private fun schedule(start: Int, end: Int, vararg days: DayOfWeek, enabled: Boolean = true) = ScheduleRule(
        id = "t", name = "Test", enabled = enabled, days = days.toSet(), startMinutes = start, endMinutes = end,
        preset = SchedulePreset.CUSTOM, customPackages = setOf("app.x"), customDomains = setOf("x.de")
    )

    @Test
    fun `sperrt Domains samt Subdomains und beachtet Ausnahmen`() {
        val rules = RuleSnapshot(builtinDomains = setOf("bad.com"), whitelist = setOf("ok.bad.com"))
        assertEquals("bad.com", rules.checkAddressBar("https://bad.com/x", monday)?.detail)
        assertEquals("m.bad.com", rules.checkAddressBar("m.bad.com", monday)?.detail)
        assertNull(rules.checkAddressBar("ok.bad.com/seite", monday))
        assertNull(rules.checkAddressBar("notbad.com", monday))
    }

    @Test
    fun `eine Domain im Pfad oder in der Suche sperrt nicht`() {
        val rules = RuleSnapshot(builtinDomains = setOf("bad.com"))
        assertNull(rules.checkAddressBar("https://wiki.org/bad.com", monday))
    }

    @Test
    fun `erkennt Begriffe als ganze Woerter, auch in kodierten URLs`() {
        val rules = RuleSnapshot(keywords = listOf("glücksspiel", "online casino", "porn"))
        assertNotNull(rules.checkAddressBar("google.com/search?q=online+casino", monday))
        assertNotNull(rules.checkAddressBar("google.com/search?q=gl%C3%BCcksspiel", monday))
        assertNotNull(rules.checkAddressBar("Porn", monday))
        assertNull(rules.checkAddressBar("popcorn rezept", monday))
        assertNull(rules.checkAddressBar("google.com/100%", monday))
    }

    @Test
    fun `unsichere Leistentexte zaehlen nur, wenn sie mit einer Domain beginnen`() {
        val rules = RuleSnapshot(builtinDomains = setOf("bad.com"), keywords = listOf("porn"))
        assertNotNull(rules.checkToolbarLabel("bad.com. Suche oder Adresse eingeben", monday))
        assertNull(rules.checkToolbarLabel("Artikel über bad.com und porn", monday))
    }

    @Test
    fun `erkennt Kurzvideo-Adressen`() {
        val rules = RuleSnapshot(blockYoutubeShorts = true, blockInstagramReels = true)
        assertEquals(Verdict.Action.LEAVE_SHORT_VIDEO, rules.checkAddressBar("m.youtube.com/shorts/abc", monday)?.action)
        assertNotNull(rules.checkAddressBar("instagram.com/reels/abc", monday))
        assertNull(rules.checkAddressBar("youtube.com/watch?v=1", monday))
    }

    @Test
    fun `geschuetzte Apps werden nie gesperrt`() {
        val rules = RuleSnapshot(
            blockedApps = setOf("launcher", "com.x"), protectedPackages = setOf("launcher", "app.x"),
            schedules = listOf(schedule(0, 0, *DayOfWeek.entries.toTypedArray()))
        )
        assertNull(rules.checkApp("launcher", monday))
        assertNull(rules.checkApp("app.x", monday))
        assertNotNull(rules.checkApp("com.x", monday))
        assertFalse("launcher" in rules.watchedPackages)
    }

    @Test
    fun `fremde Browser werden nur bei aktiver Option gesperrt`() {
        val installed = setOf("fremd.browser", "app.vanadium.browser")
        assertNull(RuleSnapshot(installedBrowsers = installed).checkApp("fremd.browser", monday))
        val strict = RuleSnapshot(installedBrowsers = installed, blockUnknownBrowsers = true)
        assertEquals(TriggerCategory.UNKNOWN_BROWSER, strict.checkApp("fremd.browser", monday)?.category)
        assertNull(strict.checkApp("app.vanadium.browser", monday))
    }

    @Test
    fun `beobachtet Einstellungen nur im Strikten Modus`() {
        assertFalse("com.android.settings" in RuleSnapshot().watchedPackages)
        assertTrue("com.android.settings" in RuleSnapshot(strictMode = true, protectedPackages = setOf("com.android.settings")).watchedPackages)
        assertTrue("app.vanadium.browser" in RuleSnapshot().watchedPackages)
    }

    @Test
    fun `Wartungsfenster hebt den Einstellungsschutz auf, Hard-Lock nicht`() {
        assertTrue(RuleSnapshot(strictMode = true).isTamperProtectionActive(1_000))
        assertFalse(RuleSnapshot(strictMode = true, unlockUntilMs = 2_000).isTamperProtectionActive(1_000))
        assertTrue(RuleSnapshot(strictMode = true, unlockUntilMs = 2_000).isTamperProtectionActive(2_000))
        assertTrue(RuleSnapshot(strictMode = true, unlockUntilMs = 2_000, lockUntilMs = 5_000).isTamperProtectionActive(1_000))
        assertFalse(RuleSnapshot(strictMode = false).isTamperProtectionActive(1_000))
    }

    @Test
    fun `Zeitplaene gelten auch ueber Mitternacht`() {
        val night = schedule(22 * 60, 7 * 60, DayOfWeek.SUNDAY)
        assertTrue(night.isActiveAt(LocalDateTime.of(2026, 12, 20, 23, 0)))
        assertTrue(night.isActiveAt(LocalDateTime.of(2026, 12, 21, 6, 59)))
        assertFalse(night.isActiveAt(LocalDateTime.of(2026, 12, 21, 7, 0)))
        assertFalse(night.isActiveAt(LocalDateTime.of(2026, 12, 21, 23, 0)))
        assertFalse(schedule(0, 0, DayOfWeek.MONDAY, enabled = false).isActiveAt(monday))
        assertTrue(schedule(600, 600, DayOfWeek.MONDAY).isActiveAt(monday))
    }

    @Test
    fun `berechnet den naechsten Beginn`() {
        assertEquals(2 * 3_600_000L, schedule(12 * 60, 13 * 60, DayOfWeek.MONDAY).millisUntilNextStart(monday))
        assertEquals(7 * 86_400_000L, schedule(10 * 60, 13 * 60, DayOfWeek.MONDAY).millisUntilNextStart(monday))
        assertNull(schedule(0, 1, enabled = false).millisUntilNextStart(monday))
    }

    @Test
    fun `Inkognito-Menuepunkt loest nicht aus, die Startseite schon`() {
        assertFalse(BrowserCatalog.isIncognitoPhrase("Neuer Inkognito-Tab"))
        assertTrue(BrowserCatalog.isIncognitoPhrase("Du bist jetzt im Inkognitomodus"))
    }

    @Test
    fun `Manipulationsschutz sperrt nur gefaehrliche Seiten`() {
        val detector = TamperDetector(listOf("Degeneracy-Stopper", "com.example.stopper"), languageSupported = true)
        // Detailseiten der App
        assertTrue(detector.isTampering(listOf("Degeneracy-Stopper"), emptyList()))
        assertTrue(detector.isTampering(listOf("App-Info"), listOf("Degeneracy-Stopper", "Deinstallieren")))
        assertTrue(detector.isTampering(emptyList(), listOf("Degeneracy-Stopper", "Möchtest du diese App deinstallieren?")))
        assertTrue(detector.isTampering(listOf("Datum & Uhrzeit"), emptyList()))
        // Listen, Menüs, fremde Apps und Updates bleiben frei
        assertFalse(detector.isTampering(listOf("Apps"), listOf("Chrome", "Degeneracy-Stopper")))
        assertFalse(detector.isTampering(listOf("System"), listOf("Datum & Uhrzeit", "Sprachen")))
        assertFalse(detector.isTampering(listOf("App-Info"), listOf("Chrome", "Deinstallieren")))
        assertFalse(detector.isTampering(emptyList(), listOf("Degeneracy-Stopper", "Möchtest du diese App aktualisieren?")))
    }
}
