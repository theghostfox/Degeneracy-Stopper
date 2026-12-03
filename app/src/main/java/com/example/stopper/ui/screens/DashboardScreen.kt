package com.example.stopper.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.stopper.StopperUiState
import com.example.stopper.data.TriggerEvent
import com.example.stopper.ui.components.SectionCard
import com.example.stopper.ui.components.StatusPill
import com.example.stopper.ui.theme.StopperColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

@Composable
fun DashboardScreen(
    state: StopperUiState,
    onOpenAccessibility: () -> Unit,
    onRequestDeviceAdmin: () -> Unit,
    onToggleStrictMode: () -> Unit,
    onStartUnlock: () -> Unit,
    onResetStreak: () -> Unit,
    onClearTriggerLog: () -> Unit
) {
    var showStreakConfirm by remember { mutableStateOf(false) }
    var showLogDialog by remember { mutableStateOf(false) }

    val elapsedMs = (System.currentTimeMillis() - state.streakStartEpochMs).coerceAtLeast(0L)
    val streakDays = TimeUnit.MILLISECONDS.toDays(elapsedMs)
    val streakHours = TimeUnit.MILLISECONDS.toHours(elapsedMs) % 24

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Hero Protection Card
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(
                            if (state.isAccessibilityEnabled) StopperColors.EmeraldSoft
                            else StopperColors.CrimsonSoft
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = if (state.isAccessibilityEnabled) StopperColors.Emerald else StopperColors.Crimson,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            !state.isAccessibilityEnabled -> "Schutz inaktiv"
                            state.isStrictModeEnabled -> "Strikter Schutz aktiv"
                            else -> "Basisschutz aktiv"
                        },
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = StopperColors.TextPrimary
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (state.loadedDomainCount > 0) {
                            "${state.loadedDomainCount} Domains · ${state.customApps.size} eigene Apps überwacht"
                        } else {
                            "Lokale Blockliste bereit"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatusPill(
                    text = if (state.isAccessibilityEnabled) "Service AN" else "Service AUS",
                    color = if (state.isAccessibilityEnabled) StopperColors.Emerald else StopperColors.Crimson,
                    backgroundColor = if (state.isAccessibilityEnabled) StopperColors.EmeraldSoft else StopperColors.CrimsonSoft,
                    icon = if (state.isAccessibilityEnabled) Icons.Rounded.CheckCircle else Icons.Rounded.Warning
                )
                StatusPill(
                    text = if (state.isDeviceAdminActive) "Admin AN" else "Admin AUS",
                    color = if (state.isDeviceAdminActive) StopperColors.Emerald else StopperColors.Amber,
                    backgroundColor = if (state.isDeviceAdminActive) StopperColors.EmeraldSoft else StopperColors.AmberSoft
                )
                StatusPill(
                    text = if (state.isStrictModeEnabled) "Strikt" else "Normal",
                    color = if (state.isStrictModeEnabled) StopperColors.Crimson else StopperColors.TextSecondary,
                    backgroundColor = if (state.isStrictModeEnabled) StopperColors.CrimsonSoft else StopperColors.SurfaceElevated,
                    icon = if (state.isStrictModeEnabled) Icons.Rounded.Lock else Icons.Rounded.LockOpen
                )
            }

            if (state.remainingUnlockSeconds > 0L) {
                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StopperColors.AmberSoft)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Wartungsfenster offen: noch ${state.remainingUnlockSeconds}s (Regeln bearbeitbar)",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = StopperColors.Amber
                    )
                }
            }

            if (state.isDateLocked) {
                val until = remember(state.lockUntilEpochMs) {
                    Instant.ofEpochMilli(state.lockUntilEpochMs)
                        .atZone(ZoneId.systemDefault())
                        .format(DateTimeFormatter.ofPattern("dd.MM. · HH:mm 'Uhr'"))
                }
                Spacer(modifier = Modifier.height(10.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(StopperColors.CrimsonSoft)
                        .padding(10.dp)
                ) {
                    Text(
                        text = "Hard-Lock aktiv bis $until",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = StopperColors.Crimson
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            if (!state.isAccessibilityEnabled) {
                Button(
                    onClick = onOpenAccessibility,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
                ) {
                    Text("1. Bedienungshilfe aktivieren")
                }
            } else if (!state.isDeviceAdminActive) {
                Button(
                    onClick = onRequestDeviceAdmin,
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Amber)
                ) {
                    Text("2. Deinstallationsschutz aktivieren", color = Color.Black, fontWeight = FontWeight.Bold)
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onToggleStrictMode,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (state.isStrictModeEnabled) StopperColors.SurfaceElevated else StopperColors.Crimson
                        )
                    ) {
                        Text(if (state.isStrictModeEnabled) "Strikt AUS" else "Strikt EIN")
                    }
                    if (state.isStrictModeEnabled && state.remainingUnlockSeconds <= 0L) {
                        OutlinedButton(
                            onClick = onStartUnlock,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Entsperren")
                        }
                    }
                }
            }
        }

        // 2. Clean-Streak Card
        SectionCard {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(StopperColors.AmberSoft),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalFireDepartment,
                        contentDescription = null,
                        tint = StopperColors.Amber,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Clean-Streak",
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                    Text(
                        text = "$streakDays Tage · $streakHours Std",
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold,
                        color = StopperColors.TextPrimary
                    )
                }
                IconButton(onClick = { showStreakConfirm = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Streak zurücksetzen",
                        tint = StopperColors.TextSecondary
                    )
                }
            }
        }

        // 3. Metrics Row
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            MetricMiniCard("Heute", state.blocksToday.toString(), StopperColors.Crimson, Modifier.weight(1f))
            MetricMiniCard("7 Tage", state.triggerStats.blocksThisWeek.toString(), StopperColors.Amber, Modifier.weight(1f))
            MetricMiniCard("Gesamt", state.totalBlocks.toString(), StopperColors.Emerald, Modifier.weight(1f))
        }

        // 4. Active Schedules Overview
        val activeNow = remember(state.schedules) { state.schedules.filter { it.isActiveAt() } }
        val enabledCount = remember(state.schedules) { state.schedules.count { it.enabled } }

        SectionCard(
            title = "Aktive Zeitpläne",
            subtitle = "$enabledCount aktiviert · ${activeNow.size} gerade live",
            trailing = {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = StopperColors.Blue)
            }
        ) {
            if (activeNow.isEmpty()) {
                Text(
                    text = "Aktuell greift kein Zeitfenster. Permanente Blocklisten laufen wie gewohnt weiter.",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.TextSecondary
                )
            } else {
                activeNow.forEach { rule ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(StopperColors.Emerald)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = rule.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = rule.summaryLabel(),
                                style = MaterialTheme.typography.bodySmall,
                                color = StopperColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // 5. Trigger-Muster-Analyse (24h Chart + Peak)
        SectionCard(
            title = "Trigger-Muster (lokal)",
            subtitle = state.triggerStats.peakWindowLabel?.let { "Risiko-Zeitfenster: $it" }
                ?: "Noch zu wenig Daten für Muster-Erkennung",
            trailing = {
                TextButton(onClick = { showLogDialog = true }) {
                    Icon(Icons.Rounded.History, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Log")
                }
            }
        ) {
            state.triggerStats.topCategory?.let { top ->
                StatusPill(
                    text = "Häufigster Trigger: ${top.label}",
                    color = StopperColors.Blue,
                    backgroundColor = StopperColors.BlueSoft,
                    icon = Icons.Rounded.BarChart
                )
                Spacer(modifier = Modifier.height(12.dp))
            }

            HourlyTriggerBarChart(buckets = state.triggerStats.hourlyBuckets)
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showStreakConfirm) {
        AlertDialog(
            onDismissRequest = { showStreakConfirm = false },
            containerColor = StopperColors.Surface,
            title = { Text("Streak zurücksetzen?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "Setzt deinen Clean-Streak auf 0 Tage zurück. Bleib ehrlich zu dir – ein Neustart ist Teil des Prozesses.",
                    color = StopperColors.TextSecondary
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showStreakConfirm = false
                        onResetStreak()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
                ) { Text("Zurücksetzen") }
            },
            dismissButton = {
                TextButton(onClick = { showStreakConfirm = false }) { Text("Abbrechen") }
            }
        )
    }

    if (showLogDialog) {
        TriggerLogDialog(
            events = state.triggerStats.recentEvents,
            canClear = state.canRelaxRestrictions,
            onClear = onClearTriggerLog,
            onDismiss = { showLogDialog = false }
        )
    }
}

@Composable
private fun MetricMiniCard(
    label: String,
    value: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    SectionCard(modifier = modifier) {
        Text(text = label, style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = accent
        )
    }
}

@Composable
private fun HourlyTriggerBarChart(buckets: IntArray) {
    val maxVal = (buckets.maxOrNull() ?: 0).coerceAtLeast(1)

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(74.dp)
        ) {
            val count = 24
            val gap = 3.dp.toPx()
            val barWidth = (size.width - gap * (count - 1)) / count
            for (h in 0 until count) {
                val value = if (h < buckets.size) buckets[h] else 0
                val ratio = value.toFloat() / maxVal.toFloat()
                val barHeight = if (value == 0) 4.dp.toPx() else (size.height * ratio).coerceAtLeast(8.dp.toPx())
                val x = h * (barWidth + gap)
                val y = size.height - barHeight
                drawRoundRect(
                    color = if (value > 0) StopperColors.Crimson else StopperColors.SurfaceElevated,
                    topLeft = Offset(x, y),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(4f, 4f)
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            listOf("00h", "06h", "12h", "18h", "23h").forEach { lbl ->
                Text(text = lbl, fontSize = 11.sp, color = StopperColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun TriggerLogDialog(
    events: List<TriggerEvent>,
    canClear: Boolean,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    val fmt = remember { DateTimeFormatter.ofPattern("dd.MM · HH:mm") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Trigger-Verlauf", fontWeight = FontWeight.Bold)
                if (events.isNotEmpty() && canClear) {
                    IconButton(onClick = onClear) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Log leeren", tint = StopperColors.Crimson)
                    }
                }
            }
        },
        text = {
            if (events.isEmpty()) {
                Text("Noch keine abgewehrten Trigger protokolliert.", color = StopperColors.TextSecondary)
            } else {
                LazyColumn(modifier = Modifier.heightIn(max = 360.dp)) {
                    items(events) { ev ->
                        val timeText = Instant.ofEpochMilli(ev.timestampMs)
                            .atZone(ZoneId.systemDefault())
                            .format(fmt)
                        Column(modifier = Modifier.padding(vertical = 8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = ev.category.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = StopperColors.Crimson
                                )
                                Text(
                                    text = timeText,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StopperColors.TextSecondary
                                )
                            }
                            Text(
                                text = ev.detail.ifBlank { "—" },
                                style = MaterialTheme.typography.bodySmall,
                                color = StopperColors.TextPrimary
                            )
                        }
                        HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f))
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Schließen") }
        }
    )
}
