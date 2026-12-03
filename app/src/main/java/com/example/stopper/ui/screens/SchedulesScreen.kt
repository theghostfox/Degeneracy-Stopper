package com.example.stopper.ui.screens

import android.app.TimePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stopper.StopperUiState
import com.example.stopper.data.BlocklistManager
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.data.SchedulePreset
import com.example.stopper.data.ScheduleRule
import com.example.stopper.ui.components.SearchableAppPickerDialog
import com.example.stopper.ui.components.SectionCard
import com.example.stopper.ui.components.StatusPill
import com.example.stopper.ui.theme.StopperColors
import java.time.DayOfWeek
import java.util.UUID

@Composable
fun SchedulesScreen(
    state: StopperUiState,
    installedApps: List<InstalledAppInfo>,
    resolveAppName: (String) -> String,
    onToggleRule: (String) -> Unit,
    onSaveRule: (ScheduleRule) -> Unit,
    onDeleteRule: (String) -> Unit
) {
    var editingRule by remember { mutableStateOf<ScheduleRule?>(null) }
    var creatingNew by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Zeitpläne",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Automatisches Blockieren nach Wochentag & Uhrzeit",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.TextSecondary
                )
            }
            Button(
                onClick = { creatingNew = true },
                colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(4.dp))
                Text("Neu")
            }
        }

        if (state.schedules.isEmpty()) {
            SectionCard {
                Text(
                    text = "Noch keine Zeitpläne angelegt. Tippe oben auf „Neu“, um deinen ersten Fokus- oder Nacht-Zeitplan zu erstellen.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = StopperColors.TextSecondary
                )
            }
        } else {
            state.schedules.forEach { rule ->
                val isLive = rule.isActiveAt()
                val locked = rule.enabled && !state.canRelaxRestrictions

                SectionCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = rule.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                StatusPill(
                                    text = when {
                                        isLive -> "LIVE"
                                        rule.enabled -> "GEPLANT"
                                        else -> "AUS"
                                    },
                                    color = when {
                                        isLive -> StopperColors.Emerald
                                        rule.enabled -> StopperColors.Blue
                                        else -> StopperColors.TextSecondary
                                    },
                                    backgroundColor = when {
                                        isLive -> StopperColors.EmeraldSoft
                                        rule.enabled -> StopperColors.BlueSoft
                                        else -> StopperColors.SurfaceElevated
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "${ScheduleRule.formatMinutes(rule.startMinutes)} – ${ScheduleRule.formatMinutes(rule.endMinutes)} Uhr · ${rule.preset.displayName}",
                                style = MaterialTheme.typography.bodySmall,
                                color = StopperColors.TextSecondary
                            )
                            val customCount = rule.customPackages.size + rule.customDomains.size
                            if (customCount > 0) {
                                Text(
                                    text = "+ ${rule.customPackages.size} eigene Apps · ${rule.customDomains.size} eigene Domains",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StopperColors.Amber
                                )
                            }
                        }

                        Switch(
                            checked = rule.enabled,
                            onCheckedChange = { onToggleRule(rule.id) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = Color.White,
                                checkedTrackColor = StopperColors.Emerald,
                                uncheckedTrackColor = StopperColors.SurfaceElevated
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Wochentags-Pills
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        DayOfWeek.entries.forEach { day ->
                            val active = day in rule.days
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (active) StopperColors.CrimsonSoft else StopperColors.SurfaceElevated)
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = ScheduleRule.shortDayName(day),
                                    fontSize = 11.sp,
                                    fontWeight = if (active) FontWeight.Bold else FontWeight.Normal,
                                    color = if (active) StopperColors.Crimson else StopperColors.TextSecondary
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = {
                            if (!locked) editingRule = rule else onToggleRule(rule.id)
                        }) {
                            Icon(
                                imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.Edit,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (locked) StopperColors.Amber else StopperColors.TextPrimary
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Bearbeiten", color = if (locked) StopperColors.Amber else StopperColors.TextPrimary)
                        }
                        TextButton(onClick = { onDeleteRule(rule.id) }) {
                            Icon(
                                imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.Delete,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = if (locked) StopperColors.Amber else StopperColors.Crimson
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Löschen", color = if (locked) StopperColors.Amber else StopperColors.Crimson)
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (creatingNew || editingRule != null) {
        ScheduleEditorDialog(
            existing = editingRule,
            installedApps = installedApps,
            resolveAppName = resolveAppName,
            onSave = { rule ->
                onSaveRule(rule)
                creatingNew = false
                editingRule = null
            },
            onDismiss = {
                creatingNew = false
                editingRule = null
            }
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
        containerColor = StopperColors.Surface,
        title = {
            Text(
                text = if (existing == null) "Neuer Zeitplan" else "Zeitplan bearbeiten",
                fontWeight = FontWeight.Bold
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
                Text("Wochentage", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    DayOfWeek.entries.forEach { day ->
                        val selected = day in days
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (selected) StopperColors.Crimson else StopperColors.SurfaceElevated)
                                .clickable {
                                    days = if (selected) days - day else days + day
                                }
                                .padding(vertical = 8.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = ScheduleRule.shortDayName(day),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color.White else StopperColors.TextSecondary
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    TextButton(onClick = { days = DayOfWeek.entries.toSet() }) { Text("Täglich", fontSize = 12.sp) }
                    TextButton(onClick = {
                        days = setOf(DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY, DayOfWeek.THURSDAY, DayOfWeek.FRIDAY)
                    }) { Text("Mo–Fr", fontSize = 12.sp) }
                    TextButton(onClick = { days = setOf(DayOfWeek.SATURDAY, DayOfWeek.SUNDAY) }) { Text("Sa–So", fontSize = 12.sp) }
                }

                // Uhrzeiten
                Text("Zeitfenster", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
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

                // Preset-Auswahl
                Text("Kategorie-Preset", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SchedulePreset.entries.forEach { option ->
                        FilterChip(
                            selected = preset == option,
                            onClick = { preset = option },
                            label = { Text(option.displayName, fontSize = 12.sp) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = StopperColors.CrimsonSoft,
                                selectedLabelColor = StopperColors.Crimson
                            )
                        )
                    }
                }

                // Eigene Apps für diesen Zeitplan
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Zusätzliche Apps (${customApps.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    TextButton(onClick = { showAppPicker = true }) { Text("+ App") }
                }
                if (customApps.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        customApps.sorted().forEach { pkg ->
                            InputChip(
                                selected = false,
                                onClick = { customApps = customApps - pkg },
                                label = { Text(resolveAppName(pkg), fontSize = 12.sp) },
                                trailingIcon = { Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(14.dp)) }
                            )
                        }
                    }
                }

                // Eigene Domains für diesen Zeitplan
                Text("Zusätzliche Domains (${customDomains.size})", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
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
                        BlocklistManager.normalizeDomain(newDomainInput)?.let { norm ->
                            customDomains = customDomains + norm
                            newDomainInput = ""
                        }
                    }) {
                        Icon(Icons.Rounded.Add, contentDescription = "Hinzufügen", tint = StopperColors.Crimson)
                    }
                }
                if (customDomains.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        customDomains.sorted().forEach { dom ->
                            InputChip(
                                selected = false,
                                onClick = { customDomains = customDomains - dom },
                                label = { Text(dom, fontSize = 12.sp) },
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
                enabled = name.trim().isNotEmpty() && days.isNotEmpty(),
                colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
            ) {
                Text("Speichern")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )

    if (showAppPicker) {
        SearchableAppPickerDialog(
            title = "App zum Zeitplan hinzufügen",
            apps = installedApps,
            excludedPackages = customApps,
            onSelect = { customApps = customApps + it.packageName },
            onDismiss = { showAppPicker = false }
        )
    }
}
