package com.example.stopper.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PowerSettingsNew
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.stopper.HostActions
import com.example.stopper.MainViewModel
import com.example.stopper.StopperUiState
import com.example.stopper.data.TriggerEvent
import com.example.stopper.ui.components.ConfirmDialog
import com.example.stopper.ui.components.IconBadge
import com.example.stopper.ui.components.Notice
import com.example.stopper.ui.components.SectionCard
import com.example.stopper.ui.theme.StopperColors
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

@Composable
fun DashboardScreen(state: StopperUiState, viewModel: MainViewModel, host: HostActions, onUnlock: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ProtectionCard(state, viewModel, host)
        if (!state.isKilled) SetupCard(state, host)
        StrictModeCard(state, viewModel, onUnlock)
        StatsCard(state, viewModel)
        SchedulesCard(state)
        PatternCard(state, viewModel)
        OutlinedButton(onClick = host.openRescue, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
            Icon(Icons.Rounded.PowerSettingsNew, contentDescription = null, tint = StopperColors.Red)
            Spacer(modifier = Modifier.width(8.dp))
            Text("Notfall-Stopp", color = StopperColors.Red)
        }
        Spacer(modifier = Modifier.height(4.dp))
    }
}

@Composable
private fun ProtectionCard(state: StopperUiState, viewModel: MainViewModel, host: HostActions) {
    val paused = state.pauseRemainingMs > 0
    val working = state.isServiceEnabled && state.isServiceRunning && !state.isKilled && !paused
    val (title, text) = when {
        state.isKilled -> "Schutz abgeschaltet" to
            "Der Notfall-Stopp wurde ausgelöst. Deine Regeln sind noch da."
        paused -> "Sicherheitspause" to
            "Nach mehreren Fehlern pausiert der Schutz noch ${state.pauseRemainingMs / 60_000L + 1} Min., damit dein Handy bedienbar bleibt."
        !state.isServiceEnabled -> "Schutz ist aus" to "Aktiviere die Bedienungshilfe, damit Sperren greifen."
        !state.isServiceRunning -> "Dienst reagiert nicht" to
            "Android führt ihn als aktiv, er reagiert aber nicht. Schalte die Bedienungshilfe einmal aus und wieder ein. Hilft das nicht, starte das Handy neu."
        else -> "Schutz aktiv" to
            "%,d Domains und %d eigene Apps gesperrt".format(state.loadedDomainCount, state.customApps.size)
    }
    val tint = if (working) StopperColors.Green else if (paused) StopperColors.Amber else StopperColors.Red
    val soft = if (working) StopperColors.GreenSoft else if (paused) StopperColors.AmberSoft else StopperColors.RedSoft

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.Shield, tint, soft, size = 60)
            Spacer(modifier = Modifier.width(16.dp))
            Column {
                Text(title, style = MaterialTheme.typography.headlineSmall)
                Text(text, style = MaterialTheme.typography.bodyMedium, color = StopperColors.TextSecondary)
            }
        }
        val action: Pair<String, () -> Unit>? = when {
            state.isKilled -> "Schutz wieder einschalten" to {
                viewModel.rearm()
                if (!state.isServiceEnabled) host.openAccessibilitySettings()
            }
            paused -> "Jetzt fortsetzen" to viewModel::endPause
            !working -> "Bedienungshilfe öffnen" to host.openAccessibilitySettings
            else -> null
        }
        if (action != null) {
            Spacer(modifier = Modifier.height(16.dp))
            Button(onClick = action.second, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)) {
                Text(action.first)
            }
        }
    }
}

@Composable
private fun SetupCard(state: StopperUiState, host: HostActions) {
    val done = listOf(state.isServiceEnabled, state.isBatteryUnrestricted, state.isDeviceAdminActive).count { it }
    if (done == 3) return
    SectionCard(title = "Einrichtung", subtitle = "$done von 3 Schritten erledigt") {
        SetupStep(
            title = "Bedienungshilfe",
            text = "Nicht auswählbar? Erst unter App-Info → Menü (⋮) „Eingeschränkte Einstellungen zulassen“.",
            done = state.isServiceEnabled,
            actions = listOf("Öffnen" to host.openAccessibilitySettings, "App-Info" to host.openAppInfo)
        )
        SetupStep(
            title = "Akku ohne Einschränkung",
            text = "Verhindert, dass Android den Schutz im Hintergrund beendet.",
            done = state.isBatteryUnrestricted,
            actions = listOf("Öffnen" to host.openBatterySettings)
        )
        SetupStep(
            title = "Deinstallationsschutz (optional)",
            text = "Erschwert das spontane Löschen der App. Der Notfall-Stopp hebt ihn auf.",
            done = state.isDeviceAdminActive,
            actions = listOf("Aktivieren" to host.requestDeviceAdmin)
        )
    }
}

@Composable
private fun SetupStep(title: String, text: String, done: Boolean, actions: List<Pair<String, () -> Unit>>) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Icon(
            if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
            contentDescription = if (done) "Erledigt" else "Offen",
            tint = if (done) StopperColors.Green else StopperColors.TextSecondary,
            modifier = Modifier.padding(top = 2.dp).size(22.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (!done) {
                Text(text, style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
                Row(modifier = Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEach { (label, onClick) -> OutlinedButton(onClick = onClick) { Text(label) } }
                }
            }
        }
    }
}

@Composable
private fun StrictModeCard(state: StopperUiState, viewModel: MainViewModel, onUnlock: () -> Unit) {
    var confirm by remember { mutableStateOf(false) }
    val unlocked = state.remainingUnlockSeconds > 0
    SectionCard(
        title = "Strikter Modus",
        subtitle = when {
            state.isDateLocked -> "Hard-Lock bis ${formatDateTime(state.lockUntilEpochMs)}"
            unlocked -> "Vorübergehend entsperrt"
            state.isStrictModeEnabled -> "Regeln lassen sich nur verschärfen, nicht lockern"
            else -> "Aus: Alle Regeln lassen sich jederzeit ändern"
        },
        trailing = {
            val on = state.isStrictModeEnabled && !unlocked
            Icon(
                if (on) Icons.Rounded.Lock else Icons.Rounded.LockOpen,
                contentDescription = null,
                tint = if (on) StopperColors.Green else StopperColors.TextSecondary
            )
        }
    ) {
        when {
            !state.isStrictModeEnabled -> Button(onClick = { confirm = true }, modifier = Modifier.fillMaxWidth()) {
                Text("Strikten Modus einschalten")
            }
            unlocked -> {
                Notice(
                    "Noch %d:%02d Min. kannst du alles ändern.".format(
                        state.remainingUnlockSeconds / 60, state.remainingUnlockSeconds % 60
                    ),
                    StopperColors.Amber, StopperColors.AmberSoft
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = viewModel::endUnlock, modifier = Modifier.weight(1f)) { Text("Wieder sperren") }
                    OutlinedButton(onClick = viewModel::disableStrictMode, modifier = Modifier.weight(1f)) { Text("Ausschalten") }
                }
            }
            state.isDateLocked -> Text(
                "Bis dahin ist keine normale Entsperrung möglich. Bei Problemen bleibt der Notfall-Stopp erreichbar.",
                style = MaterialTheme.typography.bodySmall,
                color = StopperColors.TextSecondary
            )
            else -> OutlinedButton(onClick = onUnlock, modifier = Modifier.fillMaxWidth()) {
                Text("Entsperren (${state.unlockMethod.label})")
            }
        }
    }
    if (confirm) {
        ConfirmDialog(
            title = "Strikten Modus einschalten?",
            text = "Sperren lassen sich dann nur noch nach der Entsperr-Hürde „${state.unlockMethod.label}“ lockern. " +
                "Der Notfall-Stopp bleibt immer erreichbar, mit ${state.killswitchDelayMinutes} Minuten Wartezeit.\n\n" +
                "Teste deine Regeln am besten vorher ein paar Tage im normalen Modus.",
            confirmText = "Einschalten",
            onConfirm = viewModel::enableStrictMode,
            onDismiss = { confirm = false }
        )
    }
}

@Composable
private fun StatsCard(state: StopperUiState, viewModel: MainViewModel) {
    var confirmReset by remember { mutableStateOf(false) }
    val elapsed = (System.currentTimeMillis() - state.streakStartEpochMs).coerceAtLeast(0L)
    val days = TimeUnit.MILLISECONDS.toDays(elapsed)
    val hours = TimeUnit.MILLISECONDS.toHours(elapsed) % 24

    SectionCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(Icons.Rounded.LocalFireDepartment, StopperColors.Amber, StopperColors.AmberSoft, size = 48)
            Spacer(modifier = Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Clean-Streak", style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
                Text(
                    "${if (days == 1L) "1 Tag" else "$days Tage"}, $hours Std.",
                    style = MaterialTheme.typography.headlineSmall
                )
            }
            TextButton(onClick = { confirmReset = true }) { Text("Neustart") }
        }
        HorizontalDivider(color = StopperColors.Outline, modifier = Modifier.padding(vertical = 12.dp))
        Row(modifier = Modifier.fillMaxWidth()) {
            Metric("Heute abgewehrt", state.blocksToday, Modifier.weight(1f))
            Metric("Letzte 7 Tage", state.triggerStats.blocksThisWeek, Modifier.weight(1f))
            Metric("Gesamt", state.totalBlocks, Modifier.weight(1f))
        }
    }
    if (confirmReset) {
        ConfirmDialog(
            title = "Streak neu starten?",
            text = "Dein Clean-Streak beginnt wieder bei null. Ein Neustart gehört dazu.",
            confirmText = "Neu starten",
            onConfirm = viewModel::resetStreak,
            onDismiss = { confirmReset = false }
        )
    }
}

@Composable
private fun Metric(label: String, value: Int, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text("%,d".format(value), style = MaterialTheme.typography.titleLarge)
        Text(label, style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
    }
}

@Composable
private fun SchedulesCard(state: StopperUiState) {
    val active = state.schedules.filter { it.isActiveAt() }
    val enabled = state.schedules.count { it.enabled }
    SectionCard(title = "Zeitpläne", subtitle = "$enabled eingeschaltet, ${active.size} gerade aktiv") {
        if (active.isEmpty()) {
            Text(
                "Gerade greift kein Zeitfenster. Deine dauerhaften Sperren gelten unabhängig davon.",
                style = MaterialTheme.typography.bodySmall,
                color = StopperColors.TextSecondary
            )
        }
        active.forEach { rule ->
            Column(modifier = Modifier.padding(vertical = 4.dp)) {
                Text(rule.name, style = MaterialTheme.typography.bodyLarge, color = StopperColors.Green)
                Text(rule.summaryLabel(), style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun PatternCard(state: StopperUiState, viewModel: MainViewModel) {
    var showLog by remember { mutableStateOf(false) }
    val stats = state.triggerStats
    SectionCard(
        title = "Wann es kritisch wird",
        subtitle = stats.peakWindowLabel?.let { "Meistens $it" } ?: "Noch zu wenig Daten für ein Muster",
        trailing = { TextButton(onClick = { showLog = true }) { Text("Verlauf") } }
    ) {
        stats.topCategory?.let {
            Text("Häufigster Auslöser: ${it.label}", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(12.dp))
        }
        HourlyChart(stats.hourlyBuckets)
    }
    if (showLog) {
        LogDialog(
            events = stats.recentEvents,
            canClear = !state.locked,
            onClear = viewModel::clearTriggerLog,
            onDismiss = { showLog = false }
        )
    }
}

@Composable
private fun HourlyChart(buckets: IntArray) {
    val max = (buckets.maxOrNull() ?: 0).coerceAtLeast(1)
    val peakHour = buckets.indices.maxByOrNull { buckets[it] }?.takeIf { buckets[it] > 0 }
    val description = if (peakHour == null) "Noch keine Ereignisse" else
        "Ereignisse nach Uhrzeit, die meisten gegen $peakHour Uhr"
    Column(modifier = Modifier.semantics { contentDescription = description }) {
        Canvas(modifier = Modifier.fillMaxWidth().height(72.dp)) {
            val gap = 3.dp.toPx()
            val barWidth = (size.width - gap * 23) / 24
            for (hour in 0 until 24) {
                val value = buckets.getOrElse(hour) { 0 }
                val barHeight = if (value == 0) 3.dp.toPx() else (size.height * value / max).coerceAtLeast(8.dp.toPx())
                drawRoundRect(
                    color = if (value > 0) StopperColors.Blue else StopperColors.SurfaceElevated,
                    topLeft = Offset(hour * (barWidth + gap), size.height - barHeight),
                    size = Size(barWidth, barHeight),
                    cornerRadius = CornerRadius(2.dp.toPx())
                )
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            listOf("0 Uhr", "6 Uhr", "12 Uhr", "18 Uhr", "24 Uhr").forEach {
                Text(it, style = MaterialTheme.typography.labelSmall, color = StopperColors.TextSecondary)
            }
        }
    }
}

@Composable
private fun LogDialog(events: List<TriggerEvent>, canClear: Boolean, onClear: () -> Unit, onDismiss: () -> Unit) {
    val formatter = remember { DateTimeFormatter.ofPattern("dd.MM. HH:mm").withZone(ZoneId.systemDefault()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Verlauf") },
        text = {
            if (events.isEmpty()) Text("Noch nichts abgewehrt.")
            LazyColumn(modifier = Modifier.heightIn(max = 380.dp)) {
                items(events) { event ->
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Text(
                            event.detail.ifBlank { event.category.label },
                            style = MaterialTheme.typography.bodyMedium,
                            color = StopperColors.TextPrimary
                        )
                        Text(
                            "${event.category.label}, ${formatter.format(Instant.ofEpochMilli(event.timestampMs))}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
        dismissButton = {
            if (events.isNotEmpty() && canClear) {
                TextButton(onClick = onClear) { Text("Leeren", color = StopperColors.Red) }
            }
        }
    )
}

fun formatDateTime(epochMs: Long): String =
    DateTimeFormatter.ofPattern("dd.MM.yyyy, HH:mm 'Uhr'").withZone(ZoneId.systemDefault())
        .format(Instant.ofEpochMilli(epochMs))
