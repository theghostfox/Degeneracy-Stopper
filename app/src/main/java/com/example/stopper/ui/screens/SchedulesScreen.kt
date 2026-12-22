package com.example.stopper.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.stopper.MainViewModel
import com.example.stopper.StopperUiState
import com.example.stopper.data.Domains
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.data.SchedulePreset
import com.example.stopper.data.ScheduleRule
import com.example.stopper.ui.components.AppPickerDialog
import com.example.stopper.ui.components.ChoiceChips
import com.example.stopper.ui.components.ConfirmDialog
import com.example.stopper.ui.components.LockIcon
import com.example.stopper.ui.components.stopperSwitchColors
import com.example.stopper.ui.components.SectionCard
import com.example.stopper.ui.components.StatusPill
import com.example.stopper.ui.theme.StopperColors
import java.time.DayOfWeek
import java.util.UUID

@Composable
fun SchedulesScreen(state: StopperUiState, viewModel: MainViewModel, installedApps: List<InstalledAppInfo>) {
    var editing by remember { mutableStateOf<ScheduleRule?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<ScheduleRule?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Sperrt Apps und Websites automatisch zu festen Zeiten.",
                style = MaterialTheme.typography.bodyMedium,
                color = StopperColors.TextSecondary,
                modifier = Modifier.weight(1f)
            )
            Spacer(modifier = Modifier.width(12.dp))
            Button(onClick = { creating = true }) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Neu")
            }
        }
        if (state.schedules.isEmpty()) {
            SectionCard { Text("Noch keine Zeitpläne. Mit „Neu“ legst du den ersten an.") }
        }
        state.schedules.forEach { rule ->
            ScheduleCard(
                rule = rule,
                locked = rule.enabled && state.locked,
                onToggle = { viewModel.toggleSchedule(rule) },
                onEdit = { editing = rule },
                onDelete = { deleting = rule }
            )
        }
    }

    if (creating || editing != null) {
        ScheduleEditorDialog(
            existing = editing,
            installedApps = installedApps,
            resolveAppName = viewModel::appName,
            onSave = { rule ->
                viewModel.saveSchedule(rule)
                creating = false
                editing = null
            },
            onDismiss = {
                creating = false
                editing = null
            }
        )
    }
    deleting?.let { rule ->
        ConfirmDialog(
            title = "Zeitplan löschen?",
            text = "„${rule.name}“ wird entfernt.",
            confirmText = "Löschen",
            destructive = true,
            onConfirm = { viewModel.deleteSchedule(rule) },
            onDismiss = { deleting = null }
        )
    }
}

@Composable
private fun ScheduleCard(
    rule: ScheduleRule,
    locked: Boolean,
    onToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val live = rule.isActiveAt()
    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(rule.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                    if (live) {
                        Spacer(modifier = Modifier.width(8.dp))
                        StatusPill("Jetzt aktiv", StopperColors.Green, StopperColors.GreenSoft)
                    }
                }
                Text(
                    "${rule.timeLabel()}, ${rule.preset.displayName}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StopperColors.TextSecondary
                )
                if (rule.customPackages.isNotEmpty() || rule.customDomains.isNotEmpty()) {
                    Text(
                        "Zusätzlich ${rule.customPackages.size} Apps und ${rule.customDomains.size} Websites",
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                }
            }
            Switch(
                checked = rule.enabled,
                onCheckedChange = { onToggle() },
                colors = stopperSwitchColors(),
                modifier = Modifier.semantics { contentDescription = "Zeitplan ${rule.name}" }
            )
        }
        Spacer(modifier = Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DayOfWeek.entries.forEach { day -> DayBox(day, day in rule.days, Modifier.weight(1f)) }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (locked) {
                LockIcon()
                Spacer(modifier = Modifier.width(8.dp))
            }
            TextButton(onClick = onEdit, enabled = !locked) { Text("Bearbeiten") }
            TextButton(onClick = onDelete, enabled = !locked) { Text("Löschen") }
        }
    }
}

@Composable
private fun DayBox(day: DayOfWeek, selected: Boolean, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) StopperColors.GreenSoft else StopperColors.SurfaceElevated)
            .heightIn(min = 32.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            ScheduleRule.shortDayName(day),
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) StopperColors.Green else StopperColors.TextSecondary
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleEditorDialog(
    existing: ScheduleRule?,
    installedApps: List<InstalledAppInfo>,
    resolveAppName: (String) -> String,
    onSave: (ScheduleRule) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var name by remember { mutableStateOf(existing?.name ?: "") }
    var days by remember {
        mutableStateOf(
            existing?.days ?: setOf(
                DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
                DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
            )
        )
    }
    var startMin by remember { mutableIntStateOf(existing?.startMinutes ?: (9 * 60)) }
    var endMin by remember { mutableIntStateOf(existing?.endMinutes ?: (17 * 60)) }
    var preset by remember { mutableStateOf(existing?.preset ?: SchedulePreset.SOCIAL_MEDIA) }
    var customApps by remember { mutableStateOf(existing?.customPackages ?: emptySet()) }
    var customDomains by remember { mutableStateOf(existing?.customDomains ?: emptySet()) }
    var newDomainInput by remember { mutableStateOf("") }
    var showAppPicker by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = if (existing == null) "Neuer Zeitplan" else "Zeitplan bearbeiten"
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    placeholder = { Text("z. B. Fokus-Block, Nacht-Modus") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                // Wochentage
                Text("Wochentage", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DayOfWeek.entries.forEach { day ->
                        DayBox(
                            day = day,
                            selected = day in days,
                            modifier = Modifier
                                .weight(1f)
                                .toggleable(value = day in days, role = Role.Checkbox) {
                                    days = if (it) days + day else days - day
                                }
                                .heightIn(min = 44.dp)
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { days = DayOfWeek.entries.toSet() }) { Text("Täglich") }
                    TextButton(onClick = {
                        days = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
                    }) { Text("Mo–Fr") }
                    TextButton(onClick = { days = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }) { Text("Sa–So") }
                }

                // Uhrzeiten
                Text("Zeitfenster", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(context, { _, h, m -> startMin = h * 60 + m }, startMin / 60, startMin % 60, true).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Start: ${ScheduleRule.formatMinutes(startMin)}")
                    }
                    OutlinedButton(
                        onClick = {
                            TimePickerDialog(context, { _, h, m -> endMin = h * 60 + m }, endMin / 60, endMin % 60, true).show()
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Ende: ${ScheduleRule.formatMinutes(endMin)}")
                    }
                }

                if (startMin == endMin) {
                    Text(
                        "Gleiche Start- und Endzeit: gilt den ganzen Tag.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.Amber
                    )
                } else if (startMin > endMin) {
                    Text(
                        "Läuft über Mitternacht bis zum nächsten Tag.",
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                }

                // Preset-Auswahl
                Text("Was wird gesperrt?", style = MaterialTheme.typography.labelLarge)
                ChoiceChips(SchedulePreset.entries, preset, { it.displayName }) { preset = it }

                // Eigene Apps für diesen Zeitplan
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Zusätzliche Apps (${customApps.size})", style = MaterialTheme.typography.labelLarge)
                    TextButton(onClick = { showAppPicker = true }) { Text("App wählen") }
                }
                if (customApps.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        customApps.sorted().forEach { pkg ->
                            InputChip(
                                selected = false,
                                onClick = { customApps = customApps - pkg },
                                label = { Text(resolveAppName(pkg)) },
                                trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }

                // Eigene Domains für diesen Zeitplan
                Text("Zusätzliche Websites (${customDomains.size})", style = MaterialTheme.typography.labelLarge)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    OutlinedTextField(
                        value = newDomainInput,
                        onValueChange = { newDomainInput = it },
                        placeholder = { Text("z. B. news.ycombinator.com") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = {
                        Domains.normalize(newDomainInput)?.let { norm ->
                            customDomains = customDomains + norm
                            newDomainInput = ""
                        }
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Hinzufügen", tint = StopperColors.Green)
                    }
                }
                if (customDomains.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        customDomains.sorted().forEach { dom ->
                            InputChip(
                                selected = false,
                                onClick = { customDomains = customDomains - dom },
                                label = { Text(dom) },
                                trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val trimmed = name.trim()
                    if (trimmed.isNotEmpty() && days.isNotEmpty()) {
                        onSave(
                            ScheduleRule(
                                id = existing?.id ?: UUID.randomUUID().toString(),
                                name = trimmed,
                                enabled = existing?.enabled ?: true,
                                days = days,
                                startMinutes = startMin,
                                endMinutes = endMin,
                                preset = preset,
                                customPackages = customApps,
                                customDomains = customDomains
                            )
                        )
                    }
                },
                enabled = name.trim().isNotEmpty() && days.isNotEmpty()
            ) {
                Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )

    if (showAppPicker) {
        AppPickerDialog(
            title = "App zum Zeitplan hinzufügen",
            apps = installedApps,
            excludedPackages = customApps,
            onSelect = { customApps = customApps + it.packageName },
            onDismiss = { showAppPicker = false }
        )
    }
}
