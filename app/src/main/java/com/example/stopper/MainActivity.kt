package com.example.stopper

import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import android.provider.Settings
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.example.stopper.data.BackupManager
import com.example.stopper.data.BackupPayload
import com.example.stopper.data.BlocklistManager
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.data.ScheduleRule
import com.example.stopper.data.StopperPrefs
import com.example.stopper.data.TriggerLogManager
import com.example.stopper.data.TriggerStats
import com.example.stopper.data.UnlockMethod
import com.example.stopper.data.VibrationStrength
import com.example.stopper.ui.screens.BlocklistsScreen
import com.example.stopper.ui.screens.DashboardScreen
import com.example.stopper.ui.screens.OverlayPreviewDialog
import com.example.stopper.ui.screens.SchedulesScreen
import com.example.stopper.ui.screens.SettingsScreen
import com.example.stopper.ui.screens.UnlockChallengeDialog
import com.example.stopper.ui.theme.StopperColors
import com.example.stopper.ui.theme.StopperTheme
import kotlinx.coroutines.delay
import java.io.FileOutputStream
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class StopperUiState(
    val isAccessibilityEnabled: Boolean = false,
    val isDeviceAdminActive: Boolean = false,
    val isStrictModeEnabled: Boolean = false,
    val isDateLocked: Boolean = false,
    val lockUntilEpochMs: Long = 0L,
    val remainingUnlockSeconds: Long = 0L,
    val canRelaxRestrictions: Boolean = true,
    val unlockMethod: UnlockMethod = UnlockMethod.WAIT_TIMER,
    val unlockWaitSeconds: Int = 120,
    val hasPinSet: Boolean = false,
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
)

class MainActivity : ComponentActivity() {

    private lateinit var prefs: StopperPrefs
    private lateinit var triggerLogManager: TriggerLogManager
    private val bgExecutor = Executors.newSingleThreadExecutor()

    private val uiState = mutableStateOf(StopperUiState())
    private val installedAppsState = mutableStateOf<List<InstalledAppInfo>>(emptyList())
    private val pendingBackupImport = mutableStateOf<BackupPayload?>(null)

    private val protectedSystemPackages = setOf(
        "com.android.systemui",
        "com.android.settings"
    )

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) exportBackupToUri(uri)
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importBackupFromUri(uri)
        }

    private val pickOverlayImageLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) saveOverlayImageFromUri(uri)
        }

    private val importHostsFileLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importHostsFileFromUri(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        prefs = StopperPrefs(this)
        triggerLogManager = TriggerLogManager(this)
        loadInstalledAppsAsync()

        setContent {
            StopperTheme {
                StopperMainApp()
            }
        }
    }

    override fun onResume() {
        super.onResume()
        refreshState()
    }

    override fun onDestroy() {
        super.onDestroy()
        bgExecutor.shutdownNow()
    }

    @OptIn(ExperimentalMaterial3Api::class)
    @Composable
    private fun StopperMainApp() {
        val state by uiState
        val installedApps by installedAppsState
        val backupToConfirm by pendingBackupImport

        var selectedTab by remember { mutableIntStateOf(0) }
        var showUnlockDialog by remember { mutableStateOf(false) }
        var showPreviewDialog by remember { mutableStateOf(false) }

        // 1-Sekunden-Ticker, solange Wartungsfenster offen ist
        LaunchedEffect(state.remainingUnlockSeconds > 0L) {
            while (prefs.remainingUnlockSeconds() > 0L) {
                delay(1000L)
                refreshState()
            }
            refreshState()
        }

        val appTitle = if (state.isAppDisguised) {
            getString(R.string.app_name_disguised)
        } else {
            getString(R.string.app_name)
        }

        Scaffold(
            containerColor = StopperColors.Background,
            topBar = {
                CenterAlignedTopAppBar(
                    title = {
                        Text(
                            text = appTitle,
                            fontWeight = FontWeight.Bold,
                            color = StopperColors.TextPrimary
                        )
                    },
                    colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                        containerColor = StopperColors.Background
                    )
                )
            },
            bottomBar = {
                NavigationBar(containerColor = StopperColors.Surface) {
                    val navItems = listOf(
                        Triple("Dashboard", Icons.Rounded.Dashboard, 0),
                        Triple("Blocklisten", Icons.Rounded.Block, 1),
                        Triple("Zeitpläne", Icons.Rounded.Schedule, 2),
                        Triple("Setup", Icons.Rounded.Settings, 3)
                    )
                    navItems.forEach { (label, icon, index) ->
                        NavigationBarItem(
                            selected = selectedTab == index,
                            onClick = { selectedTab = index },
                            icon = { Icon(icon, contentDescription = label) },
                            label = { Text(label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = StopperColors.Crimson,
                                selectedTextColor = StopperColors.Crimson,
                                indicatorColor = StopperColors.CrimsonSoft,
                                unselectedIconColor = StopperColors.TextSecondary,
                                unselectedTextColor = StopperColors.TextSecondary
                            )
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
            ) {
                when (selectedTab) {
                    0 -> DashboardScreen(
                        state = state,
                        onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        onRequestDeviceAdmin = { requestDeviceAdmin() },
                        onToggleStrictMode = { handleToggleStrictMode() },
                        onStartUnlock = { showUnlockDialog = true },
                        onResetStreak = {
                            prefs.resetStreak()
                            toast("Clean-Streak neu gestartet.")
                            refreshState()
                        },
                        onClearTriggerLog = {
                            if (prefs.canRelaxRestrictions()) {
                                triggerLogManager.clearLog()
                                refreshState()
                            } else {
                                toastLocked()
                            }
                        }
                    )

                    1 -> BlocklistsScreen(
                        state = state,
                        installedApps = installedApps,
                        resolveAppName = { resolveAppName(it) },
                        onTogglePornBuiltin = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.enablePornBuiltin = next
                                refreshState()
                            } else toastLocked()
                        },
                        onToggleGamblingBuiltin = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.enableGamblingBuiltin = next
                                refreshState()
                            } else toastLocked()
                        },
                        onToggleAssetHosts = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.enableAssetHosts = next
                                refreshState()
                            } else toastLocked()
                        },
                        onImportHostsFile = {
                            importHostsFileLauncher.launch(arrayOf("text/plain", "application/octet-stream", "*/*"))
                        },
                        onDeleteImportedHosts = {
                            if (prefs.canRelaxRestrictions()) {
                                runCatching { prefs.importedHostsFile.delete() }
                                prefs.importedHostsName = ""
                                prefs.importedHostsCount = 0
                                prefs.notifyHostsFileChanged()
                                toast("Importierte Hosts-Liste entfernt.")
                                refreshState()
                            } else toastLocked()
                        },
                        onAddDomain = { raw ->
                            val norm = BlocklistManager.normalizeDomain(raw)
                            if (norm == null) {
                                toast("Ungültige Domain.")
                            } else {
                                val added = prefs.addCustomDomain(norm)
                                toast(if (added) "Domain blockiert: $norm" else "Bereits vorhanden.")
                                refreshState()
                            }
                        },
                        onRemoveDomain = { domain ->
                            if (prefs.removeCustomDomain(domain)) refreshState() else toastLocked()
                        },
                        onAddWhitelist = { raw ->
                            val norm = BlocklistManager.normalizeDomain(raw)
                            if (norm == null) {
                                toast("Ungültige Domain.")
                            } else if (!prefs.canRelaxRestrictions()) {
                                toastLocked()
                            } else {
                                val added = prefs.addWhitelistDomain(norm)
                                toast(if (added) "Auf Whitelist gesetzt: $norm" else "Bereits vorhanden.")
                                refreshState()
                            }
                        },
                        onRemoveWhitelist = { domain ->
                            if (prefs.removeWhitelistDomain(domain)) refreshState()
                        },
                        onAddKeyword = { raw ->
                            val cleaned = raw.trim().lowercase(Locale.ROOT)
                            if (cleaned.length < 3) {
                                toast("Mindestens 3 Zeichen erforderlich.")
                            } else {
                                val added = prefs.addCustomKeyword(cleaned)
                                toast(if (added) "Keyword hinzugefügt: $cleaned" else "Bereits vorhanden.")
                                refreshState()
                            }
                        },
                        onRemoveKeyword = { kw ->
                            if (prefs.removeCustomKeyword(kw)) refreshState() else toastLocked()
                        },
                        onAddApp = { rawPkg ->
                            val pkg = rawPkg.trim()
                            when {
                                !pkg.contains(".") || pkg.contains(" ") -> toast("Ungültiger Paketname.")
                                pkg == packageName || pkg in protectedSystemPackages -> toast("System-/Blocker-App geschützt.")
                                else -> {
                                    val added = prefs.addCustomApp(pkg)
                                    toast(if (added) "App blockiert: ${resolveAppName(pkg)}" else "Bereits blockiert.")
                                    refreshState()
                                }
                            }
                        },
                        onRemoveApp = { pkg ->
                            if (prefs.removeCustomApp(pkg)) refreshState() else toastLocked()
                        }
                    )

                    2 -> SchedulesScreen(
                        state = state,
                        installedApps = installedApps,
                        resolveAppName = { resolveAppName(it) },
                        onToggleRule = { id ->
                            if (prefs.toggleScheduleEnabled(id)) refreshState() else toastLocked()
                        },
                        onSaveRule = { rule ->
                            if (prefs.addOrUpdateSchedule(rule)) {
                                toast("Zeitplan gespeichert.")
                                refreshState()
                            } else toastLocked()
                        },
                        onDeleteRule = { id ->
                            if (prefs.deleteSchedule(id)) {
                                toast("Zeitplan gelöscht.")
                                refreshState()
                            } else toastLocked()
                        }
                    )

                    else -> SettingsScreen(
                        state = state,
                        installedApps = installedApps,
                        resolveAppName = { resolveAppName(it) },
                        onCooldownChange = { sec ->
                            if (prefs.canRelaxRestrictions() || sec >= prefs.overlayCooldownSeconds) {
                                prefs.overlayCooldownSeconds = sec
                                refreshState()
                            } else toastLocked()
                        },
                        onVibrationChange = {
                            prefs.vibrationStrength = it
                            refreshState()
                        },
                        onSoundToggle = {
                            prefs.overlayWarningSound = it
                            refreshState()
                        },
                        onPickOverlayImage = {
                            pickOverlayImageLauncher.launch(arrayOf("image/*"))
                        },
                        onClearOverlayImage = {
                            runCatching { prefs.overlayImageFile.delete() }
                            toast("Hintergrundbild entfernt.")
                            refreshState()
                        },
                        onUpdateQuotes = { quotes ->
                            prefs.setWhyQuotes(quotes)
                            toast("Zitate gespeichert.")
                            refreshState()
                        },
                        onSetReplacementApp = { pkg ->
                            prefs.replacementAppPackage = pkg
                            refreshState()
                        },
                        onShowOverlayPreview = { showPreviewDialog = true },
                        onToggleYtShorts = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.blockYoutubeShorts = next
                                refreshState()
                            } else toastLocked()
                        },
                        onToggleIgReels = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.blockInstagramReels = next
                                refreshState()
                            } else toastLocked()
                        },
                        onToggleTikTok = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.blockTikTok = next
                                refreshState()
                            } else toastLocked()
                        },
                        onToggleSilentBack = {
                            prefs.shortVideoSilentBack = it
                            refreshState()
                        },
                        onToggleIncognito = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.blockIncognito = next
                                refreshState()
                            } else toastLocked()
                        },
                        onToggleUnknownBrowsers = { next ->
                            if (next || prefs.canRelaxRestrictions()) {
                                prefs.blockUnknownBrowsers = next
                                refreshState()
                            } else toastLocked()
                        },
                        onAddInAppScan = { pkg ->
                            if (prefs.addInAppScanPackage(pkg)) refreshState()
                        },
                        onRemoveInAppScan = { pkg ->
                            if (prefs.removeInAppScanPackage(pkg)) refreshState() else toastLocked()
                        },
                        onScanIntervalChange = { ms ->
                            prefs.inAppScanIntervalMs = ms
                            refreshState()
                        },
                        onSelectUnlockMethod = { method ->
                            if (!prefs.canRelaxRestrictions()) {
                                toastLocked()
                            } else if (method == UnlockMethod.PIN && !prefs.hasPinSet()) {
                                prefs.unlockMethod = method
                                toast("Bitte jetzt eine Entsperr-PIN festlegen.")
                                refreshState()
                            } else {
                                prefs.unlockMethod = method
                                refreshState()
                            }
                        },
                        onWaitSecondsChange = { sec ->
                            if (prefs.canRelaxRestrictions()) {
                                prefs.unlockWaitSeconds = sec
                                refreshState()
                            }
                        },
                        onSetPin = { pin ->
                            if (prefs.canRelaxRestrictions()) {
                                prefs.setPin(pin)
                                prefs.unlockMethod = UnlockMethod.PIN
                                toast("Entsperr-PIN gespeichert.")
                                refreshState()
                            } else toastLocked()
                        },
                        onSetHardLockUntil = { targetEpochMs ->
                            if (targetEpochMs > prefs.lockUntilEpochMs) {
                                prefs.isStrictModeEnabled = true
                                prefs.lockUntilEpochMs = targetEpochMs
                                toast("Hard-Lock aktiviert.")
                                refreshState()
                            }
                        },
                        onOpenAccessibility = { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                        onRequestDeviceAdmin = { requestDeviceAdmin() },
                        onOpenAppInfo = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", packageName, null)
                            }
                            startActivity(intent)
                        },
                        onToggleTriggerLog = { next ->
                            prefs.triggerLogEnabled = next
                            refreshState()
                        },
                        onToggleDisguise = { next ->
                            applyAppDisguise(next)
                            refreshState()
                        },
                        onExportBackup = {
                            exportBackupLauncher.launch("degeneracy_stopper_backup_${LocalDate.now()}.json")
                        },
                        onImportBackup = {
                            importBackupLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        }
                    )
                }
            }
        }

        if (showUnlockDialog) {
            val effectiveMethod = if (state.unlockMethod == UnlockMethod.PIN && !state.hasPinSet) {
                UnlockMethod.WAIT_TIMER
            } else {
                state.unlockMethod
            }
            UnlockChallengeDialog(
                method = effectiveMethod,
                waitSeconds = state.unlockWaitSeconds,
                lockUntilEpochMs = state.lockUntilEpochMs,
                verifyPin = { prefs.verifyPin(it) },
                onUnlocked = {
                    prefs.grantEmergencyUnlock(durationMs = 5 * 60 * 1000L)
                    showUnlockDialog = false
                    toast("5 Minuten Wartungsfenster geöffnet.")
                    refreshState()
                },
                onDismiss = { showUnlockDialog = false }
            )
        }

        if (showPreviewDialog) {
            val streakDays = TimeUnit.MILLISECONDS.toDays(
                (System.currentTimeMillis() - state.streakStartEpochMs).coerceAtLeast(0L)
            )
            OverlayPreviewDialog(
                quote = prefs.pickRandomQuote(),
                cooldownSeconds = state.overlayCooldownSeconds,
                streakDays = streakDays,
                blocksToday = state.blocksToday,
                replacementAppName = state.replacementAppPackage.takeIf { it.isNotBlank() }?.let { resolveAppName(it) },
                onDismiss = { showPreviewDialog = false }
            )
        }

        backupToConfirm?.let { payload ->
            BackupConfirmDialog(
                payload = payload,
                canReplace = state.canRelaxRestrictions,
                onMerge = {
                    prefs.applyBackup(payload, replaceExisting = false)
                    pendingBackupImport.value = null
                    toast("Backup zusammengeführt.")
                    refreshState()
                },
                onReplace = {
                    prefs.applyBackup(payload, replaceExisting = true)
                    pendingBackupImport.value = null
                    toast("Backup vollständig wiederhergestellt.")
                    refreshState()
                },
                onDismiss = { pendingBackupImport.value = null }
            )
        }
    }

    @Composable
    private fun BackupConfirmDialog(
        payload: BackupPayload,
        canReplace: Boolean,
        onMerge: () -> Unit,
        onReplace: () -> Unit,
        onDismiss: () -> Unit
    ) {
        val summary = buildString {
            append("Gefundene Einträge:\n")
            append("• Domains: ${payload.domains.size}\n")
            append("• Whitelist: ${payload.whitelistDomains?.size ?: 0}\n")
            append("• Apps: ${payload.apps.size}\n")
            append("• Keywords: ${payload.keywords.size}\n")
            append("• Zeitpläne: ${payload.schedules.size}")
        }
        AlertDialog(
            onDismissRequest = onDismiss,
            containerColor = StopperColors.Surface,
            title = { Text("Backup importieren", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = if (canReplace) {
                        "$summary\n\nSollen die Einträge zusammengeführt oder komplett überschrieben werden?"
                    } else {
                        "$summary\n\nStrikter Modus aktiv: Neue Einträge werden nur hinzugefügt (aktive Sperren bleiben geschützt)."
                    },
                    color = StopperColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = onMerge,
                    colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
                ) { Text("Zusammenführen") }
            },
            dismissButton = {
                if (canReplace) {
                    TextButton(onClick = onReplace) { Text("Überschreiben") }
                } else {
                    TextButton(onClick = onDismiss) { Text("Abbrechen") }
                }
            }
        )
    }

    private fun refreshState() {
        val stats = triggerLogManager.loadStats()
        uiState.value = StopperUiState(
            isAccessibilityEnabled = isAccessibilityServiceEnabled(),
            isDeviceAdminActive = isDeviceAdminActive(),
            isStrictModeEnabled = prefs.isStrictModeEnabled,
            isDateLocked = prefs.isDateLocked(),
            lockUntilEpochMs = prefs.lockUntilEpochMs,
            remainingUnlockSeconds = prefs.remainingUnlockSeconds(),
            canRelaxRestrictions = prefs.canRelaxRestrictions(),
            unlockMethod = prefs.unlockMethod,
            unlockWaitSeconds = prefs.unlockWaitSeconds,
            hasPinSet = prefs.hasPinSet(),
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
            customApps = prefs.getCustomApps().sorted(),
            customKeywords = prefs.getCustomKeywords().sorted(),
            inAppScanPackages = prefs.getInAppScanPackages().sorted(),
            schedules = prefs.getSchedules(),
            triggerStats = stats,
            overlayCooldownSeconds = prefs.overlayCooldownSeconds,
            vibrationStrength = prefs.vibrationStrength,
            overlayWarningSound = prefs.overlayWarningSound,
            hasOverlayImage = prefs.overlayImageFile.exists(),
            whyQuotes = prefs.getWhyQuotes(),
            replacementAppPackage = prefs.replacementAppPackage,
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

    private fun handleToggleStrictMode() {
        if (!prefs.isStrictModeEnabled) {
            prefs.isStrictModeEnabled = true
            toast("Strikter Modus aktiviert.")
            refreshState()
            return
        }
        if (prefs.isEmergencyUnlocked()) {
            prefs.isStrictModeEnabled = false
            toast("Strikter Modus deaktiviert.")
            refreshState()
        } else {
            toastLocked()
        }
    }

    private fun applyAppDisguise(disguise: Boolean) {
        val defaultAlias = ComponentName(this, "$packageName.LauncherDefault")
        val disguisedAlias = ComponentName(this, "$packageName.LauncherDisguised")
        val pm = packageManager

        // Immer zuerst den neuen Alias aktivieren, danach den alten deaktivieren
        if (disguise) {
            pm.setComponentEnabledSetting(
                disguisedAlias,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            pm.setComponentEnabledSetting(
                defaultAlias,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        } else {
            pm.setComponentEnabledSetting(
                defaultAlias,
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP
            )
            pm.setComponentEnabledSetting(
                disguisedAlias,
                PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                PackageManager.DONT_KILL_APP
            )
        }
        prefs.isAppDisguised = disguise
        toast(
            if (disguise) "Tarnung aktiv: Launcher aktualisiert Icon auf „Fokus-Notizen“."
            else "Standard-Icon wiederhergestellt."
        )
    }

    private fun saveOverlayImageFromUri(uri: Uri) {
        bgExecutor.execute {
            val result = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(prefs.overlayImageFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Bild konnte nicht gelesen werden.")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess {
                    toast("Hintergrundbild gespeichert.")
                    refreshState()
                }.onFailure {
                    toast("Fehler beim Laden des Bildes: ${it.message}")
                }
            }
        }
    }

    private fun importHostsFileFromUri(uri: Uri) {
        bgExecutor.execute {
            val result = runCatching {
                val displayName = queryDisplayName(uri) ?: "imported_hosts.txt"
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(prefs.importedHostsFile).use { output ->
                        input.copyTo(output)
                    }
                } ?: error("Datei konnte nicht gelesen werden.")
                prefs.importedHostsName = displayName
                prefs.notifyHostsFileChanged()
                displayName
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { name ->
                    toast("Hosts-Liste „$name“ importiert. Service lädt Domains im Hintergrund...")
                    refreshState()
                }.onFailure {
                    toast("Import fehlgeschlagen: ${it.message}")
                }
            }
        }
    }

    private fun exportBackupToUri(uri: Uri) {
        bgExecutor.execute {
            val result = runCatching {
                val json = BackupManager.createJson(prefs)
                contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("Ziel-Datei konnte nicht geöffnet werden.")
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { toast("Backup erfolgreich exportiert.") }
                    .onFailure { toast("Export fehlgeschlagen: ${it.message}") }
            }
        }
    }

    private fun importBackupFromUri(uri: Uri) {
        bgExecutor.execute {
            val result = runCatching {
                val rawJson = contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: error("Datei konnte nicht gelesen werden.")
                BackupManager.parseJson(
                    rawJson = rawJson,
                    ownPackageName = packageName,
                    protectedPackages = protectedSystemPackages
                )
            }
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { pendingBackupImport.value = it }
                    .onFailure { toast("Ungültige Backup-Datei: ${it.message}") }
            }
        }
    }

    private fun loadInstalledAppsAsync() {
        bgExecutor.execute {
            val intent = Intent(Intent.ACTION_MAIN, null).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
            }
            val pm = packageManager
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            val apps = resolved
                .mapNotNull { info ->
                    val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                    if (pkg == packageName || pkg in protectedSystemPackages) return@mapNotNull null
                    val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                    InstalledAppInfo(label = label, packageName = pkg)
                }
                .distinctBy { it.packageName }
                .sortedBy { it.label.lowercase(Locale.ROOT) }

            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    installedAppsState.value = apps
                }
            }
        }
    }

    private fun resolveAppName(pkg: String): String {
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(pkg, 0)
            }
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault(pkg)
    }

    private fun queryDisplayName(uri: Uri): String? {
        return runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }.getOrNull()
    }

    private fun requestDeviceAdmin() {
        val adminComponent = ComponentName(this, StopperDeviceAdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(DevicePolicyManager.EXTRA_ADD_EXPLANATION, getString(R.string.device_admin_description))
        }
        startActivity(intent)
    }

    private fun isDeviceAdminActive(): Boolean {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(this, StopperDeviceAdminReceiver::class.java)
        return dpm.isAdminActive(adminComponent)
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(this, StopperAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(":").any { it.equals(expected, ignoreCase = true) }
    }

    private fun toast(msg: String) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
    }

    private fun toastLocked() {
        Toast.makeText(
            this,
            "Im Strikten Modus gesperrt. Starte zuerst die Notfall-Entsperrung auf dem Dashboard.",
            Toast.LENGTH_LONG
        ).show()
    }
}
