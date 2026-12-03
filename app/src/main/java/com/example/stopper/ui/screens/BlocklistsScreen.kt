package com.example.stopper.ui.screens

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.stopper.StopperUiState
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.ui.components.SearchableAppPickerDialog
import com.example.stopper.ui.components.SectionCard
import com.example.stopper.ui.components.SettingToggleRow
import com.example.stopper.ui.components.StatusPill
import com.example.stopper.ui.theme.StopperColors

@Composable
fun BlocklistsScreen(
    state: StopperUiState,
    installedApps: List<InstalledAppInfo>,
    resolveAppName: (String) -> String,
    onTogglePornBuiltin: (Boolean) -> Unit,
    onToggleGamblingBuiltin: (Boolean) -> Unit,
    onToggleAssetHosts: (Boolean) -> Unit,
    onImportHostsFile: () -> Unit,
    onDeleteImportedHosts: () -> Unit,
    onAddDomain: (String) -> Unit,
    onRemoveDomain: (String) -> Unit,
    onAddWhitelist: (String) -> Unit,
    onRemoveWhitelist: (String) -> Unit,
    onAddKeyword: (String) -> Unit,
    onRemoveKeyword: (String) -> Unit,
    onAddApp: (String) -> Unit,
    onRemoveApp: (String) -> Unit
) {
    var selectedTab by remember { mutableIntStateOf(0) }
    var searchQuery by remember { mutableStateOf("") }

    var showDomainDialog by remember { mutableStateOf(false) }
    var showWhitelistDialog by remember { mutableStateOf(false) }
    var showKeywordDialog by remember { mutableStateOf(false) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showManualAppDialog by remember { mutableStateOf(false) }

    val locked = !state.canRelaxRestrictions

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Kategorien & Lokale Hosts-Importe
        SectionCard(
            title = "Blocklisten-Quellen",
            subtitle = "${state.loadedDomainCount} aktive Domains im Arbeitsspeicher",
            trailing = {
                StatusPill(
                    text = "Offline",
                    color = StopperColors.Emerald,
                    backgroundColor = StopperColors.EmeraldSoft
                )
            }
        ) {
            SettingToggleRow(
                title = "Porn-Basisliste & Keywords",
                subtitle = "Bekannte Adult-Domains + Suchbegriffe",
                checked = state.enablePornBuiltin,
                lockedOff = locked,
                onCheckedChange = onTogglePornBuiltin
            )
            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f))
            SettingToggleRow(
                title = "Gambling-Basisliste & Wett-Apps",
                subtitle = "Sportwetten, Online-Casinos & Wett-Apps",
                checked = state.enableGamblingBuiltin,
                lockedOff = locked,
                onCheckedChange = onToggleGamblingBuiltin
            )
            HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f))
            SettingToggleRow(
                title = "Eingebettete Hosts-Liste (APK)",
                subtitle = "assets/blocklist.txt (z. B. StevenBlack-Build)",
                checked = state.enableAssetHosts,
                lockedOff = locked,
                onCheckedChange = onToggleAssetHosts
            )

            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(
                    onClick = onImportHostsFile,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Hosts / .txt laden")
                }
                if (state.importedHostsCount > 0) {
                    IconButton(onClick = onDeleteImportedHosts) {
                        Icon(
                            imageVector = if (locked) Icons.Rounded.Lock else Icons.Rounded.Delete,
                            contentDescription = "Importierte Liste entfernen",
                            tint = if (locked) StopperColors.Amber else StopperColors.Crimson
                        )
                    }
                }
            }
            if (state.importedHostsCount > 0) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Importiert: ${state.importedHostsName.ifBlank { "Hosts-Datei" }} (${state.importedHostsCount} Domains)",
                    style = MaterialTheme.typography.bodySmall,
                    color = StopperColors.Emerald
                )
            }
        }

        // 2. Eigene Regeln & Whitelist
        SectionCard(
            title = "Eigene Regeln & Ausnahmen",
            trailing = {
                Button(
                    onClick = {
                        when (selectedTab) {
                            0 -> showDomainDialog = true
                            1 -> showWhitelistDialog = true
                            2 -> showAppPicker = true
                            else -> showKeywordDialog = true
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Neu")
                }
            }
        ) {
            val tabs = listOf(
                "Domains (${state.customDomains.size})",
                "Whitelist (${state.whitelistDomains.size})",
                "Apps (${state.customApps.size})",
                "Keywords (${state.customKeywords.size})"
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                tabs.forEachIndexed { idx, label ->
                    FilterChip(
                        selected = selectedTab == idx,
                        onClick = { selectedTab = idx },
                        label = { Text(label) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = StopperColors.CrimsonSoft,
                            selectedLabelColor = StopperColors.Crimson
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Einträge filtern...") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = if (searchQuery.isNotEmpty()) {
                    {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Close, contentDescription = "Leeren")
                        }
                    }
                } else null,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(10.dp))

            val q = searchQuery.trim().lowercase()
            when (selectedTab) {
                0 -> {
                    val items = state.customDomains.filter { q.isEmpty() || it.contains(q) }
                    RuleItemsList(
                        items = items,
                        emptyText = "Keine eigenen Domains vorhanden.",
                        lockedDelete = locked,
                        labelOf = { it },
                        sublabelOf = { null },
                        onDelete = onRemoveDomain
                    )
                }
                1 -> {
                    val items = state.whitelistDomains.filter { q.isEmpty() || it.contains(q) }
                    Text(
                        text = "Whitelist-Domains werden niemals blockiert (überschreibt auch Hosts-Listen).",
                        style = MaterialTheme.typography.bodySmall,
                        color = StopperColors.TextSecondary
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    RuleItemsList(
                        items = items,
                        emptyText = "Keine Ausnahmen eingetragen.",
                        lockedDelete = false, // Entfernen verschärft Schutz -> immer erlaubt
                        labelOf = { it },
                        sublabelOf = { "Immer erlaubt" },
                        onDelete = onRemoveWhitelist
                    )
                }
                2 -> {
                    val items = state.customApps.filter { pkg ->
                        q.isEmpty() || pkg.lowercase().contains(q) || resolveAppName(pkg).lowercase().contains(q)
                    }
                    RuleItemsList(
                        items = items,
                        emptyText = "Keine eigenen Apps gesperrt.",
                        lockedDelete = locked,
                        labelOf = { resolveAppName(it) },
                        sublabelOf = { it },
                        onDelete = onRemoveApp
                    )
                }
                else -> {
                    val items = state.customKeywords.filter { q.isEmpty() || it.contains(q) }
                    RuleItemsList(
                        items = items,
                        emptyText = "Keine eigenen Keywords vorhanden.",
                        lockedDelete = locked,
                        labelOf = { "„$it“" },
                        sublabelOf = { null },
                        onDelete = onRemoveKeyword
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(12.dp))
    }

    if (showDomainDialog) {
        SingleTextInputDialog(
            title = "Domain blockieren",
            hint = "z. B. stake.com oder https://beispiel.de",
            confirmText = "Blockieren",
            onConfirm = {
                onAddDomain(it)
                showDomainDialog = false
            },
            onDismiss = { showDomainDialog = false }
        )
    }

    if (showWhitelistDialog) {
        SingleTextInputDialog(
            title = "Domain auf Whitelist setzen",
            hint = "z. B. wikipedia.org",
            confirmText = "Erlauben",
            onConfirm = {
                onAddWhitelist(it)
                showWhitelistDialog = false
            },
            onDismiss = { showWhitelistDialog = false }
        )
    }

    if (showKeywordDialog) {
        SingleTextInputDialog(
            title = "Keyword blockieren",
            hint = "Mindestens 3 Zeichen (z. B. sportwetten)",
            confirmText = "Hinzufügen",
            onConfirm = {
                onAddKeyword(it)
                showKeywordDialog = false
            },
            onDismiss = { showKeywordDialog = false }
        )
    }

    if (showAppPicker) {
        SearchableAppPickerDialog(
            title = "App zum Blockieren wählen",
            apps = installedApps,
            excludedPackages = state.customApps.toSet(),
            onSelect = { onAddApp(it.packageName) },
            onManualEntry = { showManualAppDialog = true },
            onDismiss = { showAppPicker = false }
        )
    }

    if (showManualAppDialog) {
        SingleTextInputDialog(
            title = "Paketname manuell blockieren",
            hint = "z. B. com.tipico.sports",
            confirmText = "Blockieren",
            onConfirm = {
                onAddApp(it)
                showManualAppDialog = false
            },
            onDismiss = { showManualAppDialog = false }
        )
    }
}

@Composable
private fun RuleItemsList(
    items: List<String>,
    emptyText: String,
    lockedDelete: Boolean,
    labelOf: (String) -> String,
    sublabelOf: (String) -> String?,
    onDelete: (String) -> Unit
) {
    if (items.isEmpty()) {
        Text(
            text = emptyText,
            style = MaterialTheme.typography.bodySmall,
            color = StopperColors.TextSecondary,
            modifier = Modifier.padding(vertical = 12.dp)
        )
        return
    }

    Column {
        items.forEachIndexed { idx, item ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = labelOf(item),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        color = StopperColors.TextPrimary
                    )
                    sublabelOf(item)?.let { sub ->
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.bodySmall,
                            color = StopperColors.TextSecondary
                        )
                    }
                }
                IconButton(onClick = { onDelete(item) }) {
                    Icon(
                        imageVector = if (lockedDelete) Icons.Rounded.Lock else Icons.Rounded.Delete,
                        contentDescription = "Entfernen",
                        tint = if (lockedDelete) StopperColors.Amber else StopperColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            if (idx < items.lastIndex) {
                HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.4f))
            }
        }
    }
}

@Composable
private fun SingleTextInputDialog(
    title: String,
    hint: String,
    confirmText: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = StopperColors.Surface,
        title = { Text(title, fontWeight = FontWeight.Bold) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                placeholder = { Text(hint) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(value) },
                colors = ButtonDefaults.buttonColors(containerColor = StopperColors.Crimson)
            ) {
                Text(confirmText, color = Color.White)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
