package com.example.stopper

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import java.time.DayOfWeek
import java.time.LocalDate

class StopperPrefs(context: Context) {

    private val prefs = context.getSharedPreferences("stopper_prefs", Context.MODE_PRIVATE)

    var isStrictModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_STRICT_MODE, false)
        set(value) = prefs.edit().putBoolean(KEY_STRICT_MODE, value).apply()

    val totalBlocks: Int
        get() = prefs.getInt(KEY_TOTAL_BLOCKS, 0)

    val blocksToday: Int
        get() {
            val today = LocalDate.now().toString()
            return if (prefs.getString(KEY_LAST_DAY, "") == today) {
                prefs.getInt(KEY_BLOCKS_TODAY, 0)
            } else {
                0
            }
        }

    fun recordBlock() {
        val today = LocalDate.now().toString()
        val currentToday = blocksToday
        prefs.edit()
            .putInt(KEY_TOTAL_BLOCKS, totalBlocks + 1)
            .putInt(KEY_BLOCKS_TODAY, currentToday + 1)
            .putString(KEY_LAST_DAY, today)
            .apply()
    }

    fun grantEmergencyUnlock(durationMs: Long = 5 * 60 * 1000L) {
        val until = System.currentTimeMillis() + durationMs
        prefs.edit().putLong(KEY_UNLOCK_UNTIL, until).apply()
    }

    fun isEmergencyUnlocked(): Boolean {
        return System.currentTimeMillis() < prefs.getLong(KEY_UNLOCK_UNTIL, 0L)
    }

    fun remainingUnlockSeconds(): Long {
        val diff = prefs.getLong(KEY_UNLOCK_UNTIL, 0L) - System.currentTimeMillis()
        return if (diff > 0) diff / 1000L else 0L
    }

    fun canDeleteRules(): Boolean = !isStrictModeEnabled || isEmergencyUnlocked()

    // --- Eigene Blocklisten ---

    fun getCustomDomains(): Set<String> =
        HashSet(prefs.getStringSet(KEY_CUSTOM_DOMAINS, emptySet()) ?: emptySet())

    fun getCustomApps(): Set<String> =
        HashSet(prefs.getStringSet(KEY_CUSTOM_APPS, emptySet()) ?: emptySet())

    fun getCustomKeywords(): Set<String> =
        HashSet(prefs.getStringSet(KEY_CUSTOM_KEYWORDS, emptySet()) ?: emptySet())

    fun addCustomDomain(domain: String): Boolean = addToSet(KEY_CUSTOM_DOMAINS, domain)
    fun addCustomApp(packageName: String): Boolean = addToSet(KEY_CUSTOM_APPS, packageName)
    fun addCustomKeyword(keyword: String): Boolean = addToSet(KEY_CUSTOM_KEYWORDS, keyword)

    fun removeCustomDomain(domain: String): Boolean = removeFromSetIfAllowed(KEY_CUSTOM_DOMAINS, domain)
    fun removeCustomApp(packageName: String): Boolean = removeFromSetIfAllowed(KEY_CUSTOM_APPS, packageName)
    fun removeCustomKeyword(keyword: String): Boolean = removeFromSetIfAllowed(KEY_CUSTOM_KEYWORDS, keyword)

    private fun addToSet(key: String, value: String): Boolean {
        val updated = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
        if (!updated.add(value)) return false
        prefs.edit().putStringSet(key, updated).apply()
        return true
    }

    private fun removeFromSetIfAllowed(key: String, value: String): Boolean {
        if (!canDeleteRules()) return false
        val updated = HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())
        if (!updated.remove(value)) return false
        prefs.edit().putStringSet(key, updated).apply()
        return true
    }

    // --- Zeitpläne ---

    fun getSchedules(): List<ScheduleRule> {
        val raw = prefs.getString(KEY_SCHEDULES_JSON, null)
            ?: return defaultSchedules().also { saveSchedulesInternal(it) }

        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    arr.optJSONObject(i)?.let { ScheduleRule.fromJson(it) }?.let { add(it) }
                }
            }
        }.getOrElse { defaultSchedules() }
    }

    fun addOrUpdateSchedule(rule: ScheduleRule): Boolean {
        val current = getSchedules().toMutableList()
        val existingIndex = current.indexOfFirst { it.id == rule.id }

        if (existingIndex >= 0) {
            val existing = current[existingIndex]
            if (existing.enabled && !canDeleteRules()) return false
            current[existingIndex] = rule
        } else {
            current.add(rule)
        }

        saveSchedulesInternal(current)
        return true
    }

    fun toggleScheduleEnabled(ruleId: String): Boolean {
        val current = getSchedules().toMutableList()
        val idx = current.indexOfFirst { it.id == ruleId }
        if (idx < 0) return false

        val target = current[idx]
        if (target.enabled && !canDeleteRules()) return false

        current[idx] = target.copy(enabled = !target.enabled)
        saveSchedulesInternal(current)
        return true
    }

    fun deleteSchedule(ruleId: String): Boolean {
        val current = getSchedules().toMutableList()
        val target = current.firstOrNull { it.id == ruleId } ?: return false
        if (target.enabled && !canDeleteRules()) return false

        current.removeAll { it.id == ruleId }
        saveSchedulesInternal(current)
        return true
    }

    private fun saveSchedulesInternal(rules: List<ScheduleRule>) {
        val arr = JSONArray()
        rules.forEach { arr.put(it.toJson()) }
        prefs.edit().putString(KEY_SCHEDULES_JSON, arr.toString()).apply()
    }

    private fun defaultSchedules(): List<ScheduleRule> = listOf(
        ScheduleRule(
            id = "preset_night",
            name = "Nacht-Modus",
            enabled = false,
            days = DayOfWeek.entries.toSet(),
            startMinutes = 22 * 60,
            endMinutes = 7 * 60,
            preset = SchedulePreset.ALL_DISTRACTIONS
        ),
        ScheduleRule(
            id = "preset_focus",
            name = "Fokus-Zeit",
            enabled = false,
            days = setOf(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
            ),
            startMinutes = 9 * 60,
            endMinutes = 17 * 60,
            preset = SchedulePreset.SOCIAL_MEDIA
        )
    )

    // --- JSON-Backup anwenden ---

    fun applyBackup(payload: BackupPayload, replaceExisting: Boolean): Boolean {
        val allowReplace = replaceExisting && canDeleteRules()

        val finalDomains = if (allowReplace) {
            HashSet(payload.domains)
        } else {
            HashSet(getCustomDomains()).apply { addAll(payload.domains) }
        }

        val finalApps = if (allowReplace) {
            HashSet(payload.apps)
        } else {
            HashSet(getCustomApps()).apply { addAll(payload.apps) }
        }

        val finalKeywords = if (allowReplace) {
            HashSet(payload.keywords)
        } else {
            HashSet(getCustomKeywords()).apply { addAll(payload.keywords) }
        }

        val editor = prefs.edit()
            .putStringSet(KEY_CUSTOM_DOMAINS, finalDomains)
            .putStringSet(KEY_CUSTOM_APPS, finalApps)
            .putStringSet(KEY_CUSTOM_KEYWORDS, finalKeywords)

        if (payload.schedules.isNotEmpty()) {
            val finalSchedules = if (allowReplace) {
                payload.schedules
            } else {
                val byId = getSchedules().associateBy { it.id }.toMutableMap()
                for (incoming in payload.schedules) {
                    val existing = byId[incoming.id]
                    if (existing == null || !existing.enabled || canDeleteRules()) {
                        byId[incoming.id] = incoming
                    }
                }
                byId.values.toList()
            }
            val arr = JSONArray()
            finalSchedules.forEach { arr.put(it.toJson()) }
            editor.putString(KEY_SCHEDULES_JSON, arr.toString())
        }

        editor.apply()
        return allowReplace
    }

    fun registerChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.registerOnSharedPreferenceChangeListener(listener)
    }

    fun unregisterChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener) {
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
    }

    companion object {
        private const val KEY_STRICT_MODE = "strict_mode"
        private const val KEY_TOTAL_BLOCKS = "total_blocks"
        private const val KEY_BLOCKS_TODAY = "blocks_today"
        private const val KEY_LAST_DAY = "last_day"
        private const val KEY_UNLOCK_UNTIL = "unlock_until"

        const val KEY_CUSTOM_DOMAINS = "custom_domains"
        const val KEY_CUSTOM_APPS = "custom_apps"
        const val KEY_CUSTOM_KEYWORDS = "custom_keywords"
        const val KEY_SCHEDULES_JSON = "schedules_json"
    }
}
