package inc.`fun`.joyride.gemini

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** Barrita flotante con lo que está haciendo Joy, un botón Detener y los botones para aprobar. */
internal class GeminiPanel(private val ax: AccessibilityService, private val onStop: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = ax.getSystemService(WindowManager::class.java)
    private var root: LinearLayout? = null
    private var text: TextView? = null
    private var confirmRow: LinearLayout? = null
    private var stopButton: Button? = null
    private var answer: ((Boolean) -> Unit)? = null
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
        PixelFormat.TRANSLUCENT,
    ).apply {
        gravity = Gravity.TOP
        y = dp(36)
        title = "Joyride Gemini"
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), ax.resources.displayMetrics).toInt()

    private fun button(label: String, color: Int, click: () -> Unit) = Button(ax).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.WHITE)
        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(color) }
        setPadding(dp(14), 0, dp(14), 0)
        setOnClickListener { click() }
    }

    fun show() = main.post {
        if (root != null) return@post
        val label = TextView(ax).apply {
            setTextColor(Color.WHITE)
            textSize = 14f
            text = "Joy está empezando…"
            maxLines = 4
        }
        val stop = button("Detener", 0xFFB3261E.toInt()) { reply(false); onStop() }
        val mic = button("🎤", 0xFF2A2A2E.toInt()) { GeminiMic.listen() }.apply { contentDescription = "Hablarle a Joy (di «para» para detenerla)" }
        val top = LinearLayout(ax).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(label, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(mic, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)).apply { marginEnd = dp(6) })
            addView(stop, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)))
        }
        val yes = button("Sí, hazlo", 0xFF2E7D32.toInt()) { reply(true) }
        val no = button("No", 0xFF555555.toInt()) { reply(false) }
        val row = LinearLayout(ax).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            visibility = View.GONE
            setPadding(0, dp(8), 0, 0)
            addView(no, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)).apply { marginEnd = dp(8) })
            addView(yes, LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, dp(40)))
        }
        val panel = LinearLayout(ax).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(10), dp(10), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(20).toFloat(); setColor(0xEE1B1B1F.toInt()) }
            addView(top)
            addView(row)
        }
        val holder = LinearLayout(ax).apply {
            setPadding(dp(10), 0, dp(10), 0)
            addView(panel, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        }
        try {
            wm.addView(holder, params)
            root = holder; text = label; confirmRow = row; stopButton = stop
        } catch (e: RuntimeException) {
            // Sin la barrita Joy sigue, pero no podrá pedir permiso: las acciones delicadas se cancelan.
        }
    }

    fun status(s: String) = main.post { text?.text = s }

    /** Pregunta y espera la respuesta (hasta 90 s). Sin barrita o sin respuesta cuenta como No. */
    fun confirm(question: String): Boolean {
        val latch = CountDownLatch(1)
        var result = false
        main.post {
            if (root == null) { latch.countDown(); return@post }
            setHidden(false)
            text?.text = question
            confirmRow?.visibility = View.VISIBLE
            answer = { ok -> result = ok; latch.countDown() }
        }
        if (!latch.await(90, TimeUnit.SECONDS)) main.post { reply(false) }
        return result
    }

    private fun reply(ok: Boolean) {
        val done = answer ?: return
        answer = null
        confirmRow?.visibility = View.GONE
        done(ok)
    }

    fun cancelQuestion() = main.post { reply(false) }

    /** Esconde la barrita (sin bloquear toques) para tomar la captura o tocar debajo. */
    fun setHiddenAndWait(hidden: Boolean) {
        val latch = CountDownLatch(1)
        main.post { setHidden(hidden); latch.countDown() }
        latch.await(2, TimeUnit.SECONDS)
        if (hidden) Thread.sleep(150)
    }

    private fun setHidden(hidden: Boolean) {
        val view = root ?: return
        view.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        params.flags = if (hidden) params.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        else params.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
        try { wm.updateViewLayout(view, params) } catch (_: RuntimeException) {}
    }

    fun hide(afterMs: Long = 0) = main.postDelayed({
        reply(false)
        root?.let { try { wm.removeViewImmediate(it) } catch (_: RuntimeException) {} }
        root = null; text = null; confirmRow = null; stopButton = null
    }, afterMs)
}
