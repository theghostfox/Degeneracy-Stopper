package com.example.stopper

import android.app.admin.DevicePolicyManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import com.example.stopper.safety.RescueActivity
import com.example.stopper.ui.StopperRoot
import com.example.stopper.ui.theme.StopperTheme
import java.time.LocalDate

/** Alles, was die Oberfläche von Android selbst braucht (Systemseiten und Dateiauswahl). */
class HostActions(
    val openAccessibilitySettings: () -> Unit = {},
    val openAppInfo: () -> Unit = {},
    val openBatterySettings: () -> Unit = {},
    val requestDeviceAdmin: () -> Unit = {},
    val openRescue: () -> Unit = {},
    val pickOverlayImage: () -> Unit = {},
    val importHosts: () -> Unit = {},
    val exportBackup: () -> Unit = {},
    val importBackup: () -> Unit = {}
)

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val exportBackup = registerForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri -> uri?.let(viewModel::exportBackup) }

    private val importBackup = openDocument { viewModel.readBackup(it) }
    private val pickImage = openDocument { viewModel.saveOverlayImage(it) }
    private val importHosts = openDocument { viewModel.importHosts(it) }

    private fun openDocument(onPicked: (Uri) -> Unit): ActivityResultLauncher<Array<String>> =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(onPicked) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Die Oberfläche ist immer dunkel, deshalb helle Symbole in beiden Systemleisten.
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)

        val host = HostActions(
            openAccessibilitySettings = { open(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
            openAppInfo = {
                open(
                    Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", packageName, null)
                    )
                )
            },
            openBatterySettings = { open(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) },
            requestDeviceAdmin = {
                open(
                    Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN)
                        .putExtra(
                            DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                            ComponentName(this, StopperDeviceAdminReceiver::class.java)
                        )
                        .putExtra(
                            DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                            getString(R.string.device_admin_description)
                        )
                )
            },
            openRescue = { open(Intent(this, RescueActivity::class.java)) },
            pickOverlayImage = { launch(pickImage, arrayOf("image/*")) },
            importHosts = { launch(importHosts, arrayOf("*/*")) },
            exportBackup = { launch(exportBackup, "stopper_backup_${LocalDate.now()}.json") },
            importBackup = { launch(importBackup, arrayOf("*/*")) }
        )
        setContent {
            StopperTheme { StopperRoot(viewModel, host) }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refresh()
    }

    private fun open(intent: Intent) {
        try {
            startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            viewModel.message("Diese Systemseite gibt es auf deinem Gerät nicht.")
        } catch (_: SecurityException) {
            viewModel.message("Android erlaubt den direkten Aufruf nicht. Öffne die Seite über die Einstellungen.")
        }
    }

    private fun <T> launch(launcher: ActivityResultLauncher<T>, input: T) {
        try {
            launcher.launch(input)
        } catch (_: ActivityNotFoundException) {
            viewModel.message("Auf diesem Gerät ist keine Dateiauswahl verfügbar.")
        }
    }
}
