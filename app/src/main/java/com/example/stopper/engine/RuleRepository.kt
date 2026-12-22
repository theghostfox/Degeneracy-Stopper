package com.example.stopper.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.util.Log
import com.example.stopper.data.BuiltinLists
import com.example.stopper.data.DomainIndex
import com.example.stopper.data.Domains
import com.example.stopper.data.StopperPrefs
import com.example.stopper.safety.ProtectedPackages
import java.io.InputStream
import java.util.concurrent.Executors

/**
 * Baut aus den Einstellungen im Hintergrund einen [RuleSnapshot] und meldet jede Änderung.
 * Große Hosts-Listen werden nur neu eingelesen, wenn sich an ihnen etwas geändert hat.
 */
class RuleRepository(
    private val context: Context,
    private val prefs: StopperPrefs,
    private val onChanged: (RuleSnapshot) -> Unit
) {
    private val executor = Executors.newSingleThreadExecutor { task -> Thread(task, "rules") }

    // Nur im Executor-Thread verwendet.
    private var hostsIndex = DomainIndex.EMPTY
    private var installedBrowsers: Set<String> = emptySet()
    private var protectedPackages: Set<String> = emptySet()

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            StopperPrefs.KEY_ENABLE_ASSET_HOSTS, StopperPrefs.KEY_HOSTS_RELOAD_TOKEN -> submit {
                loadHosts()
                publish()
            }
            in RULE_KEYS, null -> submit { publish() }
        }
    }

    private val packageReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) = submit {
            loadPackages()
            publish()
        }
    }

    fun start() {
        prefs.registerChangeListener(prefsListener)
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_PACKAGE_ADDED)
            addAction(Intent.ACTION_PACKAGE_REMOVED)
            addAction(Intent.ACTION_PACKAGE_CHANGED)
            addDataScheme("package")
        }
        runCatching { context.registerReceiver(packageReceiver, filter) }
        submit {
            // Erst die schnellen Regeln aktivieren, große Hosts-Listen folgen.
            loadPackages()
            publish()
            loadHosts()
            publish()
        }
    }

    fun stop() {
        prefs.unregisterChangeListener(prefsListener)
        runCatching { context.unregisterReceiver(packageReceiver) }
        executor.shutdownNow()
    }

    private fun submit(task: () -> Unit) {
        runCatching {
            executor.execute {
                runCatching(task).onFailure { Log.e(TAG, "Regeln konnten nicht geladen werden", it) }
            }
        }
    }

    private fun loadPackages() {
        protectedPackages = ProtectedPackages.resolve(context)
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com"))
            .addCategory(Intent.CATEGORY_BROWSABLE)
        installedBrowsers = context.packageManager.queryIntentActivities(intent, PackageManager.MATCH_ALL)
            .mapNotNullTo(HashSet()) { it.activityInfo?.packageName }
    }

    private fun loadHosts() {
        val builder = DomainIndex.Builder()
        if (prefs.enableAssetHosts) {
            runCatching { context.assets.open(ASSET_LIST).use { readList(it, builder) } }
        }
        val imported = prefs.importedHostsFile
        val importedCount = if (imported.exists()) {
            runCatching { imported.inputStream().use { readList(it, builder) } }.getOrDefault(0)
        } else {
            0
        }
        hostsIndex = builder.build()
        prefs.importedHostsCount = importedCount
    }

    private fun publish() {
        val builtin = buildSet {
            if (prefs.enablePornBuiltin) addAll(BuiltinLists.pornDomains)
            if (prefs.enableGamblingBuiltin) addAll(BuiltinLists.gamblingDomains)
        }
        val custom = prefs.getCustomDomains()
        prefs.loadedDomainCount = builtin.size + custom.size + hostsIndex.size

        onChanged(
            RuleSnapshot(
                builtinDomains = builtin,
                hostsIndex = hostsIndex,
                customDomains = custom,
                whitelist = prefs.getWhitelistDomains(),
                blockedApps = prefs.getCustomApps() +
                    if (prefs.enableGamblingBuiltin) BuiltinLists.gamblingApps else emptySet(),
                keywords = buildList {
                    if (prefs.enablePornBuiltin) addAll(BuiltinLists.pornKeywords)
                    if (prefs.enableGamblingBuiltin) addAll(BuiltinLists.gamblingKeywords)
                    addAll(prefs.getCustomKeywords())
                },
                schedules = prefs.getSchedules(),
                inAppScanPackages = prefs.getInAppScanPackages(),
                inAppScanIntervalMs = prefs.inAppScanIntervalMs,
                installedBrowsers = installedBrowsers,
                protectedPackages = protectedPackages,
                blockYoutubeShorts = prefs.blockYoutubeShorts,
                blockInstagramReels = prefs.blockInstagramReels,
                blockTikTok = prefs.blockTikTok,
                blockIncognito = prefs.blockIncognito,
                blockUnknownBrowsers = prefs.blockUnknownBrowsers,
                strictMode = prefs.isStrictModeEnabled,
                lockUntilMs = prefs.lockUntilEpochMs,
                unlockUntilMs = prefs.unlockUntilEpochMs
            )
        )
    }

    companion object {
        private const val TAG = "RuleRepository"
        private const val ASSET_LIST = "blocklist.txt"

        private val RULE_KEYS = setOf(
            StopperPrefs.KEY_ENABLE_PORN_BUILTIN,
            StopperPrefs.KEY_ENABLE_GAMBLING_BUILTIN,
            StopperPrefs.KEY_CUSTOM_DOMAINS,
            StopperPrefs.KEY_WHITELIST_DOMAINS,
            StopperPrefs.KEY_CUSTOM_APPS,
            StopperPrefs.KEY_CUSTOM_KEYWORDS,
            StopperPrefs.KEY_INAPP_SCAN_PACKAGES,
            StopperPrefs.KEY_INAPP_SCAN_INTERVAL,
            StopperPrefs.KEY_SCHEDULES_JSON,
            StopperPrefs.KEY_BLOCK_YT_SHORTS,
            StopperPrefs.KEY_BLOCK_IG_REELS,
            StopperPrefs.KEY_BLOCK_TIKTOK,
            StopperPrefs.KEY_BLOCK_UNKNOWN_BROWSERS,
            StopperPrefs.KEY_BLOCK_INCOGNITO,
            StopperPrefs.KEY_STRICT_MODE,
            StopperPrefs.KEY_LOCK_UNTIL_MS,
            StopperPrefs.KEY_UNLOCK_UNTIL
        )

        /** Liest eine Liste zeilenweise ein und liefert die Anzahl gültiger Einträge. */
        fun readList(input: InputStream, builder: DomainIndex.Builder): Int {
            var count = 0
            input.bufferedReader(Charsets.UTF_8).forEachLine { line ->
                Domains.parseListLine(line) { domain ->
                    builder.add(domain)
                    count++
                }
            }
            return count
        }
    }
}
