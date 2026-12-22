package com.example.stopper

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.stopper.data.StopperPrefs
import com.example.stopper.data.VibrationStrength
import com.example.stopper.safety.CrashGuard
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread
import kotlin.math.min

/**
 * Vollbild-Unterbrechung. Das Overlay kann niemanden aussperren:
 *  - Der Ausgang steht fest am unteren Rand, nur der Text darüber scrollt.
 *  - Bei Anrufen verschwindet es sofort, beim Ausschalten des Displays ebenfalls (siehe Dienst).
 *  - Spätestens eine Minute nach dem Countdown schließt es sich von selbst.
 *  - Der Notfall-Stopp ist direkt erreichbar.
 *
 * Alle Methoden laufen im Hauptthread.
 */
class OverlayManager(
    private val context: Context,
    private val prefs: StopperPrefs
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    @Volatile
    private var root: View? = null
    private var circle: BreathingCircleView? = null
    private var exitButton: Button? = null
    private var exitLabel = ""
    private var exitAllowedAt = 0L
    private var exitAction: (() -> Unit)? = null
    private var callAction: (() -> Unit)? = null

    @Volatile
    private var lastTickAt = 0L

    val isShowing: Boolean get() = root != null

    private val ticker = object : Runnable {
        override fun run() {
            lastTickAt = SystemClock.uptimeMillis()
            val now = SystemClock.elapsedRealtime()
            if (isInCall()) {
                // Nur Platz machen: Jeder App-Wechsel könnte sich über den Anrufbildschirm legen.
                val action = callAction
                dismiss()
                action?.invoke()
                return
            }
            if (now > exitAllowedAt + AUTO_CLOSE_MS) {
                exit()
                return
            }
            updateExitButton(now)
            handler.postDelayed(this, TICK_MS)
        }
    }

    fun show(
        title: String,
        reason: String,
        cooldownSeconds: Int,
        onExit: () -> Unit,
        onCall: () -> Unit,
        onEmergency: () -> Unit
    ) {
        if (isShowing) return
        val cooldown = cooldownSeconds.coerceIn(0, 60)
        val view = buildView(title, reason, onEmergency)
        try {
            windowManager.addView(view, layoutParams())
        } catch (_: RuntimeException) {
            // Ohne Fenster wenigstens die gesperrte Seite verlassen.
            onExit()
            return
        }

        root = view
        exitAction = onExit
        callAction = onCall
        exitAllowedAt = SystemClock.elapsedRealtime() + cooldown * 1000L
        circle?.startBreathing()
        ticker.run()
        if (root === view) startWatchdog(view)
        vibrate(prefs.vibrationStrength)
        if (prefs.overlayWarningSound) playWarningTone()
    }

    /**
     * Das Overlay liegt über allem, auch über Androids Dialog „App reagiert nicht“. Hängt der
     * Hauptthread, während es sichtbar ist, beendet der Wächter deshalb den Prozess. Android entfernt
     * damit das Overlay sofort und startet den Dienst neu.
     */
    private fun startWatchdog(view: View) {
        thread(name = "overlay-watchdog", isDaemon = true) {
            while (root === view) {
                Thread.sleep(WATCHDOG_INTERVAL_MS)
                if (root === view && SystemClock.uptimeMillis() - lastTickAt > WATCHDOG_TIMEOUT_MS) {
                    runCatching { CrashGuard.get(context).record(IllegalStateException("Overlay reagierte nicht")) }
                    Process.killProcess(Process.myPid())
                }
            }
        }
    }

    fun dismiss() {
        handler.removeCallbacks(ticker)
        circle?.stopBreathing()
        root?.let { view -> runCatching { windowManager.removeView(view) } }
        root = null
        circle = null
        exitButton = null
        exitAction = null
        callAction = null
    }

    val isRinging: Boolean get() = audioManager?.mode == AudioManager.MODE_RINGTONE

    fun isInCall(): Boolean = when (audioManager?.mode) {
        AudioManager.MODE_RINGTONE, AudioManager.MODE_IN_CALL, AudioManager.MODE_IN_COMMUNICATION -> true
        else -> false
    }

    private fun exit() {
        val action = exitAction
        dismiss()
        action?.invoke()
    }

    private fun updateExitButton(now: Long) {
        val button = exitButton ?: return
        val remaining = (exitAllowedAt - now + 999L) / 1000L
        val ready = remaining <= 0
        val label = if (ready) exitLabel else "Durchatmen … $remaining s"
        if (button.text.toString() != label) button.text = label
        if (button.isEnabled != ready) {
            button.isEnabled = ready
            button.background = rounded(if (ready) ACCENT else BUTTON_IDLE, 28)
        }
    }

    private fun layoutParams() = WindowManager.LayoutParams(
        MATCH_PARENT,
        MATCH_PARENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
        PixelFormat.OPAQUE
    ).apply {
        title = "Stopper-Overlay"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
    }

    private fun buildView(title: String, reason: String, onEmergency: () -> Unit): View {
        val frame = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
                if (event.action == KeyEvent.ACTION_UP && SystemClock.elapsedRealtime() >= exitAllowedAt) exit()
                return true
            }
        }
        frame.setBackgroundColor(BACKGROUND)
        frame.isClickable = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) frame.accessibilityPaneTitle = title

        val image = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        frame.addView(image, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        val scrim = View(context).apply { setBackgroundColor(SCRIM); visibility = View.GONE }
        frame.addView(scrim, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        loadBackground { bitmap ->
            if (root === frame) {
                image.setImageBitmap(bitmap)
                scrim.visibility = View.VISIBLE
            }
        }

        val column = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
        val scroll = ScrollView(context).apply {
            isFillViewport = true
            isVerticalScrollBarEnabled = false
            addView(buildMessage(title, reason), FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        column.addView(scroll, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        column.addView(buildActions(onEmergency), LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        frame.addView(column, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        frame.setOnApplyWindowInsetsListener { _, insets ->
            applyInsets(column, insets)
            insets
        }
        return frame
    }

    private fun buildMessage(title: String, reason: String): View {
        val streakDays = TimeUnit.MILLISECONDS.toDays(
            (System.currentTimeMillis() - prefs.streakStartEpochMs).coerceAtLeast(0L)
        )
        val streakLabel = if (streakDays == 1L) "1 Tag" else "$streakDays Tage"
        val breathing = BreathingCircleView(context)
        circle = breathing

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(28), dp(24), dp(28), dp(16))

            addView(text("Streak: $streakLabel  ·  Heute abgewehrt: ${prefs.blocksToday}", 13f, TEXT_SECONDARY).apply {
                background = rounded(PILL, 20)
                setPadding(dp(16), dp(8), dp(16), dp(8))
            }, LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT))
            addView(text(title, 28f, Color.WHITE, Typeface.BOLD), marginTop(24))
            addView(text(reason, 15f, TEXT_SECONDARY), marginTop(8))
            addView(breathing, LinearLayout.LayoutParams(dp(180), dp(180)).apply { topMargin = dp(24) })
            addView(text("„${prefs.pickRandomQuote()}“", 18f, Color.WHITE, Typeface.ITALIC), marginTop(24))
        }
    }

    private fun buildActions(onEmergency: () -> Unit): View {
        val replacement = prefs.replacementAppPackage.takeIf { it.isNotBlank() }?.let(::resolveAppName)
        exitLabel = if (replacement != null) "Weiter zu $replacement" else "Zurück in Sicherheit"

        val button = Button(context).apply {
            isAllCaps = false
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 17f)
            setTextColor(Color.WHITE)
            minHeight = dp(56)
            stateListAnimator = null
            isEnabled = false
            background = rounded(BUTTON_IDLE, 28)
            setOnClickListener { exit() }
        }
        exitButton = button

        val emergency = text("Notfall-Stopp", 13f, TEXT_SECONDARY).apply {
            minHeight = dp(48)
            isClickable = true
            isFocusable = true
            setOnClickListener {
                dismiss()
                onEmergency()
            }
        }
        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(28), dp(8), dp(28), dp(8))
            addView(button, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
            addView(emergency, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
    }

    private fun applyInsets(view: View, insets: WindowInsets) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val bars = insets.getInsets(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
            view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
        } else {
            @Suppress("DEPRECATION")
            view.setPadding(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, insets.systemWindowInsetBottom
            )
        }
    }

    private fun loadBackground(onLoaded: (Bitmap) -> Unit) {
        val file = prefs.overlayImageFile
        if (!file.exists()) return
        thread(name = "overlay-image") {
            decodeSampled(file)?.let { bitmap -> handler.post { onLoaded(bitmap) } }
        }
    }

    private fun decodeSampled(file: File): Bitmap? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > MAX_IMAGE_PX) sample *= 2
        BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })
    }.getOrNull()

    private fun resolveAppName(pkg: String): String? = runCatching {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(pkg, 0)).toString()
    }.getOrNull()

    private fun vibrate(strength: VibrationStrength) {
        if (strength == VibrationStrength.OFF) return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(VibratorManager::class.java).defaultVibrator
            } else {
                context.getSystemService(Vibrator::class.java)
            }
            vibrator.vibrate(VibrationEffect.createOneShot(strength.durationMs, strength.amplitude))
        }
    }

    private fun playWarningTone() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 260)
            handler.postDelayed({ tone.release() }, 450L)
        }
    }

    private fun text(value: String, sizeSp: Float, color: Int, style: Int = Typeface.NORMAL) =
        TextView(context).apply {
            text = value
            setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
            setTextColor(color)
            setTypeface(null, style)
            gravity = Gravity.CENTER
        }

    private fun marginTop(top: Int) =
        LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(top) }

    private fun rounded(color: Int, radius: Int) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = dp(radius).toFloat()
    }

    private fun dp(value: Int): Int = (value * context.resources.displayMetrics.density).toInt()

    private companion object {
        const val TICK_MS = 250L
        const val AUTO_CLOSE_MS = 60_000L
        const val WATCHDOG_INTERVAL_MS = 2_000L
        const val WATCHDOG_TIMEOUT_MS = 12_000L
        const val MAX_IMAGE_PX = 1920

        val BACKGROUND = Color.parseColor("#0B0F17")
        val SCRIM = Color.parseColor("#C80B0F17")
        val ACCENT = Color.parseColor("#047857")
        val BUTTON_IDLE = Color.parseColor("#1E293B")
        val PILL = Color.parseColor("#26FFFFFF")
        val TEXT_SECONDARY = Color.parseColor("#CBD5E1")
    }

    private class BreathingCircleView(context: Context) : View(context) {
        private var progress = 0f
        private var inhaling = true
        private var animator: ValueAnimator? = null

        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.parseColor("#3334D399") }
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#34D399")
            style = Paint.Style.STROKE
            strokeWidth = 2f * resources.displayMetrics.density
        }
        private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, 16f, resources.displayMetrics)
            typeface = Typeface.DEFAULT_BOLD
        }

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        fun startBreathing() {
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 4_000L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener {
                    val next = it.animatedValue as Float
                    if (next != progress) inhaling = next > progress
                    progress = next
                    invalidate()
                }
                start()
            }
        }

        fun stopBreathing() {
            animator?.cancel()
            animator = null
        }

        override fun onDraw(canvas: Canvas) {
            val cx = width / 2f
            val cy = height / 2f
            val maxRadius = min(width, height) * 0.48f
            val radius = maxRadius * (0.6f + 0.4f * progress)
            canvas.drawCircle(cx, cy, radius, fill)
            canvas.drawCircle(cx, cy, radius, ring)
            canvas.drawText(
                if (inhaling) "Einatmen" else "Ausatmen",
                cx, cy - (label.descent() + label.ascent()) / 2f, label
            )
        }
    }
}
