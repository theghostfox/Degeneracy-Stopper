package com.example.stopper.safety

import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import com.example.stopper.StopperAccessibilityService
import com.example.stopper.StopperDeviceAdminReceiver
import com.example.stopper.data.StopperPrefs

/** Schaltet den Schutz vollständig ab, auf mehreren voneinander unabhängigen Wegen. */
object Rescue {

    private const val FALLBACK_DELAY_MS = 2_000L

    /**
     * 1. Kill-Datei: Der Dienst bleibt ab sofort untätig, auch nach einem Neustart.
     * 2. Broadcast an den Hauptprozess: Strikter Modus und Hard-Lock aus, Dienst beendet sich selbst.
     * 3. Geräteadministrator entfernen: Die App lässt sich normal deinstallieren.
     * 4. Läuft der Dienst danach noch (z. B. weil der Hauptprozess hängt), wird seine Komponente
     *    deaktiviert. Das setzt Android selbst durch, unabhängig vom Zustand der App.
     */
    fun execute(context: Context, onDone: (serviceStopped: Boolean) -> Unit) {
        val app = context.applicationContext
        RescueStore.get(app).markKilled()
        runCatching {
            app.sendBroadcast(
                Intent(app, RescueReceiver::class.java).addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            )
        }
        runCatching {
            val dpm = app.getSystemService(DevicePolicyManager::class.java)
            val admin = ComponentName(app, StopperDeviceAdminReceiver::class.java)
            if (dpm.isAdminActive(admin)) dpm.removeActiveAdmin(admin)
        }
        Handler(Looper.getMainLooper()).postDelayed({
            if (isServiceEnabled(app)) runCatching { setServiceComponentEnabled(app, false) }
            onDone(!isServiceEnabled(app) || !isServiceComponentEnabled(app))
        }, FALLBACK_DELAY_MS)
    }

    /** Macht einen ausgelösten Killswitch rückgängig. Der Dienst muss danach neu erlaubt werden. */
    fun rearm(context: Context) {
        RescueStore.get(context).reset()
        runCatching { setServiceComponentEnabled(context, true) }
    }

    fun isServiceEnabled(context: Context): Boolean {
        val expected = ComponentName(context, StopperAccessibilityService::class.java)
        val enabled = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
        }.getOrNull() ?: return false
        return enabled.split(':').any { ComponentName.unflattenFromString(it) == expected }
    }

    private fun isServiceComponentEnabled(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(
            ComponentName(context, StopperAccessibilityService::class.java)
        ) != PackageManager.COMPONENT_ENABLED_STATE_DISABLED

    private fun setServiceComponentEnabled(context: Context, enabled: Boolean) {
        if (enabled == isServiceComponentEnabled(context)) return
        context.packageManager.setComponentEnabledSetting(
            ComponentName(context, StopperAccessibilityService::class.java),
            if (enabled) PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            else PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
            PackageManager.DONT_KILL_APP
        )
    }
}

/** Läuft im Hauptprozess und nimmt den Abschaltbefehl des Killswitch entgegen. */
class RescueReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Nur handeln, wenn der Killswitch wirklich ausgelöst wurde.
        if (!RescueStore.get(context).isKilled()) return
        runCatching { StopperPrefs(context).disarm() }
        runCatching { StopperAccessibilityService.shutDown() }
    }
}
