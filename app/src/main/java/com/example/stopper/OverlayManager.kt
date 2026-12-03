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
import android.os.CountDownTimer
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.animation.AccelerateDecelerateInterpolator
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.stopper.data.StopperPrefs
import com.example.stopper.data.VibrationStrength
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.min

class OverlayManager(
    private val context: Context,
    private val prefs: StopperPrefs
) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var overlayView: View? = null
    private var countdownTimer: CountDownTimer? = null
    private var breathingView: BreathingCircleView? = null
    private var loadedBitmap: Bitmap? = null

    val isShowing: Boolean
        get() = overlayView != null

    fun show(
        titleText: String,
        reasonText: String,
        cooldownOverrideSeconds: Int? = null,
        onExitClicked: () -> Unit
    ) {
        mainHandler.post {
            if (overlayView != null) return@post

            triggerHaptic(prefs.vibrationStrength)
            if (prefs.overlayWarningSound) {
                triggerWarningTone()
            }

            val cooldown = (cooldownOverrideSeconds ?: prefs.overlayCooldownSeconds).coerceIn(0, 60)
            val streakDays = TimeUnit.MILLISECONDS.toDays(
                (System.currentTimeMillis() - prefs.streakStartEpochMs).coerceAtLeast(0L)
            )
            val quote = prefs.pickRandomQuote()
            val replacementPkg = prefs.replacementAppPackage
            val replacementLabel = if (replacementPkg.isNotBlank()) resolveAppName(replacementPkg) else null

            val rootFrame = FrameLayout(context).apply {
                setBackgroundColor(Color.parseColor("#0B0F17"))
                isClickable = true
                isFocusable = true
            }

            // Optionales eigenes Hintergrundbild aus Galerie
            val bgFile = prefs.overlayImageFile
            if (bgFile.exists()) {
                loadSampledBitmap(bgFile)?.let { bmp ->
                    loadedBitmap = bmp
                    val imgView = ImageView(context).apply {
                        setImageBitmap(bmp)
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                    rootFrame.addView(imgView)

                    val scrim = View(context).apply {
                        setBackgroundColor(Color.parseColor("#C80B0F17"))
                        layoutParams = FrameLayout.LayoutParams(
                            FrameLayout.LayoutParams.MATCH_PARENT,
                            FrameLayout.LayoutParams.MATCH_PARENT
                        )
                    }
                    rootFrame.addView(scrim)
                }
            }

            val content = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(28), dp(48), dp(28), dp(48))
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            }

            val badgeView = TextView(context).apply {
                text = "CLEAN-STREAK: $streakDays TAGE  ·  HEUTE ABGEWEHRT: ${prefs.blocksToday}"
                textSize = 12f
                setTextColor(Color.parseColor("#94A3B8"))
                gravity = Gravity.CENTER
                setPadding(dp(16), dp(8), dp(16), dp(8))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor("#26FFFFFF"))
                    cornerRadius = dp(20).toFloat()
                }
            }

            val titleView = TextView(context).apply {
                text = titleText
                textSize = 30f
                setTypeface(null, Typeface.BOLD)
                setTextColor(Color.parseColor("#F87171"))
                gravity = Gravity.CENTER
                setPadding(0, dp(24), 0, dp(10))
            }

            val reasonView = TextView(context).apply {
                text = reasonText
                textSize = 15f
                setTextColor(Color.parseColor("#CBD5E1"))
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, dp(20))
            }

            val circle = BreathingCircleView(context).apply {
                layoutParams = LinearLayout.LayoutParams(dp(170), dp(170)).apply {
                    setMargins(0, dp(8), 0, dp(16))
                }
            }
            breathingView = circle

            val quoteView = TextView(context).apply {
                text = "„$quote“"
                textSize = 17f
                setTypeface(null, Typeface.ITALIC)
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(dp(12), dp(8), dp(12), dp(28))
            }

            val readyButtonText = if (replacementLabel != null) {
                "Weiter zu $replacementLabel"
            } else {
                "Zurück in Sicherheit"
            }

            val exitButton = Button(context).apply {
                isEnabled = cooldown <= 0
                isAllCaps = false
                textSize = 16f
                setTextColor(Color.WHITE)
                setPadding(dp(28), dp(14), dp(28), dp(14))
                background = GradientDrawable().apply {
                    setColor(Color.parseColor(if (cooldown <= 0) "#EF4444" else "#334155"))
                    cornerRadius = dp(14).toFloat()
                }
                text = if (cooldown > 0) "Durchatmen ($cooldown s)..." else readyButtonText
                setOnClickListener {
                    dismiss()
                    onExitClicked()
                }
            }

            content.addView(badgeView)
            content.addView(titleView)
            content.addView(reasonView)
            content.addView(circle)
            content.addView(quoteView)
            content.addView(exitButton)

            rootFrame.addView(content)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )

            runCatching {
                windowManager.addView(rootFrame, params)
                overlayView = rootFrame
                circle.startBreathing()
            }.onFailure {
                recycleBitmap()
                return@post
            }

            if (cooldown > 0) {
                countdownTimer = object : CountDownTimer(cooldown * 1000L, 1000L) {
                    override fun onTick(millisUntilFinished: Long) {
                        val sec = (millisUntilFinished / 1000L) + 1
                        exitButton.text = "Durchatmen ($sec s)..."
                    }

                    override fun onFinish() {
                        exitButton.isEnabled = true
                        exitButton.text = readyButtonText
                        exitButton.background = GradientDrawable().apply {
                            setColor(Color.parseColor("#EF4444"))
                            cornerRadius = dp(14).toFloat()
                        }
                    }
                }.start()
            }
        }
    }

    fun dismiss() {
        mainHandler.post {
            countdownTimer?.cancel()
            countdownTimer = null

            breathingView?.stopBreathing()
            breathingView = null

            overlayView?.let { view ->
                runCatching { windowManager.removeView(view) }
                overlayView = null
            }
            recycleBitmap()
        }
    }

    private fun recycleBitmap() {
        loadedBitmap?.let { bmp ->
            if (!bmp.isRecycled) bmp.recycle()
        }
        loadedBitmap = null
    }

    private fun loadSampledBitmap(file: File): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            val maxDim = 1280
            var sample = 1
            while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeFile(file.absolutePath, decodeOpts)
        }.getOrNull()
    }

    private fun resolveAppName(pkg: String): String? {
        return runCatching {
            val info = context.packageManager.getApplicationInfo(pkg, 0)
            context.packageManager.getApplicationLabel(info).toString()
        }.getOrNull()
    }

    @Suppress("DEPRECATION")
    private fun triggerHaptic(strength: VibrationStrength) {
        if (strength == VibrationStrength.OFF) return
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                manager.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(strength.durationMs, strength.amplitude))
        }
    }

    private fun triggerWarningTone() {
        runCatching {
            val toneGen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 75)
            toneGen.startTone(ToneGenerator.TONE_PROP_BEEP2, 260)
            mainHandler.postDelayed({ runCatching { toneGen.release() } }, 450L)
        }
    }

    private fun dp(value: Int): Int {
        return (value * context.resources.displayMetrics.density).toInt()
    }

    private class BreathingCircleView(context: Context) : View(context) {
        private var progress = 0f
        private var animator: ValueAnimator? = null
        private var inhaling = true

        private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#38EF4444")
            style = Paint.Style.FILL
        }
        private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#EF4444")
            style = Paint.Style.STROKE
            strokeWidth = 6f
        }
        private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textAlign = Paint.Align.CENTER
            textSize = 14f * context.resources.displayMetrics.scaledDensity
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }

        fun startBreathing() {
            stopBreathing()
            animator = ValueAnimator.ofFloat(0f, 1f).apply {
                duration = 3200L
                repeatMode = ValueAnimator.REVERSE
                repeatCount = ValueAnimator.INFINITE
                interpolator = AccelerateDecelerateInterpolator()
                addUpdateListener { anim ->
                    val next = anim.animatedValue as Float
                    inhaling = next >= progress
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
            super.onDraw(canvas)
            val cx = width / 2f
            val cy = height / 2f
            val maxR = min(width, height) * 0.46f
            val minR = maxR * 0.56f
            val currentR = minR + (maxR - minR) * progress

            canvas.drawCircle(cx, cy, currentR, outerPaint)
            canvas.drawCircle(cx, cy, currentR, ringPaint)

            val label = if (inhaling) "Einatmen" else "Ausatmen"
            val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, cx, textY, textPaint)
        }
    }
}
