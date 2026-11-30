package com.example.stopper

import android.content.Context
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.Locale
import java.util.concurrent.Executors

class BlocklistManager(
    private val context: Context,
    private val prefs: StopperPrefs
) {

    private val executor = Executors.newSingleThreadExecutor()

    private val defaultDomains = setOf(
        "example.com",
        "tipico.de",
        "bet365.com",
        "stake.com",
        "bwin.de"
    )

    private val defaultBlockedApps = setOf(
        "com.tipico.sports",
        "com.bet365Wrapper.Bet365_Application",
        "com.bwin.sports"
    )

    private val defaultKeywords = listOf(
        "porn", "pornhub", "xvideos", "xnxx", "onlyfans",
        "online casino", "sportwetten", "slots echtgeld", "live wetten"
    )

    val keywordScanPackages = setOf(
        "com.reddit.frontpage",
        "com.twitter.android",
        "com.instagram.android",
        "org.telegram.messenger"
    )

    @Volatile
    private var assetDomains: Set<String> = defaultDomains

    @Volatile
    private var customDomains: Set<String> = emptySet()

    @Volatile
    private var customApps: Set<String> = emptySet()

    @Volatile
    private var keywordRegex: Regex? = null

    private val ignoredHosts = setOf(
        "localhost", "localhost.localdomain", "local", "broadcasthost", "0.0.0.0", "127.0.0.1"
    )

    init {
        refreshCustomRules()
    }

    fun refreshCustomRules() {
        customDomains = prefs.getCustomDomains()
        customApps = prefs.getCustomApps()

        val allKeywords = (defaultKeywords + prefs.getCustomKeywords())
            .map { it.trim() }
            .filter { it.length >= 3 }
            .distinct()

        keywordRegex = if (allKeywords.isEmpty()) {
            null
        } else {
            Regex(
                pattern = "\\b(${allKeywords.joinToString("|") { Regex.escape(it) }})\\b",
                option = RegexOption.IGNORE_CASE
            )
        }
    }

    fun loadAssetsAsync(assetFileName: String = "blocklist.txt") {
        executor.execute {
            val loaded = HashSet<String>(defaultDomains.size + 4096).apply {
                addAll(defaultDomains)
            }

            runCatching {
                context.assets.open(assetFileName).use { input ->
                    BufferedReader(InputStreamReader(input)).use { reader ->
                        var line: String? = reader.readLine()
                        while (line != null) {
                            parseHostLine(line)?.let { loaded.add(it) }
                            line = reader.readLine()
                        }
                    }
                }
            }

            assetDomains = loaded
        }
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

    fun extractDomain(rawText: String): String? = normalizeDomain(rawText)

    fun isAppBlocked(packageName: String): Boolean {
        return packageName in defaultBlockedApps || packageName in customApps
    }

    fun isDomainBlocked(domain: String): Boolean {
        val staticSet = assetDomains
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

    fun shutdown() {
        executor.shutdownNow()
    }

    companion object {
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
