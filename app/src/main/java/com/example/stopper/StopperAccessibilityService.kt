package com.example.stopper

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import com.example.stopper.data.BlocklistManager
import com.example.stopper.data.ScheduleManager
import com.example.stopper.data.StopperPrefs
import com.example.stopper.data.TriggerCategory
import com.example.stopper.data.TriggerLogManager
import java.util.Locale

class StopperAccessibilityService : AccessibilityService() {

    private lateinit var prefs: StopperPrefs
    private lateinit var blocklistManager: BlocklistManager
    private lateinit var scheduleManager: ScheduleManager
    private lateinit var overlayManager: OverlayManager
    private lateinit var triggerLogManager: TriggerLogManager

    private val mainHandler = Handler(Looper.getMainLooper())
    private var lastUrlCheckTime = 0L
    private var lastDeepScanTime = 0L
    private var lastShortVideoActionTime = 0L

    private val appNameDefaultLower by lazy {
        getString(R.string.app_name).lowercase(Locale.ROOT)
    }
    private val appNameDisguisedLower by lazy {
        getString(R.string.app_name_disguised).lowercase(Locale.ROOT)
    }

    private val prefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            when (key) {
                StopperPrefs.KEY_CUSTOM_DOMAINS,
                StopperPrefs.KEY_WHITELIST_DOMAINS,
                StopperPrefs.KEY_CUSTOM_APPS,
                StopperPrefs.KEY_CUSTOM_KEYWORDS,
                StopperPrefs.KEY_INAPP_SCAN_PACKAGES -> {
                    if (::blocklistManager.isInitialized) blocklistManager.refreshCustomRules()
                }
                StopperPrefs.KEY_ENABLE_PORN_BUILTIN,
                StopperPrefs.KEY_ENABLE_GAMBLING_BUILTIN,
                StopperPrefs.KEY_ENABLE_ASSET_HOSTS,
                StopperPrefs.KEY_HOSTS_RELOAD_TOKEN -> {
                    if (::blocklistManager.isInitialized) {
                        blocklistManager.refreshCustomRules()
                        blocklistManager.reloadAllHostsAsync()
                    }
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

    private val youtubeShortsIds = listOf(
        "com.google.android.youtube:id/reel_watch_fragment_root",
        "com.google.android.youtube:id/reel_player_page_container",
        "com.google.android.youtube:id/reel_recycler",
        "com.google.android.youtube:id/shorts_player_container"
    )

    private val instagramReelsIds = listOf(
        "com.instagram.android:id/clips_viewer_view_pager",
        "com.instagram.android:id/clips_video_container",
        "com.instagram.android:id/clips_swipe_refresh_container"
    )

    private val tikTokPackages = setOf(
        "com.zhiliaoapp.musically",
        "com.ss.android.ugc.trill",
        "com.zhiliaoapp.musically.go"
    )

    private val incognitoViewIds = listOf(
        "com.android.chrome:id/incognito_badge",
        "com.brave.browser:id/incognito_badge",
        "com.android.chrome:id/new_tab_incognito_container"
    )

    private val incognitoTextMarkers = listOf(
        "you've gone incognito",
        "you’ve gone incognito",
        "sie sind jetzt im inkognitomodus",
        "inkognito-tab",
        "incognito tab",
        "privater tab",
        "privates surfen",
        "private browsing"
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
        blocklistManager = BlocklistManager(this, prefs).also { it.reloadAllHostsAsync() }
        scheduleManager = ScheduleManager(prefs)
        overlayManager = OverlayManager(this, prefs)
        triggerLogManager = TriggerLogManager(this)
        prefs.registerChangeListener(prefsListener)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !::overlayManager.isInitialized || overlayManager.isShowing) return

        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return

        // 1a. Permanente App-Sperre
        if (blocklistManager.isAppBlocked(pkg)) {
            triggerIntervention(
                category = TriggerCategory.APP,
                detail = pkg,
                title = "APP GESPERRT",
                reason = "Blockierte App erkannt: $pkg",
                kickHomeImmediately = true
            )
            return
        }

        // 1b. TikTok-Kurzvideo-Schalter
        if (prefs.blockTikTok && pkg in tikTokPackages) {
            triggerIntervention(
                category = TriggerCategory.SHORTS,
                detail = "TikTok",
                title = "KURZVIDEOS GESPERRT",
                reason = "TikTok ist durch den Kurzvideo-Blocker gesperrt.",
                kickHomeImmediately = true
            )
            return
        }

        // 1c. Zeitbasierte App-Sperre
        val activeAppRule = scheduleManager.findBlockingRuleForApp(pkg)
        if (activeAppRule != null) {
            triggerIntervention(
                category = TriggerCategory.SCHEDULE,
                detail = "${activeAppRule.name}: $pkg",
                title = activeAppRule.name.uppercase(Locale.ROOT),
                reason = "Zeitregel aktiv:\n${activeAppRule.summaryLabel()}",
                kickHomeImmediately = true
            )
            return
        }

        // 1d. Unbekannte / nicht überwachte Browser blockieren
        if (prefs.blockUnknownBrowsers && blocklistManager.isUnknownBrowser(pkg, browserUrlBarIds.keys)) {
            triggerIntervention(
                category = TriggerCategory.UNKNOWN_BROWSER,
                detail = pkg,
                title = "UNÜBERWACHTER BROWSER",
                reason = "Nur überwachte Browser sind erlaubt.\nErkannt: $pkg",
                kickHomeImmediately = true
            )
            return
        }

        val now = System.currentTimeMillis()

        // 2. Anti-Bypass in Android-Einstellungen, Deinstallation & Uhrzeit
        if (pkg in settingsPackages && prefs.isStrictModeEnabled && !prefs.isEmergencyUnlocked()) {
            if (now - lastDeepScanTime >= 280L) {
                lastDeepScanTime = now
                if (isTryingToTamperWithBlocker()) {
                    triggerIntervention(
                        category = TriggerCategory.ANTI_BYPASS,
                        detail = "Android-Einstellungen",
                        title = "ANTI-BYPASS AKTIV",
                        reason = "Strikter Modus schützt Einstellungen & Uhrzeit.\nNutze bei Bedarf die Entsperrung in der App.",
                        kickHomeImmediately = true,
                        cooldownOverrideSeconds = 3,
                        countAsImpulse = false
                    )
                }
            }
            return
        }

        // 3. YouTube Shorts & Instagram Reels Blocker
        if (pkg == "com.google.android.youtube" && prefs.blockYoutubeShorts) {
            if (now - lastShortVideoActionTime >= 1000L && hasAnyViewId(youtubeShortsIds)) {
                lastShortVideoActionTime = now
                handleShortVideoTrigger("YouTube Shorts")
                return
            }
        }
        if (pkg == "com.instagram.android" && prefs.blockInstagramReels) {
            if (now - lastShortVideoActionTime >= 1000L && hasAnyViewId(instagramReelsIds)) {
                lastShortVideoActionTime = now
                handleShortVideoTrigger("Instagram Reels")
                return
            }
        }

        // 4. Überwachte Browser: URL, Inkognito, Shorts-URLs & Suchbegriffe
        val urlBarId = browserUrlBarIds[pkg]
        if (urlBarId != null) {
            if (now - lastUrlCheckTime < 220L) return
            lastUrlCheckTime = now
            inspectBrowser(urlBarId)
            return
        }

        // 5. Konfigurierbarer In-App-Scan (Keywords & In-App-Links)
        val scanInterval = prefs.inAppScanIntervalMs
        if (blocklistManager.shouldScanInApp(pkg) && now - lastDeepScanTime >= scanInterval) {
            lastDeepScanTime = now
            inspectVisibleScreenForKeywords()
        }
    }

    private fun handleShortVideoTrigger(sourceName: String) {
        prefs.recordBlock()
        if (prefs.triggerLogEnabled) {
            triggerLogManager.appendEvent(TriggerCategory.SHORTS, sourceName)
        }
        if (prefs.shortVideoSilentBack) {
            performGlobalAction(GLOBAL_ACTION_BACK)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
            overlayManager.show(
                titleText = "KURZVIDEOS GESPERRT",
                reasonText = "$sourceName wurde abgefangen.",
                cooldownOverrideSeconds = 3,
                onExitClicked = { exitAfterOverlay() }
            )
        }
    }

    private fun inspectBrowser(urlBarId: String) {
        val root = rootInActiveWindow ?: return

        // Inkognito-Prüfung
        if (prefs.blockIncognito && isIncognitoBrowserWindow(root)) {
            triggerIntervention(
                category = TriggerCategory.INCOGNITO,
                detail = "Inkognito-Modus",
                title = "INKOGNITO GESPERRT",
                reason = "Privates Surfen / Inkognito-Tabs sind deaktiviert.",
                kickHomeImmediately = false
            )
            return
        }

        val urlNode = root.findAccessibilityNodeInfosByViewId(urlBarId).firstOrNull() ?: return
        val rawText = urlNode.text?.toString()?.trim() ?: return
        if (rawText.isEmpty()) return
        val lowerRaw = rawText.lowercase(Locale.ROOT)

        // Browser-Kurzvideo-URLs
        if (prefs.blockYoutubeShorts && lowerRaw.contains("youtube.com/shorts")) {
            handleShortVideoTrigger("YouTube Shorts (Web)")
            return
        }
        if (prefs.blockInstagramReels && (lowerRaw.contains("instagram.com/reel") || lowerRaw.contains("instagram.com/reels"))) {
            handleShortVideoTrigger("Instagram Reels (Web)")
            return
        }

        val domain = blocklistManager.extractDomain(rawText)

        if (domain != null) {
            if (prefs.blockTikTok && (domain == "tiktok.com" || domain.endsWith(".tiktok.com"))) {
                triggerIntervention(
                    category = TriggerCategory.SHORTS,
                    detail = domain,
                    title = "KURZVIDEOS GESPERRT",
                    reason = "TikTok ($domain) ist gesperrt.",
                    kickHomeImmediately = false
                )
                return
            }

            if (blocklistManager.isDomainBlocked(domain)) {
                triggerIntervention(
                    category = TriggerCategory.WEBSITE,
                    detail = domain,
                    title = "WEBSITE BLOCKIERT",
                    reason = "Blockierte Domain: $domain",
                    kickHomeImmediately = false
                )
                return
            }

            if (!blocklistManager.isWhitelisted(domain)) {
                val activeDomainRule = scheduleManager.findBlockingRuleForDomain(domain)
                if (activeDomainRule != null) {
                    triggerIntervention(
                        category = TriggerCategory.SCHEDULE,
                        detail = "${activeDomainRule.name}: $domain",
                        title = activeDomainRule.name.uppercase(Locale.ROOT),
                        reason = "$domain ist durch \"${activeDomainRule.name}\" gesperrt.\n(${activeDomainRule.summaryLabel()})",
                        kickHomeImmediately = false
                    )
                    return
                }
            }
        }

        val matchedKeyword = blocklistManager.findBlockedKeyword(rawText)
        if (matchedKeyword != null) {
            triggerIntervention(
                category = TriggerCategory.KEYWORD,
                detail = matchedKeyword,
                title = "SUCHBEGRIFF BLOCKIERT",
                reason = "Trigger-Begriff erkannt: \"$matchedKeyword\"",
                kickHomeImmediately = false
            )
        }
    }

    private fun isIncognitoBrowserWindow(root: AccessibilityNodeInfo): Boolean {
        for (id in incognitoViewIds) {
            val found = root.findAccessibilityNodeInfosByViewId(id)
            if (!found.isNullOrEmpty()) return true
        }
        val texts = collectVisibleTexts(root, maxNodes = 30, maxDepth = 5)
        return texts.any { raw ->
            val lower = raw.lowercase(Locale.ROOT)
            incognitoTextMarkers.any { marker -> lower.contains(marker) }
        }
    }

    private fun hasAnyViewId(ids: List<String>): Boolean {
        val root = rootInActiveWindow ?: return false
        return ids.any { id ->
            val nodes = root.findAccessibilityNodeInfosByViewId(id)
            !nodes.isNullOrEmpty()
        }
    }

    private fun inspectVisibleScreenForKeywords() {
        val root = rootInActiveWindow ?: return
        val texts = collectVisibleTexts(root, maxNodes = 55, maxDepth = 8)

        for (text in texts) {
            val domain = blocklistManager.extractDomain(text)
            if (domain != null && !blocklistManager.isWhitelisted(domain)) {
                if (blocklistManager.isDomainBlocked(domain)) {
                    triggerIntervention(
                        category = TriggerCategory.WEBSITE,
                        detail = "In-App: $domain",
                        title = "IN-APP-LINK BLOCKIERT",
                        reason = "Blockierte Domain erkannt: $domain",
                        kickHomeImmediately = true
                    )
                    return
                }
                val activeRule = scheduleManager.findBlockingRuleForDomain(domain)
                if (activeRule != null) {
                    triggerIntervention(
                        category = TriggerCategory.SCHEDULE,
                        detail = "${activeRule.name}: $domain",
                        title = activeRule.name.uppercase(Locale.ROOT),
                        reason = "$domain ist durch \"${activeRule.name}\" gesperrt.",
                        kickHomeImmediately = true
                    )
                    return
                }
            }

            val keyword = blocklistManager.findBlockedKeyword(text)
            if (keyword != null) {
                triggerIntervention(
                    category = TriggerCategory.KEYWORD,
                    detail = keyword,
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
            lower.contains(appNameDefaultLower) ||
                lower.contains(appNameDisguisedLower) ||
                lower.contains(packageName.lowercase(Locale.ROOT)) ||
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
        category: TriggerCategory,
        detail: String,
        title: String,
        reason: String,
        kickHomeImmediately: Boolean,
        cooldownOverrideSeconds: Int? = null,
        countAsImpulse: Boolean = true
    ) {
        if (countAsImpulse) {
            prefs.recordBlock()
        }
        if (prefs.triggerLogEnabled) {
            triggerLogManager.appendEvent(category, detail)
        }

        if (kickHomeImmediately) {
            performGlobalAction(GLOBAL_ACTION_HOME)
        }

        overlayManager.show(
            titleText = title,
            reasonText = reason,
            cooldownOverrideSeconds = cooldownOverrideSeconds,
            onExitClicked = { exitAfterOverlay() }
        )
    }

    private fun exitAfterOverlay() {
        val replacementPkg = prefs.replacementAppPackage
        if (replacementPkg.isNotBlank()) {
            val launchIntent = packageManager.getLaunchIntentForPackage(replacementPkg)
            if (launchIntent != null) {
                launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                runCatching { startActivity(launchIntent) }
                return
            }
        }
        performGlobalAction(GLOBAL_ACTION_BACK)
        mainHandler.postDelayed({
            performGlobalAction(GLOBAL_ACTION_HOME)
        }, 120L)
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
