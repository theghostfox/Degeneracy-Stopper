package com.example.stopper.data

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDateTime
import java.util.Locale
import java.util.UUID

enum class UnlockMethod(val label: String, val description: String) {
    WAIT_TIMER("Warte-Timer", "App muss die volle Zeit im Vordergrund offen bleiben"),
    TYPE_CHALLENGE("40-Zeichen-Code", "Zufälligen Code fehlerfrei ohne Copy/Paste abtippen"),
    MATH_CHALLENGE("Kopfrechnen", "5 Aufgaben hintereinander fehlerfrei lösen"),
    PIN("PIN-Code", "Entsperren nur mit selbst gesetzter PIN")
}

enum class VibrationStrength(val label: String, val durationMs: Long, val amplitude: Int) {
    OFF("Aus", 0L, 0),
    LIGHT("Leicht", 90L, 90),
    MEDIUM("Mittel", 180L, 170),
    STRONG("Stark", 320L, 255)
}

enum class TriggerCategory(val label: String) {
    WEBSITE("Website"),
    APP("App"),
    KEYWORD("Suchbegriff"),
    SCHEDULE("Zeitplan"),
    SHORTS("Shorts / Reels"),
    INCOGNITO("Inkognito"),
    UNKNOWN_BROWSER("Fremder Browser"),
    ANTI_BYPASS("Anti-Bypass")
}

data class TriggerEvent(
    val timestampMs: Long,
    val category: TriggerCategory,
    val detail: String
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("ts", timestampMs)
        put("cat", category.name)
        put("detail", detail)
    }

    companion object {
        fun fromJson(obj: JSONObject): TriggerEvent? {
            val ts = obj.optLong("ts", 0L)
            if (ts <= 0L) return null
            val catName = obj.optString("cat", TriggerCategory.WEBSITE.name)
            val cat = TriggerCategory.entries.firstOrNull { it.name == catName } ?: TriggerCategory.WEBSITE
            val detail = obj.optString("detail", "")
            return TriggerEvent(ts, cat, detail)
        }
    }
}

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
    ),
    CUSTOM(
        displayName = "Nur eigene Auswahl",
        packages = emptySet(),
        domains = emptySet()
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
    val preset: SchedulePreset,
    val customPackages: Set<String> = emptySet(),
    val customDomains: Set<String> = emptySet()
) {
    val allPackages: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { preset.packages + customPackages }

    val allDomains: Set<String> by lazy(LazyThreadSafetyMode.PUBLICATION) { preset.domains + customDomains }

    fun isActiveAt(now: LocalDateTime = LocalDateTime.now()): Boolean {
        if (!enabled || days.isEmpty()) return false
        val nowMin = now.hour * 60 + now.minute
        val today = now.dayOfWeek

        return when {
            // Gleiche Start- und Endzeit bedeutet: ganzer Tag.
            startMinutes == endMinutes -> today in days
            startMinutes < endMinutes -> today in days && nowMin in startMinutes until endMinutes
            else -> {
                val eveningMatch = today in days && nowMin >= startMinutes
                val morningSpillover = today.minus(1) in days && nowMin < endMinutes
                eveningMatch || morningSpillover
            }
        }
    }

    /** Millisekunden bis zum nächsten Beginn dieses Zeitfensters (höchstens eine Woche), sonst null. */
    fun millisUntilNextStart(now: LocalDateTime): Long? {
        if (!enabled) return null
        val startOfDay = if (startMinutes == endMinutes) 0 else startMinutes
        return (0L..7L).firstNotNullOfOrNull { offset ->
            val start = now.toLocalDate().plusDays(offset).atStartOfDay().plusMinutes(startOfDay.toLong())
            start.takeIf { it.dayOfWeek in days && it.isAfter(now) }
        }?.let { Duration.between(now, it).toMillis() }
    }

    fun matchesDomain(domain: String): Boolean =
        allDomains.isNotEmpty() && Domains.anySuffix(domain) { it in allDomains }

    fun summaryLabel(): String {
        val dayText = formatDays(days)
        val timeText = timeLabel()
        val extraCount = customPackages.size + customDomains.size
        val extraSuffix = if (extraCount > 0) " (+$extraCount eigen)" else ""
        return "$dayText · $timeText · ${preset.displayName}$extraSuffix"
    }

    fun timeLabel(): String =
        if (startMinutes == endMinutes) "ganztägig"
        else "${formatMinutes(startMinutes)}–${formatMinutes(endMinutes)} Uhr"

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("enabled", enabled)
        put("days", JSONArray(days.map { it.value }.sorted()))
        put("startMinutes", startMinutes)
        put("endMinutes", endMinutes)
        put("preset", preset.name)
        put("customPackages", JSONArray(customPackages.sorted()))
        put("customDomains", JSONArray(customDomains.sorted()))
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

            val cPkgs = linkedSetOf<String>()
            obj.optJSONArray("customPackages")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val p = arr.optString(i, "").trim()
                    if (p.contains(".") && !p.contains(" ")) cPkgs.add(p)
                }
            }

            val cDomains = linkedSetOf<String>()
            obj.optJSONArray("customDomains")?.let { arr ->
                for (i in 0 until arr.length()) {
                    Domains.normalize(arr.optString(i, ""))?.let { cDomains.add(it) }
                }
            }

            return ScheduleRule(
                id = obj.optString("id", "").ifBlank { UUID.randomUUID().toString() },
                name = name,
                enabled = obj.optBoolean("enabled", false),
                days = days,
                startMinutes = start,
                endMinutes = end,
                preset = SchedulePreset.fromNameOrDefault(obj.optString("preset")),
                customPackages = cPkgs,
                customDomains = cDomains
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

data class InstalledAppInfo(
    val label: String,
    val packageName: String
)
