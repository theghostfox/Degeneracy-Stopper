package com.example.stopper.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.Executors

class BlocklistManager(
    private val context: Context,
    private val prefs: StopperPrefs
) {

    private val executor = Executors.newSingleThreadExecutor()

    private val builtinPornDomains = setOf(
        "pornhub.com", "xvideos.com", "xnxx.com", "xhamster.com",
        "redtube.com", "youporn.com", "spankbang.com", "eporner.com",
        "chaturbate.com", "stripchat.com", "bongacams.com", "onlyfans.com",
        "rule34.xxx", "nhentai.net", "hanime.tv"
    )

    private val builtinGamblingDomains = setOf(
        "tipico.de", "tipico.com", "bet365.com", "bet365.de",
        "stake.com", "stake.bet", "bwin.de", "bwin.com",
        "betway.de", "betway.com", "oddset.de", "interwetten.de",
        "winamax.de", "pokerstars.de", "pokerstars.com", "roobet.com",
        "rollbit.com", "bc.game", "draftkings.com", "fanduel.com",
        "wunderino.de", "lapalingo.de", "drueckglueck.de"
    )

    private val builtinGamblingApps = setOf(
        "com.tipico.sports",
        "com.bet365Wrapper.Bet365_Application",
        "com.bwin.sports",
        "com.betway.sports",
        "com.pokerstars.eu"
    )

    private val builtinPornKeywords = listOf(
        "porn", "pornhub", "xvideos", "xnxx", "xhamster", "onlyfans", "hentai", "chaturbate"
    )

    private val builtinGamblingKeywords = listOf(
        "gambling", "glücksspiel", "online casino", "sportwetten",
        "slots echtgeld", "live wetten", "freispiele ohne einzahlung"
    )

    private val ignoredHosts = setOf(
        "localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "127.0.0.1"
    )

    @Volatile
    private var staticDomains: Set<String> = emptySet()

    @Volatile
    private var customDomains: Set<String> = emptySet()

    @Volatile
    private var whitelistDomains: Set<String> = emptySet()

    @Volatile
    private var customApps: Set<String> = emptySet()

    @Volatile
    private var inAppScanPackages: Set<String> = StopperPrefs.DEFAULT_INAPP_SCAN_PACKAGES

    @Volatile
    private var keywordRegex: Regex? = null

    @Volatile
    private var installedBrowsers: Set<String> = emptySet()

    @Volatile
    private var lastBrowserScanMs: Long = 0L

    init {
        refreshCustomRules()
        refreshInstalledBrowsersAsync()
    }

    fun refreshCustomRules() {
        customDomains = prefs.getCustomDomains()
        whitelistDomains = prefs.getWhitelistDomains()
        customApps = prefs.getCustomApps()
        inAppScanPackages = prefs.getInAppScanPackages()

        val combinedKeywords = buildList {
            if (prefs.enablePornBuiltin) addAll(builtinPornKeywords)
            if (prefs.enableGamblingBuiltin) addAll(builtinGamblingKeywords)
            addAll(prefs.getCustomKeywords())
        }.map { it.trim() }.filter { it.length >= 3 }.distinct()

        keywordRegex = if (combinedKeywords.isEmpty()) {
            null
        } else {
            Regex(
                pattern = "\\b(${combinedKeywords.joinToString("|") { Regex.escape(it) }})\\b",
                option = RegexOption.IGNORE_CASE
            )
        }
    }

    fun reloadAllHostsAsync() {
        executor.execute {
            val loaded = HashSet<String>(8192)

            if (prefs.enablePornBuiltin) loaded.addAll(builtinPornDomains)
            if (prefs.enableGamblingBuiltin) loaded.addAll(builtinGamblingDomains)

            if (prefs.enableAssetHosts) {
                runCatching {
                    context.assets.open("blocklist.txt").use { input ->
                        BufferedReader(InputStreamReader(input)).use { reader ->
                            var line: String? = reader.readLine()
                            while (line != null) {
                                parseHostLine(line)?.let { loaded.add(it) }
                                line = reader.readLine()
                            }
                        }
                    }
                }
            }

            var importedCount = 0
            val importedFile = prefs.importedHostsFile
            if (importedFile.exists()) {
                runCatching {
                    importedFile.bufferedReader(Charsets.UTF_8).use { reader ->
                        var line: String? = reader.readLine()
                        while (line != null) {
                            parseHostLine(line)?.let {
                                loaded.add(it)
                                importedCount++
                            }
                            line = reader.readLine()
                        }
                    }
                }
            }

            staticDomains = loaded
            prefs.importedHostsCount = importedCount
            prefs.loadedDomainCount = loaded.size + prefs.getCustomDomains().size
        }
    }

    fun refreshInstalledBrowsersAsync(force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastBrowserScanMs < 30_000L) return
        lastBrowserScanMs = now

        executor.execute {
            runCatching {
                val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                }
                val pm = context.packageManager
                val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_ALL.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.queryIntentActivities(intent, PackageManager.MATCH_ALL)
                }
                installedBrowsers = resolved.mapNotNull { it.activityInfo?.packageName }.toSet()
            }
        }
    }

    fun isUnknownBrowser(packageName: String, monitoredBrowsers: Set<String>): Boolean {
        if (packageName in monitoredBrowsers) return false
        if (packageName in installedBrowsers) return true
        // Bei unbekannten neuen Paketen periodisch aktualisieren
        refreshInstalledBrowsersAsync(force = false)
        return false
    }

    fun shouldScanInApp(packageName: String): Boolean = packageName in inAppScanPackages

    fun isAppBlocked(packageName: String): Boolean {
        if (prefs.enableGamblingBuiltin && packageName in builtinGamblingApps) return true
        return packageName in customApps
    }

    fun isWhitelisted(domain: String): Boolean {
        val white = whitelistDomains
        if (white.isEmpty()) return false
        var candidate = domain.lowercase(Locale.ROOT).removePrefix("www.")
        while (candidate.contains(".")) {
            if (candidate in white) return true
            val dotIndex = candidate.indexOf('.')
            if (dotIndex == -1) break
            candidate = candidate.substring(dotIndex + 1)
        }
        return false
    }

    fun isDomainBlocked(domain: String): Boolean {
        if (isWhitelisted(domain)) return false
        val staticSet = staticDomains
        val userSet = customDomains
        var candidate = domain.lowercase(Locale.ROOT).removePrefix("www.")

        while (candidate.contains(".")) {
            if (candidate in staticSet || candidate in userSet) return true
            val dotIndex = candidate.indexOf('.')
            if (dotIndex == -1) break
            candidate = candidate.substring(dotIndex + 1)
        }
        return false
    }

    fun findBlockedKeyword(text: String): String? {
        if (text.length < 3) return null
        return keywordRegex?.find(text)?.value
    }

    fun extractDomain(rawText: String): String? = normalizeDomain(rawText)

    fun extractDomainsFromText(rawText: String): List<String> {
        if (rawText.length < 4) return emptyList()
        val direct = normalizeDomain(rawText)
        if (direct != null) return listOf(direct)

        val lower = rawText.lowercase(Locale.ROOT)
        val found = LinkedHashSet<String>()
        for (match in DOMAIN_IN_TEXT_REGEX.findAll(lower)) {
            val candidate = match.value.removePrefix("www.")
            if (candidate !in ignoredHosts) {
                found.add(candidate)
            }
        }
        return found.toList()
    }

    private fun parseHostLine(rawLine: String): String? {
        val withoutComment = rawLine.substringBefore("#").trim()
        if (withoutComment.isEmpty()) return null

        val parts = withoutComment.split(Regex("\\s+"))
        val rawDomain = when {
            parts.size >= 2 -> parts[1]
            parts.size == 1 -> parts[0]
            else -> return null
        }

        val normalized = normalizeDomain(rawDomain) ?: return null
        return if (normalized in ignoredHosts) null else normalized
    }

    fun shutdown() {
        executor.shutdownNow()
    }

    companion object {
        private val DOMAIN_IN_TEXT_REGEX = Regex(
            "(?<![a-z0-9-])(?:[a-z0-9](?:[a-z0-9-]{0,61}[a-z0-9])?\\.)+[a-z]{2,24}(?![a-z0-9-])"
        )

        fun normalizeDomain(rawText: String): String? {
            val trimmed = rawText.trim().lowercase(Locale.ROOT)
            if (trimmed.isEmpty() || trimmed.contains(" ")) return null

            val cleaned = trimmed
                .removePrefix("https://")
                .removePrefix("http://")
                .removePrefix("www.")

            val host = cleaned.substringBefore("/")
                .substringBefore("?")
                .substringBefore("#")
                .substringBefore(":")

            return if (host.contains(".") && !host.startsWith(".") && !host.endsWith(".")) host else null
        }
    }
}
