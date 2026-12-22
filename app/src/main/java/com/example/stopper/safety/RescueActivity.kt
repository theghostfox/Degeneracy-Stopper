package com.example.stopper.safety

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.stopper.R

/**
 * Killswitch-Bildschirm. Läuft im eigenen Prozess `:rescue` und nutzt bewusst nur einfache
 * Android-Views: Er funktioniert auch dann, wenn die eigentliche App nicht mehr startet.
 */
class RescueActivity : Activity() {

    private val handler = Handler(Looper.getMainLooper())
    private val store by lazy { RescueStore.get(this) }

    private lateinit var status: TextView
    private lateinit var countdown: TextView
    private lateinit var primary: Button
    private lateinit var cancel: Button
    private lateinit var codeSection: View
    private lateinit var codeInput: EditText
    private lateinit var codeError: TextView

    private var confirming = false
    private var executing = false
    private var doneMessage: String? = null

    private val ticker = object : Runnable {
        override fun run() {
            render()
            handler.postDelayed(this, 1_000L)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        title = getString(R.string.rescue_title)
        setContentView(buildContent())
    }

    override fun onResume() {
        super.onResume()
        confirming = false
        codeError.visibility = View.GONE
        // Wurde der Schutz inzwischen wieder eingeschaltet, gilt die alte Erfolgsmeldung nicht mehr.
        if (!store.isKilled()) doneMessage = null
        ticker.run()
    }

    override fun onPause() {
        super.onPause()
        handler.removeCallbacks(ticker)
    }

    private fun render() {
        val done = doneMessage ?: if (store.isKilled() && !executing) getString(R.string.rescue_already_off) else null
        if (done != null || executing) {
            status.text = done ?: getString(R.string.rescue_running)
            countdown.visibility = View.GONE
            primary.visibility = if (executing) View.GONE else View.VISIBLE
            primary.text = getString(R.string.rescue_close)
            primary.setOnClickListener { finishAndRemoveTask() }
            cancel.visibility = View.GONE
            codeSection.visibility = View.GONE
            return
        }

        val level = store.level()
        val minutes = (store.requiredDelayMs() / 60_000L).toInt()
        codeSection.visibility = if (level != RescueStore.Level.OPEN && store.hasCode()) View.VISIBLE else View.GONE

        if (level == RescueStore.Level.OPEN) {
            status.text = getString(R.string.rescue_status_open)
            showExecute()
            return
        }
        status.text = getString(
            if (level == RescueStore.Level.HARD_LOCK) R.string.rescue_status_hard else R.string.rescue_status_strict,
            minutes
        )
        when (val request = store.request()) {
            RescueStore.Request.None -> {
                countdown.visibility = View.GONE
                cancel.visibility = View.GONE
                primary.text = getString(R.string.rescue_start, minutes)
                primary.setOnClickListener {
                    store.startRequest()
                    render()
                }
            }
            is RescueStore.Request.Waiting -> {
                countdown.visibility = View.VISIBLE
                countdown.textSize = 32f
                countdown.text = formatTime(request.remainingMs)
                primary.visibility = View.GONE
                showCancel()
                return
            }
            is RescueStore.Request.Ready -> {
                countdown.visibility = View.VISIBLE
                countdown.textSize = 20f
                countdown.text = getString(R.string.rescue_ready, (request.expiresInMs / 60_000L).toInt() + 1)
                showExecute()
                showCancel()
            }
        }
        primary.visibility = View.VISIBLE
    }

    private fun showExecute() {
        primary.visibility = View.VISIBLE
        primary.text = getString(if (confirming) R.string.rescue_confirm else R.string.rescue_execute)
        primary.setOnClickListener {
            if (confirming) execute() else {
                confirming = true
                render()
            }
        }
        if (store.level() == RescueStore.Level.OPEN) {
            countdown.visibility = View.GONE
            cancel.visibility = View.GONE
        }
    }

    private fun showCancel() {
        cancel.visibility = View.VISIBLE
        cancel.setOnClickListener {
            confirming = false
            store.cancelRequest()
            render()
        }
    }

    private fun execute() {
        executing = true
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(codeInput.windowToken, 0)
        render()
        Rescue.execute(this) { stopped ->
            executing = false
            doneMessage = getString(if (stopped) R.string.rescue_done else R.string.rescue_partial)
            render()
        }
    }

    private fun submitCode() {
        if (store.verifyCode(codeInput.text.toString())) {
            execute()
        } else {
            codeError.visibility = View.VISIBLE
            codeInput.text.clear()
        }
    }

    // --- Oberfläche ---

    private fun buildContent(): View {
        status = text(16f, TEXT)
        countdown = text(32f, AMBER, Typeface.BOLD).apply { gravity = Gravity.CENTER }
        primary = button(RED)
        cancel = button(NEUTRAL).apply { text = getString(R.string.rescue_cancel) }
        codeInput = EditText(this).apply {
            hint = getString(R.string.rescue_code_hint)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or
                InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            setTextColor(TEXT)
            setHintTextColor(TEXT_SECONDARY)
            isSingleLine = true
        }
        codeError = text(14f, RED_TEXT).apply {
            text = getString(R.string.rescue_code_wrong)
            visibility = View.GONE
        }
        codeSection = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(text(16f, TEXT, Typeface.BOLD).apply { text = getString(R.string.rescue_code_title) })
            addView(codeInput, spaced(4))
            addView(codeError)
            addView(button(NEUTRAL).apply {
                text = getString(R.string.rescue_code_submit)
                setOnClickListener { submitCode() }
            }, spaced(8))
        }

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(24), dp(24), dp(24), dp(24))
            addView(text(26f, TEXT, Typeface.BOLD).apply { text = getString(R.string.rescue_title) })
            addView(status, spaced(12))
            addView(countdown, spaced(20))
            addView(primary, spaced(20))
            addView(cancel, spaced(8))
            addView(codeSection, spaced(28))
            addView(text(16f, TEXT, Typeface.BOLD).apply { text = getString(R.string.rescue_fallback_title) }, spaced(32))
            addView(text(14f, TEXT_SECONDARY).apply {
                text = getString(R.string.rescue_fallback_text)
                setTextIsSelectable(true)
            }, spaced(8))
        }
        return ScrollView(this).apply {
            setBackgroundColor(BACKGROUND)
            isFillViewport = true
            addView(column)
            setOnApplyWindowInsetsListener { view, insets ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val bars = insets.getInsets(
                        WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout() or WindowInsets.Type.ime()
                    )
                    view.setPadding(bars.left, bars.top, bars.right, bars.bottom)
                }
                insets
            }
        }
    }

    private fun text(sizeSp: Float, color: Int, style: Int = Typeface.NORMAL) = TextView(this).apply {
        setTextSize(TypedValue.COMPLEX_UNIT_SP, sizeSp)
        setTextColor(color)
        setTypeface(null, style)
        setLineSpacing(dp(3).toFloat(), 1f)
    }

    private fun button(color: Int) = Button(this).apply {
        isAllCaps = false
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
        minHeight = dp(56)
        stateListAnimator = null
        background = GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(28).toFloat()
        }
    }

    private fun spaced(top: Int) = LinearLayout.LayoutParams(
        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
    ).apply { topMargin = dp(top) }

    private fun dp(value: Int) = (value * resources.displayMetrics.density).toInt()

    private fun formatTime(ms: Long): String {
        val seconds = (ms + 999L) / 1000L
        return "%d:%02d".format(seconds / 60, seconds % 60)
    }

    private companion object {
        val BACKGROUND = Color.parseColor("#0B0F17")
        val TEXT = Color.parseColor("#F1F5F9")
        val TEXT_SECONDARY = Color.parseColor("#94A3B8")
        val AMBER = Color.parseColor("#FBBF24")
        val RED = Color.parseColor("#B91C1C")
        val RED_TEXT = Color.parseColor("#F87171")
        val NEUTRAL = Color.parseColor("#1E293B")
    }
}
