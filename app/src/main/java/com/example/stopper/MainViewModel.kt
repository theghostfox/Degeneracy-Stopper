package com.example.stopper

import android.app.Application
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.ContentResolver
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.stopper.data.BackupManager
import com.example.stopper.data.BackupPayload
import com.example.stopper.data.DomainIndex
import com.example.stopper.data.Domains
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.data.ScheduleRule
import com.example.stopper.data.StopperPrefs
import com.example.stopper.data.TriggerLogManager
import com.example.stopper.data.TriggerStats
import com.example.stopper.data.UnlockMethod
import com.example.stopper.data.VibrationStrength
import com.example.stopper.engine.RuleRepository
import com.example.stopper.safety.CrashGuard
import com.example.stopper.safety.ProtectedPackages
import com.example.stopper.safety.Rescue
import com.example.stopper.safety.RescueStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.InputStream
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class StopperUiState(
    val isServiceEnabled: Boolean = false,
    val isServiceRunning: Boolean = false,
    val isDeviceAdminActive: Boolean = false,
    val isBatteryUnrestricted: Boolean = false,
    val isKilled: Boolean = false,
    val pauseRemainingMs: Long = 0L,
    val crashReport: String? = null,
    val isStrictModeEnabled: Boolean = false,
    val isDateLocked: Boolean = false,
    val lockUntilEpochMs: Long = 0L,
    val remainingUnlockSeconds: Long = 0L,
    val canRelaxRestrictions: Boolean = true,
    val unlockMethod: UnlockMethod = UnlockMethod.WAIT_TIMER,
    val unlockWaitSeconds: Int = 120,
    val hasPinSet: Boolean = false,
    val killswitchDelayMinutes: Int = RescueStore.DEFAULT_DELAY_MINUTES,
    val hasKillswitchCode: Boolean = false,
    val streakStartEpochMs: Long = System.currentTimeMillis(),
    val blocksToday: Int = 0,
    val totalBlocks: Int = 0,
    val loadedDomainCount: Int = 0,
    val importedHostsName: String = "",
    val importedHostsCount: Int = 0,
    val enablePornBuiltin: Boolean = true,
    val enableGamblingBuiltin: Boolean = true,
    val enableAssetHosts: Boolean = true,
    val customDomains: List<String> = emptyList(),
    val whitelistDomains: List<String> = emptyList(),
    val customApps: List<String> = emptyList(),
    val customKeywords: List<String> = emptyList(),
    val inAppScanPackages: List<String> = emptyList(),
    val schedules: List<ScheduleRule> = emptyList(),
    val triggerStats: TriggerStats = TriggerStats(0, 0, 0, IntArray(24), null, null, emptyList()),
    val overlayCooldownSeconds: Int = 8,
    val vibrationStrength: VibrationStrength = VibrationStrength.MEDIUM,
    val overlayWarningSound: Boolean = false,
    val hasOverlayImage: Boolean = false,
    val whyQuotes: List<String> = emptyList(),
    val replacementAppPackage: String = "",
    val blockYoutubeShorts: Boolean = false,
    val blockInstagramReels: Boolean = false,
    val blockTikTok: Boolean = false,
    val shortVideoSilentBack: Boolean = true,
    val blockIncognito: Boolean = false,
    val blockUnknownBrowsers: Boolean = false,
    val inAppScanIntervalMs: Long = 700L,
    val triggerLogEnabled: Boolean = true,
    val isAppDisguised: Boolean = false
) {
    /** Lockern ist gerade nicht erlaubt (Strikter Modus ohne offenes Wartungsfenster). */
    val locked: Boolean get() = !canRelaxRestrictions
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    val prefs = StopperPrefs(app)
    private val store = RescueStore.get(app)
    private val crashGuard = CrashGuard.get(app)
    private val triggerLog = TriggerLogManager.get(app)
    private val resolver: ContentResolver = app.contentResolver
    private val packageManager: PackageManager = app.packageManager

    private val _state = MutableStateFlow(StopperUiState())
    val state: StateFlow<StopperUiState> = _state.asStateFlow()

    private val _installedApps = MutableStateFlow<List<InstalledAppInfo>>(emptyList())
    val installedApps: StateFlow<List<InstalledAppInfo>> = _installedApps.asStateFlow()

    private val _pendingBackup = MutableStateFlow<BackupPayload?>(null)
    val pendingBackup: StateFlow<BackupPayload?> = _pendingBackup.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    val messages: SharedFlow<String> = _messages

    private val appNames = ConcurrentHashMap<String, String>()
    private val refreshRequests = Channel<Unit>(Channel.CONFLATED)
    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> refresh() }

    init {
        if (store.isKilled()) prefs.disarm() else prefs.publishGuard()
        prefs.registerChangeListener(prefsListener)
        _state.value = buildState()
        viewModelScope.launch(Dispatchers.Default) {
            while (true) {
                val current = _state.value
                // Kurz nach dem App-Start verbindet Android den Dienst oft erst mit Verzögerung.
                val serviceStarting = current.isServiceEnabled && !current.isServiceRunning && !current.isKilled
                if (current.remainingUnlockSeconds > 0 || current.pauseRemainingMs > 0 || serviceStarting) {
                    withTimeoutOrNull(1_000L) { refreshRequests.receive() }
                } else {
                    refreshRequests.receive()
                }
                _state.value = buildState()
            }
        }
        loadInstalledApps()
    }

    override fun onCleared() {
        prefs.unregisterChangeListener(prefsListener)
    }

    fun refresh() {
        refreshRequests.trySend(Unit)
    }

    fun message(text: String) {
        _messages.tryEmit(text)
    }

    // --- Schutz ---

    /** Führt eine Lockerung nur aus, wenn sie gerade erlaubt ist. */
    private inline fun relaxing(allowed: Boolean = false, action: () -> Unit) {
        if (allowed || prefs.canRelaxRestrictions()) {
            action()
            refresh()
        } else {
            message("Im Strikten Modus gesperrt. Entsperre zuerst unter „Übersicht“.")
        }
    }

    fun enableStrictMode() {
        prefs.isStrictModeEnabled = true
        message("Strikter Modus aktiviert.")
        refresh()
    }

    fun disableStrictMode() = relaxing {
        prefs.isStrictModeEnabled = false
        prefs.endEmergencyUnlock()
        message("Strikter Modus deaktiviert.")
    }

    fun onUnlocked() {
        prefs.grantEmergencyUnlock()
        message("Entsperrt: 5 Minuten lang kannst du alles ändern.")
        refresh()
    }

    fun endUnlock() {
        prefs.endEmergencyUnlock()
        refresh()
    }

    fun setHardLock(untilEpochMs: Long) {
        if (prefs.extendLockUntil(untilEpochMs)) message("Hard-Lock aktiviert.")
        else message("Der Hard-Lock kann nur verlängert werden.")
        refresh()
    }

    fun rearm() {
        Rescue.rearm(getApplication())
        StopperAccessibilityService.refresh()
        refresh()
    }

    fun endPause() {
        store.clearPause()
        StopperAccessibilityService.refresh()
        refresh()
    }

    fun clearCrashReport() {
        crashGuard.clearReport()
        refresh()
    }

    fun setUnlockMethod(method: UnlockMethod) = relaxing { prefs.unlockMethod = method }
    fun setUnlockWait(seconds: Int) = relaxing(seconds >= prefs.unlockWaitSeconds) { prefs.unlockWaitSeconds = seconds }

    fun setPin(pin: String) = relaxing {
        prefs.setPin(pin)
        prefs.unlockMethod = UnlockMethod.PIN
        message("PIN gespeichert.")
    }

    fun setKillswitchDelay(minutes: Int) =
        relaxing(minutes >= prefs.killswitchDelayMinutes) { prefs.killswitchDelayMinutes = minutes }

    /** Liefert den neuen Code zur einmaligen Anzeige oder null, wenn gerade gesperrt. */
    fun createKillswitchCode(): String? {
        var code: String? = null
        relaxing { code = prefs.createKillswitchCode() }
        return code
    }

    fun clearKillswitchCode() {
        prefs.clearKillswitchCode()
        refresh()
    }

    // --- Filter ---

    fun setPornBuiltin(on: Boolean) = relaxing(on) { prefs.enablePornBuiltin = on }
    fun setGamblingBuiltin(on: Boolean) = relaxing(on) { prefs.enableGamblingBuiltin = on }
    fun setAssetHosts(on: Boolean) = relaxing(on) { prefs.enableAssetHosts = on }
    fun setYoutubeShorts(on: Boolean) = relaxing(on) { prefs.blockYoutubeShorts = on }
    fun setInstagramReels(on: Boolean) = relaxing(on) { prefs.blockInstagramReels = on }
    fun setTikTok(on: Boolean) = relaxing(on) { prefs.blockTikTok = on }
    fun setSilentBack(on: Boolean) = relaxing(!on) { prefs.shortVideoSilentBack = on }
    fun setIncognito(on: Boolean) = relaxing(on) { prefs.blockIncognito = on }
    fun setUnknownBrowsers(on: Boolean) = relaxing(on) { prefs.blockUnknownBrowsers = on }
    fun setScanInterval(ms: Long) = relaxing(ms <= prefs.inAppScanIntervalMs) { prefs.inAppScanIntervalMs = ms }

    fun addScanApp(pkg: String) {
        prefs.addInAppScanPackage(pkg)
        refresh()
    }

    fun removeScanApp(pkg: String) = relaxing { prefs.removeInAppScanPackage(pkg) }

    // --- Eigene Regeln ---

    /** Liefert eine Fehlermeldung oder null bei Erfolg. */
    fun addDomain(raw: String): String? {
        val domain = Domains.normalize(raw) ?: return "Das ist keine gültige Domain."
        return if (prefs.addCustomDomain(domain)) added("$domain ist jetzt blockiert.") else "Steht schon auf der Liste."
    }

    fun addWhitelist(raw: String): String? {
        val domain = Domains.normalize(raw) ?: return "Das ist keine gültige Domain."
        if (!prefs.canRelaxRestrictions()) return "Im Strikten Modus gesperrt."
        return if (prefs.addWhitelistDomain(domain)) added("$domain ist jetzt erlaubt.") else "Steht schon auf der Liste."
    }

    fun addKeyword(raw: String): String? {
        val keyword = raw.trim().lowercase(Locale.ROOT)
        if (keyword.length < 3) return "Mindestens 3 Zeichen."
        return if (prefs.addCustomKeyword(keyword)) added("„$keyword“ wird jetzt blockiert.") else "Steht schon auf der Liste."
    }

    fun addApp(raw: String): String? {
        val pkg = raw.trim()
        if (!pkg.contains('.') || pkg.any { it.isWhitespace() }) return "Das ist kein gültiger Paketname."
        if (pkg in ProtectedPackages.resolve(getApplication())) {
            return "Diese App ist für die Bedienung des Handys nötig und kann nicht gesperrt werden."
        }
        return if (prefs.addCustomApp(pkg)) added("${appName(pkg)} ist jetzt gesperrt.") else "Steht schon auf der Liste."
    }

    private fun added(text: String): String? {
        message(text)
        refresh()
        return null
    }

    fun removeDomain(domain: String) = relaxing { prefs.removeCustomDomain(domain) }
    fun removeKeyword(keyword: String) = relaxing { prefs.removeCustomKeyword(keyword) }
    fun removeApp(pkg: String) = relaxing { prefs.removeCustomApp(pkg) }

    fun removeWhitelist(domain: String) {
        prefs.removeWhitelistDomain(domain)
        refresh()
    }

    // --- Zeitpläne ---

    fun toggleSchedule(rule: ScheduleRule) = relaxing(!rule.enabled) { prefs.toggleScheduleEnabled(rule.id) }
    fun deleteSchedule(rule: ScheduleRule) = relaxing(!rule.enabled) { prefs.deleteSchedule(rule.id) }

    fun saveSchedule(rule: ScheduleRule) {
        if (prefs.addOrUpdateSchedule(rule)) message("Zeitplan gespeichert.")
        else message("Aktive Zeitpläne sind im Strikten Modus gesperrt.")
        refresh()
    }

    // --- Overlay & System ---

    fun setCooldown(seconds: Int) =
        relaxing(seconds >= prefs.overlayCooldownSeconds) { prefs.overlayCooldownSeconds = seconds }

    fun setVibration(strength: VibrationStrength) { prefs.vibrationStrength = strength }
    fun setWarningSound(on: Boolean) { prefs.overlayWarningSound = on }
    fun setQuotes(quotes: List<String>) { prefs.setWhyQuotes(quotes) }
    fun setReplacementApp(pkg: String) { prefs.replacementAppPackage = pkg }
    fun setTriggerLog(on: Boolean) { prefs.triggerLogEnabled = on }

    fun resetStreak() {
        prefs.resetStreak()
        message("Streak neu gestartet.")
    }

    fun clearTriggerLog() = relaxing { triggerLog.clearLog() }

    fun clearOverlayImage() {
        prefs.overlayImageFile.delete()
        refresh()
    }

    fun setDisguised(disguise: Boolean) {
        val app = getApplication<Application>()
        val normal = ComponentName(app, "com.example.stopper.LauncherDefault")
        val disguised = ComponentName(app, "com.example.stopper.LauncherDisguised")
        // Erst den neuen Eintrag aktivieren, damit die App nie ohne Symbol dasteht.
        val (show, hide) = if (disguise) disguised to normal else normal to disguised
        runCatching {
            packageManager.setComponentEnabledSetting(
                show, PackageManager.COMPONENT_ENABLED_STATE_ENABLED, PackageManager.DONT_KILL_APP
            )
            packageManager.setComponentEnabledSetting(
                hide, PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP
            )
            prefs.isAppDisguised = disguise
        }.onSuccess {
            message(if (disguise) "Die App heißt im Launcher jetzt „Fokus-Notizen“." else "Normales Symbol wiederhergestellt.")
        }.onFailure { message("Das Symbol konnte nicht geändert werden.") }
    }

    // --- Dateien ---

    fun saveOverlayImage(uri: Uri) = fileJob("Das Bild konnte nicht geladen werden.") {
        val bitmap = decodeImage(uri)
        replaceFile(prefs.overlayImageFile) { target ->
            target.outputStream().use { check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it)) }
        }
        message("Hintergrundbild gespeichert.")
    }

    fun importHosts(uri: Uri) = fileJob("Die Liste konnte nicht importiert werden.") {
        val name = displayName(uri) ?: "Hosts-Datei"
        // Im Strikten Modus darf eine neue Liste die alte nur ergänzen, nicht ersetzen.
        val append = !prefs.canRelaxRestrictions() && prefs.importedHostsFile.exists()
        var domains = 0
        replaceFile(prefs.importedHostsFile) { target ->
            target.outputStream().use { out ->
                if (append) prefs.importedHostsFile.inputStream().use { it.copyTo(out) }
                out.write('\n'.code)
                openInput(uri).use { it.copyLimitedTo(out, MAX_HOSTS_BYTES) }
            }
            domains = target.inputStream().use { RuleRepository.readList(it, DomainIndex.Builder()) }
            if (domains == 0) throw UserError("In dieser Datei stehen keine Domains.")
        }
        prefs.importedHostsName = name
        prefs.importedHostsCount = domains
        prefs.notifyHostsFileChanged()
        message("„$name“ importiert: $domains Domains.")
    }

    fun deleteImportedHosts() = relaxing {
        prefs.importedHostsFile.delete()
        prefs.importedHostsName = ""
        prefs.importedHostsCount = 0
        prefs.notifyHostsFileChanged()
        message("Importierte Liste entfernt.")
    }

    fun exportBackup(uri: Uri) = fileJob("Das Backup konnte nicht gespeichert werden.") {
        val json = BackupManager.createJson(prefs)
        val output = resolver.openOutputStream(uri, "wt") ?: throw UserError("Die Zieldatei lässt sich nicht öffnen.")
        output.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        message("Backup gespeichert.")
    }

    fun readBackup(uri: Uri) = fileJob("Das ist keine gültige Backup-Datei.") {
        val bytes = java.io.ByteArrayOutputStream()
        openInput(uri).use { it.copyLimitedTo(bytes, MAX_BACKUP_BYTES) }
        _pendingBackup.value = BackupManager.parseJson(
            rawJson = bytes.toString("UTF-8"),
            ownPackageName = getApplication<Application>().packageName,
            protectedPackages = ProtectedPackages.resolve(getApplication())
        )
    }

    fun applyBackup(payload: BackupPayload, replaceExisting: Boolean) {
        _pendingBackup.value = null
        prefs.applyBackup(payload, replaceExisting)
        message(if (replaceExisting) "Backup wiederhergestellt." else "Backup zusammengeführt.")
        refresh()
    }

    fun dismissBackup() {
        _pendingBackup.value = null
    }

    private class UserError(message: String) : Exception(message)

    private fun fileJob(errorText: String, block: () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                block()
            } catch (error: UserError) {
                message(error.message ?: errorText)
            } catch (_: Exception) {
                message(errorText)
            } catch (_: OutOfMemoryError) {
                message("Die Datei ist zu groß.")
            }
            refresh()
        }
    }

    /** Schreibt zuerst in eine Nebendatei. Bei Fehlern bleibt der bisherige Stand erhalten. */
    private fun replaceFile(target: File, write: (File) -> Unit) {
        val temp = File(target.path + ".tmp")
        try {
            write(temp)
            if (!temp.renameTo(target)) temp.copyTo(target, overwrite = true)
        } finally {
            temp.delete()
        }
    }

    private fun openInput(uri: Uri): InputStream =
        resolver.openInputStream(uri) ?: throw UserError("Die Datei lässt sich nicht öffnen.")

    private fun InputStream.copyLimitedTo(out: java.io.OutputStream, maxBytes: Long) {
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val read = read(buffer)
            if (read < 0) return
            total += read
            if (total > maxBytes) throw UserError("Die Datei ist zu groß.")
            out.write(buffer, 0, read)
        }
    }

    private fun decodeImage(uri: Uri): Bitmap {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val scale = MAX_IMAGE_PX.toFloat() / maxOf(info.size.width, info.size.height)
                if (scale < 1f) {
                    decoder.setTargetSize(
                        (info.size.width * scale).toInt().coerceAtLeast(1),
                        (info.size.height * scale).toInt().coerceAtLeast(1)
                    )
                }
            }
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        openInput(uri).use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_PX) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        return openInput(uri).use { BitmapFactory.decodeStream(it, null, options) }
            ?: throw UserError("Dieses Bildformat wird nicht unterstützt.")
    }

    private fun displayName(uri: Uri): String? = runCatching {
        resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }
    }.getOrNull()

    // --- Apps ---

    private fun loadInstalledApps() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                val protectedPackages = ProtectedPackages.resolve(getApplication())
                val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
                _installedApps.value = packageManager.queryIntentActivities(intent, 0)
                    .mapNotNull { it.activityInfo?.packageName }
                    .distinct()
                    .filter { it !in protectedPackages }
                    .map { InstalledAppInfo(label = appName(it), packageName = it) }
                    .sortedBy { it.label.lowercase() }
            }
        }
    }

    fun appName(pkg: String): String = appNames.getOrPut(pkg) {
        runCatching {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(pkg, 0)).toString()
        }.getOrDefault(pkg)
    }

    private fun buildState(): StopperUiState {
        val app = getApplication<Application>()
        val apps = prefs.getCustomApps()
        val scanApps = prefs.getInAppScanPackages()
        val schedules = prefs.getSchedules()
        val replacement = prefs.replacementAppPackage
        // Namen hier vorab laden, damit die Oberfläche beim Zeichnen nicht darauf wartet.
        (apps + scanApps + schedules.flatMap { it.customPackages } + replacement).filter { it.isNotBlank() }.forEach(::appName)

        return StopperUiState(
            isServiceEnabled = Rescue.isServiceEnabled(app),
            isServiceRunning = StopperAccessibilityService.isRunning(getApplication()),
            isDeviceAdminActive = runCatching {
                app.getSystemService(DevicePolicyManager::class.java)
                    .isAdminActive(ComponentName(app, StopperDeviceAdminReceiver::class.java))
            }.getOrDefault(false),
            isBatteryUnrestricted = runCatching {
                app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName)
            }.getOrDefault(true),
            isKilled = store.isKilled(),
            pauseRemainingMs = store.pauseRemainingMs(),
            crashReport = crashGuard.lastReport(),
            isStrictModeEnabled = prefs.isStrictModeEnabled,
            isDateLocked = prefs.isDateLocked(),
            lockUntilEpochMs = prefs.lockUntilEpochMs,
            remainingUnlockSeconds = prefs.remainingUnlockSeconds(),
            canRelaxRestrictions = prefs.canRelaxRestrictions(),
            unlockMethod = prefs.unlockMethod,
            unlockWaitSeconds = prefs.unlockWaitSeconds,
            hasPinSet = prefs.hasPinSet(),
            killswitchDelayMinutes = prefs.killswitchDelayMinutes,
            hasKillswitchCode = prefs.hasKillswitchCode(),
            streakStartEpochMs = prefs.streakStartEpochMs,
            blocksToday = prefs.blocksToday,
            totalBlocks = prefs.totalBlocks,
            loadedDomainCount = prefs.loadedDomainCount,
            importedHostsName = prefs.importedHostsName,
            importedHostsCount = prefs.importedHostsCount,
            enablePornBuiltin = prefs.enablePornBuiltin,
            enableGamblingBuiltin = prefs.enableGamblingBuiltin,
            enableAssetHosts = prefs.enableAssetHosts,
            customDomains = prefs.getCustomDomains().sorted(),
            whitelistDomains = prefs.getWhitelistDomains().sorted(),
            customApps = apps.sortedBy { appName(it).lowercase() },
            customKeywords = prefs.getCustomKeywords().sorted(),
            inAppScanPackages = scanApps.sortedBy { appName(it).lowercase() },
            schedules = schedules,
            triggerStats = triggerLog.loadStats(),
            overlayCooldownSeconds = prefs.overlayCooldownSeconds,
            vibrationStrength = prefs.vibrationStrength,
            overlayWarningSound = prefs.overlayWarningSound,
            hasOverlayImage = prefs.overlayImageFile.exists(),
            whyQuotes = prefs.getWhyQuotes(),
            replacementAppPackage = replacement,
            blockYoutubeShorts = prefs.blockYoutubeShorts,
            blockInstagramReels = prefs.blockInstagramReels,
            blockTikTok = prefs.blockTikTok,
            shortVideoSilentBack = prefs.shortVideoSilentBack,
            blockIncognito = prefs.blockIncognito,
            blockUnknownBrowsers = prefs.blockUnknownBrowsers,
            inAppScanIntervalMs = prefs.inAppScanIntervalMs,
            triggerLogEnabled = prefs.triggerLogEnabled,
            isAppDisguised = prefs.isAppDisguised
        )
    }

    private companion object {
        const val MAX_IMAGE_PX = 1920
        const val MAX_HOSTS_BYTES = 64L * 1024 * 1024
        const val MAX_BACKUP_BYTES = 8L * 1024 * 1024
    }
}
