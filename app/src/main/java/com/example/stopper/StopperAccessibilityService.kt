package com.example.stopper

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.os.SystemClock
import android.provider.Browser
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import com.example.stopper.data.StopperPrefs
import com.example.stopper.data.TriggerCategory
import com.example.stopper.data.TriggerLogManager
import com.example.stopper.engine.BrowserCatalog
import com.example.stopper.engine.RuleRepository
import com.example.stopper.engine.RuleSnapshot
import com.example.stopper.engine.ScreenReader
import com.example.stopper.engine.TamperDetector
import com.example.stopper.engine.Verdict
import com.example.stopper.safety.CrashGuard
import com.example.stopper.safety.RescueActivity
import com.example.stopper.safety.RescueStore
import java.time.LocalDateTime
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Nimmt Events entgegen und führt Reaktionen aus. Der Hauptthread liest dabei nie fremde Fenster:
 * Alle Bildschirm-Prüfungen laufen gebündelt im Thread `scanner`.
 */
class StopperAccessibilityService : AccessibilityService() {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val screen = ScreenReader(this)

    private lateinit var prefs: StopperPrefs
    private lateinit var store: RescueStore
    private lateinit var triggerLog: TriggerLogManager
    private lateinit var tamperDetector: TamperDetector

    private var overlay: OverlayManager? = null
    private var repository: RuleRepository? = null
    private var scannerThread: HandlerThread? = null
    private var scanner: Handler? = null

    @Volatile
    private var rules = RuleSnapshot()

    /** false, solange Killswitch oder Sicherheitspause aktiv sind. */
    @Volatile
    private var active = false

    private val pendingScans: MutableSet<String> = ConcurrentHashMap.newKeySet()
    private val lastScanAt = ConcurrentHashMap<String, Long>()
    private val eventTitles = ConcurrentHashMap<String, String>()

    // Nur im Hauptthread verwendet.
    private val suppressedUntil = HashMap<String, Long>()
    private val shortVideoHits = ArrayDeque<Long>()
    private val errorTimes = ArrayDeque<Long>()

    private val scheduleTick = Runnable {
        scanActiveWindow()
        armScheduleTick()
    }
    private val resumeAfterPause = Runnable { refreshProtection() }

    private val systemReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                // Der Ein-/Aus-Schalter räumt das Overlay immer weg, egal was passiert ist.
                Intent.ACTION_SCREEN_OFF -> if (overlay?.isShowing == true) {
                    overlay?.dismiss()
                    performGlobalAction(GLOBAL_ACTION_HOME)
                }
                else -> {
                    scanActiveWindow()
                    armScheduleTick()
                }
            }
        }
    }

    // --- Lebenszyklus ---

    override fun onServiceConnected() {
        super.onServiceConnected()
        tearDown()
        instance = this

        prefs = StopperPrefs(this)
        store = RescueStore.get(this)
        triggerLog = TriggerLogManager.get(this)
        tamperDetector = TamperDetector(
            ownNames = listOf(getString(R.string.app_name), getString(R.string.app_name_disguised), packageName),
            languageSupported = Locale.getDefault().language in TamperDetector.SUPPORTED_LANGUAGES
        )
        if (store.isKilled()) prefs.disarm() else prefs.publishGuard()

        val thread = HandlerThread("scanner").also { it.start() }
        scannerThread = thread
        scanner = Handler(thread.looper)
        overlay = OverlayManager(this, prefs)
        repository = RuleRepository(applicationContext, prefs) { snapshot ->
            mainHandler.post { applyRules(snapshot) }
        }.also { it.start() }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
        }
        runCatching { registerReceiver(systemReceiver, filter) }
        refreshProtection()
    }

    private fun refreshProtection() {
        mainHandler.removeCallbacks(resumeAfterPause)
        val pauseMs = store.pauseRemainingMs()
        active = !store.isKilled() && pauseMs == 0L
        if (!active) overlay?.dismiss()
        if (pauseMs > 0) mainHandler.postDelayed(resumeAfterPause, pauseMs + 1_000L)
    }

    private fun applyRules(snapshot: RuleSnapshot) {
        rules = snapshot
        runCatching {
            val info = serviceInfo
            // Jede Änderung benachrichtigt alle laufenden Apps, deshalb nur bei Bedarf.
            if (info != null && info.packageNames?.toSet() != snapshot.watchedPackages) {
                info.packageNames = snapshot.watchedPackages.toTypedArray()
                serviceInfo = info
            }
        }
        scanActiveWindow()
        armScheduleTick()
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        tearDown()
        if (instance === this) instance = null
        super.onDestroy()
    }

    private fun tearDown() {
        active = false
        mainHandler.removeCallbacksAndMessages(null)
        runCatching { unregisterReceiver(systemReceiver) }
        overlay?.dismiss()
        overlay = null
        repository?.stop()
        repository = null
        scannerThread?.quitSafely()
        scannerThread = null
        scanner = null
        pendingScans.clear()
    }

    // --- Events ---

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || !active || overlay?.isShowing != false) return
        guarded { handleEvent(event) }
    }

    private fun handleEvent(event: AccessibilityEvent) {
        val pkg = event.packageName?.toString() ?: return
        if (pkg == packageName) return
        val current = rules

        when (event.eventType) {
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED -> {
                current.checkApp(pkg, LocalDateTime.now())?.let {
                    react(pkg, it)
                    return
                }
                if (pkg in TamperDetector.SETTINGS_PACKAGES) {
                    event.text.firstOrNull()?.let { eventTitles[pkg] = it.toString() }
                }
            }
            AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED -> {
                val relevant = pkg in BrowserCatalog.packages || pkg in current.inAppScanPackages
                if (relevant && !event.isPassword) {
                    val action = if (pkg in BrowserCatalog.packages) Verdict.Action.OVERLAY else Verdict.Action.HOME_AND_OVERLAY
                    current.checkKeyword(event.text.joinToString(" "), action)?.let {
                        react(pkg, it, typed = true)
                        return
                    }
                }
            }
        }
        requestScan(pkg)
    }

    /**
     * Bündelt viele Events zu einer Prüfung. Die letzte Änderung geht dabei nie verloren: Trifft ein
     * Event während der Wartezeit ein, läuft die Prüfung danach mit dem dann aktuellen Bildschirm.
     */
    private fun requestScan(pkg: String, minDelayMs: Long = 0L) {
        val handler = scanner ?: return
        if (!pendingScans.add(pkg)) return
        val sinceLast = SystemClock.uptimeMillis() - (lastScanAt[pkg] ?: 0L)
        val delay = (scanIntervalFor(pkg) - sinceLast).coerceAtLeast(minDelayMs)
        handler.postDelayed({
            pendingScans.remove(pkg)
            lastScanAt[pkg] = SystemClock.uptimeMillis()
            if (active && overlay?.isShowing == false) guarded { scan(pkg) }
        }, delay)
    }

    private fun scanIntervalFor(pkg: String): Long = when (pkg) {
        in BrowserCatalog.packages, in TamperDetector.SETTINGS_PACKAGES -> FAST_SCAN_MS
        in rules.inAppScanPackages -> rules.inAppScanIntervalMs
        else -> SLOW_SCAN_MS
    }

    private fun scanActiveWindow() {
        if (!active) return
        scanner?.post {
            guarded { rootInActiveWindow?.packageName?.toString()?.let { if (it in rules.watchedPackages) requestScan(it) } }
        }
    }

    private fun armScheduleTick() {
        mainHandler.removeCallbacks(scheduleTick)
        val now = LocalDateTime.now()
        rules.schedules.mapNotNull { it.millisUntilNextStart(now) }.minOrNull()
            ?.let { mainHandler.postDelayed(scheduleTick, it + 500L) }
    }

    // --- Prüfungen (Scanner-Thread) ---

    private fun scan(pkg: String) {
        val current = rules
        val now = LocalDateTime.now()
        val windows = screen.windowsOf(pkg)
        if (windows.isEmpty()) return

        val verdict = when {
            pkg in TamperDetector.SETTINGS_PACKAGES -> checkTampering(pkg, windows, current)
            else -> current.checkApp(pkg, now)
                ?: checkShortVideoApp(pkg, windows, current)
                ?: checkBrowser(pkg, windows, current, now)
                ?: checkInApp(pkg, windows, current, now)
        }
        if (verdict != null) mainHandler.post { guarded { react(pkg, verdict) } }
    }

    private fun checkTampering(pkg: String, windows: List<ScreenReader.AppWindow>, rules: RuleSnapshot): Verdict? {
        if (!rules.isTamperProtectionActive(System.currentTimeMillis())) return null
        // Beim Installer ist der App-Name auch bei Updates der Titel. Updates müssen möglich bleiben,
        // deshalb zählt dort nur der Text („deinstallieren“).
        val titles = if (pkg in TamperDetector.INSTALLER_PACKAGES) {
            emptyList()
        } else {
            listOfNotNull(eventTitles.remove(pkg)) + windows.mapNotNull { it.title } +
                screen.textsById(windows, SETTINGS_TITLE_IDS)
        }
        if (!tamperDetector.isTampering(titles, screen.visibleTexts(windows, maxNodes = 160))) return null
        return Verdict(
            TriggerCategory.ANTI_BYPASS, "Android-Einstellungen", "Schutz ist verriegelt",
            "Der Strikte Modus schützt den Blocker.\nZum Ändern zuerst in der App entsperren.",
            Verdict.Action.HOME_AND_OVERLAY
        )
    }

    private fun checkShortVideoApp(pkg: String, windows: List<ScreenReader.AppWindow>, rules: RuleSnapshot): Verdict? = when {
        pkg == RuleSnapshot.YOUTUBE && rules.blockYoutubeShorts && screen.hasVisibleId(windows, YOUTUBE_SHORTS_IDS) ->
            rules.shortVideo("YouTube Shorts")
        pkg == RuleSnapshot.INSTAGRAM && rules.blockInstagramReels && screen.hasVisibleId(windows, INSTAGRAM_REELS_IDS) ->
            rules.shortVideo("Instagram Reels")
        else -> null
    }

    private fun checkBrowser(
        pkg: String,
        windows: List<ScreenReader.AppWindow>,
        rules: RuleSnapshot,
        now: LocalDateTime
    ): Verdict? {
        if (pkg !in BrowserCatalog.packages) return null
        val addressTexts = screen.textsById(windows, BrowserCatalog.urlBarIdsFor(pkg))

        if (rules.blockIncognito) {
            val incognito = screen.hasVisibleId(windows, BrowserCatalog.incognitoIdsFor(pkg)) ||
                screen.visibleTexts(windows, maxNodes = 60).any(BrowserCatalog::isIncognitoPhrase)
            if (incognito) {
                return Verdict(
                    TriggerCategory.INCOGNITO, "Inkognito-Modus", "Inkognito gesperrt",
                    "Privates Surfen ist deaktiviert.", Verdict.Action.OVERLAY
                )
            }
        }
        if (addressTexts.isNotEmpty()) {
            return addressTexts.firstNotNullOfOrNull { rules.checkAddressBar(it, now) }
        }
        return screen.toolbarTexts(windows).firstNotNullOfOrNull {
            if (it.isUrlField) rules.checkAddressBar(it.text, now) else rules.checkToolbarLabel(it.text, now)
        }
    }

    private fun checkInApp(
        pkg: String,
        windows: List<ScreenReader.AppWindow>,
        rules: RuleSnapshot,
        now: LocalDateTime
    ): Verdict? {
        if (pkg !in rules.inAppScanPackages) return null
        return screen.visibleTexts(windows, maxNodes = 140).firstNotNullOfOrNull { rules.checkScreenText(it, now) }
    }

    // --- Reaktionen (Hauptthread) ---

    private fun react(pkg: String, verdict: Verdict, typed: Boolean = false) {
        val overlay = overlay ?: return
        if (!active || overlay.isShowing) return

        if (overlay.isRinging) {
            // Beim Klingeln nichts tun, was den Anruf verdecken oder wegdrücken könnte.
            requestScan(pkg, minDelayMs = RINGING_RETRY_MS)
            return
        }

        val now = SystemClock.uptimeMillis()
        val suppressedFor = (suppressedUntil[pkg] ?: 0L) - now
        if (suppressedFor > 0) {
            // Gerade erst verlassen: Übergang abwarten, danach erneut prüfen.
            requestScan(pkg, minDelayMs = suppressedFor)
            return
        }

        if (verdict.category != TriggerCategory.ANTI_BYPASS) prefs.recordBlock()
        if (prefs.triggerLogEnabled) triggerLog.appendEvent(verdict.category, verdict.detail)

        when (verdict.action) {
            Verdict.Action.LEAVE_SHORT_VIDEO -> {
                suppressedUntil[pkg] = now + SHORT_VIDEO_SUPPRESS_MS
                leaveShortVideo(now)
                if (prefs.shortVideoSilentBack) {
                    requestScan(pkg, minDelayMs = SHORT_VIDEO_SUPPRESS_MS)
                    return
                }
            }
            Verdict.Action.HOME_AND_OVERLAY -> performGlobalAction(GLOBAL_ACTION_HOME)
            Verdict.Action.OVERLAY -> Unit
        }

        val leave = { leave(pkg, verdict, typed) }
        if (mayShowOverlay()) {
            overlay.show(
                title = verdict.title,
                reason = verdict.reason,
                cooldownSeconds = if (verdict.category in SHORT_COOLDOWN) 3 else prefs.overlayCooldownSeconds,
                onExit = { guarded(leave) },
                onCall = { requestScan(pkg, minDelayMs = RINGING_RETRY_MS) },
                onEmergency = { guarded { openRescue(pkg) } }
            )
        } else {
            leave()
        }
    }

    /** Während eines Anrufs oder auf dem Sperrbildschirm darf nichts den Bildschirm verdecken. */
    private fun mayShowOverlay(): Boolean {
        val locked = getSystemService(KeyguardManager::class.java)?.isKeyguardLocked == true
        return !locked && overlay?.isInCall() == false
    }

    private fun leaveShortVideo(now: Long) {
        shortVideoHits.addLast(now)
        while (now - shortVideoHits.first() > SHORT_VIDEO_WINDOW_MS) shortVideoHits.removeFirst()
        if (shortVideoHits.size > MAX_SHORT_VIDEO_BACKS) {
            // „Zurück“ hilft offenbar nicht: App verlassen statt endlos weiterzudrücken.
            shortVideoHits.clear()
            performGlobalAction(GLOBAL_ACTION_HOME)
        } else {
            performGlobalAction(GLOBAL_ACTION_BACK)
        }
    }

    private fun leave(pkg: String, verdict: Verdict, typed: Boolean) {
        suppressedUntil[pkg] = SystemClock.uptimeMillis() + LEAVE_SUPPRESS_MS
        if (verdict.action == Verdict.Action.OVERLAY) {
            // Leere Seite nach vorn holen, sonst startet der Browser beim nächsten Öffnen direkt
            // wieder auf der gesperrten Seite und wäre nicht mehr benutzbar.
            if (typed || !openBlankPage(pkg)) performGlobalAction(GLOBAL_ACTION_BACK)
        }
        mainHandler.postDelayed({ guarded { openReplacementOrHome() } }, LEAVE_DELAY_MS)
    }

    /**
     * Öffnet den Killswitch direkt über der gesperrten App. Vorher bewusst keine Home-Aktion: Sie läuft
     * asynchron und könnte den Killswitch sofort wieder verdecken.
     */
    private fun openRescue(pkg: String) {
        suppressedUntil[pkg] = SystemClock.uptimeMillis() + RESCUE_SUPPRESS_MS
        startActivity(Intent(this, RescueActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private fun openBlankPage(browser: String): Boolean = runCatching {
        startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse("about:blank"))
                .setPackage(browser)
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .putExtra(Browser.EXTRA_APPLICATION_ID, packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess

    private fun openReplacementOrHome() {
        val replacement = prefs.replacementAppPackage
        val allowed = replacement.isNotBlank() && rules.checkApp(replacement, LocalDateTime.now()) == null
        val launch = if (allowed) packageManager.getLaunchIntentForPackage(replacement) else null
        val opened = launch != null &&
            runCatching { startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (!opened) performGlobalAction(GLOBAL_ACTION_HOME)
    }

    // --- Fehlerbehandlung ---

    /** Ein Fehler darf den Dienst nie beenden. Häufen sich Fehler, pausiert er sich selbst. */
    private inline fun guarded(block: () -> Unit) {
        try {
            block()
        } catch (error: Exception) {
            Log.w(TAG, "Fehler abgefangen", error)
            mainHandler.post { onError(error) }
        }
    }

    private fun onError(error: Exception) {
        val now = SystemClock.uptimeMillis()
        errorTimes.addLast(now)
        while (now - errorTimes.first() > ERROR_WINDOW_MS) errorTimes.removeFirst()
        if (errorTimes.size < MAX_ERRORS) return
        errorTimes.clear()
        runCatching { CrashGuard.get(this).saveReport(error) }
        store.pause(ERROR_PAUSE_MS)
        refreshProtection()
    }

    companion object {
        private const val TAG = "StopperService"

        private const val FAST_SCAN_MS = 200L
        private const val SLOW_SCAN_MS = 500L
        private const val LEAVE_DELAY_MS = 350L
        private const val LEAVE_SUPPRESS_MS = 1_500L
        private const val RINGING_RETRY_MS = 3_000L
        private const val RESCUE_SUPPRESS_MS = 5_000L
        private const val SHORT_VIDEO_SUPPRESS_MS = 1_000L
        private const val SHORT_VIDEO_WINDOW_MS = 8_000L
        private const val MAX_SHORT_VIDEO_BACKS = 3
        private const val MAX_ERRORS = 20
        private const val ERROR_WINDOW_MS = 60_000L
        private const val ERROR_PAUSE_MS = 10 * 60_000L

        private val SHORT_COOLDOWN = setOf(TriggerCategory.ANTI_BYPASS, TriggerCategory.SHORTS)

        private val YOUTUBE_SHORTS_IDS = listOf(
            "com.google.android.youtube:id/reel_watch_fragment_root",
            "com.google.android.youtube:id/reel_player_page_container",
            "com.google.android.youtube:id/reel_recycler",
            "com.google.android.youtube:id/shorts_player_container"
        )
        private val INSTAGRAM_REELS_IDS = listOf(
            "com.instagram.android:id/clips_viewer_view_pager",
            "com.instagram.android:id/clips_video_container",
            "com.instagram.android:id/clips_swipe_refresh_container"
        )
        private val SETTINGS_TITLE_IDS = listOf(
            "com.android.settings:id/collapsing_toolbar",
            "com.android.settings:id/entity_header_title"
        )

        @Volatile
        private var instance: StopperAccessibilityService? = null

        /**
         * Eine vorhandene Instanz allein beweist nicht, dass der Schutz greift: Nach Abstürzen kann
         * Android die Verbindung verlieren. Dann meldet es keinen Dienst mehr oder liefert keine
         * Fenster. Nur bei eingeschaltetem, entsperrtem Display aussagekräftig.
         */
        fun isRunning(context: Context): Boolean {
            val service = instance ?: return false
            return runCatching {
                service.windows.isNotEmpty() && context.getSystemService(AccessibilityManager::class.java)
                    .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
                    .any { it.resolveInfo?.serviceInfo?.name == StopperAccessibilityService::class.java.name }
            }.getOrDefault(false)
        }

        /** Vom Killswitch: sofort stoppen und die Bedienungshilfe-Berechtigung zurückgeben. */
        fun shutDown() {
            instance?.run {
                tearDown()
                disableSelf()
            }
            instance = null
        }

        /** Nach dem Ende einer Sicherheitspause oder dem Zurücksetzen des Killswitch aufrufen. */
        fun refresh() {
            instance?.refreshProtection()
        }
    }
}
