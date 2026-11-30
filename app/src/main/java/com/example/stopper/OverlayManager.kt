package com.example.stopper

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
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
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class OverlayManager(private val context: Context) {

    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var overlayView: View? = null
    private var countdownTimer: CountDownTimer? = null

    val isShowing: Boolean
        get() = overlayView != null

    fun show(
        titleText: String,
        reasonText: String,
        blocksToday: Int,
        cooldownSeconds: Int = 5,
        onExitClicked: () -> Unit
    ) {
        mainHandler.post {
            if (overlayView != null) return@post

            triggerHapticFeedback()

            val layout = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setBackgroundColor(Color.parseColor("#F5101216"))
                setPadding(72, 72, 72, 72)
                isClickable = true
                isFocusable = true
            }

            val titleView = TextView(context).apply {
                text = titleText
                textSize = 32f
                setTextColor(Color.parseColor("#FF5252"))
                gravity = Gravity.CENTER
            }

            val reasonView = TextView(context).apply {
                text = "$reasonText\n\nKurze Pause. Folge nicht dem automatischen Impuls."
                textSize = 18f
                setTextColor(Color.WHITE)
                gravity = Gravity.CENTER
                setPadding(0, 36, 0, 24)
            }

            val statsView = TextView(context).apply {
                text = "Heute abgewehrte Impulse: $blocksToday"
                textSize = 14f
                setTextColor(Color.parseColor("#9E9E9E"))
                gravity = Gravity.CENTER
                setPadding(0, 0, 0, 64)
            }

            val exitButton = Button(context).apply {
                isEnabled = cooldownSeconds <= 0
                text = if (cooldownSeconds > 0) {
                    "Durchatmen ($cooldownSeconds s)..."
                } else {
                    "Zurück in Sicherheit"
                }
                setOnClickListener {
                    dismiss()
                    onExitClicked()
                }
            }

            layout.addView(titleView)
            layout.addView(reasonView)
            layout.addView(statsView)
            layout.addView(exitButton)

            val params = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            )

            runCatching {
                windowManager.addView(layout, params)
                overlayView = layout
            }.onFailure {
                return@post
            }

            if (cooldownSeconds > 0) {
                countdownTimer = object : CountDownTimer(cooldownSeconds * 1000L, 1000L) {
                    override fun onTick(millisUntilFinished: Long) {
                        val sec = (millisUntilFinished / 1000L) + 1
                        exitButton.text = "Durchatmen ($sec s)..."
                    }

                    override fun onFinish() {
                        exitButton.isEnabled = true
                        exitButton.text = "Zurück in Sicherheit"
                    }
                }.start()
            }
        }
    }

    fun dismiss() {
        mainHandler.post {
            countdownTimer?.cancel()
            countdownTimer = null

            overlayView?.let { view ->
                runCatching { windowManager.removeView(view) }
                overlayView = null
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun triggerHapticFeedback() {
        runCatching {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val manager = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                manager.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }
            vibrator.vibrate(VibrationEffect.createOneShot(180L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    }
}
