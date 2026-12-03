package com.example.stopper.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.util.Locale

data class BackupSettings(
    val enablePornBuiltin: Boolean? = null,
    val enableGamblingBuiltin: Boolean? = null,
    val enableAssetHosts: Boolean? = null,
    val blockYoutubeShorts: Boolean? = null,
    val blockInstagramReels: Boolean? = null,
    val blockTikTok: Boolean? = null,
    val shortVideoSilentBack: Boolean? = null,
    val blockUnknownBrowsers: Boolean? = null,
    val blockIncognito: Boolean? = null,
    val overlayCooldownSeconds: Int? = null,
    val vibrationStrength: VibrationStrength? = null,
    val overlayWarningSound: Boolean? = null,
    val replacementAppPackage: String? = null,
    val inAppScanIntervalMs: Long? = null,
    val triggerLogEnabled: Boolean? = null,
    val whyQuotes: List<String>? = null
)

data class BackupPayload(
    val domains: Set<String>,
    val whitelistDomains: Set<String>?,
    val apps: Set<String>,
    val keywords: Set<String>,
    val inAppScanPackages: Set<String>?,
    val schedules: List<ScheduleRule>,
    val settings: BackupSettings?
)

object BackupManager {

    private const val FORMAT_VERSION = 3

    fun createJson(prefs: StopperPrefs): String {
        val root = JSONObject().apply {
            put("version", FORMAT_VERSION)
            put("exportedAt", Instant.now().toString())
            put("domains", JSONArray(prefs.getCustomDomains().sorted()))
            put("whitelist", JSONArray(prefs.getWhitelistDomains().sorted()))
            put("apps", JSONArray(prefs.getCustomApps().sorted()))
            put("keywords", JSONArray(prefs.getCustomKeywords().sorted()))
            put("inAppScanPackages", JSONArray(prefs.getInAppScanPackages().sorted()))
            put(
                "schedules",
                JSONArray().apply {
                    prefs.getSchedules().forEach { put(it.toJson()) }
                }
            )
            put(
                "settings",
                JSONObject().apply {
                    put("enablePornBuiltin", prefs.enablePornBuiltin)
                    put("enableGamblingBuiltin", prefs.enableGamblingBuiltin)
                    put("enableAssetHosts", prefs.enableAssetHosts)
                    put("blockYoutubeShorts", prefs.blockYoutubeShorts)
                    put("blockInstagramReels", prefs.blockInstagramReels)
                    put("blockTikTok", prefs.blockTikTok)
                    put("shortVideoSilentBack", prefs.shortVideoSilentBack)
                    put("blockUnknownBrowsers", prefs.blockUnknownBrowsers)
                    put("blockIncognito", prefs.blockIncognito)
                    put("overlayCooldownSeconds", prefs.overlayCooldownSeconds)
                    put("vibrationStrength", prefs.vibrationStrength.name)
                    put("overlayWarningSound", prefs.overlayWarningSound)
                    put("replacementAppPackage", prefs.replacementAppPackage)
                    put("inAppScanIntervalMs", prefs.inAppScanIntervalMs)
                    put("triggerLogEnabled", prefs.triggerLogEnabled)
                    put("whyQuotes", JSONArray(prefs.getWhyQuotes()))
                }
            )
        }
        return root.toString(2)
    }

    fun parseJson(
        rawJson: String,
        ownPackageName: String,
        protectedPackages: Set<String>
    ): BackupPayload {
        val root = JSONObject(rawJson)

        val domains = linkedSetOf<String>()
        root.optJSONArray("domains")?.let { arr ->
            for (i in 0 until arr.length()) {
                BlocklistManager.normalizeDomain(arr.optString(i, ""))?.let { domains.add(it) }
            }
        }

        val whitelist = if (root.has("whitelist")) {
            linkedSetOf<String>().apply {
                root.optJSONArray("whitelist")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        BlocklistManager.normalizeDomain(arr.optString(i, ""))?.let { add(it) }
                    }
                }
            }
        } else null

        val apps = linkedSetOf<String>()
        root.optJSONArray("apps")?.let { arr ->
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i, "").trim()
                if (pkg.contains(".") && !pkg.contains(" ") && pkg != ownPackageName && pkg !in protectedPackages) {
                    apps.add(pkg)
                }
            }
        }

        val keywords = linkedSetOf<String>()
        root.optJSONArray("keywords")?.let { arr ->
            for (i in 0 until arr.length()) {
                val kw = arr.optString(i, "").trim().lowercase(Locale.ROOT)
                if (kw.length >= 3) keywords.add(kw)
            }
        }

        val scanPkgs = if (root.has("inAppScanPackages")) {
            linkedSetOf<String>().apply {
                root.optJSONArray("inAppScanPackages")?.let { arr ->
                    for (i in 0 until arr.length()) {
                        val pkg = arr.optString(i, "").trim()
                        if (pkg.contains(".") && !pkg.contains(" ")) add(pkg)
                    }
                }
            }
        } else null

        val schedules = mutableListOf<ScheduleRule>()
        root.optJSONArray("schedules")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { ScheduleRule.fromJson(it) }?.let { schedules.add(it) }
            }
        }

        // Abwärtskompatibilität v1 ("nightMode")
        if (schedules.isEmpty()) {
            root.optJSONObject("nightMode")?.let { nightObj ->
                val start = nightObj.optInt("startMinutes", -1)
                val end = nightObj.optInt("endMinutes", -1)
                if (start in 0..1439 && end in 0..1439) {
                    schedules.add(
                        ScheduleRule(
                            id = "preset_night",
                            name = "Nacht-Modus",
                            enabled = nightObj.optBoolean("enabled", false),
                            days = DayOfWeek.entries.toSet(),
                            startMinutes = start,
                            endMinutes = end,
                            preset = SchedulePreset.ALL_DISTRACTIONS
                        )
                    )
                }
            }
        }

        val settings = root.optJSONObject("settings")?.let { s ->
            val quotes = s.optJSONArray("whyQuotes")?.let { arr ->
                buildList {
                    for (i in 0 until arr.length()) {
                        val q = arr.optString(i, "").trim()
                        if (q.isNotEmpty()) add(q)
                    }
                }
            }
            val vib = s.optString("vibrationStrength", "").let { name ->
                VibrationStrength.entries.firstOrNull { it.name == name }
            }
            BackupSettings(
                enablePornBuiltin = if (s.has("enablePornBuiltin")) s.optBoolean("enablePornBuiltin") else null,
                enableGamblingBuiltin = if (s.has("enableGamblingBuiltin")) s.optBoolean("enableGamblingBuiltin") else null,
                enableAssetHosts = if (s.has("enableAssetHosts")) s.optBoolean("enableAssetHosts") else null,
                blockYoutubeShorts = if (s.has("blockYoutubeShorts")) s.optBoolean("blockYoutubeShorts") else null,
                blockInstagramReels = if (s.has("blockInstagramReels")) s.optBoolean("blockInstagramReels") else null,
                blockTikTok = if (s.has("blockTikTok")) s.optBoolean("blockTikTok") else null,
                shortVideoSilentBack = if (s.has("shortVideoSilentBack")) s.optBoolean("shortVideoSilentBack") else null,
                blockUnknownBrowsers = if (s.has("blockUnknownBrowsers")) s.optBoolean("blockUnknownBrowsers") else null,
                blockIncognito = if (s.has("blockIncognito")) s.optBoolean("blockIncognito") else null,
                overlayCooldownSeconds = if (s.has("overlayCooldownSeconds")) s.optInt("overlayCooldownSeconds") else null,
                vibrationStrength = vib,
                overlayWarningSound = if (s.has("overlayWarningSound")) s.optBoolean("overlayWarningSound") else null,
                replacementAppPackage = if (s.has("replacementAppPackage")) s.optString("replacementAppPackage") else null,
                inAppScanIntervalMs = if (s.has("inAppScanIntervalMs")) s.optLong("inAppScanIntervalMs") else null,
                triggerLogEnabled = if (s.has("triggerLogEnabled")) s.optBoolean("triggerLogEnabled") else null,
                whyQuotes = quotes
            )
        }

        return BackupPayload(
            domains = domains,
            whitelistDomains = whitelist,
            apps = apps,
            keywords = keywords,
            inAppScanPackages = scanPkgs,
            schedules = schedules,
            settings = settings
        )
    }
}
