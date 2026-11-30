package com.example.stopper

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Instant
import java.util.Locale

data class BackupPayload(
    val domains: Set<String>,
    val apps: Set<String>,
    val keywords: Set<String>,
    val schedules: List<ScheduleRule>
)

object BackupManager {

    private const val FORMAT_VERSION = 2

    fun createJson(prefs: StopperPrefs): String {
        val root = JSONObject().apply {
            put("version", FORMAT_VERSION)
            put("exportedAt", Instant.now().toString())
            put("domains", JSONArray(prefs.getCustomDomains().sorted()))
            put("apps", JSONArray(prefs.getCustomApps().sorted()))
            put("keywords", JSONArray(prefs.getCustomKeywords().sorted()))
            put(
                "schedules",
                JSONArray().apply {
                    prefs.getSchedules().forEach { put(it.toJson()) }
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
                val raw = arr.optString(i, "")
                BlocklistManager.normalizeDomain(raw)?.let { domains.add(it) }
            }
        }

        val apps = linkedSetOf<String>()
        root.optJSONArray("apps")?.let { arr ->
            for (i in 0 until arr.length()) {
                val pkg = arr.optString(i, "").trim()
                if (pkg.contains(".") &&
                    !pkg.contains(" ") &&
                    pkg != ownPackageName &&
                    pkg !in protectedPackages
                ) {
                    apps.add(pkg)
                }
            }
        }

        val keywords = linkedSetOf<String>()
        root.optJSONArray("keywords")?.let { arr ->
            for (i in 0 until arr.length()) {
                val kw = arr.optString(i, "").trim().lowercase(Locale.ROOT)
                if (kw.length >= 3) {
                    keywords.add(kw)
                }
            }
        }

        val schedules = mutableListOf<ScheduleRule>()
        root.optJSONArray("schedules")?.let { arr ->
            for (i in 0 until arr.length()) {
                arr.optJSONObject(i)?.let { ScheduleRule.fromJson(it) }?.let { schedules.add(it) }
            }
        }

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

        return BackupPayload(
            domains = domains,
            apps = apps,
            keywords = keywords,
            schedules = schedules
        )
    }
}
