package com.example.stopper.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideocamOff
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.stopper.HostActions
import com.example.stopper.MainViewModel
import com.example.stopper.StopperUiState
import com.example.stopper.data.InstalledAppInfo
import com.example.stopper.ui.components.AppPickerDialog
import com.example.stopper.ui.components.ChoiceChips
import com.example.stopper.ui.components.ExpandableCard
import com.example.stopper.ui.components.SectionDivider
import com.example.stopper.ui.components.SettingActionRow
import com.example.stopper.ui.components.SettingSlider
import com.example.stopper.ui.components.SettingToggleRow
import com.example.stopper.ui.components.TextInputDialog
import com.example.stopper.ui.theme.StopperColors

private enum class RuleKind(val label: String, val emptyText: String) {
    DOMAINS("Websites", "Noch keine eigenen Websites gesperrt."),
    APPS("Apps", "Noch keine eigenen Apps gesperrt."),
    KEYWORDS("Begriffe", "Noch keine eigenen Begriffe gesperrt."),
    WHITELIST("Ausnahmen", "Keine Ausnahmen. Hier eingetragene Domains werden nie blockiert.")
}

@Composable
fun BlocklistsScreen(
    state: StopperUiState,
    viewModel: MainViewModel,
    host: HostActions,
    installedApps: List<InstalledAppInfo>
) {
    var kind by rememberSaveable { mutableStateOf(RuleKind.DOMAINS) }
    var query by rememberSaveable { mutableStateOf("") }
    var adding by rememberSaveable { mutableStateOf(false) }
    var manualApp by rememberSaveable { mutableStateOf(false) }

    val entries = when (kind) {
        RuleKind.DOMAINS -> state.customDomains
        RuleKind.APPS -> state.customApps
        RuleKind.KEYWORDS -> state.customKeywords
        RuleKind.WHITELIST -> state.whitelistDomains
    }
    val filtered = remember(entries, query) {
        val q = query.trim()
        if (q.isEmpty()) entries else entries.filter {
            it.contains(q, ignoreCase = true) ||
                (kind == RuleKind.APPS && viewModel.appName(it).contains(q, ignoreCase = true))
        }
    }
    // Ausnahmen zu entfernen verschärft den Schutz und ist deshalb immer erlaubt.
    val deleteLocked = state.locked && kind != RuleKind.WHITELIST

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        item(key = "sources") {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                SourcesCard(state, viewModel, host)
                ShortVideoCard(state, viewModel)
                LoopholesCard(state, viewModel, installedApps)
            }
        }
        item(key = "header") {
            Column(modifier = Modifier.padding(top = 24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Eigene Regeln", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                    Button(onClick = { adding = true }) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Hinzufügen")
                    }
                }
                ChoiceChips(
                    options = RuleKind.entries,
                    selected = kind,
                    label = { it.label },
                    onSelect = {
                        kind = it
                        query = ""
                    }
                )
                if (entries.size > 5) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        placeholder = { Text("${entries.size} Einträge durchsuchen") },
                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                    )
                }
                if (filtered.isEmpty()) {
                    Text(
                        if (entries.isEmpty()) kind.emptyText else "Kein Eintrag passt zu „${query.trim()}“.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = StopperColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )
                }
            }
        }
        items(filtered, key = { "${kind.name}:$it" }) { entry ->
            RuleRow(
                title = if (kind == RuleKind.APPS) viewModel.appName(entry) else entry,
                subtitle = entry.takeIf { kind == RuleKind.APPS },
                locked = deleteLocked,
                onDelete = {
                    when (kind) {
                        RuleKind.DOMAINS -> viewModel.removeDomain(entry)
                        RuleKind.APPS -> viewModel.removeApp(entry)
                        RuleKind.KEYWORDS -> viewModel.removeKeyword(entry)
                        RuleKind.WHITELIST -> viewModel.removeWhitelist(entry)
                    }
                }
            )
        }
    }

    if (adding) {
        val close = { adding = false }
        when (kind) {
            RuleKind.DOMAINS ->
                TextInputDialog("Website sperren", "z. B. stake.com", "Sperren", viewModel::addDomain, close)
            RuleKind.KEYWORDS ->
                TextInputDialog("Begriff sperren", "Mindestens 3 Zeichen", "Sperren", viewModel::addKeyword, close)
            RuleKind.WHITELIST ->
                TextInputDialog("Website immer erlauben", "z. B. wikipedia.org", "Erlauben", viewModel::addWhitelist, close)
            RuleKind.APPS -> AppPickerDialog(
                title = "App sperren",
                apps = installedApps,
                excludedPackages = state.customApps.toSet(),
                onSelect = { app -> viewModel.addApp(app.packageName)?.let(viewModel::message) },
                onManualEntry = { manualApp = true },
                onDismiss = close
            )
        }
    }
    if (manualApp) {
        TextInputDialog("App per Paketname sperren", "z. B. com.tipico.sports", "Sperren", viewModel::addApp) {
            manualApp = false
        }
    }
}

@Composable
private fun SourcesCard(state: StopperUiState, viewModel: MainViewModel, host: HostActions) {
    ExpandableCard(
        icon = Icons.Rounded.Public,
        title = "Blocklisten",
        summary = "%,d Domains geladen".format(state.loadedDomainCount),
        initiallyExpanded = true
    ) {
        SettingToggleRow(
            "Pornografie", "Bekannte Seiten und Suchbegriffe",
            state.enablePornBuiltin, viewModel::setPornBuiltin, state.locked
        )
        SettingToggleRow(
            "Glücksspiel", "Sportwetten, Online-Casinos und Wett-Apps",
            state.enableGamblingBuiltin, viewModel::setGamblingBuiltin, state.locked
        )
        SettingToggleRow(
            "Mitgelieferte Hosts-Liste", "Beim Erstellen der App eingebettet, z. B. StevenBlack",
            state.enableAssetHosts, viewModel::setAssetHosts, state.locked
        )
        SectionDivider()
        SettingActionRow(
            title = "Eigene Hosts-Datei",
            subtitle = if (state.importedHostsCount > 0) {
                "${state.importedHostsName}: %,d Domains".format(state.importedHostsCount)
            } else {
                "Hosts-, Domain- oder einfache Adblock-Listen als Textdatei"
            }
        ) {
            if (state.importedHostsCount > 0) DeleteButton(state.locked, viewModel::deleteImportedHosts)
            OutlinedButton(onClick = host.importHosts) {
                Text(if (state.importedHostsCount == 0) "Laden" else if (state.locked) "Ergänzen" else "Ersetzen")
            }
        }
    }
}

@Composable
private fun ShortVideoCard(state: StopperUiState, viewModel: MainViewModel) {
    val active = listOfNotNull(
        "YouTube Shorts".takeIf { state.blockYoutubeShorts },
        "Instagram Reels".takeIf { state.blockInstagramReels },
        "TikTok".takeIf { state.blockTikTok }
    )
    ExpandableCard(
        icon = Icons.Rounded.VideocamOff,
        title = "Kurzvideos",
        summary = if (active.isEmpty()) "Nichts gesperrt" else active.joinToString(", ") + " gesperrt"
    ) {
        SettingToggleRow(
            "YouTube Shorts", "In App und Browser. Normale Videos bleiben nutzbar.",
            state.blockYoutubeShorts, viewModel::setYoutubeShorts, state.locked
        )
        SettingToggleRow(
            "Instagram Reels", "In App und Browser. Nachrichten und Beiträge bleiben nutzbar.",
            state.blockInstagramReels, viewModel::setInstagramReels, state.locked
        )
        SettingToggleRow(
            "TikTok", "Sperrt App und Website komplett",
            state.blockTikTok, viewModel::setTikTok, state.locked
        )
        SectionDivider()
        SettingToggleRow(
            "Leise zurückspringen", "Verlässt Shorts und Reels ohne Vollbild-Pause",
            state.shortVideoSilentBack, viewModel::setSilentBack
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LoopholesCard(state: StopperUiState, viewModel: MainViewModel, installedApps: List<InstalledAppInfo>) {
    var pickApp by rememberSaveable { mutableStateOf(false) }
    val active = listOf(state.blockIncognito, state.blockUnknownBrowsers).count { it }
    ExpandableCard(
        icon = Icons.Rounded.VisibilityOff,
        title = "Schlupflöcher",
        summary = "$active von 2 geschlossen, ${state.inAppScanPackages.size} Apps im Text-Scan"
    ) {
        SettingToggleRow(
            "Inkognito-Tabs sperren", "In überwachten Browsern",
            state.blockIncognito, viewModel::setIncognito, state.locked
        )
        SettingToggleRow(
            "Fremde Browser sperren", "Erlaubt nur Browser, die diese App überwachen kann",
            state.blockUnknownBrowsers, viewModel::setUnknownBrowsers, state.locked
        )
        SectionDivider()
        SettingActionRow("Text-Scan in Apps", "Prüft sichtbare Texte auf gesperrte Domains und Begriffe") {
            TextButton(onClick = { pickApp = true }) { Text("App wählen") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            state.inAppScanPackages.forEach { pkg ->
                InputChip(
                    selected = false,
                    onClick = { viewModel.removeScanApp(pkg) },
                    label = { Text(viewModel.appName(pkg), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    trailingIcon = {
                        Icon(
                            if (state.locked) Icons.Rounded.Lock else Icons.Rounded.Close,
                            contentDescription = "Entfernen",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        SettingSlider(
            value = state.inAppScanIntervalMs.toInt(),
            range = 300..2000,
            step = 100,
            label = { "Höchstens alle $it ms prüfen" },
            onChange = { viewModel.setScanInterval(it.toLong()) }
        )
        Text("Höhere Werte schonen den Akku.", style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
    }
    if (pickApp) {
        AppPickerDialog(
            title = "App für den Text-Scan",
            apps = installedApps,
            excludedPackages = state.inAppScanPackages.toSet(),
            onSelect = { viewModel.addScanApp(it.packageName) },
            onDismiss = { pickApp = false }
        )
    }
}

@Composable
private fun RuleRow(title: String, subtitle: String?, locked: Boolean, onDelete: () -> Unit) {
    Column {
        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.bodyLarge)
                if (subtitle != null && subtitle != title) {
                    Text(subtitle, style = MaterialTheme.typography.bodySmall, color = StopperColors.TextSecondary)
                }
            }
            DeleteButton(locked, onDelete)
        }
        HorizontalDivider(color = StopperColors.Outline.copy(alpha = 0.5f))
    }
}

@Composable
private fun DeleteButton(locked: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick) {
        Icon(
            if (locked) Icons.Rounded.Lock else Icons.Rounded.Delete,
            contentDescription = if (locked) "Entfernen gesperrt" else "Entfernen",
            tint = if (locked) StopperColors.Amber else StopperColors.TextSecondary
        )
    }
}
