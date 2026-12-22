package com.example.stopper.safety

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager

/**
 * Apps, ohne die das Handy nicht mehr bedienbar oder kein Notruf möglich wäre. Sie werden nie
 * gesperrt, auch nicht durch manuelle Eingabe, Zeitpläne oder importierte Backups.
 */
object ProtectedPackages {

    private val ALWAYS = setOf(
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.phone",
        "com.android.server.telecom",
        "com.android.emergency",
        "com.android.dialer",
        "com.google.android.dialer",
        "com.samsung.android.dialer",
        "com.samsung.android.incallui",
        "com.android.incallui",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.launcher3"
    )

    fun resolve(context: Context): Set<String> = buildSet {
        addAll(ALWAYS)
        add(context.packageName)
        addAll(handlersOf(context, Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)))
        addAll(handlersOf(context, Intent(Intent.ACTION_DIAL, Uri.parse("tel:112"))).filter { isSystemApp(context, it) })
        runCatching {
            context.getSystemService(TelecomManager::class.java)?.defaultDialerPackage?.let { add(it) }
        }
        runCatching {
            context.getSystemService(InputMethodManager::class.java)
                ?.enabledInputMethodList?.forEach { add(it.packageName) }
        }
    }

    // Messenger wie Telegram melden sich ebenfalls für tel:-Links, sollen aber sperrbar bleiben.
    private fun isSystemApp(context: Context, pkg: String): Boolean = runCatching {
        val flags = context.packageManager.getApplicationInfo(pkg, 0).flags
        flags and android.content.pm.ApplicationInfo.FLAG_SYSTEM != 0
    }.getOrDefault(false)

    private fun handlersOf(context: Context, intent: Intent): List<String> = runCatching {
        context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNull { it.activityInfo?.packageName }
    }.getOrDefault(emptyList())
}
