package com.example.stopper

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent

class StopperDeviceAdminReceiver : DeviceAdminReceiver() {
    override fun onDisableRequested(context: Context, intent: Intent): CharSequence {
        return "Deaktivieren hebt den Deinstallationsschutz auf. Bist du dir wirklich sicher?"
    }
}
