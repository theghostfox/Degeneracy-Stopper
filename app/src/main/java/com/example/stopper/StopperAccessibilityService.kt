package com.example.stopper

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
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

    // Bekannte Browser -> Liste möglicher Adressleisten-View-IDs (zusätzlich greift immer der BFS-Fallback)
    private val browserUrlBarIds: Map<String, List<String>> = mapOf(
        // GrapheneOS Vanadium & Chromium-Forks
        "app.vanadium.browser" to listOf("app.vanadium.browser:id/url_bar"),
        "org.cromite.cromite" to listOf("org.cromite.cromite:id/url_bar"),
        "org.bromite.bromite" to listOf("org.bromite.bromite:id/url_bar"),
        "com.android.chrome" to listOf("com.android.chrome:id/url_bar"),
        "com.chrome.beta" to listOf("com.chrome.beta:id/url_bar"),
        "com.chrome.dev" to listOf("com.chrome.dev:id/url_bar"),
        "com.chrome.canary" to listOf("com.chrome.canary:id/url_bar"),
        "com.brave.browser" to listOf("com.brave.browser:id/url_bar"),
        "com.brave.browser_beta" to listOf("com.brave.browser_beta:id/url_bar"),
        "com.kiwibrowser.browser" to listOf("com.kiwibrowser.browser:id/url_bar"),
        "com.vivaldi.browser" to listOf("com.vivaldi.browser:id/url_bar"),
        "com.microsoft.emmx" to listOf("com.microsoft.emmx:id/url_bar"),
        // Firefox & Gecko-Forks (alte View-IDs + Edit-View + Compose-Fallback)
        "org.mozilla.firefox" to listOf(
            "org.mozilla.firefox:id/mozac_browser_toolbar_url_view",
            "org.mozilla.firefox:id/mozac_browser_toolbar_edit_url_view",
            "org.mozilla.firefox:id/url_bar"
        ),
        "org.mozilla.firefox_beta" to listOf(
            "org.mozilla.firefox_beta:id/mozac_browser_toolbar_url_view",
            "org.mozilla.firefox_beta:id/mozac_browser_toolbar_edit_url_view"
        ),
        "org.mozilla.fenix" to listOf(
            "org.mozilla.fenix:id/mozac_browser_toolbar_url_view",
            "org.mozilla.fenix:id/mozac_browser_toolbar_edit_url_view"
        ),
        "org.mozilla.fennec_fdroid" to listOf(
            "org.mozilla.fennec_fdroid:id/mozac_browser_toolbar_url_view",
            "org.mozilla.fennec_fdroid:id/mozac_browser_toolbar_edit_url_view"
        ),
        "org.mozilla.focus" to listOf(
            "org.mozilla.focus:id/mozac_browser_toolbar_url_view",
            "org.mozilla.focus:id/mozac_browser_toolbar_edit_url_view",
            "org.mozilla.focus:id/display_url"
        ),
        "org.ironfoxoss.ironfox" to listOf(
            "org.ironfoxoss.ironfox:id/mozac_browser_toolbar_url_view",
            "org.ironfoxoss.ironfox:id/mozac_browser_toolbar_edit_url_view"
        ),
        "us.spotco.fennec_dos" to listOf(
            "us.spotco.fennec_dos:id/mozac_browser_toolbar_url_view",
            "us.spotco.fennec_dos:id/mozac_browser_toolbar_edit_url_view"
        ),
        "io.github.forkmaintainers.iceraven" to listOf(
            "io.github.forkmaintainers.iceraven:id/mozac_browser_toolbar_url_view",
            "io.github.forkmaintainers.iceraven:id/mozac_browser_toolbar_edit_url_view"
        ),
        "net.waterfox.android.release" to listOf(
            "net.waterfox.android.release:id/mozac_browser_toolbar_url_view",
            "net.waterfox.android.release:id/mozac_browser_toolbar_edit_url_view"
        ),
        // Weitere gängige Browser
        "com.sec.android.app.sbrowser" to listOf("com.sec.android.app.sbrowser:id/location_bar_edit_text"),
        "com.opera.browser" to listOf("com.opera.browser:id/url_field"),
        "com.opera.mini.native" to listOf("com.opera.mini.native:id/url_field"),
        "com.duckduckgo.mobile.android" to listOf("com.duckduckgo.mobile.android:id/omnibarTextInput")
    )

    private val urlBarIdHints = listOf(
        "url_bar",
        "url_view",
        "edit_url",
        "url_field",
        "omnibar",
        "location_bar",
        "address_bar",
        "display_url",
        "search_box",
        "toolbar_url"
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
        "app.vanadium.browser:id/incognito_badge",
        "com.android.chrome:id/incognito_badge",
        "com.brave.browser:id/incognito_badge",
        "com.android.chrome:id/new_tab_incognito_container",
        "app.vanadium.browser:id/new_tab_incognito_container"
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
            if (now - lastDeepScanTime >= 250L) {
                lastDeepScanTime = now
                if (isTryingToTamperWithBlocker(pkg)) {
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
            if (now - lastShortVideoActionTime >= 1000L && hasAnyViewId(pkg, youtubeShortsIds)) {
                lastShortVideoActionTime = now
                handleShortVideoTrigger("YouTube Shorts")
                return
            }
        }
        if (pkg == "com.instagram.android" && prefs.blockInstagramReels) {
            if (now - lastShortVideoActionTime >= 1000L && hasAnyViewId(pkg, instagramReelsIds)) {
                lastShortVideoActionTime = now
                handleShortVideoTrigger("Instagram Reels")
                return
            }
        }

        // 4. Überwachte Browser: URL, Inkognito, Shorts-URLs, Tippen & View-ID-Fallback
        val urlBarIds = browserUrlBarIds[pkg]
        if (urlBarIds != null) {
            val isTypingEvent = event.eventType == AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED
            if (isTypingEvent || now - lastUrlCheckTime >= 200L) {
                lastUrlCheckTime = now
                if (inspectBrowser(pkg, urlBarIds, event)) {
                    return
                }
            }
            // Kein vorzeitiges return: Falls der Browser zusätzlich im In-App-Scan ist, darf Schritt 5 mitlaufen.
        }

        // 5. Konfigurierbarer In-App-Scan (Keywords & In-App-Links)
        val scanInterval = prefs.inAppScanIntervalMs
        if (blocklistManager.shouldScanInApp(pkg) && now - lastDeepScanTime >= scanInterval) {
            lastDeepScanTime = now
            inspectVisibleScreenForKeywords(pkg, event)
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

    /**
     * Liefert alle relevanten Root-Knoten der Ziel-App (inkl. Multi-Window / offener Tastatur auf GrapheneOS).
     */
    private fun getCandidateRoots(targetPkg: String): List<AccessibilityNodeInfo> {
        val roots = ArrayList<AccessibilityNodeInfo>(2)
        val active = rootInActiveWindow
        if (active != null && active.packageName?.toString() == targetPkg) {
            roots.add(active)
        }
        runCatching {
            windows?.forEach { win ->
                if (win.type == AccessibilityWindowInfo.TYPE_APPLICATION) {
                    val root = win.root
                    if (root != null && root.packageName?.toString() == targetPkg) {
                        if (roots.none { it == root }) {
                            roots.add(root)
                        }
                    }
                }
            }
        }
        if (roots.isEmpty() && active != null) {
            roots.add(active)
        }
        return roots
    }

    /**
     * Gibt true zurück, wenn ein Block ausgelöst wurde.
     */
    private fun inspectBrowser(
        pkg: String,
        knownUrlBarIds: List<String>,
        event: AccessibilityEvent
    ): Boolean {
        val roots = getCandidateRoots(pkg)
        if (roots.isEmpty()) return false

        // 0) Inkognito-Prüfung
        if (prefs.blockIncognito && roots.any { isIncognitoBrowserWindow(it) }) {
            triggerIntervention(
                category = TriggerCategory.INCOGNITO,
                detail = "Inkognito-Modus",
                title = "INKOGNITO GESPERRT",
                reason = "Privates Surfen / Inkognito-Tabs sind deaktiviert.",
                kickHomeImmediately = false
            )
            return true
        }

        // 1) Direkt-Prüfung der Event-Quelle (fängt Tippen in Firefox/Vanadium ohne Latenz ab)
        val directCandidates = LinkedHashSet<String>()
        event.source?.let { src ->
            src.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { directCandidates.add(it) }
            src.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { directCandidates.add(it) }
        }
        event.text?.forEach { cs ->
            cs?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { directCandidates.add(it) }
        }
        for (candidate in directCandidates) {
            if (evaluateBrowserText(candidate, checkKeywords = true)) return true
        }

        // 2) Bekannte Adressleisten-View-IDs prüfen (schneller Pfad für Vanadium, Chrome, Firefox Classic)
        var foundKnownUrlNode = false
        for (root in roots) {
            for (urlBarId in knownUrlBarIds) {
                val nodes = root.findAccessibilityNodeInfosByViewId(urlBarId)
                if (!nodes.isNullOrEmpty()) {
                    for (node in nodes) {
                        val txt = node.text?.toString()?.trim()
                        val desc = node.contentDescription?.toString()?.trim()
                        if (!txt.isNullOrEmpty()) {
                            foundKnownUrlNode = true
                            if (evaluateBrowserText(txt, checkKeywords = true)) return true
                        }
                        if (!desc.isNullOrEmpty()) {
                            if (evaluateBrowserText(desc, checkKeywords = false)) return true
                        }
                    }
                }
            }
        }

        // 3) View-ID-unabhängiger BFS-Fallback (löst moderne Firefox-Compose-Toolbar & Browser-Updates)
        if (!foundKnownUrlNode) {
            for (root in roots) {
                val toolbarCandidates = collectBrowserToolbarCandidates(root, maxNodes = 160, maxDepth = 16)
                for ((text, isEditableOrUrlBar) in toolbarCandidates) {
                    if (evaluateBrowserText(text, checkKeywords = isEditableOrUrlBar)) return true
                }
            }
        }

        return false
    }

    /**
     * Prüft einen Text aus der Browser-UI auf Shorts/Reels-URLs, geblockte Domains, Zeitpläne und Keywords.
     */
    private fun evaluateBrowserText(rawText: String, checkKeywords: Boolean): Boolean {
        if (rawText.length < 3 || rawText.length > 500) return false
        val lowerRaw = rawText.lowercase(Locale.ROOT)

        if (prefs.blockYoutubeShorts && lowerRaw.contains("youtube.com/shorts")) {
            handleShortVideoTrigger("YouTube Shorts (Web)")
            return true
        }
        if (prefs.blockInstagramReels && (lowerRaw.contains("instagram.com/reel") || lowerRaw.contains("instagram.com/reels"))) {
            handleShortVideoTrigger("Instagram Reels (Web)")
            return true
        }

        val domains = blocklistManager.extractDomainsFromText(rawText)
        for (domain in domains) {
            if (prefs.blockTikTok && (domain == "tiktok.com" || domain.endsWith(".tiktok.com"))) {
                triggerIntervention(
                    category = TriggerCategory.SHORTS,
                    detail = domain,
                    title = "KURZVIDEOS GESPERRT",
                    reason = "TikTok ($domain) ist gesperrt.",
                    kickHomeImmediately = false
                )
                return true
            }

            if (blocklistManager.isDomainBlocked(domain)) {
                triggerIntervention(
                    category = TriggerCategory.WEBSITE,
                    detail = domain,
                    title = "WEBSITE BLOCKIERT",
                    reason = "Blockierte Domain: $domain",
                    kickHomeImmediately = false
                )
                return true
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
                    return true
                }
            }
        }

        if (checkKeywords) {
            val matchedKeyword = blocklistManager.findBlockedKeyword(rawText)
            if (matchedKeyword != null) {
                triggerIntervention(
                    category = TriggerCategory.KEYWORD,
                    detail = matchedKeyword,
                    title = "SUCHBEGRIFF BLOCKIERT",
                    reason = "Trigger-Begriff erkannt: \"$matchedKeyword\"",
                    kickHomeImmediately = false
                )
                return true
            }
        }

        return false
    }

    /**
     * Durchsucht den Browser-View-Baum per Breitensuche (BFS), um Adressleisten auch ohne bekannte View-ID
     * (z. B. Firefox Compose-Toolbar) zuverlässig auszulesen.
     */
    private fun collectBrowserToolbarCandidates(
        root: AccessibilityNodeInfo,
        maxNodes: Int,
        maxDepth: Int
    ): List<Pair<String, Boolean>> {
        val result = ArrayList<Pair<String, Boolean>>(32)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(root to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = queue.removeFirst()
            visited++

            val resId = node.viewIdResourceName?.lowercase(Locale.ROOT) ?: ""
            val cls = node.className?.toString() ?: ""
            val isEditableOrUrl = node.isEditable ||
                cls.endsWith("EditText") ||
                urlBarIdHints.any { hint -> resId.contains(hint) }

            val text = node.text?.toString()?.trim()
            if (!text.isNullOrEmpty() && (isEditableOrUrl || text.contains(".") || text.contains("/"))) {
                result.add(text to isEditableOrUrl)
            }

            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrEmpty() && (isEditableOrUrl || desc.contains(".") || desc.contains("/"))) {
                result.add(desc to isEditableOrUrl)
            }

            if (depth < maxDepth) {
                val childCount = node.childCount
                for (i in 0 until childCount) {
                    node.getChild(i)?.let { child ->
                        queue.addLast(child to (depth + 1))
                    }
                }
            }
        }
        return result
    }

    private fun isIncognitoBrowserWindow(root: AccessibilityNodeInfo): Boolean {
        for (id in incognitoViewIds) {
            val found = root.findAccessibilityNodeInfosByViewId(id)
            if (!found.isNullOrEmpty()) return true
        }
        val texts = collectVisibleTextsBfs(root, maxNodes = 40, maxDepth = 6)
        return texts.any { raw ->
            val lower = raw.lowercase(Locale.ROOT)
            incognitoTextMarkers.any { marker -> lower.contains(marker) }
        }
    }

    private fun hasAnyViewId(pkg: String, ids: List<String>): Boolean {
        val roots = getCandidateRoots(pkg)
        return roots.any { root ->
            ids.any { id ->
                val nodes = root.findAccessibilityNodeInfosByViewId(id)
                !nodes.isNullOrEmpty()
            }
        }
    }

    private fun inspectVisibleScreenForKeywords(pkg: String, event: AccessibilityEvent) {
        val texts = LinkedHashSet<String>(64)

        event.source?.let { src ->
            src.text?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
            src.contentDescription?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
        }
        event.text?.forEach { cs ->
            cs?.toString()?.trim()?.takeIf { it.isNotEmpty() }?.let { texts.add(it) }
        }

        for (root in getCandidateRoots(pkg)) {
            texts.addAll(collectVisibleTextsBfs(root, maxNodes = 140, maxDepth = 14))
        }

        for (text in texts) {
            val domains = blocklistManager.extractDomainsFromText(text)
            for (domain in domains) {
                if (!blocklistManager.isWhitelisted(domain)) {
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

    private fun isTryingToTamperWithBlocker(pkg: String): Boolean {
        val texts = getCandidateRoots(pkg).flatMap { root ->
            collectVisibleTextsBfs(root, maxNodes = 80, maxDepth = 10)
        }

        return texts.any { raw ->
            val lower = raw.lowercase(Locale.ROOT)
            lower.contains(appNameDefaultLower) ||
                lower.contains(appNameDisguisedLower) ||
                lower.contains(packageName.lowercase(Locale.ROOT)) ||
                sensitiveSettingsMarkers.any { marker -> lower.contains(marker) }
        }
    }

    private fun collectVisibleTextsBfs(
        root: AccessibilityNodeInfo,
        maxNodes: Int,
        maxDepth: Int
    ): List<String> {
        val result = ArrayList<String>(48)
        val queue = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
        queue.addLast(root to 0)
        var visited = 0

        while (queue.isNotEmpty() && visited < maxNodes) {
            val (node, depth) = queue.removeFirst()
            visited++

            node.text?.toString()?.takeIf { it.isNotBlank() }?.let { result.add(it) }
            node.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let { result.add(it) }

            if (depth < maxDepth) {
                val childCount = node.childCount
                for (i in 0 until childCount) {
                    node.getChild(i)?.let { child ->
                        queue.addLast(child to (depth + 1))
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
