package com.example.stopper

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import java.util.UUID

enum class SchedulePreset(
    val displayName: String,
    val packages: Set<String>,
    val domains: Set<String>
) {
    SOCIAL_MEDIA(
        displayName = "Social Media",
        packages = setOf(
            "com.instagram.android",
            "com.instagram.barcelona",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.reddit.frontpage",
            "com.twitter.android",
            "com.snapchat.android",
            "com.facebook.katana"
        ),
        domains = setOf(
            "instagram.com", "threads.net", "tiktok.com",
            "reddit.com", "x.com", "twitter.com",
            "snapchat.com", "facebook.com"
        )
    ),
    VIDEO_STREAMING(
        displayName = "Video & Streaming",
        packages = setOf(
            "com.google.android.youtube",
            "tv.twitch.android.app",
            "com.netflix.mediaclient",
            "com.amazon.avod.thirdpartyclient"
        ),
        domains = setOf(
            "youtube.com", "youtu.be", "twitch.tv",
            "netflix.com", "primevideo.com"
        )
    ),
    ALL_DISTRACTIONS(
        displayName = "Alle Ablenkungen",
        packages = SOCIAL_MEDIA.packages + VIDEO_STREAMING.packages,
        domains = SOCIAL_MEDIA.domains + VIDEO_STREAMING.domains
    );

    companion object {
        fun fromNameOrDefault(name: String?): SchedulePreset {
            return entries.firstOrNull { it.name == name } ?: SOCIAL_MEDIA
        }
    }
}

data class ScheduleRule(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val enabled: Boolean,
    val days: Set<DayOfWeek>,
    val startMinutes: Int,
    val endMinutes: Int,
    val preset: SchedulePreset
) {
    fun isActiveAt(
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now()
    ): Boolean {
        if (!enabled || days.isEmpty()) return false
        val nowMin = time.hour * 60 + time.minute
        val today = date.dayOfWeek

        return when {
            startMinutes == endMinutes -> today in days
            startMinutes < endMinutes -> today in days && nowMin in startMinutes until endMinutes
            else -> {
                val eveningMatch = today in days && nowMin >= startMinutes
                val morningSpillover = today.minus(1) in days && nowMin < endMinutes
                eveningMatch || morningSpillover
            }
        }
    }

    fun matchesDomain(domain: String): Boolean {
        var candidate = domain.lowercase(Locale.ROOT).removePrefix("www.")
        while (candidate.contains(".")) {
            if (candidate in preset.domains) return true
            val dotIndex = candidate.indexOf('.')
            if (dotIndex == -1) break
            candidate = candidate.substring(dotIndex + 1)
        }
        return false
    }

    fun summaryLabel(): String {
        val dayText = formatDays(days)
        val timeText = "${formatMinutes(startMinutes)}–${formatMinutes(endMinutes)}"
        return "$dayText · $timeText Uhr · ${preset.displayName}"
    }

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("enabled", enabled)
        put("days", JSONArray(days.map { it.value }.sorted()))
        put("startMinutes", startMinutes)
        put("endMinutes", endMinutes)
        put("preset", preset.name)
    }

    companion object {
        fun fromJson(obj: JSONObject): ScheduleRule? {
            val name = obj.optString("name", "").trim()
            if (name.isEmpty()) return null

            val start = obj.optInt("startMinutes", -1)
            val end = obj.optInt("endMinutes", -1)
            if (start !in 0..1439 || end !in 0..1439) return null

            val days = linkedSetOf<DayOfWeek>()
            obj.optJSONArray("days")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val isoDay = arr.optInt(i, -1)
                    if (isoDay in 1..7) days.add(DayOfWeek.of(isoDay))
                }
            }
            if (days.isEmpty()) return null

            return ScheduleRule(
                id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                name = name,
                enabled = obj.optBoolean("enabled", false),
                days = days,
                startMinutes = start,
                endMinutes = end,
                preset = SchedulePreset.fromNameOrDefault(obj.optString("preset"))
            )
        }

        fun formatMinutes(totalMinutes: Int): String {
            val h = (totalMinutes / 60).coerceIn(0, 23)
            val m = (totalMinutes % 60).coerceIn(0, 59)
            return String.format(Locale.ROOT, "%02d:%02d", h, m)
        }

        fun formatDays(days: Set<DayOfWeek>): String {
            val weekdays = setOf(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
            )
            val weekend = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY)
            return when {
                days.size == 7 -> "Täglich"
                days == weekdays -> "Mo–Fr"
                days == weekend -> "Sa–So"
                else -> days.sortedBy { it.value }.joinToString(", ") { shortDayName(it) }
            }
        }

        fun shortDayName(day: DayOfWeek): String = when (day) {
            DayOfWeek.MONDAY -> "Mo"
            DayOfWeek.TUESDAY -> "Di"
            DayOfWeek.WEDNESDAY -> "Mi"
            DayOfWeek.THURSDAY -> "Do"
            DayOfWeek.FRIDAY -> "Fr"
            DayOfWeek.SATURDAY -> "Sa"
            DayOfWeek.SUNDAY -> "So"
        }
    }
}

class ScheduleManager(private val prefs: StopperPrefs) {

    @Volatile
    private var cachedRules: List<ScheduleRule> = emptyList()

    init {
        refreshRules()
    }

    fun refreshRules() {
        cachedRules = prefs.getSchedules()
    }

    fun findBlockingRuleForApp(
        packageName: String,
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now()
    ): ScheduleRule? {
        return cachedRules.firstOrNull { rule ->
            rule.isActiveAt(date, time) && packageName in rule.preset.packages
        }
    }

    fun findBlockingRuleForDomain(
        domain: String,
        date: LocalDate = LocalDate.now(),
        time: LocalTime = LocalTime.now()
    ): ScheduleRule? {
        return cachedRules.firstOrNull { rule ->
            rule.isActiveAt(date, time) && rule.matchesDomain(domain)
        }
    }
}
