package com.example.stopper.ui.screens

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.SelfImprovement
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.example.stopper.HostActions
import com.example.stopper.MainViewModel
import com.example.stopper.StopperUiState
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.data.StopperPrefs
import com.example.stopper.data.UnlockMethod
import com.example.stopper.data.VibrationStrength
import com.example.stopper.safety.RescueStore
import com.example.stopper.ui.components.AppPickerDialog
import com.example.stopper.ui.components.ChoiceChips
import com.example.stopper.ui.components.ConfirmDialog
import com.example.stopper.ui.components.ExpandableCard
import com.example.stopper.ui.components.SectionDivider
import com.example.stopper.ui.components.SettingActionRow
import com.example.stopper.ui.components.SettingSlider
import com.example.stopper.ui.components.SettingToggleRow
import com.example.stopper.ui.theme.StopperColors
import java.time.LocalDateTime
import java.time.ZoneId

@Composable
fun SettingsScreen(
    state: StopperUiState,
    viewModel: MainViewModel,
    host: HostActions,
    installedApps: List<InstalledAppInfo>
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        OverlaySection(state, viewModel, host, installedApps)
        UnlockSection(state, viewModel)
        RescueSection(state, viewModel, host)
        BackupSection(host)
        SystemSection(state, viewModel, host)
    }
}

// --- Vollbild-Pause ---

@Composable
private fun OverlaySection(
    state: StopperUiState,
    viewModel: MainViewModel,
    host: HostActions,
    installedApps: List<InstalledAppInfo>
) {
    var preview by rememberSaveable { mutableStateOf(false) }
    var editQuotes by rememberSaveable { mutableStateOf(false) }
    var pickReplacement by rememberSaveable { mutableStateOf(false) }

    ExpandableCard(
        icon = Icons.Rounded.SelfImprovement,
        title = "Vollbild-Pause",
        summary = "${state.overlayCooldownSeconds} Sekunden durchatmen"
    ) {
        SettingSlider(
            value = state.overlayCooldownSeconds,
            range = 3..60,
            step = 1,
            label = { "Dauer: $it Sekunden" },
            onChange = viewModel::setCooldown
        )
        Text("Vibration", style = MaterialTheme.typography.bodyLarge)
        ChoiceChips(VibrationStrength.entries, state.vibrationStrength, { it.label }, viewModel::setVibration)
        SettingToggleRow("Warnton", "Kurzes Signal beim Eingreifen", state.overlayWarningSound, viewModel::setWarningSound)
        SectionDivider()
        SettingActionRow("Hintergrundbild", if (state.hasOverlayImage) "Eigenes Foto" else "Dunkler Hintergrund") {
            if (state.hasOverlayImage) {
                IconButton(onClick = viewModel::clearOverlayImage) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Bild entfernen", tint = StopperColors.TextSecondary)
                }
            }
            OutlinedButton(onClick = host.pickOverlayImage) { Text("Wählen") }
        }
        SettingActionRow("Deine Gründe", "${state.whyQuotes.size} Sätze, zufällig wechselnd") {
            OutlinedButton(onClick = { editQuotes = true }) { Text("Bearbeiten") }
        }
        SettingActionRow(
            "Danach öffnen",
            state.replacementAppPackage.takeIf { it.isNotBlank() }?.let(viewModel::appName) ?: "Startbildschirm"
        ) {
            if (state.replacementAppPackage.isNotBlank()) {
                IconButton(onClick = { viewModel.setReplacementApp("") }) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Zurücksetzen", tint = StopperColors.TextSecondary)
                }
            }
            OutlinedButton(onClick = { pickReplacement = true }) { Text("Wählen") }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Button(onClick = { preview = true }, modifier = Modifier.fillMaxWidth()) { Text("Vorschau ansehen") }
    }

    if (preview) {
        OverlayPreviewDialog(
            quote = remember { viewModel.prefs.pickRandomQuote() },
            state = state,
            replacementName = state.replacementAppPackage.takeIf { it.isNotBlank() }?.let(viewModel::appName),
            onDismiss = { preview = false }
        )
    }
    if (editQuotes) {
        QuotesDialog(state.whyQuotes, onSave = viewModel::setQuotes, onDismiss = { editQuotes = false })
    }
    if (pickReplacement) {
        AppPickerDialog(
            title = "Danach öffnen",
            apps = installedApps,
            excludedPackages = state.customApps.toSet(),
            onSelect = { viewModel.setReplacementApp(it.packageName) },
            onDismiss = { pickReplacement = false }
        )
    }
}

// --- Entsperren & Hard-Lock ---

@Composable
private fun UnlockSection(state: StopperUiState, viewModel: MainViewModel) {
    var setPin by rememberSaveable { mutableStateOf(false) }
    var pendingLockMs by rememberSaveable { mutableStateOf<Long?>(null) }
    val context = LocalContext.current

    ExpandableCard(
        icon = Icons.Rounded.Lock,
        title = "Entsperren und Hard-Lock",
        summary = if (state.isDateLocked) "Hard-Lock bis ${formatDateTime(state.lockUntilEpochMs)}"
        else "Hürde: ${state.unlockMethod.label}"
    ) {
        Text("Hürde im Strikten Modus", style = MaterialTheme.typography.bodyLarge)
        ChoiceChips(UnlockMethod.entries, state.unlockMethod, { it.label }) { method ->
            if (method == UnlockMethod.PIN && !state.hasPinSet && !state.locked) setPin = true
            else viewModel.setUnlockMethod(method)
        }
        Text(state.unlockMethod.description, style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
        if (state.unlockMethod == UnlockMethod.WAIT_TIMER) {
            Spacer(modifier = Modifier.height(10.dp))
            SettingSlider(
                value = state.unlockWaitSeconds,
                range = 30..600,
                step = 15,
                label = { "Wartezeit: %d:%02d Min.".format(it / 60, it % 60) },
                onChange = viewModel::setUnlockWait
            )
        }
        if (state.unlockMethod == UnlockMethod.PIN) {
            OutlinedButton(onClick = { setPin = true }, enabled = !state.locked) { Text("PIN ändern") }
        }
        SectionDivider()
        Text("Hard-Lock", style = MaterialTheme.typography.bodyLarge)
        Text(
            "Bis zum gewählten Zeitpunkt (höchstens 30 Tage) ist keine normale Entsperrung möglich. " +
                "Einziger Ausweg ist der Notfall-Stopp mit ${RescueStore.MAX_DELAY_MINUTES} Minuten Wartezeit oder deinem Notfallcode.",
            style = MaterialTheme.typography.bodySmall,
            color = StopperColors.TextSecondary
        )
        ChoiceChips(listOf(1, 3, 7, 14, 30), null, { if (it == 1) "1 Tag" else "$it Tage" }) { days ->
            pendingLockMs = System.currentTimeMillis() + days * 24L * 60 * 60 * 1000
        }
        OutlinedButton(onClick = { pickDateTime(context) { pendingLockMs = it } }) { Text("Datum und Uhrzeit wählen") }
    }

    if (setPin) PinSetupDialog(onSave = viewModel::setPin, onDismiss = { setPin = false })
    pendingLockMs?.let { until ->
        ConfirmDialog(
            title = "Hard-Lock aktivieren?",
            text = "Der Strikte Modus wird bis ${formatDateTime(until)} fest verriegelt und lässt sich nicht verkürzen. " +
                "Bei Problemen hilft nur der Notfall-Stopp mit ${RescueStore.MAX_DELAY_MINUTES} Minuten Wartezeit.",
            confirmText = "Verriegeln",
            destructive = true,
            onConfirm = { viewModel.setHardLock(until) },
            onDismiss = { pendingLockMs = null }
        )
    }
}

private fun pickDateTime(context: Context, onPicked: (Long) -> Unit) {
    val now = LocalDateTime.now()
    DatePickerDialog(context, { _, year, month, day ->
        TimePickerDialog(context, { _, hour, minute ->
            val chosen = LocalDateTime.of(year, month + 1, day, hour, minute)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            if (chosen > System.currentTimeMillis()) onPicked(chosen)
        }, now.hour, now.minute, true).show()
    }, now.year, now.monthValue - 1, now.dayOfMonth).apply {
        datePicker.minDate = System.currentTimeMillis() - 1_000L
        datePicker.maxDate = System.currentTimeMillis() + StopperPrefs.MAX_LOCK_MS
    }.show()
}

// --- Notfall-Stopp ---

@Composable
private fun RescueSection(state: StopperUiState, viewModel: MainViewModel, host: HostActions) {
    var newCode by rememberSaveable { mutableStateOf<String?>(null) }
    ExpandableCard(
        icon = Icons.Rounded.PowerSettingsNew,
        title = "Notfall-Stopp",
        summary = "Immer erreichbar, im Strikten Modus nach ${state.killswitchDelayMinutes} Min."
    ) {
        Text(
            "Schaltet den gesamten Schutz ab, falls etwas schiefgeht. Du erreichst ihn hier, über das Overlay, " +
                "durch langes Drücken auf das App-Symbol und als Kachel in den Schnelleinstellungen.",
            style = MaterialTheme.typography.bodySmall,
            color = StopperColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text("Wartezeit im Strikten Modus", style = MaterialTheme.typography.bodyLarge)
        ChoiceChips(listOf(5, 15, 30, 60), state.killswitchDelayMinutes, { "$it Min." }, viewModel::setKillswitchDelay)
        SettingActionRow(
            "Notfallcode",
            if (state.hasKillswitchCode) "Eingerichtet. Schaltet ohne Wartezeit ab."
            else "Schaltet ohne Wartezeit ab. Gib ihn z. B. einer Vertrauensperson."
        ) {
            if (state.hasKillswitchCode) {
                IconButton(onClick = viewModel::clearKillswitchCode) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Code löschen", tint = StopperColors.TextSecondary)
                }
            }
            OutlinedButton(onClick = { newCode = viewModel.createKillswitchCode() }) {
                Text(if (state.hasKillswitchCode) "Neu" else "Erstellen")
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedButton(onClick = host.openRescue, modifier = Modifier.fillMaxWidth()) {
            Text("Notfall-Stopp öffnen", color = StopperColors.Red)
        }
    }
    newCode?.let { code ->
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Dein Notfallcode") },
            text = {
                Column {
                    SelectionContainer {
                        Text(
                            code,
                            style = MaterialTheme.typography.headlineSmall,
                            fontFamily = FontFamily.Monospace,
                            color = StopperColors.Amber
                        )
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Schreib ihn jetzt auf. Er wird nur dieses eine Mal angezeigt.")
                }
            },
            confirmButton = { Button(onClick = { newCode = null }) { Text("Ist notiert") } }
        )
    }
}

// --- Backup & System ---

@Composable
private fun BackupSection(host: HostActions) {
    ExpandableCard(Icons.Rounded.Save, "Backup", "Regeln und Einstellungen als Datei sichern") {
        Text(
            "PIN, Notfallcode und Hard-Lock sind nicht enthalten.",
            style = MaterialTheme.typography.bodySmall,
            color = StopperColors.TextSecondary
        )
        Spacer(modifier = Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = host.exportBackup, modifier = Modifier.weight(1f)) { Text("Exportieren") }
            OutlinedButton(onClick = host.importBackup, modifier = Modifier.weight(1f)) { Text("Importieren") }
        }
    }
}

@Composable
private fun SystemSection(state: StopperUiState, viewModel: MainViewModel, host: HostActions) {
    var showReport by rememberSaveable { mutableStateOf(false) }
    ExpandableCard(
        icon = Icons.Rounded.Tune,
        title = "System",
        summary = if (state.crashReport != null) "Fehlerbericht vorhanden" else "Tarnung, Verlauf und Android-Berechtigungen"
    ) {
        SettingToggleRow(
            "Verlauf speichern", "Abgewehrte Impulse, nur auf diesem Gerät",
            state.triggerLogEnabled, viewModel::setTriggerLog
        )
        SettingToggleRow(
            "App tarnen", "Zeigt sie im Launcher als „Fokus-Notizen“",
            state.isAppDisguised, viewModel::setDisguised
        )
        SectionDivider()
        SettingActionRow("Bedienungshilfe", if (state.isServiceEnabled) "Aktiv" else "Aus") {
            OutlinedButton(onClick = host.openAccessibilitySettings) { Text("Öffnen") }
        }
        SettingActionRow("Akku", if (state.isBatteryUnrestricted) "Ohne Einschränkung" else "Android darf den Dienst beenden") {
            OutlinedButton(onClick = host.openBatterySettings) { Text("Öffnen") }
        }
        SettingActionRow("Deinstallationsschutz", if (state.isDeviceAdminActive) "Aktiv" else "Aus") {
            if (!state.isDeviceAdminActive) OutlinedButton(onClick = host.requestDeviceAdmin) { Text("Aktivieren") }
        }
        if (state.crashReport != null) {
            SettingActionRow("Letzter Fehler", "Liegt nur auf diesem Gerät") {
                OutlinedButton(onClick = { showReport = true }) { Text("Ansehen") }
            }
        }
    }
    if (showReport && state.crashReport != null) {
        val context = LocalContext.current
        AlertDialog(
            onDismissRequest = { showReport = false },
            title = { Text("Letzter Fehler") },
            text = {
                Text(
                    state.crashReport,
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace,
                    modifier = Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())
                )
            },
            confirmButton = {
                Button(onClick = {
                    context.getSystemService(ClipboardManager::class.java)
                        ?.setPrimaryClip(ClipData.newPlainText("Fehlerbericht", state.crashReport))
                    showReport = false
                }) { Text("Kopieren") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showReport = false
                    viewModel.clearCrashReport()
                }) { Text("Löschen") }
            }
        )
    }
}

// --- Dialoge ---

@Composable
private fun QuotesDialog(quotes: List<String>, onSave: (List<String>) -> Unit, onDismiss: () -> Unit) {
    var list by remember { mutableStateOf(quotes) }
    var draft by remember { mutableStateOf("") }
    fun withDraft() = if (draft.isBlank()) list else list + draft.trim()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Deine Gründe") },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = draft,
                        onValueChange = { draft = it.take(200) },
                        placeholder = { Text("Neuer Satz") },
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = {
                            list = withDraft()
                            draft = ""
                        },
                        enabled = draft.isNotBlank()
                    ) { Icon(Icons.Rounded.Add, contentDescription = "Hinzufügen") }
                }
                list.forEachIndexed { index, quote ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(quote, modifier = Modifier.weight(1f).padding(vertical = 8.dp))
                        IconButton(
                            onClick = { list = list.filterIndexed { i, _ -> i != index } },
                            enabled = list.size > 1
                        ) { Icon(Icons.Rounded.Delete, contentDescription = "Entfernen") }
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                onSave(withDraft())
                onDismiss()
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
private fun PinSetupDialog(onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var pin by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("PIN festlegen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("4 bis 8 Ziffern. Am wirksamsten ist sie, wenn jemand anderes sie setzt.")
                PinField(pin, "Neue PIN", null) { pin = it; error = null }
                PinField(repeated, "PIN wiederholen", error) { repeated = it; error = null }
            }
        },
        confirmButton = {
            Button(onClick = {
                when {
                    pin.length < 4 -> error = "Mindestens 4 Ziffern."
                    pin != repeated -> error = "Die PINs stimmen nicht überein."
                    else -> {
                        onSave(pin)
                        onDismiss()
                    }
                }
            }) { Text("Speichern") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } }
    )
}

@Composable
fun PinField(value: String, label: String, error: String?, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = { input -> onChange(input.filter { it in '0'..'9' }.take(8)) },
        label = { Text(label) },
        visualTransformation = PasswordVisualTransformation(),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
        singleLine = true,
        isError = error != null,
        supportingText = error?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth()
    )
}
