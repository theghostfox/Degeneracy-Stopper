package com.example.stopper.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stopper.StopperUiState
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.data.UnlockMethod
import com.example.stopper.data.VibrationStrength
import com.example.stopper.ui.components.SearchableAppPickerDialog
import com.example.stopper.ui.components.SectionCard
import com.example.stopper.ui.components.SettingToggleRow
import com.example.stopper.ui.theme.StopperColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Calendar
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: StopperUiState,
    installedApps: List<InstalledAppInfo>,
    resolveAppName: (String) -> String,
    // Overlay
    onCooldownChange: (Int) -> Unit,
    onVibrationChange: (VibrationStrength) -> Unit,
    onSoundToggle: (Boolean) -> Unit,
    onPickOverlayImage: () -> Unit,
    onClearOverlayImage: () -> Unit,
    onUpdateQuotes: (List<String>) -> Unit,
    onSetReplacementApp: (String) -> Unit,
    onShowOverlayPreview: () -> Unit,
    // Filter & Erkennung
    onToggleYtShorts: (Boolean) -> Unit,
    onToggleIgReels: (Boolean) -> Unit,
    onToggleTikTok: (Boolean) -> Unit,
    onToggleSilentBack: (Boolean) -> Unit,
    onToggleIncognito: (Boolean) -> Unit,
    onToggleUnknownBrowsers: (Boolean) -> Unit,
    onAddInAppScan: (String) -> Unit,
    onRemoveInAppScan: (String) -> Unit,
    onScanIntervalChange: (Long) -> Unit,
    // Anti-Bypass
    onSelectUnlockMethod: (UnlockMethod) -> Unit,
    onWaitSecondsChange: (Int) -> Unit,
    onSetPin: (String) -> Unit,
    onSetHardLockUntil: (Long) -> Unit,
    onOpenAccessibility: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onOpenAppInfo: () -> Unit,
    // System & Backup
    onToggleTriggerLog: (Boolean) -> Unit,
    onToggleDisguise: (Boolean) -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit
) {
    val context = LocalContext.current
    val locked = !state.canRelaxRestrictions

    var showQuotesDialog by remember { mutableStateOf(false) }
    var showReplacementPicker by remember { mutableStateOf(false) }
    var showScanAppPicker by remember { mutableStateOf(false) }
    var showPinSetupDialog by remember { mutableStateOf(false) }
    var pendingHardLockMs by remember { mutableStateOf<Long?>(null) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // =====================================================================
        // A) INTERVENTIONS-OVERLAY
        // =====================================================================
        SectionCard(
            title = "Interventions-Overlay",
            subtitle = "Gestalte den Moment, in dem der Blocker eingreift",
            trailing = {
                TextButton(onClick = onShowOverlayPreview) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                    Text("Test")
                }
            }
        ) {
            Text(
                text = "Atem-Countdown: ${state.overlayCooldownSeconds} Sekunden",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium
            )
            Slider(
                value = state.overlayCooldownSeconds.toFloat(),
                onValueChange = { onCooldownChange(it.roundToInt()) },
                valueRange = 3f..60f,
                colors = SliderDefaults.colors(
                    thumbColor = StopperColors.Crimson,
                    activeTrackColor = StopperColors.Crimson
                )
            )

            Spacer(modifier = Modifier.height(6.dp))
            Text("Vibration", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                VibrationStrength.entries.forEach { level ->
                    FilterChip(
                        selected = state.vibrationStrength == level,
                        onClick = { onVibrationChange(level) },
                        label = { Text(level.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StopperColors.CrimsonSoft,
                            selectedLabelColor = StopperColors.Crimson
                        )
                    )
                }
            }

            SettingToggleRow(
                title = "Akustischer Warnton",
                subtitle = "Spielt beim Auslösen ein kurzes Signal ab",
                checked = state.overlayWarningSound,
                onCheckedChange = onSoundToggle
            )

            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 8.dp))

            // Hintergrundbild
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Eigenes Hintergrundbild", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (state.hasOverlayImage) "Foto aus Galerie aktiv" else "Kein Bild gewählt (Dunkler Hintergrund)",
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                }
                OutlinedButton(onClick = onPickOverlayImage) {
                    Icon(Icons.Rounded.Image, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Wählen")
                }
                if (state.hasOverlayImage) {
                    IconButton(onClick = onClearOverlayImage) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Bild entfernen", tint = StopperColors.Crimson)
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Persönliche Warum-Zitate
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("„Warum?“-Sätze & Zitate", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = "${state.whyQuotes.size} Sätze (rotieren zufällig)",
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                }
                OutlinedButton(onClick = { showQuotesDialog = true }) {
                    Text("Bearbeiten")
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Habit Replacement App
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Ersatz-App (Habit Replacement)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Text(
                        text = if (state.replacementAppPackage.isNotBlank()) {
                            "Öffnet: ${resolveAppName(state.replacementAppPackage)}"
                        } else {
                            "Standard: Zurück zum Homescreen"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                }
                OutlinedButton(onClick = { showReplacementPicker = true }) {
                    Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("App")
                }
                if (state.replacementAppPackage.isNotBlank()) {
                    IconButton(onClick = { onSetReplacementApp("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Zurücksetzen")
                    }
                }
            }
        }

        // =====================================================================
        // B) FILTER & ERKENNUNG
        // =====================================================================
        SectionCard(
            title = "Filter & Kurzvideo-Blocker",
            subtitle = "Feineinstellungen gegen Schlupflöcher & Doomscrolling"
        ) {
            SettingToggleRow(
                title = "YouTube Shorts blockieren",
                subtitle = "Erkennt Shorts in App & Browser (normale Videos bleiben nutzbar)",
                checked = state.blockYoutubeShorts,
                lockedOff = locked,
                onCheckedChange = onToggleYtShorts
            )
            SettingToggleRow(
                title = "Instagram Reels blockieren",
                subtitle = "Erkennt Reels-Feed (DMs & normale Posts bleiben nutzbar)",
                checked = state.blockInstagramReels,
                lockedOff = locked,
                onCheckedChange = onToggleIgReels
            )
            SettingToggleRow(
                title = "TikTok komplett sperren",
                subtitle = "Blockiert TikTok-App und tiktok.com",
                checked = state.blockTikTok,
                lockedOff = locked,
                onCheckedChange = onToggleTikTok
            )
            SettingToggleRow(
                title = "Shorts/Reels leise zurückdrücken",
                subtitle = "Drückt direkt Zurück statt Vollbild-Overlay zu zeigen",
                checked = state.shortVideoSilentBack,
                onCheckedChange = onToggleSilentBack
            )

            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 8.dp))

            SettingToggleRow(
                title = "Inkognito-Modus blockieren",
                subtitle = "Fängt Inkognito- & Privat-Tabs in überwachten Browsern ab",
                checked = state.blockIncognito,
                lockedOff = locked,
                onCheckedChange = onToggleIncognito
            )
            SettingToggleRow(
                title = "Nur überwachte Browser erlauben",
                subtitle = "Blockiert fremde/unbekannte Zweitbrowser automatisch",
                checked = state.blockUnknownBrowsers,
                lockedOff = locked,
                onCheckedChange = onToggleUnknownBrowsers
            )

            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "In-App-Keyword-Scan (${state.inAppScanPackages.size} Apps)",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                TextButton(onClick = { showScanAppPicker = true }) { Text("+ App") }
            }
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                state.inAppScanPackages.forEach { pkg ->
                    InputChip(
                        selected = false,
                        onClick = { onRemoveInAppScan(pkg) },
                        label = { Text(resolveAppName(pkg), fontSize = 12.sp) },
                        trailingIcon = {
                            Icon(
                                imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.Close,
                                contentDescription = null,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = "In-App-Scan-Intervall: ${state.inAppScanIntervalMs} ms (höher = akkuschonender)",
                style = MaterialTheme.typography.bodySmall,
                color = StopperColors.TextSecondary
            )
            Slider(
                value = state.inAppScanIntervalMs.toFloat(),
                onValueChange = { onScanIntervalChange((it / 100f).roundToInt() * 100L) },
                valueRange = 300f..2000f,
                colors = SliderDefaults.colors(
                    thumbColor = StopperColors.Crimson,
                    activeTrackColor = StopperColors.Crimson
                )
            )
        }

        // =====================================================================
        // C) ANTI-BYPASS & ENTSPERR-HÜRDE
        // =====================================================================
        SectionCard(
            title = "Anti-Bypass & Entsperr-Hürde",
            subtitle = if (locked) "Änderung der Hürde im Strikten Modus gesperrt" else "Lege fest, wie schwer ein Entsperren ist"
        ) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                UnlockMethod.entries.forEach { m ->
                    FilterChip(
                        selected = state.unlockMethod == m,
                        onClick = { onSelectUnlockMethod(m) },
                        label = { Text(m.label, fontSize = 12.sp) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StopperColors.CrimsonSoft,
                            selectedLabelColor = StopperColors.Crimson
                        )
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = state.unlockMethod.description,
                style = MaterialTheme.typography.bodySmall,
                color = StopperColors.TextSecondary
            )

            if (state.unlockMethod == UnlockMethod.WAIT_TIMER) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Wartezeit: ${state.unlockWaitSeconds} Sekunden",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
                Slider(
                    value = state.unlockWaitSeconds.toFloat(),
                    onValueChange = { onWaitSecondsChange(((it / 15f).roundToInt() * 15).coerceIn(30, 600)) },
                    valueRange = 30f..600f,
                    enabled = !locked,
                    colors = SliderDefaults.colors(
                        thumbColor = StopperColors.Amber,
                        activeTrackColor = StopperColors.Amber
                    )
                )
            }

            if (state.unlockMethod == UnlockMethod.PIN) {
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showPinSetupDialog = true },
                    enabled = !locked,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(if (state.hasPinSet) "Entsperr-PIN ändern (gesetzt)" else "Entsperr-PIN jetzt festlegen")
                }
            }

            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            // Hard-Lock bis Datum
            val lockDateLabel = remember(state.lockUntilEpochMs, state.isDateLocked) {
                if (state.isDateLocked) {
                    val formatted = Instant.ofEpochMilli(state.lockUntilEpochMs)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm 'Uhr'"))
                    "Aktiv verriegelt bis $formatted"
                } else {
                    "Sperrt den Strikten Modus zeitlich unentsperrbar (max. 30 Tage)"
                }
            }
            Text("Lock-bis-Datum (Hard-Lock)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Text(lockDateLabel, style = MaterialTheme.typography.bodySmall, color = if (state.isDateLocked) StopperColors.Crimson else StopperColors.TextSecondary)
            Spacer(modifier = Modifier.height(8.dp))
            OutlinedButton(
                onClick = {
                    val cal = Calendar.getInstance()
                    val dateDialog = DatePickerDialog(
                        context,
                        { _, year, month, dayOfMonth ->
                            TimePickerDialog(
                                context,
                                { _, hour, minute ->
                                    val chosen = LocalDateTime.of(
                                        LocalDate.of(year, month + 1, dayOfMonth),
                                        LocalTime.of(hour, minute)
                                    )
                                    val epoch = chosen.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                                    if (epoch > System.currentTimeMillis() + 60_000L) {
                                        pendingHardLockMs = epoch
                                    }
                                },
                                cal.get(Calendar.HOUR_OF_DAY),
                                cal.get(Calendar.MINUTE),
                                true
                            ).show()
                        },
                        cal.get(Calendar.YEAR),
                        cal.get(Calendar.MONTH),
                        cal.get(Calendar.DAY_OF_MONTH)
                    )
                    dateDialog.datePicker.minDate = System.currentTimeMillis()
                    dateDialog.datePicker.maxDate = System.currentTimeMillis() + 30L * 24L * 3600L * 1000L
                    dateDialog.show()
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(if (state.isDateLocked) "Hard-Lock verlängern" else "Datum & Uhrzeit sperren")
            }

            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            Text("Android-Systemberechtigungen", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(6.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = onOpenAccessibility, modifier = Modifier.weight(1f)) {
                    Text("Service", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onRequestDeviceAdmin, modifier = Modifier.weight(1f)) {
                    Text("Admin", fontSize = 12.sp)
                }
                OutlinedButton(onClick = onOpenAppInfo, modifier = Modifier.weight(1f)) {
                    Text("App-Info", fontSize = 12.sp)
                }
            }
        }

        // =====================================================================
        // D) SYSTEM, TARNUNG & JSON-BACKUP
        // =====================================================================
        SectionCard(title = "System, Tarnung & Backup") {
            SettingToggleRow(
                title = "Lokales Trigger-Log",
                subtitle = "Speichert abgewehrte Impulse rein lokal für die Muster-Analyse",
                checked = state.triggerLogEnabled,
                onCheckedChange = onToggleTriggerLog
            )
            SettingToggleRow(
                title = "App-Tarnung („Fokus-Notizen“)",
                subtitle = "Ändert Launcher-Name & Icon auf ein dezentes Notiz-Symbol",
                checked = state.isAppDisguised,
                onCheckedChange = onToggleDisguise
            )

            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f), modifier = Modifier.padding(vertical = 10.dp))

            Text("Konfiguration sichern (JSON v3)", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            Spacer(modifier = Modifier.height(8.dp))
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onExportBackup, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Export")
                }
                OutlinedButton(onClick = onImportBackup, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Import")
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))
    }

    // --- Dialoge ---
    if (showQuotesDialog) {
        QuotesEditorDialog(
            quotes = state.whyQuotes,
            onSave = {
                onUpdateQuotes(it)
                showQuotesDialog = false
            },
            onDismiss = { showQuotesDialog = false }
        )
    }

    if (showReplacementPicker) {
        SearchableAppPickerDialog(
            title = "Ersatz-App wählen",
            apps = installedApps,
            onSelect = { onSetReplacementApp(it.packageName) },
            onDismiss = { showReplacementPicker = false }
        )
    }

    if (showScanAppPicker) {
        SearchableAppPickerDialog(
            title = "App für In-App-Scan wählen",
            apps = installedApps,
            excludedPackages = state.inAppScanPackages.toSet(),
            onSelect = { onAddInAppScan(it.packageName) },
            onDismiss = { showScanAppPicker = false }
        )
    }

    if (showPinSetupDialog) {
        PinSetupDialog(
            onSave = {
                onSetPin(it)
                showPinSetupDialog = false
            },
            onDismiss = { showPinSetupDialog = false }
        )
    }

    pendingHardLockMs?.let { targetMs ->
        val label = Instant.ofEpochMilli(targetMs)
            .atZone(ZoneId.systemDefault())
            .format(DateTimeFormatter.ofPattern("dd.MM.yyyy · HH:mm 'Uhr'"))
        AlertDialog(
            onDismissRequest = { pendingHardLockMs = null },
            containerColor = StopperColors.Surface,
            title = { Text("Hard-Lock wirklich aktivieren?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Der Strikte Modus wird aktiviert und bis zum $label komplett verriegelt. " +
                        "Bis dahin kann KEINE Notfall-Entsperrung durchgeführt werden.",
                    color = StopperColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onSetHardLockUntil(targetMs)
                        pendingHardLockMs = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
                ) {
                    Text("Verbindlich sperren")
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingHardLockMs = null }) { Text("Abbrechen") }
            }
        )
    }
}

@Composable
private fun QuotesEditorDialog(
    quotes: List<String>,
    onSave: (List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    var list by remember { mutableStateOf(quotes) }
    var draft by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        title = { Text("Persönliche „Warum?“-Sätze", fontWeight = FontWeight.Bold) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        placeholder = { Text("Neuen Grund hinzufügen...") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        val trimmed = draft.trim()
                        if (trimmed.isNotEmpty()) {
                            list = list + trimmed
                            draft = ""
                        }
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Hinzufügen", tint = StopperColors.Crimson)
                    }
                }
                list.forEachIndexed { idx, quote ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "„$quote“",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { if (list.size > 1) list = list.filterIndexed { i, _ -> i != idx } },
                            enabled = list.size > 1
                        ) {
                            Icon(Icons.Rounded.Delete, contentDescription = "Entfernen", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(list) },
                colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
            ) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}

@Composable
private fun PinSetupDialog(
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var pin1 by remember { mutableStateOf("") }
    var pin2 by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        title = { Text("Entsperr-PIN festlegen", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Wähle 4–8 Ziffern (z. B. von einem Freund setzen lassen).",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.TextSecondary
                )
                OutlinedTextField(
                    value = pin1,
                    onValueChange = { pin1 = it.filter { c -> c.isDigit() }.take(8); error = null },
                    label = { Text("Neue PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = pin2,
                    onValueChange = { pin2 = it.filter { c -> c.isDigit() }.take(8); error = null },
                    label = { Text("PIN wiederholen") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    isError = error != null,
                    supportingText = error?.let { { Text(it, color = StopperColors.Crimson) } },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    when {
                        pin1.length < 4 -> error = "Mindestens 4 Ziffern erforderlich."
                        pin1 != pin2 -> error = "PINs stimmen nicht überein."
                        else -> onSave(pin1)
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
            ) { Text("Speichern") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
