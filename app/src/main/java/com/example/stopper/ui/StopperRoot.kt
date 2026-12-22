package com.example.stopper.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CenterAlignedTopAppBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.stopper.HostActions
import com.example.stopper.MainViewModel
import com.example.stopper.R
import com.example.stopper.data.BackupPayload
import com.example.stopper.data.UnlockMethod
import com.example.stopper.ui.screens.BlocklistsScreen
import com.example.stopper.ui.screens.DashboardScreen
import com.example.stopper.ui.screens.SchedulesScreen
import com.example.stopper.ui.screens.SettingsScreen
import com.example.stopper.ui.screens.UnlockChallengeDialog
import com.example.stopper.ui.theme.StopperColors
import kotlinx.coroutines.flow.collectLatest

private enum class Tab(val label: String) {
    OVERVIEW("Übersicht"), BLOCK("Blocken"), SCHEDULES("Zeitpläne"), SETTINGS("Einstellungen");

    val icon
        get() = when (this) {
            OVERVIEW -> Icons.Rounded.Shield
            BLOCK -> Icons.Rounded.Block
            SCHEDULES -> Icons.Rounded.Schedule
            SETTINGS -> Icons.Rounded.Settings
        }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StopperRoot(viewModel: MainViewModel, host: HostActions, initialTab: Int = 0) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val pendingBackup by viewModel.pendingBackup.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(initialTab) }
    var showUnlock by rememberSaveable { mutableStateOf(false) }
    val snackbar = remember { SnackbarHostState() }
    val tabStates = rememberSaveableStateHolder()

    LaunchedEffect(viewModel) {
        viewModel.messages.collectLatest { snackbar.showSnackbar(it) }
    }

    Scaffold(
        containerColor = StopperColors.Background,
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(stringResource(if (state.isAppDisguised) R.string.app_name_disguised else R.string.app_name))
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(containerColor = StopperColors.Background)
            )
        },
        bottomBar = {
            NavigationBar(containerColor = StopperColors.Surface) {
                Tab.entries.forEach { tab ->
                    NavigationBarItem(
                        selected = selectedTab == tab.ordinal,
                        onClick = { selectedTab = tab.ordinal },
                        icon = { Icon(tab.icon, contentDescription = null) },
                        label = { Text(tab.label, maxLines = 1) }
                    )
                }
            }
        }
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            tabStates.SaveableStateProvider(selectedTab) {
                when (Tab.entries[selectedTab]) {
                    Tab.OVERVIEW -> DashboardScreen(state, viewModel, host, onUnlock = { showUnlock = true })
                    Tab.BLOCK -> BlocklistsScreen(state, viewModel, host, installedApps)
                    Tab.SCHEDULES -> SchedulesScreen(state, viewModel, installedApps)
                    Tab.SETTINGS -> SettingsScreen(state, viewModel, host, installedApps)
                }
            }
        }
    }

    if (showUnlock) {
        UnlockChallengeDialog(
            method = if (state.unlockMethod == UnlockMethod.PIN && !state.hasPinSet) UnlockMethod.WAIT_TIMER else state.unlockMethod,
            waitSeconds = state.unlockWaitSeconds,
            lockUntilEpochMs = state.lockUntilEpochMs,
            verifyPin = viewModel.prefs::verifyPin,
            pinBlockedSeconds = viewModel.prefs::pinBlockedSeconds,
            onOpenRescue = {
                showUnlock = false
                host.openRescue()
            },
            onUnlocked = {
                showUnlock = false
                viewModel.onUnlocked()
            },
            onDismiss = { showUnlock = false }
        )
    }

    pendingBackup?.let { payload ->
        BackupDialog(
            payload = payload,
            canReplace = !state.locked,
            onApply = { replace -> viewModel.applyBackup(payload, replace) },
            onDismiss = viewModel::dismissBackup
        )
    }
}

@Composable
private fun BackupDialog(
    payload: BackupPayload,
    canReplace: Boolean,
    onApply: (replace: Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Backup importieren") },
        text = {
            Text(
                "Enthalten sind ${payload.domains.size} Domains, ${payload.whitelistDomains?.size ?: 0} Ausnahmen, " +
                    "${payload.apps.size} Apps, ${payload.keywords.size} Begriffe und ${payload.schedules.size} Zeitpläne.\n\n" +
                    if (canReplace) "„Zusammenführen“ behält deine jetzigen Einträge, „Ersetzen“ überschreibt sie."
                    else "Im Strikten Modus werden nur neue Sperren ergänzt. Bestehende bleiben unverändert."
            )
        },
        confirmButton = { Button(onClick = { onApply(false) }) { Text("Zusammenführen") } },
        dismissButton = {
            if (canReplace) TextButton(onClick = { onApply(true) }) { Text("Ersetzen") }
            else TextButton(onClick = onDismiss) { Text("Abbrechen") }
        }
    )
}
