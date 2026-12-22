package com.example.stopper.data

import android.content.Context
import android.annotation.SuppressLint
import android.content.SharedPreferences
import com.example.stopper.safety.RescueStore
import org.json.JSONArray
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.DayOfWeek
import java.time.LocalDate
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/**
 * Alle Einstellungen. Sicherheitsrelevante Werte werden mit `commit()` geschrieben, damit sie auch
 * einen sofortigen Prozessabbruch überstehen.
 */
@SuppressLint("ApplySharedPref")
class StopperPrefs internal constructor(
    private val prefs: SharedPreferences,
    private val filesDir: File,
    private val rescueStore: RescueStore
) {
    constructor(context: Context) : this(
        context.applicationContext.getSharedPreferences("stopper_prefs", Context.MODE_PRIVATE),
        context.applicationContext.filesDir,
        RescueStore.get(context)
    )

    val overlayImageFile: File get() = File(filesDir, "overlay_bg.jpg")
    val importedHostsFile: File get() = File(filesDir, "imported_hosts.txt")

    // --- Kern-Status & Anti-Bypass ---

    var isStrictModeEnabled: Boolean
        get() = prefs.getBoolean(KEY_STRICT_MODE, false)
        set(value) {
            prefs.edit().putBoolean(KEY_STRICT_MODE, value).commit()
            publishGuard()
        }

    /**
     * Ende des Hard-Locks. Liegt der Wert mehr als [MAX_LOCK_MS] in der Zukunft, ging die Uhr beim
     * Sperren oder geht sie jetzt falsch. Dann wird gekürzt, damit niemand jahrelang ausgesperrt ist.
     */
    val lockUntilEpochMs: Long
        get() {
            val stored = prefs.getLong(KEY_LOCK_UNTIL_MS, 0L)
            val latest = System.currentTimeMillis() + MAX_LOCK_MS
            if (stored <= latest) return stored
            prefs.edit().putLong(KEY_LOCK_UNTIL_MS, latest).apply()
            return latest
        }

    /** Aktiviert oder verlängert den Hard-Lock (nie verkürzen, höchstens 30 Tage). */
    fun extendLockUntil(epochMs: Long): Boolean {
        val target = epochMs.coerceAtMost(System.currentTimeMillis() + MAX_LOCK_MS)
        if (target <= lockUntilEpochMs) return false
        prefs.edit()
            .putBoolean(KEY_STRICT_MODE, true)
            .putLong(KEY_LOCK_UNTIL_MS, target)
            .commit()
        publishGuard()
        return true
    }

    fun isDateLocked(): Boolean = System.currentTimeMillis() < lockUntilEpochMs

    // --- Killswitch ---

    var killswitchDelayMinutes: Int
        get() = prefs.getInt(KEY_KILLSWITCH_DELAY_MIN, RescueStore.DEFAULT_DELAY_MINUTES)
            .coerceIn(RescueStore.MIN_DELAY_MINUTES, RescueStore.MAX_DELAY_MINUTES)
        set(value) {
            prefs.edit().putInt(KEY_KILLSWITCH_DELAY_MIN, value).commit()
            publishGuard()
        }

    fun hasKillswitchCode(): Boolean = prefs.getString(KEY_KILLSWITCH_CODE_HASH, null) != null

    /** Erzeugt einen neuen Notfallcode. Gespeichert wird nur der Hash, der Code ist einmalig sichtbar. */
    fun createKillswitchCode(): String {
        val code = RescueStore.generateCode()
        val salt = RescueStore.generateSalt()
        prefs.edit()
            .putString(KEY_KILLSWITCH_CODE_SALT, salt)
            .putString(KEY_KILLSWITCH_CODE_HASH, RescueStore.hashCode(salt, code))
            .commit()
        publishGuard()
        return code
    }

    fun clearKillswitchCode() {
        prefs.edit().remove(KEY_KILLSWITCH_CODE_SALT).remove(KEY_KILLSWITCH_CODE_HASH).commit()
        publishGuard()
    }

    /** Spiegelt die Schutzstufe in die Datei, die der Killswitch im eigenen Prozess liest. */
    fun publishGuard() {
        rescueStore.publishGuard(
            strict = isStrictModeEnabled,
            lockUntilMs = lockUntilEpochMs,
            delayMinutes = killswitchDelayMinutes,
            codeSalt = prefs.getString(KEY_KILLSWITCH_CODE_SALT, null),
            codeHash = prefs.getString(KEY_KILLSWITCH_CODE_HASH, null)
        )
    }

    /** Vom Killswitch aufgerufen: hebt alle Sperren der Einstellungen auf, Regeln bleiben erhalten. */
    fun disarm() {
        prefs.edit()
            .putBoolean(KEY_STRICT_MODE, false)
            .remove(KEY_LOCK_UNTIL_MS)
            .remove(KEY_UNLOCK_UNTIL)
            .commit()
        publishGuard()
    }

    var unlockMethod: UnlockMethod
        get() {
            val saved = prefs.getString(KEY_UNLOCK_METHOD, UnlockMethod.WAIT_TIMER.name)
            return UnlockMethod.entries.firstOrNull { it.name == saved } ?: UnlockMethod.WAIT_TIMER
        }
        set(value) = prefs.edit().putString(KEY_UNLOCK_METHOD, value.name).apply()

    var unlockWaitSeconds: Int
        get() = prefs.getInt(KEY_UNLOCK_WAIT_SEC, 120).coerceIn(30, 600)
        set(value) = prefs.edit().putInt(KEY_UNLOCK_WAIT_SEC, value.coerceIn(30, 600)).apply()

    fun hasPinSet(): Boolean = !prefs.getString(KEY_PIN_HASH, null).isNullOrBlank()

    fun setPin(pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }.toHex()
        prefs.edit()
            .putString(KEY_PIN_HASH, "$salt:${pbkdf2(pin, salt)}")
            .remove(KEY_PIN_FAILURES)
            .remove(KEY_PIN_BLOCKED_UNTIL)
            .apply()
    }

    fun pinBlockedSeconds(): Long {
        val remaining = prefs.getLong(KEY_PIN_BLOCKED_UNTIL, 0L) - System.currentTimeMillis()
        // Größere Werte entstehen nur durch eine verstellte Uhr und dürfen nicht aussperren.
        return if (remaining in 1..PIN_BLOCK_MS) (remaining + 999) / 1000 else 0L
    }

    fun verifyPin(candidate: String): Boolean {
        val stored = prefs.getString(KEY_PIN_HASH, null) ?: return false
        if (pinBlockedSeconds() > 0) return false

        val salt = stored.substringBefore(':', missingDelimiterValue = "")
        val correct = if (salt.isEmpty()) {
            stored == sha256(candidate) // Format bis v2.1, wird unten auf PBKDF2 umgestellt
        } else {
            stored.substringAfter(':') == pbkdf2(candidate, salt)
        }

        if (correct) {
            if (salt.isEmpty()) setPin(candidate)
            prefs.edit().remove(KEY_PIN_FAILURES).apply()
        } else {
            val failures = prefs.getInt(KEY_PIN_FAILURES, 0) + 1
            val editor = prefs.edit()
            if (failures >= MAX_PIN_FAILURES) {
                editor.remove(KEY_PIN_FAILURES)
                    .putLong(KEY_PIN_BLOCKED_UNTIL, System.currentTimeMillis() + PIN_BLOCK_MS)
            } else {
                editor.putInt(KEY_PIN_FAILURES, failures)
            }
            editor.apply()
        }
        return correct
    }

    fun grantEmergencyUnlock() {
        if (isDateLocked()) return
        prefs.edit().putLong(KEY_UNLOCK_UNTIL, System.currentTimeMillis() + UNLOCK_WINDOW_MS).apply()
    }

    fun endEmergencyUnlock() {
        prefs.edit().remove(KEY_UNLOCK_UNTIL).apply()
    }

    /** Ende des Wartungsfensters oder 0, wenn keines offen ist. */
    val unlockUntilEpochMs: Long
        get() {
            val until = prefs.getLong(KEY_UNLOCK_UNTIL, 0L)
            val remaining = until - System.currentTimeMillis()
            return if (!isDateLocked() && remaining in 1..UNLOCK_WINDOW_MS) until else 0L
        }

    fun isEmergencyUnlocked(): Boolean = unlockUntilEpochMs > 0L

    fun remainingUnlockSeconds(): Long {
        val until = unlockUntilEpochMs
        return if (until > 0L) ((until - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L) else 0L
    }

    fun canRelaxRestrictions(): Boolean = !isStrictModeEnabled || isEmergencyUnlocked()

    // --- Streak & Zähler ---

    var streakStartEpochMs: Long
        get() {
            val stored = prefs.getLong(KEY_STREAK_START_MS, 0L)
            if (stored <= 0L) {
                val now = System.currentTimeMillis()
                prefs.edit().putLong(KEY_STREAK_START_MS, now).apply()
                return now
            }
            return stored
        }
        set(value) = prefs.edit().putLong(KEY_STREAK_START_MS, value).apply()

    fun resetStreak() {
        streakStartEpochMs = System.currentTimeMillis()
    }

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

    // --- Filter- & Kategorie-Schalter ---

    var enablePornBuiltin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_PORN_BUILTIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_PORN_BUILTIN, value).apply()

    var enableGamblingBuiltin: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_GAMBLING_BUILTIN, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_GAMBLING_BUILTIN, value).apply()

    var enableAssetHosts: Boolean
        get() = prefs.getBoolean(KEY_ENABLE_ASSET_HOSTS, true)
        set(value) = prefs.edit().putBoolean(KEY_ENABLE_ASSET_HOSTS, value).apply()

    var blockYoutubeShorts: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_YT_SHORTS, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_YT_SHORTS, value).apply()

    var blockInstagramReels: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_IG_REELS, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_IG_REELS, value).apply()

    var blockTikTok: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_TIKTOK, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_TIKTOK, value).apply()

    var shortVideoSilentBack: Boolean
        get() = prefs.getBoolean(KEY_SHORT_VIDEO_SILENT, true)
        set(value) = prefs.edit().putBoolean(KEY_SHORT_VIDEO_SILENT, value).apply()

    var blockUnknownBrowsers: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_UNKNOWN_BROWSERS, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_UNKNOWN_BROWSERS, value).apply()

    var blockIncognito: Boolean
        get() = prefs.getBoolean(KEY_BLOCK_INCOGNITO, false)
        set(value) = prefs.edit().putBoolean(KEY_BLOCK_INCOGNITO, value).apply()

    var inAppScanIntervalMs: Long
        get() = prefs.getLong(KEY_INAPP_SCAN_INTERVAL, 700L).coerceIn(300L, 2000L)
        set(value) = prefs.edit().putLong(KEY_INAPP_SCAN_INTERVAL, value.coerceIn(300L, 2000L)).apply()

    var triggerLogEnabled: Boolean
        get() = prefs.getBoolean(KEY_TRIGGER_LOG_ENABLED, true)
        set(value) = prefs.edit().putBoolean(KEY_TRIGGER_LOG_ENABLED, value).apply()

    var isAppDisguised: Boolean
        get() = prefs.getBoolean(KEY_APP_DISGUISED, false)
        set(value) = prefs.edit().putBoolean(KEY_APP_DISGUISED, value).apply()

    // --- Overlay-Personalisierung ---

    var overlayCooldownSeconds: Int
        get() = prefs.getInt(KEY_OVERLAY_COOLDOWN_SEC, 8).coerceIn(3, 60)
        set(value) = prefs.edit().putInt(KEY_OVERLAY_COOLDOWN_SEC, value.coerceIn(3, 60)).apply()

    var vibrationStrength: VibrationStrength
        get() {
            val saved = prefs.getString(KEY_VIBRATION_STRENGTH, VibrationStrength.MEDIUM.name)
            return VibrationStrength.entries.firstOrNull { it.name == saved } ?: VibrationStrength.MEDIUM
        }
        set(value) = prefs.edit().putString(KEY_VIBRATION_STRENGTH, value.name).apply()

    var overlayWarningSound: Boolean
        get() = prefs.getBoolean(KEY_OVERLAY_SOUND, false)
        set(value) = prefs.edit().putBoolean(KEY_OVERLAY_SOUND, value).apply()

    var replacementAppPackage: String
        get() = prefs.getString(KEY_REPLACEMENT_APP, "") ?: ""
        set(value) = prefs.edit().putString(KEY_REPLACEMENT_APP, value.trim()).apply()

    var importedHostsName: String
        get() = prefs.getString(KEY_IMPORTED_HOSTS_NAME, "") ?: ""
        set(value) = prefs.edit().putString(KEY_IMPORTED_HOSTS_NAME, value).apply()

    var loadedDomainCount: Int
        get() = prefs.getInt(KEY_LOADED_DOMAIN_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_LOADED_DOMAIN_COUNT, value).apply()

    var importedHostsCount: Int
        get() = prefs.getInt(KEY_IMPORTED_HOSTS_COUNT, 0)
        set(value) = prefs.edit().putInt(KEY_IMPORTED_HOSTS_COUNT, value).apply()

    fun getWhyQuotes(): List<String> {
        val raw = prefs.getString(KEY_WHY_QUOTES, null) ?: return defaultQuotes()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val s = arr.optString(i, "").trim()
                    if (s.isNotEmpty()) add(s)
                }
            }.ifEmpty { defaultQuotes() }
        }.getOrElse { defaultQuotes() }
    }

    fun setWhyQuotes(quotes: List<String>) {
        val cleaned = quotes.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val arr = JSONArray()
        cleaned.forEach { arr.put(it) }
        prefs.edit().putString(KEY_WHY_QUOTES, arr.toString()).apply()
    }

    fun pickRandomQuote(): String {
        val list = getWhyQuotes()
        return list.randomOrNull() ?: "Kurze Pause. Folge nicht dem automatischen Impuls."
    }

    private fun defaultQuotes(): List<String> = listOf(
        "Kurze Pause. Folge nicht dem automatischen Impuls.",
        "5 Minuten Ablenkung kosten dich den Rest des Tagesfokus.",
        "Du entscheidest – nicht der Algorithmus oder ein Reflex.",
        "Atme tief ein. Der Impuls flaut in unter 90 Sekunden ab."
    )

    // --- Eigene Listen (Domains, Whitelist, Apps, Keywords, In-App-Scan) ---

    fun getCustomDomains(): Set<String> = getSetCopy(KEY_CUSTOM_DOMAINS)
    fun getWhitelistDomains(): Set<String> = getSetCopy(KEY_WHITELIST_DOMAINS)
    fun getCustomApps(): Set<String> = getSetCopy(KEY_CUSTOM_APPS)
    fun getCustomKeywords(): Set<String> = getSetCopy(KEY_CUSTOM_KEYWORDS)

    fun getInAppScanPackages(): Set<String> {
        if (!prefs.contains(KEY_INAPP_SCAN_PACKAGES)) {
            return DEFAULT_INAPP_SCAN_PACKAGES
        }
        return getSetCopy(KEY_INAPP_SCAN_PACKAGES)
    }

    fun addCustomDomain(domain: String): Boolean = addToSet(KEY_CUSTOM_DOMAINS, domain)
    fun addWhitelistDomain(domain: String): Boolean {
        // Whitelist entsperrt Seiten -> im Strikten Modus geschützt!
        if (!canRelaxRestrictions()) return false
        return addToSet(KEY_WHITELIST_DOMAINS, domain)
    }
    fun addCustomApp(packageName: String): Boolean = addToSet(KEY_CUSTOM_APPS, packageName)
    fun addCustomKeyword(keyword: String): Boolean = addToSet(KEY_CUSTOM_KEYWORDS, keyword)
    fun addInAppScanPackage(packageName: String): Boolean {
        val updated = HashSet(getInAppScanPackages())
        if (!updated.add(packageName)) return false
        prefs.edit().putStringSet(KEY_INAPP_SCAN_PACKAGES, updated).apply()
        return true
    }

    fun removeCustomDomain(domain: String): Boolean = removeFromSetIfAllowed(KEY_CUSTOM_DOMAINS, domain)
    fun removeWhitelistDomain(domain: String): Boolean {
        // Whitelist entfernen verschärft den Schutz -> immer erlaubt!
        val updated = getSetCopy(KEY_WHITELIST_DOMAINS)
        if (!updated.remove(domain)) return false
        prefs.edit().putStringSet(KEY_WHITELIST_DOMAINS, updated).apply()
        return true
    }
    fun removeCustomApp(packageName: String): Boolean = removeFromSetIfAllowed(KEY_CUSTOM_APPS, packageName)
    fun removeCustomKeyword(keyword: String): Boolean = removeFromSetIfAllowed(KEY_CUSTOM_KEYWORDS, keyword)
    fun removeInAppScanPackage(packageName: String): Boolean {
        if (!canRelaxRestrictions()) return false
        val updated = HashSet(getInAppScanPackages())
        if (!updated.remove(packageName)) return false
        prefs.edit().putStringSet(KEY_INAPP_SCAN_PACKAGES, updated).apply()
        return true
    }

    fun notifyHostsFileChanged() {
        prefs.edit().putLong(KEY_HOSTS_RELOAD_TOKEN, System.currentTimeMillis()).apply()
    }

    private fun getSetCopy(key: String): HashSet<String> =
        HashSet(prefs.getStringSet(key, emptySet()) ?: emptySet())

    private fun addToSet(key: String, value: String): Boolean {
        val updated = getSetCopy(key)
        if (!updated.add(value)) return false
        prefs.edit().putStringSet(key, updated).apply()
        return true
    }

    private fun removeFromSetIfAllowed(key: String, value: String): Boolean {
        if (!canRelaxRestrictions()) return false
        val updated = getSetCopy(key)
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
            if (existing.enabled && !canRelaxRestrictions()) return false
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
        if (target.enabled && !canRelaxRestrictions()) return false

        current[idx] = target.copy(enabled = !target.enabled)
        saveSchedulesInternal(current)
        return true
    }

    fun deleteSchedule(ruleId: String): Boolean {
        val current = getSchedules().toMutableList()
        val target = current.firstOrNull { it.id == ruleId } ?: return false
        if (target.enabled && !canRelaxRestrictions()) return false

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

    // --- Backup anwenden ---

    fun applyBackup(payload: BackupPayload, replaceExisting: Boolean): Boolean {
        val allowRelax = canRelaxRestrictions()
        val allowReplace = replaceExisting && allowRelax

        val finalDomains = if (allowReplace) HashSet(payload.domains)
        else HashSet(getCustomDomains()).apply { addAll(payload.domains) }

        val finalApps = if (allowReplace) HashSet(payload.apps)
        else HashSet(getCustomApps()).apply { addAll(payload.apps) }

        val finalKeywords = if (allowReplace) HashSet(payload.keywords)
        else HashSet(getCustomKeywords()).apply { addAll(payload.keywords) }

        val editor = prefs.edit()
            .putStringSet(KEY_CUSTOM_DOMAINS, finalDomains)
            .putStringSet(KEY_CUSTOM_APPS, finalApps)
            .putStringSet(KEY_CUSTOM_KEYWORDS, finalKeywords)

        if (allowRelax && payload.whitelistDomains != null) {
            val finalWhite = if (allowReplace) HashSet(payload.whitelistDomains)
            else HashSet(getWhitelistDomains()).apply { addAll(payload.whitelistDomains) }
            editor.putStringSet(KEY_WHITELIST_DOMAINS, finalWhite)
        }

        if (payload.inAppScanPackages != null) {
            val finalScan = if (allowReplace) HashSet(payload.inAppScanPackages)
            else HashSet(getInAppScanPackages()).apply { addAll(payload.inAppScanPackages) }
            editor.putStringSet(KEY_INAPP_SCAN_PACKAGES, finalScan)
        }

        if (payload.schedules.isNotEmpty()) {
            val finalSchedules = if (allowReplace) {
                payload.schedules
            } else {
                val byId = getSchedules().associateBy { it.id }.toMutableMap()
                for (incoming in payload.schedules) {
                    val existing = byId[incoming.id]
                    if (existing == null || !existing.enabled || allowRelax) {
                        byId[incoming.id] = incoming
                    }
                }
                byId.values.toList()
            }
            val arr = JSONArray()
            finalSchedules.forEach { arr.put(it.toJson()) }
            editor.putString(KEY_SCHEDULES_JSON, arr.toString())
        }

        // Einstellungen anwenden (im Strikten Modus nur Verschärfungen oder harmlose UI-Optionen)
        payload.settings?.let { s ->
            fun applyToggle(key: String, current: Boolean, incoming: Boolean?) {
                if (incoming == null) return
                if (allowRelax || (!current && incoming)) {
                    editor.putBoolean(key, incoming)
                }
            }
            applyToggle(KEY_ENABLE_PORN_BUILTIN, enablePornBuiltin, s.enablePornBuiltin)
            applyToggle(KEY_ENABLE_GAMBLING_BUILTIN, enableGamblingBuiltin, s.enableGamblingBuiltin)
            applyToggle(KEY_ENABLE_ASSET_HOSTS, enableAssetHosts, s.enableAssetHosts)
            applyToggle(KEY_BLOCK_YT_SHORTS, blockYoutubeShorts, s.blockYoutubeShorts)
            applyToggle(KEY_BLOCK_IG_REELS, blockInstagramReels, s.blockInstagramReels)
            applyToggle(KEY_BLOCK_TIKTOK, blockTikTok, s.blockTikTok)
            applyToggle(KEY_BLOCK_UNKNOWN_BROWSERS, blockUnknownBrowsers, s.blockUnknownBrowsers)
            applyToggle(KEY_BLOCK_INCOGNITO, blockIncognito, s.blockIncognito)

            s.shortVideoSilentBack?.let { editor.putBoolean(KEY_SHORT_VIDEO_SILENT, it) }
            s.overlayCooldownSeconds?.let {
                if (allowRelax || it >= overlayCooldownSeconds) {
                    editor.putInt(KEY_OVERLAY_COOLDOWN_SEC, it.coerceIn(3, 60))
                }
            }
            s.vibrationStrength?.let { editor.putString(KEY_VIBRATION_STRENGTH, it.name) }
            s.overlayWarningSound?.let { editor.putBoolean(KEY_OVERLAY_SOUND, it) }
            s.replacementAppPackage?.let { editor.putString(KEY_REPLACEMENT_APP, it) }
            s.inAppScanIntervalMs?.let {
                if (allowRelax || it <= inAppScanIntervalMs) {
                    editor.putLong(KEY_INAPP_SCAN_INTERVAL, it.coerceIn(300L, 2000L))
                }
            }
            s.triggerLogEnabled?.let { editor.putBoolean(KEY_TRIGGER_LOG_ENABLED, it) }
            s.whyQuotes?.takeIf { it.isNotEmpty() }?.let { list ->
                val arr = JSONArray()
                list.forEach { arr.put(it) }
                editor.putString(KEY_WHY_QUOTES, arr.toString())
            }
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

    private fun sha256(input: String): String =
        MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8)).toHex()

    private fun pbkdf2(pin: String, salt: String): String =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(PBEKeySpec(pin.toCharArray(), salt.toByteArray(), PIN_ITERATIONS, 256))
            .encoded.toHex()

    private fun ByteArray.toHex() = joinToString("") { "%02x".format(it) }

    companion object {
        val DEFAULT_INAPP_SCAN_PACKAGES = setOf(
            "com.reddit.frontpage",
            "com.twitter.android",
            "com.instagram.android",
            "org.telegram.messenger"
        )

        const val MAX_LOCK_MS = 30L * 24 * 60 * 60 * 1000
        const val UNLOCK_WINDOW_MS = 5 * 60 * 1000L
        private const val MAX_PIN_FAILURES = 5
        private const val PIN_BLOCK_MS = 60_000L
        private const val PIN_ITERATIONS = 20_000

        const val KEY_STRICT_MODE = "strict_mode"
        const val KEY_LOCK_UNTIL_MS = "lock_until_ms"
        private const val KEY_UNLOCK_METHOD = "unlock_method"
        private const val KEY_UNLOCK_WAIT_SEC = "unlock_wait_sec"
        private const val KEY_PIN_HASH = "pin_hash"
        const val KEY_UNLOCK_UNTIL = "unlock_until"
        private const val KEY_PIN_FAILURES = "pin_failures"
        private const val KEY_PIN_BLOCKED_UNTIL = "pin_blocked_until"
        private const val KEY_KILLSWITCH_DELAY_MIN = "killswitch_delay_min"
        private const val KEY_KILLSWITCH_CODE_SALT = "killswitch_code_salt"
        private const val KEY_KILLSWITCH_CODE_HASH = "killswitch_code_hash"

        private const val KEY_STREAK_START_MS = "streak_start_ms"
        const val KEY_TOTAL_BLOCKS = "total_blocks"
        private const val KEY_BLOCKS_TODAY = "blocks_today"
        private const val KEY_LAST_DAY = "last_day"

        const val KEY_ENABLE_PORN_BUILTIN = "enable_porn_builtin"
        const val KEY_ENABLE_GAMBLING_BUILTIN = "enable_gambling_builtin"
        const val KEY_ENABLE_ASSET_HOSTS = "enable_asset_hosts"
        const val KEY_HOSTS_RELOAD_TOKEN = "hosts_reload_token"

        const val KEY_BLOCK_YT_SHORTS = "block_yt_shorts"
        const val KEY_BLOCK_IG_REELS = "block_ig_reels"
        const val KEY_BLOCK_TIKTOK = "block_tiktok"
        private const val KEY_SHORT_VIDEO_SILENT = "short_video_silent"
        const val KEY_BLOCK_UNKNOWN_BROWSERS = "block_unknown_browsers"
        const val KEY_BLOCK_INCOGNITO = "block_incognito"
        const val KEY_INAPP_SCAN_INTERVAL = "inapp_scan_interval"
        private const val KEY_TRIGGER_LOG_ENABLED = "trigger_log_enabled"
        private const val KEY_APP_DISGUISED = "app_disguised"

        private const val KEY_OVERLAY_COOLDOWN_SEC = "overlay_cooldown_sec"
        private const val KEY_VIBRATION_STRENGTH = "vibration_strength"
        private const val KEY_OVERLAY_SOUND = "overlay_sound"
        private const val KEY_REPLACEMENT_APP = "replacement_app"
        private const val KEY_WHY_QUOTES = "why_quotes"

        private const val KEY_IMPORTED_HOSTS_NAME = "imported_hosts_name"
        private const val KEY_IMPORTED_HOSTS_COUNT = "imported_hosts_count"
        private const val KEY_LOADED_DOMAIN_COUNT = "loaded_domain_count"

        const val KEY_CUSTOM_DOMAINS = "custom_domains"
        const val KEY_WHITELIST_DOMAINS = "whitelist_domains"
        const val KEY_CUSTOM_APPS = "custom_apps"
        const val KEY_CUSTOM_KEYWORDS = "custom_keywords"
        const val KEY_INAPP_SCAN_PACKAGES = "inapp_scan_packages"
        const val KEY_SCHEDULES_JSON = "schedules_json"
    }
}
