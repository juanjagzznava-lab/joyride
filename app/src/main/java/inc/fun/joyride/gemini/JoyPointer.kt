package inc.`fun`.joyride.gemini

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** La flecha: marca en pantalla dónde va a tocar (o deslizar) Joy, justo antes de hacerlo. No bloquea toques. */
internal class JoyPointer(private val ax: AccessibilityService) {
    private val main = Handler(Looper.getMainLooper())
    private val wm = ax.getSystemService(WindowManager::class.java)
    private var view: Marker? = null

    private fun dp(v: Float) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v, ax.resources.displayMetrics)

    private inner class Marker(ctx: Context) : View(ctx) {
        var atX = 0f; var atY = 0f
        var endX = Float.NaN; var endY = Float.NaN
        var caption = ""
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = dp(4f); color = 0xFFFFC107.toInt() }
        private val dot = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xCCFFC107.toInt() }
        private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE; strokeWidth = dp(6f); strokeCap = Paint.Cap.ROUND; color = 0xFFFFC107.toInt()
            setShadowLayer(dp(3f), 0f, 0f, Color.BLACK)
        }
        private val head = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFFC107.toInt(); setShadowLayer(dp(3f), 0f, 0f, Color.BLACK) }
        private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = dp(14f); setShadowLayer(dp(3f), 0f, 0f, Color.BLACK) }

        override fun onDraw(c: Canvas) {
            val loc = IntArray(2).also { getLocationOnScreen(it) }
            val px = atX - loc[0]; val py = atY - loc[1]
            val r = dp(26f)
            c.drawCircle(px, py, r, ring)
            c.drawCircle(px, py, dp(7f), dot)
            if (!endX.isNaN()) {
                // Deslizar: flecha del punto de inicio al final.
                arrow(c, px, py, endX - loc[0], endY - loc[1])
                return
            }
            // Tocar: flecha que llega al círculo desde arriba a la izquierda (o desde donde haya espacio).
            val fromX = if (px > width / 2f) px - dp(110f) else px + dp(110f)
            val fromY = if (py > dp(180f)) py - dp(110f) else py + dp(110f)
            val ang = atan2(py - fromY, px - fromX)
            arrow(c, fromX, fromY, px - cos(ang) * (r + dp(4f)), py - sin(ang) * (r + dp(4f)))
            if (caption.isNotEmpty()) c.drawText(caption.take(28), fromX - (if (fromX > px) 0f else dp(60f)), fromY + (if (fromY < py) -dp(10f) else dp(24f)), text)
        }

        private fun arrow(c: Canvas, x1: Float, y1: Float, x2: Float, y2: Float) {
            if (hypot(x2 - x1, y2 - y1) < 1f) return
            c.drawLine(x1, y1, x2, y2, line)
            val ang = atan2(y2 - y1, x2 - x1)
            val s = dp(20f)
            c.drawPath(Path().apply {
                moveTo(x2, y2)
                lineTo(x2 - s * cos(ang - 0.45f), y2 - s * sin(ang - 0.45f))
                lineTo(x2 - s * cos(ang + 0.45f), y2 - s * sin(ang + 0.45f))
                close()
            }, head)
        }
    }

    /** Muestra la marca y espera un momento para que la veas. Corre en el hilo de Joy. */
    fun show(x: Float, y: Float, label: String? = null, toX: Float = Float.NaN, toY: Float = Float.NaN, waitMs: Long = 700) {
        if (!JoySettings.arrow(ax)) return
        val latch = CountDownLatch(1)
        main.post {
            val v = view ?: Marker(ax).also { m ->
                val params = WindowManager.LayoutParams(
                    WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                    PixelFormat.TRANSLUCENT,
                ).apply { gravity = Gravity.TOP or Gravity.START; title = "Joy flecha" }
                try { wm.addView(m, params); view = m } catch (_: RuntimeException) {}
            }
            v.atX = x; v.atY = y; v.endX = toX; v.endY = toY; v.caption = label.orEmpty()
            v.visibility = View.VISIBLE
            v.invalidate()
            latch.countDown()
        }
        latch.await(1, TimeUnit.SECONDS)
        if (waitMs > 0) Thread.sleep(waitMs)
    }

    fun hide(afterMs: Long = 0) = main.postDelayed({
        view?.let { try { wm.removeViewImmediate(it) } catch (_: RuntimeException) {} }
        view = null
    }, afterMs)
}
