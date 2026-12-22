package com.example.stopper.engine

import com.example.stopper.data.DomainIndex
import com.example.stopper.data.Domains
import com.example.stopper.data.ScheduleRule
import com.example.stopper.data.TriggerCategory
import java.net.URLDecoder
import java.time.LocalDateTime
import java.util.Locale

/** Ergebnis einer Prüfung: Was wurde erkannt und wie soll reagiert werden? */
data class Verdict(
    val category: TriggerCategory,
    val detail: String,
    val title: String,
    val reason: String,
    val action: Action
) {
    enum class Action {
        /** Sofort zum Homescreen, dann Overlay. */
        HOME_AND_OVERLAY,

        /** Overlay direkt über der Seite. */
        OVERLAY,

        /** Shorts/Reels: zurück, je nach Einstellung mit oder ohne Overlay. */
        LEAVE_SHORT_VIDEO
    }
}

/**
 * Unveränderlicher Stand aller Regeln. Wird bei Änderungen im Hintergrund neu gebaut, damit die
 * Event-Verarbeitung weder Einstellungen noch Dateien lesen muss.
 */
class RuleSnapshot(
    val builtinDomains: Set<String> = emptySet(),
    val hostsIndex: DomainIndex = DomainIndex.EMPTY,
    val customDomains: Set<String> = emptySet(),
    val whitelist: Set<String> = emptySet(),
    val blockedApps: Set<String> = emptySet(),
    val keywords: Collection<String> = emptyList(),
    val schedules: List<ScheduleRule> = emptyList(),
    val inAppScanPackages: Set<String> = emptySet(),
    val inAppScanIntervalMs: Long = 700L,
    val installedBrowsers: Set<String> = emptySet(),
    /** Launcher, Telefon, Tastatur usw.: dürfen niemals gesperrt werden. */
    val protectedPackages: Set<String> = emptySet(),
    val blockYoutubeShorts: Boolean = false,
    val blockInstagramReels: Boolean = false,
    val blockTikTok: Boolean = false,
    val blockIncognito: Boolean = false,
    val blockUnknownBrowsers: Boolean = false,
    val strictMode: Boolean = false,
    val lockUntilMs: Long = 0L,
    val unlockUntilMs: Long = 0L
) {
    private val activeSchedules = schedules.filter { it.enabled }

    private val keywordRegex: Regex? = keywords
        .map { it.trim() }
        .filter { it.length >= MIN_KEYWORD_LENGTH }
        .distinct()
        .takeIf { it.isNotEmpty() }
        ?.joinToString("|", prefix = "(?<![\\p{L}\\p{N}])(?:", postfix = ")(?![\\p{L}\\p{N}])") { Regex.escape(it) }
        ?.toRegex(RegexOption.IGNORE_CASE)

    /**
     * Nur diese Apps müssen beobachtet werden. Für alle anderen stellt Android gar keine Events zu,
     * das spart Akku und hält den Dienst aus fremden Apps heraus.
     */
    val watchedPackages: Set<String> = buildSet {
        addAll(BrowserCatalog.packages)
        addAll(blockedApps)
        addAll(inAppScanPackages)
        activeSchedules.forEach { addAll(it.allPackages) }
        if (blockYoutubeShorts) add(YOUTUBE)
        if (blockInstagramReels) add(INSTAGRAM)
        if (blockTikTok) addAll(TIKTOK_PACKAGES)
        if (blockUnknownBrowsers) addAll(installedBrowsers)
        if (strictMode) addAll(TamperDetector.SETTINGS_PACKAGES)
        removeAll(protectedPackages - TamperDetector.SETTINGS_PACKAGES)
    }

    fun isTamperProtectionActive(nowMs: Long): Boolean =
        strictMode && (nowMs < lockUntilMs || nowMs >= unlockUntilMs)

    /** Prüft, ob die App als Ganzes gesperrt ist. */
    fun checkApp(pkg: String, now: LocalDateTime): Verdict? {
        if (pkg in protectedPackages) return null

        if (pkg in blockedApps) {
            return Verdict(
                TriggerCategory.APP, pkg, "App gesperrt", "Diese App steht auf deiner Sperrliste.",
                Verdict.Action.HOME_AND_OVERLAY
            )
        }
        if (blockTikTok && pkg in TIKTOK_PACKAGES) {
            return Verdict(
                TriggerCategory.SHORTS, "TikTok", "Kurzvideos gesperrt",
                "TikTok ist durch den Kurzvideo-Blocker gesperrt.", Verdict.Action.HOME_AND_OVERLAY
            )
        }
        activeSchedules.firstOrNull { pkg in it.allPackages && it.isActiveAt(now) }?.let { rule ->
            return Verdict(
                TriggerCategory.SCHEDULE, "${rule.name}: $pkg", rule.name,
                "Zeitplan aktiv:\n${rule.summaryLabel()}", Verdict.Action.HOME_AND_OVERLAY
            )
        }
        if (blockUnknownBrowsers && pkg in installedBrowsers && pkg !in BrowserCatalog.packages) {
            return Verdict(
                TriggerCategory.UNKNOWN_BROWSER, pkg, "Unüberwachter Browser",
                "Nur überwachte Browser sind erlaubt.", Verdict.Action.HOME_AND_OVERLAY
            )
        }
        return null
    }

    /** Prüft den Inhalt der Adressleiste (URL oder getippter Suchbegriff). */
    fun checkAddressBar(text: String, now: LocalDateTime): Verdict? {
        if (text.length !in 3..MAX_TEXT_LENGTH) return null
        val lower = text.lowercase(Locale.ROOT)

        if (blockYoutubeShorts && lower.contains("youtube.com/shorts")) return shortVideo("YouTube Shorts (Web)")
        if (blockInstagramReels && lower.contains("instagram.com/reel")) return shortVideo("Instagram Reels (Web)")

        return Domains.extractAll(text).firstNotNullOfOrNull { checkDomain(it, now, Verdict.Action.OVERLAY) }
            ?: checkKeyword(decodeUrl(text), Verdict.Action.OVERLAY)
    }

    /**
     * Prüft einen Text aus der Browser-Leiste, von dem nicht sicher ist, dass er die Adresse ist.
     * Er zählt nur, wenn er mit einer Domain beginnt. Begriffe werden hier nicht geprüft.
     */
    fun checkToolbarLabel(text: String, now: LocalDateTime): Verdict? {
        val firstToken = text.trim().substringBefore(' ').trimEnd('.', ',', ':')
        if (Domains.normalize(firstToken) == null) return null
        return checkAddressBar(firstToken, now)?.takeIf { it.category != TriggerCategory.KEYWORD }
    }

    /** Prüft sichtbare Texte einer App, für die der In-App-Scan aktiv ist. */
    fun checkScreenText(text: String, now: LocalDateTime): Verdict? {
        if (text.length < MIN_KEYWORD_LENGTH) return null
        val capped = text.take(MAX_SCREEN_TEXT_LENGTH)
        return Domains.extractAll(capped)
            .firstNotNullOfOrNull { checkDomain(it, now, Verdict.Action.HOME_AND_OVERLAY) }
            ?: checkKeyword(capped, Verdict.Action.HOME_AND_OVERLAY)
    }

    fun checkKeyword(text: String, action: Verdict.Action): Verdict? {
        val match = keywordRegex?.find(text)?.value ?: return null
        return Verdict(
            TriggerCategory.KEYWORD, match, "Begriff blockiert", "Trigger-Begriff erkannt: „$match“", action
        )
    }

    fun checkDomain(domain: String, now: LocalDateTime, action: Verdict.Action): Verdict? {
        if (Domains.anySuffix(domain) { it in whitelist }) return null

        if (blockTikTok && Domains.anySuffix(domain) { it == "tiktok.com" }) {
            return Verdict(TriggerCategory.SHORTS, domain, "Kurzvideos gesperrt", "TikTok ($domain) ist gesperrt.", action)
        }
        if (Domains.anySuffix(domain) { it in builtinDomains || it in customDomains || it in hostsIndex }) {
            return Verdict(TriggerCategory.WEBSITE, domain, "Website blockiert", "Blockierte Domain: $domain", action)
        }
        activeSchedules.firstOrNull { it.matchesDomain(domain) && it.isActiveAt(now) }?.let { rule ->
            return Verdict(
                TriggerCategory.SCHEDULE, "${rule.name}: $domain", rule.name,
                "$domain ist gerade gesperrt.\n${rule.summaryLabel()}", action
            )
        }
        return null
    }

    fun shortVideo(source: String) = Verdict(
        TriggerCategory.SHORTS, source, "Kurzvideos gesperrt", "$source wurde abgefangen.",
        Verdict.Action.LEAVE_SHORT_VIDEO
    )

    private fun decodeUrl(text: String): String {
        if (!text.contains('%') && !text.contains('+')) return text
        return runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)
    }

    companion object {
        const val YOUTUBE = "com.google.android.youtube"
        const val INSTAGRAM = "com.instagram.android"
        const val MIN_KEYWORD_LENGTH = 3
        private const val MAX_TEXT_LENGTH = 2048
        private const val MAX_SCREEN_TEXT_LENGTH = 4000

        val TIKTOK_PACKAGES = setOf(
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.zhiliaoapp.musically.go"
        )
    }
}
