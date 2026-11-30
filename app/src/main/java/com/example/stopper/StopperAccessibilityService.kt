package com.example.stopper

import android.accessibilityservice.AccessibilityService
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.util.Locale

class StopperAccessibilityService : AccessibilityService() {

    private lateinit var prefs: StopperPrefs
    private lateinit var blocklistManager: BlocklistManager
    private lateinit var scheduleManager: ScheduleManager
    private lateinit var overlayManager: OverlayManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastUrlCheckTime = 0L
    private var lastDeepScanTime = 0L

    private val appNameLower by lazy {
        getString(R.string.app_name).lowercase(Locale.ROOT)
    }

    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                StopperPrefs.KEY_CUSTOM_DOMAINS,
                StopperPrefs.KEY_CUSTOM_APPS,
                StopperPrefs.KEY_CUSTOM_KEYWORDS -> {
                    if (::blocklistManager.isInitialized) blocklistManager.refreshCustomRules()
                }
                StopperPrefs.KEY_SCHEDULES_JSON -> {
                    if (::scheduleManager.isInitialized) scheduleManager.refreshRules()
                }
            }
        }

    private val browserUrlBarIds = mapOf(
        "com.android.chrome" to "com.android.chrome:id/url_bar",
        "com.chrome.beta" to "com.chrome.beta:id/url_bar",
        "com.brave.browser" to "com.brave.browser:id/url_bar",
        "com.kiwibrowser.browser" to "com.kiwibrowser.browser:id/url_bar",
        "com.vivaldi.browser" to "com.vivaldi.browser:id/url_bar",
        "com.microsoft.emmx" to "com.microsoft.emmx:id/url_bar",
        "org.mozilla.firefox" to "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
        "org.mozilla.focus" to "org.mozilla.focus:id/mozac_browser_toolbar_url_view",
        "com.sec.android.app.sbrowser" to "com.sec.android.app.sbrowser:id/location_bar_edit_text",
        "com.opera.browser" to "com.opera.browser:id/url_field",
        "com.duckduckgo.mobile.android" to "com.duckduckgo.mobile.android:id/omnibarTextInput"
    )

    private val settingsPackages = setOf(
        "com.android.settings",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller"
    )

    private val sensitiveSettingsMarkers = listOf(
        "geräteadministrator-apps",
        "device admin apps",
        "bedienungshilfen-verknüpfung",
        "accessibility shortcut",
        "eingeschränkte einstellungen",
        "restricted settings",
        "datum & uhrzeit",
        "datum und uhrzeit",
        "date & time",
        "date and time",
        "uhrzeit automatisch",
        "set time automatically"
    )

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = StopperPrefs(this)
        blocklistManager = BlocklistManager(this, prefs).also { it.loadAssetsAsync() }
        scheduleManager = ScheduleManager(prefs)
        overlayManager = OverlayManager(this)
        prefs.registerChangeListener(prefsListener)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !::overlayManager.isInitialized || overlayManager.isShowing) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        // 1a. Permanente App-Sperre
        if (blocklistManager.isAppBlocked(pkg)) {
            triggerIntervention(
                title = "APP GESPERRT",
                reason = "Blockierte App erkannt: $pkg",
                kickHomeImmediately = true
            )
            return
        }

        // 1b. Zeitbasierte App-Sperre
        val activeAppRule = scheduleManager.findBlockingRuleForApp(pkg)
        if (activeAppRule != null) {
            triggerIntervention(
                title = activeAppRule.name.uppercase(Locale.ROOT),
                reason = "Zeitregel aktiv:\n${activeAppRule.summaryLabel()}",
                kickHomeImmediately = true,
                cooldownSeconds = 3
            )
            return
        }

        val now = System.currentTimeMillis()

        // 2. Anti-Bypass für Einstellungen, Deinstallation & Uhrzeit
        if (pkg in settingsPackages && prefs.isStrictModeEnabled && !prefs.isEmergencyUnlocked()) {
            if (now - lastDeepScanTime >= 300L) {
                lastDeepScanTime = now
                if (isTryingToTamperWithBlocker()) {
                    triggerIntervention(
                        title = "ANTI-BYPASS AKTIV",
                        reason = "Strikter Modus schützt die Einstellungen.\nNutze bei Bedarf die 120-Sekunden-Notfall-Entsperrung in der App.",
                        kickHomeImmediately = true,
                        cooldownSeconds = 3,
                        countAsImpulse = false
                    )
                }
            }
            return
        }

        // 3. Browser-URL & Suchbegriffe (gedrosselt auf 250 ms)
        val urlBarId = browserUrlBarIds[pkg]
        if (urlBarId != null) {
            if (now - lastUrlCheckTime < 250L) return
            lastUrlCheckTime = now
            inspectBrowser(urlBarId)
            return
        }

        // 4. In-App-Browser & Social-Media-Keyword-Scan (gedrosselt auf 700 ms)
        if (pkg in blocklistManager.keywordScanPackages && now - lastDeepScanTime >= 700L) {
            lastDeepScanTime = now
            inspectVisibleScreenForKeywords()
        }
    }

    private fun inspectBrowser(urlBarId: String) {
        val root = rootInActiveWindow ?: return
        val urlNode = root.findAccessibilityNodeInfosByViewId(urlBarId).firstOrNull() ?: return
        val rawText = urlNode.text?.toString()?.trim() ?: return
        if (rawText.isEmpty()) return

        val domain = blocklistManager.extractDomain(rawText)

        if (domain != null && blocklistManager.isDomainBlocked(domain)) {
            triggerIntervention(
                title = "WEBSITE BLOCKIERT",
                reason = "Blockierte Domain: $domain",
                kickHomeImmediately = false
            )
            return
        }

        val activeDomainRule = domain?.let { scheduleManager.findBlockingRuleForDomain(it) }
        if (activeDomainRule != null) {
            triggerIntervention(
                title = activeDomainRule.name.uppercase(Locale.ROOT),
                reason = "$domain ist durch \"${activeDomainRule.name}\" gesperrt.\n(${activeDomainRule.summaryLabel()})",
                kickHomeImmediately = false,
                cooldownSeconds = 3
            )
            return
        }

        val matchedKeyword = blocklistManager.findBlockedKeyword(rawText)
        if (matchedKeyword != null) {
            triggerIntervention(
                title = "SUCHBEGRIFF BLOCKIERT",
                reason = "Trigger-Begriff erkannt: \"$matchedKeyword\"",
                kickHomeImmediately = false
            )
        }
    }

    private fun inspectVisibleScreenForKeywords() {
        val root = rootInActiveWindow ?: return
        val texts = collectVisibleTexts(root, maxNodes = 60, maxDepth = 8)

        for (text in texts) {
            val domain = blocklistManager.extractDomain(text)
            if (domain != null) {
                if (blocklistManager.isDomainBlocked(domain)) {
                    triggerIntervention(
                        title = "IN-APP-LINK BLOCKIERT",
                        reason = "Blockierte Domain erkannt: $domain",
                        kickHomeImmediately = true
                    )
                    return
                }
                val activeRule = scheduleManager.findBlockingRuleForDomain(domain)
                if (activeRule != null) {
                    triggerIntervention(
                        title = activeRule.name.uppercase(Locale.ROOT),
                        reason = "$domain ist durch \"${activeRule.name}\" gesperrt.",
                        kickHomeImmediately = true,
                        cooldownSeconds = 3
                    )
                    return
                }
            }

            val keyword = blocklistManager.findBlockedKeyword(text)
            if (keyword != null) {
                triggerIntervention(
                    title = "INHALT BLOCKIERT",
                    reason = "Trigger-Begriff erkannt: \"$keyword\"",
                    kickHomeImmediately = true
                )
                return
            }
        }
    }

    private fun isTryingToTamperWithBlocker(): Boolean {
        val root = rootInActiveWindow ?: return false
        val texts = collectVisibleTexts(root, maxNodes = 60, maxDepth = 8)

        return texts.any { raw ->
            val lower = raw.lowercase(Locale.ROOT)
            lower.contains(appNameLower) ||
                sensitiveSettingsMarkers.any { marker -> lower.contains(marker) }
        }
    }

    private fun collectVisibleTexts(
        root: AccessibilityNodeInfo,
        maxNodes: Int,
        maxDepth: Int
    ): List<String> {
        val result = ArrayList<String>(32)
        val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        stack.addLast(root to 0)
        var visited = 0

        while (stack.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = stack.removeLast()
            visited++

            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { result.add(it) }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { result.add(it) }

            if (depth < maxDepth) {
                val childCount = node.childCount
                for (i in 0 until childCount) {
                    node.getChild(i)?.let { child ->
                        stack.addLast(child to (depth + 1))
                    }
                }
            }
        }
        return result
    }

    private fun triggerIntervention(
        title: String,
        reason: String,
        kickHomeImmediately: Boolean,
        cooldownSeconds: Int = 5,
        countAsImpulse: Boolean = true
    ) {
        if (countAsImpulse) {
            prefs.recordBlock()
        }

        if (kickHomeImmediately) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

        overlayManager.show(
            titleText = title,
            reasonText = reason,
            blocksToday = prefs.blocksToday,
            cooldownSeconds = cooldownSeconds,
            onExitClicked = {
                performGlobalAction(GLOBAL_ACTION_BACK)
                mainHandler.postDelayed({
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }, 120L)
            }
        )
    }

    override fun onInterrupt() {
        if (::overlayManager.isInitialized) overlayManager.dismiss()
    }

    override fun onDestroy() {
        super.onDestroy()
        if (::prefs.isInitialized) prefs.unregisterChangeListener(prefsListener)
        if (::overlayManager.isInitialized) overlayManager.dismiss()
        if (::blocklistManager.isInitialized) blocklistManager.shutdown()
    }
}
