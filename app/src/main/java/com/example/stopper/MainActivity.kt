package com.example.stopper

import android.app.TimePickerDialog
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.CountDownTimer
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import java.time.DayOfWeek
import java.time.LocalDate
import java.util.Locale
import java.util.UUID
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: StopperPrefs
    private lateinit var statusText: TextView
    private lateinit var statsText: TextView
    private lateinit var strictModeButton: Button
    private lateinit var defaultButtonColors: ColorStateList
    private lateinit var emergencyButton: Button
    private lateinit var schedulesContainer: LinearLayout
    private lateinit var rulesListContainer: LinearLayout

    private val bgExecutor = Executors.newSingleThreadExecutor()
    private var unlockCountdown: CountDownTimer? = null

    private val protectedSystemPackages = setOf(
        "com.android.systemui",
        "com.android.settings"
    )

    private val exportBackupLauncher =
        registerForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
            if (uri != null) exportBackupToUri(uri)
        }

    private val importBackupLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) importBackupFromUri(uri)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = StopperPrefs(this)

        val rootScroll = ScrollView(this).apply {
            fitsSystemWindows = true
        }
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 72, 48, 96)
        }

        val header = TextView(this).apply {
            text = getString(R.string.app_name)
            textSize = 26f
            setTypeface(null, Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 0, 0, 20)
        }

        statusText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, 16)
        }

        statsText = TextView(this).apply {
            textSize = 15f
            setPadding(0, 0, 0, 32)
        }

        val accessibilityBtn = Button(this).apply {
            text = "1. Bedienungshilfe aktivieren"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        }

        val deviceAdminBtn = Button(this).apply {
            text = "2. Deinstallationsschutz (Device Admin)"
            setOnClickListener { requestDeviceAdmin() }
        }

        strictModeButton = Button(this).apply {
            defaultButtonColors = textColors
            setOnClickListener { toggleStrictMode() }
        }

        emergencyButton = Button(this).apply {
            text = "Notfall-Entsperrung (120 s warten)"
            setOnClickListener { startEmergencyCountdown() }
        }

        // --- Zeitpläne ---
        val schedulesHeaderRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, 12)
        }

        val schedulesTitle = TextView(this).apply {
            text = "Zeitpläne (Wochentage)"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }

        val addScheduleBtn = Button(this).apply {
            text = "+ Zeitplan"
            setOnClickListener { showScheduleEditorDialog(existing = null) }
        }

        schedulesHeaderRow.addView(schedulesTitle)
        schedulesHeaderRow.addView(addScheduleBtn)

        schedulesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, 12)
        }

        // --- Eigene Blockliste ---
        val editorTitle = TextView(this).apply {
            text = "Eigene Blockliste"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 16)
        }

        val addButtonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 0, 0, 20) }
        }

        val addDomainBtn = Button(this).apply {
            text = "+ Domain"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showAddDomainDialog() }
        }

        val addKeywordBtn = Button(this).apply {
            text = "+ Keyword"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showAddKeywordDialog() }
        }

        val addAppBtn = Button(this).apply {
            text = "+ App"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener { showAddAppPickerDialog() }
        }

        addButtonsRow.addView(addDomainBtn)
        addButtonsRow.addView(addKeywordBtn)
        addButtonsRow.addView(addAppBtn)

        rulesListContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }

        // --- Backup (JSON) ---
        val backupTitle = TextView(this).apply {
            text = "Backup (JSON)"
            textSize = 20f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 0, 0, 12)
        }

        val backupRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val exportBtn = Button(this).apply {
            text = "Exportieren"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                val suggestedName = "stopper_backup_${LocalDate.now()}.json"
                exportBackupLauncher.launch(suggestedName)
            }
        }

        val importBtn = Button(this).apply {
            text = "Importieren"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                importBackupLauncher.launch(
                    arrayOf("application/json", "text/plain", "application/octet-stream")
                )
            }
        }

        backupRow.addView(exportBtn)
        backupRow.addView(importBtn)

        container.addView(header)
        container.addView(statusText)
        container.addView(statsText)
        container.addView(accessibilityBtn)
        container.addView(deviceAdminBtn)
        container.addView(strictModeButton)
        container.addView(emergencyButton)
        container.addView(createDivider())
        container.addView(schedulesHeaderRow)
        container.addView(schedulesContainer)
        container.addView(createDivider())
        container.addView(editorTitle)
        container.addView(addButtonsRow)
        container.addView(rulesListContainer)
        container.addView(createDivider())
        container.addView(backupTitle)
        container.addView(backupRow)

        rootScroll.addView(container)
        setContentView(rootScroll)
    }

    override fun onResume() {
        super.onResume()
        refreshUi()
    }

    override fun onPause() {
        super.onPause()
        unlockCountdown?.cancel()
        unlockCountdown = null
        emergencyButton.isEnabled = true
        emergencyButton.text = "Notfall-Entsperrung (120 s warten)"
    }

    override fun onDestroy() {
        super.onDestroy()
        bgExecutor.shutdownNow()
    }

    private fun createDivider(): View = View(this).apply {
        setBackgroundColor(Color.parseColor("#33888888"))
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            2
        ).apply { setMargins(0, 40, 0, 32) }
    }

    private fun refreshUi() {
        val serviceActive = isAccessibilityServiceEnabled()
        val adminActive = isDeviceAdminActive()
        val unlockedSec = prefs.remainingUnlockSeconds()

        statusText.text = buildString {
            append("Schutz-Service: ${if (serviceActive) "AKTIV" else "INAKTIV"}\n")
            append("Deinstallationsschutz: ${if (adminActive) "AKTIV" else "INAKTIV"}\n")
            append("Strikter Modus: ${if (prefs.isStrictModeEnabled) "EIN" else "AUS"}")
            if (unlockedSec > 0) {
                append("\nNotfall-Fenster offen: ${unlockedSec}s")
            }
        }

        statsText.text = "Abgewehrte Impulse heute: ${prefs.blocksToday}  |  Gesamt: ${prefs.totalBlocks}"

        strictModeButton.text = if (prefs.isStrictModeEnabled) {
            "Strikten Modus deaktivieren"
        } else {
            "3. Strikten Modus aktivieren (Anti-Bypass)"
        }
        if (prefs.isStrictModeEnabled) {
            strictModeButton.setTextColor(Color.parseColor("#FF5252"))
        } else {
            strictModeButton.setTextColor(defaultButtonColors)
        }

        renderSchedules()
        renderCustomRules()
    }

    // --- Zeitpläne rendern & bearbeiten ---

    private fun renderSchedules() {
        schedulesContainer.removeAllViews()
        val rules = prefs.getSchedules()
        val canRelax = prefs.canDeleteRules()

        if (rules.isEmpty()) {
            val empty = TextView(this).apply {
                text = "Noch keine Zeitpläne angelegt."
                textSize = 13f
                setTextColor(Color.GRAY)
            }
            schedulesContainer.addView(empty)
            return
        }

        for (rule in rules) {
            val locked = rule.enabled && !canRelax
            val isLiveNow = rule.isActiveAt()

            val card = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setBackgroundColor(Color.parseColor(if (rule.enabled) "#1A4CAF50" else "#14888888"))
                setPadding(24, 20, 24, 20)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { setMargins(0, 0, 0, 16) }
            }

            val titleLine = TextView(this).apply {
                val statusTag = when {
                    isLiveNow -> " · AKTIV"
                    rule.enabled -> " · GEPLANT"
                    else -> " · AUS"
                }
                text = "${rule.name}$statusTag"
                textSize = 16f
                setTypeface(null, Typeface.BOLD)
            }

            val detailsLine = TextView(this).apply {
                text = rule.summaryLabel()
                textSize = 13f
                setPadding(0, 4, 0, 12)
            }

            val actionsRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
            }

            val toggleBtn = Button(this).apply {
                text = when {
                    locked -> "EIN 🔒"
                    rule.enabled -> "Ausschalten"
                    else -> "Aktivieren"
                }
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener {
                    if (prefs.toggleScheduleEnabled(rule.id)) {
                        refreshUi()
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Aktive Zeitpläne sind im Strikten Modus gesperrt.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

            val editBtn = Button(this).apply {
                text = if (locked) "🔒" else "Edit"
                setOnClickListener {
                    if (locked) {
                        Toast.makeText(
                            this@MainActivity,
                            "Bearbeiten aktiver Regeln erfordert die Notfall-Entsperrung.",
                            Toast.LENGTH_LONG
                        ).show()
                    } else {
                        showScheduleEditorDialog(existing = rule)
                    }
                }
            }

            val deleteBtn = Button(this).apply {
                text = if (locked) "🔒" else "✕"
                setOnClickListener {
                    if (prefs.deleteSchedule(rule.id)) {
                        refreshUi()
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Löschen aktiver Regeln erfordert die Notfall-Entsperrung.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

            actionsRow.addView(toggleBtn)
            actionsRow.addView(editBtn)
            actionsRow.addView(deleteBtn)

            card.addView(titleLine)
            card.addView(detailsLine)
            card.addView(actionsRow)
            schedulesContainer.addView(card)
        }
    }

    private fun showScheduleEditorDialog(existing: ScheduleRule?) {
        val selectedDays = (existing?.days ?: setOf(
            DayOfWeek.MONDAY, DayOfWeek.TUESDAY, DayOfWeek.WEDNESDAY,
            DayOfWeek.THURSDAY, DayOfWeek.FRIDAY
        )).toMutableSet()

        var startMin = existing?.startMinutes ?: (9 * 60)
        var endMin = existing?.endMinutes ?: (17 * 60)
        var selectedPreset = existing?.preset ?: SchedulePreset.SOCIAL_MEDIA

        val dialogLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(48, 24, 48, 12)
        }

        val nameInput = EditText(this).apply {
            hint = "Name (z. B. Fokus-Zeit, Nacht-Modus)"
            setText(existing?.name ?: "")
            setSingleLine()
        }

        val daysBtn = Button(this).apply {
            text = "Tage: ${ScheduleRule.formatDays(selectedDays)}"
            setOnClickListener {
                val allDays = DayOfWeek.entries.toTypedArray()
                val labels = allDays.map { ScheduleRule.shortDayName(it) }.toTypedArray()
                val checked = BooleanArray(allDays.size) { allDays[it] in selectedDays }

                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Wochentage wählen")
                    .setMultiChoiceItems(labels, checked) { _, which, isChecked ->
                        if (isChecked) selectedDays.add(allDays[which]) else selectedDays.remove(allDays[which])
                    }
                    .setPositiveButton("OK") { _, _ ->
                        text = if (selectedDays.isEmpty()) {
                            "Tage: Bitte wählen!"
                        } else {
                            "Tage: ${ScheduleRule.formatDays(selectedDays)}"
                        }
                    }
                    .show()
            }
        }

        val presetBtn = Button(this).apply {
            text = "Kategorie: ${selectedPreset.displayName}"
            setOnClickListener {
                val presets = SchedulePreset.entries.toTypedArray()
                val names = presets.map { it.displayName }.toTypedArray()
                AlertDialog.Builder(this@MainActivity)
                    .setTitle("Was soll gesperrt werden?")
                    .setSingleChoiceItems(names, presets.indexOf(selectedPreset)) { dlg, which ->
                        selectedPreset = presets[which]
                        text = "Kategorie: ${selectedPreset.displayName}"
                        dlg.dismiss()
                    }
                    .show()
            }
        }

        val timeRow = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }

        val startBtn = Button(this).apply {
            text = "Start: ${ScheduleRule.formatMinutes(startMin)}"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                TimePickerDialog(
                    this@MainActivity,
                    { _, h, m ->
                        startMin = h * 60 + m
                        text = "Start: ${ScheduleRule.formatMinutes(startMin)}"
                    },
                    startMin / 60,
                    startMin % 60,
                    true
                ).show()
            }
        }

        val endBtn = Button(this).apply {
            text = "Ende: ${ScheduleRule.formatMinutes(endMin)}"
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            setOnClickListener {
                TimePickerDialog(
                    this@MainActivity,
                    { _, h, m ->
                        endMin = h * 60 + m
                        text = "Ende: ${ScheduleRule.formatMinutes(endMin)}"
                    },
                    endMin / 60,
                    endMin % 60,
                    true
                ).show()
            }
        }

        timeRow.addView(startBtn)
        timeRow.addView(endBtn)

        dialogLayout.addView(nameInput)
        dialogLayout.addView(daysBtn)
        dialogLayout.addView(timeRow)
        dialogLayout.addView(presetBtn)

        AlertDialog.Builder(this)
            .setTitle(if (existing == null) "Neuer Zeitplan" else "Zeitplan bearbeiten")
            .setView(dialogLayout)
            .setPositiveButton("Speichern") { _, _ ->
                val ruleName = nameInput.text.toString().trim()
                if (ruleName.isEmpty() || selectedDays.isEmpty()) {
                    Toast.makeText(this, "Bitte Name und mindestens einen Wochentag wählen.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val updated = ScheduleRule(
                    id = existing?.id ?: UUID.randomUUID().toString(),
                    name = ruleName,
                    enabled = existing?.enabled ?: true,
                    days = selectedDays.toSet(),
                    startMinutes = startMin,
                    endMinutes = endMin,
                    preset = selectedPreset
                )
                prefs.addOrUpdateSchedule(updated)
                refreshUi()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    // --- Eigene Blockliste rendern & bearbeiten ---

    private fun renderCustomRules() {
        rulesListContainer.removeAllViews()
        val canDelete = prefs.canDeleteRules()

        renderCategorySection(
            title = "Eigene Domains",
            items = prefs.getCustomDomains().sorted(),
            canDelete = canDelete,
            labelFormatter = { it },
            onDelete = { domain -> if (prefs.removeCustomDomain(domain)) refreshUi() }
        )

        renderCategorySection(
            title = "Eigene Keywords",
            items = prefs.getCustomKeywords().sorted(),
            canDelete = canDelete,
            labelFormatter = { "\"$it\"" },
            onDelete = { keyword -> if (prefs.removeCustomKeyword(keyword)) refreshUi() }
        )

        renderCategorySection(
            title = "Gesperrte Apps",
            items = prefs.getCustomApps().sorted(),
            canDelete = canDelete,
            labelFormatter = { pkg -> "${resolveAppName(pkg)} ($pkg)" },
            onDelete = { pkg -> if (prefs.removeCustomApp(pkg)) refreshUi() }
        )
    }

    private fun renderCategorySection(
        title: String,
        items: List<String>,
        canDelete: Boolean,
        labelFormatter: (String) -> String,
        onDelete: (String) -> Unit
    ) {
        val sectionHeader = TextView(this).apply {
            text = "$title (${items.size})"
            textSize = 15f
            setTypeface(null, Typeface.BOLD)
            setPadding(0, 20, 0, 8)
        }
        rulesListContainer.addView(sectionHeader)

        if (items.isEmpty()) {
            val emptyView = TextView(this).apply {
                text = "Noch keine eigenen Einträge."
                textSize = 13f
                setTextColor(Color.GRAY)
                setPadding(8, 0, 0, 8)
            }
            rulesListContainer.addView(emptyView)
            return
        }

        for (item in items) {
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(8, 6, 8, 6)
            }

            val label = TextView(this).apply {
                text = labelFormatter(item)
                textSize = 14f
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }

            val deleteBtn = Button(this).apply {
                text = if (canDelete) "✕" else "🔒"
                alpha = if (canDelete) 1.0f else 0.55f
                minimumWidth = 0
                minWidth = 110
                setOnClickListener {
                    if (prefs.canDeleteRules()) {
                        onDelete(item)
                    } else {
                        Toast.makeText(
                            this@MainActivity,
                            "Löschen im Strikten Modus gesperrt. Starte zuerst die Notfall-Entsperrung.",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }

            row.addView(label)
            row.addView(deleteBtn)
            rulesListContainer.addView(row)
        }
    }

    private fun showAddDomainDialog() {
        val input = EditText(this).apply {
            hint = "z. B. stake.com oder https://beispiel.de"
            inputType = InputType.TYPE_TEXT_VARIATION_URI
            setSingleLine()
        }

        AlertDialog.Builder(this)
            .setTitle("Domain blockieren")
            .setView(wrapDialogInput(input))
            .setPositiveButton("Hinzufügen") { _, _ ->
                val normalized = BlocklistManager.normalizeDomain(input.text.toString())
                if (normalized == null) {
                    Toast.makeText(this, "Ungültige Domain (z. B. beispiel.de).", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val added = prefs.addCustomDomain(normalized)
                Toast.makeText(
                    this,
                    if (added) "Domain hinzugefügt: $normalized" else "Bereits auf der Liste.",
                    Toast.LENGTH_SHORT
                ).show()
                refreshUi()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showAddKeywordDialog() {
        val input = EditText(this).apply {
            hint = "Mindestens 3 Zeichen (z. B. sportwetten)"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine()
        }

        AlertDialog.Builder(this)
            .setTitle("Keyword blockieren")
            .setView(wrapDialogInput(input))
            .setPositiveButton("Hinzufügen") { _, _ ->
                val cleaned = input.text.toString().trim().lowercase(Locale.ROOT)
                if (cleaned.length < 3) {
                    Toast.makeText(this, "Bitte mindestens 3 Zeichen eingeben.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val added = prefs.addCustomKeyword(cleaned)
                Toast.makeText(
                    this,
                    if (added) "Keyword hinzugefügt: $cleaned" else "Bereits auf der Liste.",
                    Toast.LENGTH_SHORT
                ).show()
                refreshUi()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun showAddAppPickerDialog() {
        Toast.makeText(this, "Lade installierte Apps...", Toast.LENGTH_SHORT).show()

        bgExecutor.execute {
            val apps = loadLaunchableApps()
            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread

                if (apps.isEmpty()) {
                    showManualPackageDialog()
                    return@runOnUiThread
                }

                val labels = apps.map { "${it.first}\n${it.second}" }.toTypedArray()

                AlertDialog.Builder(this)
                    .setTitle("App zum Blockieren wählen")
                    .setItems(labels) { _, which ->
                        val (appName, pkg) = apps[which]
                        val added = prefs.addCustomApp(pkg)
                        Toast.makeText(
                            this,
                            if (added) "App blockiert: $appName" else "App ist bereits blockiert.",
                            Toast.LENGTH_SHORT
                        ).show()
                        refreshUi()
                    }
                    .setNeutralButton("Paketname manuell") { _, _ -> showManualPackageDialog() }
                    .setNegativeButton("Abbrechen", null)
                    .show()
            }
        }
    }

    private fun showManualPackageDialog() {
        val input = EditText(this).apply {
            hint = "z. B. com.tipico.sports"
            inputType = InputType.TYPE_CLASS_TEXT
            setSingleLine()
        }

        AlertDialog.Builder(this)
            .setTitle("App-Paketname blockieren")
            .setView(wrapDialogInput(input))
            .setPositiveButton("Hinzufügen") { _, _ ->
                val pkg = input.text.toString().trim()
                if (!pkg.contains(".") || pkg.contains(" ")) {
                    Toast.makeText(this, "Ungültiger Paketname.", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                if (pkg == packageName || pkg in protectedSystemPackages) {
                    Toast.makeText(this, "Diese System-/Blocker-App kann nicht gesperrt werden.", Toast.LENGTH_LONG).show()
                    return@setPositiveButton
                }
                val added = prefs.addCustomApp(pkg)
                Toast.makeText(
                    this,
                    if (added) "App blockiert: $pkg" else "Bereits auf der Liste.",
                    Toast.LENGTH_SHORT
                ).show()
                refreshUi()
            }
            .setNegativeButton("Abbrechen", null)
            .show()
    }

    private fun loadLaunchableApps(): List<Pair<String, String>> {
        val intent = Intent(Intent.ACTION_MAIN, null).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val pm = packageManager
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }

        val alreadyBlocked = prefs.getCustomApps()

        return resolved
            .mapNotNull { info ->
                val pkg = info.activityInfo?.packageName ?: return@mapNotNull null
                if (pkg == packageName || pkg in protectedSystemPackages || pkg in alreadyBlocked) {
                    return@mapNotNull null
                }
                val label = info.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
                label to pkg
            }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase(Locale.ROOT) }
    }

    private fun resolveAppName(pkg: String): String {
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(pkg, 0)
            }
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrDefault("App")
    }

    private fun wrapDialogInput(input: EditText): LinearLayout = LinearLayout(this).apply {
        setPadding(56, 24, 56, 8)
        addView(
            input,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
    }

    // --- Backup Export & Import (SAF) ---

    private fun exportBackupToUri(uri: Uri) {
        bgExecutor.execute {
            val result = runCatching {
                val json = BackupManager.createJson(prefs)
                contentResolver.openOutputStream(uri, "wt")?.use { out ->
                    out.write(json.toByteArray(Charsets.UTF_8))
                } ?: error("Ziel-Datei konnte nicht geöffnet werden.")
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess {
                    Toast.makeText(this, "Backup erfolgreich exportiert.", Toast.LENGTH_SHORT).show()
                }.onFailure { err ->
                    Toast.makeText(this, "Export fehlgeschlagen: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun importBackupFromUri(uri: Uri) {
        bgExecutor.execute {
            val result = runCatching {
                val rawJson = contentResolver.openInputStream(uri)
                    ?.bufferedReader(Charsets.UTF_8)
                    ?.use { it.readText() }
                    ?: error("Datei konnte nicht gelesen werden.")

                BackupManager.parseJson(
                    rawJson = rawJson,
                    ownPackageName = packageName,
                    protectedPackages = protectedSystemPackages
                )
            }

            runOnUiThread {
                if (isFinishing || isDestroyed) return@runOnUiThread
                result.onSuccess { payload ->
                    showImportConfirmationDialog(payload)
                }.onFailure { err ->
                    Toast.makeText(this, "Ungültige Backup-Datei: ${err.message}", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private fun showImportConfirmationDialog(payload: BackupPayload) {
        val summary = buildString {
            append("Gefundene Einträge:\n")
            append("• Domains: ${payload.domains.size}\n")
            append("• Apps: ${payload.apps.size}\n")
            append("• Keywords: ${payload.keywords.size}\n")
            append("• Zeitpläne: ${payload.schedules.size}")
        }

        val dialog = AlertDialog.Builder(this)
            .setTitle("Backup importieren")
            .setMessage(
                if (prefs.canDeleteRules()) {
                    "$summary\n\nSollen die Einträge hinzugefügt oder bestehende Regeln komplett überschrieben werden?"
                } else {
                    "$summary\n\nStrikter Modus aktiv: Neue Einträge werden nur hinzugefügt (aktive Regeln bleiben geschützt)."
                }
            )
            .setPositiveButton("Zusammenführen") { _, _ ->
                prefs.applyBackup(payload, replaceExisting = false)
                refreshUi()
                Toast.makeText(this, "Regeln zusammengeführt.", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Abbrechen", null)

        if (prefs.canDeleteRules()) {
            dialog.setNeutralButton("Überschreiben") { _, _ ->
                prefs.applyBackup(payload, replaceExisting = true)
                refreshUi()
                Toast.makeText(this, "Regeln vollständig wiederhergestellt.", Toast.LENGTH_SHORT).show()
            }
        }

        dialog.show()
    }

    // --- System-Steuerung & Notfall-Entsperrung ---

    private fun toggleStrictMode() {
        if (!prefs.isStrictModeEnabled) {
            prefs.isStrictModeEnabled = true
            Toast.makeText(this, "Strikter Modus aktiviert.", Toast.LENGTH_SHORT).show()
            refreshUi()
            return
        }

        if (prefs.isEmergencyUnlocked()) {
            prefs.isStrictModeEnabled = false
            Toast.makeText(this, "Strikter Modus deaktiviert.", Toast.LENGTH_SHORT).show()
            refreshUi()
        } else {
            Toast.makeText(
                this,
                "Starte zuerst die 120-Sekunden-Notfall-Entsperrung.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun startEmergencyCountdown() {
        if (!prefs.isStrictModeEnabled) {
            Toast.makeText(this, "Strikter Modus ist aktuell aus.", Toast.LENGTH_SHORT).show()
            return
        }
        if (unlockCountdown != null) return

        emergencyButton.isEnabled = false
        unlockCountdown = object : CountDownTimer(120_000L, 1_000L) {
            override fun onTick(millisUntilFinished: Long) {
                val sec = millisUntilFinished / 1000L
                emergencyButton.text = "App offen lassen... ($sec s)"
            }

            override fun onFinish() {
                unlockCountdown = null
                prefs.grantEmergencyUnlock(durationMs = 5 * 60 * 1000L)
                emergencyButton.isEnabled = true
                emergencyButton.text = "Notfall-Entsperrung (120 s warten)"
                Toast.makeText(this@MainActivity, "5 Minuten Wartungsfenster offen.", Toast.LENGTH_LONG).show()
                refreshUi()
            }
        }.start()
    }

    private fun requestDeviceAdmin() {
        val adminComponent = ComponentName(this, StopperDeviceAdminReceiver::class.java)
        val intent = Intent(DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(DevicePolicyManager.EXTRA_DEVICE_ADMIN, adminComponent)
            putExtra(
                DevicePolicyManager.EXTRA_ADD_EXPLANATION,
                getString(R.string.device_admin_description)
            )
        }
        startActivity(intent)
    }

    private fun isDeviceAdminActive(): Boolean {
        val dpm = getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        val adminComponent = ComponentName(this, StopperDeviceAdminReceiver::class.java)
        return dpm.isAdminActive(adminComponent)
    }

    private fun isAccessibilityServiceEnabled(): Boolean {
        val expected = ComponentName(this, StopperAccessibilityService::class.java).flattenToString()
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(":").any { it.equals(expected, ignoreCase = true) }
    }
}
