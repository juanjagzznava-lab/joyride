package inc.`fun`.joyride.gemini

import android.Manifest
import android.annotation.SuppressLint
import android.app.KeyguardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import inc.`fun`.joyride.skydive.SkydiveWindows
import kotlin.math.abs

/**
 * Botón flotante de micrófono. Vive en la capa del servicio de accesibilidad (no pide permiso de superposición).
 * Solo escucha cuando lo tocas y la pantalla está prendida y desbloqueada. Nada de escucha de fondo.
 */
internal object GeminiMic {
    private const val PREFS = "gemini"
    private val main = Handler(Looper.getMainLooper())
    private var ax: SkydiveWindows? = null
    private var bubble: TextView? = null
    private var pill: TextView? = null
    private var recognizer: SpeechRecognizer? = null
    private var listening = false
    private var bubbleY = 0

    fun enabled(ctx: android.content.Context) = ctx.getSharedPreferences(PREFS, 0).getBoolean("mic_bubble", true)
    fun setEnabled(ctx: android.content.Context, on: Boolean) {
        ctx.getSharedPreferences(PREFS, 0).edit().putBoolean("mic_bubble", on).apply()
        refresh()
    }

    fun attach(service: SkydiveWindows) = main.post { ax = service; refresh() }

    fun detach() = main.post {
        cancelListening()
        removeBubble()
        removePill()
        ax = null
    }

    /** Muestra el botón si está activado y Joy no está trabajando (mientras trabaja, el micrófono va en la barrita). */
    fun refresh() = main.post {
        val service = ax
        val show = service != null && enabled(service) && GeminiAgent.current == null
        when {
            show && bubble == null -> addBubble(service!!)
            !show -> removeBubble()
        }
    }

    private fun dp(v: Int): Int {
        val service = ax ?: return v
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), service.resources.displayMetrics).toInt()
    }

    private fun overlay(width: Int, height: Int, touchable: Boolean) = WindowManager.LayoutParams(
        width, height, WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            (if (touchable) 0 else WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE),
        PixelFormat.TRANSLUCENT,
    )

    @SuppressLint("ClickableViewAccessibility")
    private fun addBubble(service: SkydiveWindows) {
        val size = dp(54)
        val view = TextView(service).apply {
            text = "🎤"
            textSize = 24f
            gravity = Gravity.CENTER
            contentDescription = "Hablarle a Joy"
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xDD1B1B1F.toInt()); setStroke(dp(2), 0xFF8AB4F8.toInt()) }
        }
        val params = overlay(size, size, true).apply {
            gravity = Gravity.END or Gravity.TOP
            x = dp(6)
            y = if (bubbleY > 0) bubbleY else service.resources.displayMetrics.heightPixels / 2
            title = "Joyride Gemini micrófono"
        }
        // Tocar = hablar. Arrastrar = mover arriba o abajo. Mantener presionado = abrir la app.
        var downY = 0f
        var startY = 0
        var moved = false
        val longPress = Runnable {
            if (!moved) service.startActivity(Intent(service, GeminiActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            moved = true
        }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { downY = e.rawY; startY = params.y; moved = false; main.postDelayed(longPress, 700) }
                MotionEvent.ACTION_MOVE -> if (abs(e.rawY - downY) > dp(8)) {
                    moved = true
                    main.removeCallbacks(longPress)
                    params.y = (startY + (e.rawY - downY)).toInt().coerceAtLeast(0)
                    bubbleY = params.y
                    try { service.getSystemService(WindowManager::class.java).updateViewLayout(v, params) } catch (_: RuntimeException) {}
                }
                MotionEvent.ACTION_UP -> { main.removeCallbacks(longPress); if (!moved) listen() }
                MotionEvent.ACTION_CANCEL -> main.removeCallbacks(longPress)
            }
            true
        }
        try {
            service.getSystemService(WindowManager::class.java).addView(view, params)
            bubble = view
        } catch (_: RuntimeException) {}
    }

    private fun removeBubble() {
        val view = bubble ?: return
        try { ax?.getSystemService(WindowManager::class.java)?.removeViewImmediate(view) } catch (_: RuntimeException) {}
        bubble = null
    }

    private fun say(text: String, hideAfterMs: Long = 0) {
        val service = ax ?: return
        val view = pill ?: TextView(service).apply {
            setTextColor(Color.WHITE)
            textSize = 15f
            maxLines = 3
            setPadding(dp(16), dp(10), dp(16), dp(10))
            background = GradientDrawable().apply { cornerRadius = dp(22).toFloat(); setColor(0xEE1B1B1F.toInt()) }
        }.also { v ->
            val params = overlay(WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT, false).apply {
                gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
                y = dp(120)
                title = "Joyride Gemini escucha"
            }
            try { service.getSystemService(WindowManager::class.java).addView(v, params); pill = v } catch (_: RuntimeException) { return }
        }
        view.text = text
        main.removeCallbacks(hidePill)
        if (hideAfterMs > 0) main.postDelayed(hidePill, hideAfterMs)
    }

    private val hidePill = Runnable { removePill() }

    private fun removePill() {
        val view = pill ?: return
        try { ax?.getSystemService(WindowManager::class.java)?.removeViewImmediate(view) } catch (_: RuntimeException) {}
        pill = null
    }

    private fun toast(s: String) { ax?.let { Toast.makeText(it, s, Toast.LENGTH_LONG).show() } }

    /** Escucha una sola frase. Se llama al tocar el botón o el 🎤 de la barrita. */
    fun listen() = main.post {
        val service = ax ?: return@post
        if (listening) { cancelListening(); say("Dejé de escuchar.", 1500); return@post }
        if (service.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
            !service.getSystemService(PowerManager::class.java).isInteractive) return@post toast("Desbloquea el celular primero.")
        if (service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            toast("Falta el permiso de micrófono. Te abro Joyride Gemini para darlo.")
            service.startActivity(Intent(service, GeminiActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(GeminiActivity.ASK_MIC, true))
            return@post
        }
        if (!SpeechRecognizer.isRecognitionAvailable(service)) return@post toast("Tu celular no tiene el reconocimiento de voz de Google activo.")
        GeminiListenService.begin(service)
        val r = try { SpeechRecognizer.createSpeechRecognizer(service) } catch (e: RuntimeException) {
            GeminiListenService.end(service)
            return@post toast("No pude abrir el reconocimiento de voz.")
        }
        recognizer = r
        listening = true
        bubble?.alpha = 0.6f
        say("Escuchando… di qué quieres que haga")
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { say("Un momento…") }
            override fun onEvent(eventType: Int, params: Bundle?) {}
            override fun onPartialResults(partial: Bundle?) {
                partial?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.takeIf { it.isNotBlank() }?.let { say("“$it”") }
            }
            override fun onError(error: Int) {
                finishListening()
                say(when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No te entendí. Toca 🎤 y vuelve a intentar."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Android no dejó usar el micrófono desde aquí (error $error)."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin internet para entenderte."
                    else -> "No pude escucharte (error $error)."
                }, 4000)
            }
            override fun onResults(results: Bundle?) {
                finishListening()
                val said = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim().orEmpty()
                handle(said)
            }
        })
        r.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
    }

    private fun handle(said: String) {
        val service = ax ?: return
        if (said.isBlank()) return say("No te entendí. Toca 🎤 y vuelve a intentar.", 3000)
        val running = GeminiAgent.current
        if (GeminiPolicy.isStopCommand(said)) {
            running?.stop()
            return say(if (running != null) "Listo, detuve a Joy." else "Joy no estaba haciendo nada.", 2500)
        }
        if (running != null) return say("Joy ya está trabajando. Di «para» si quieres detenerla.", 3500)
        val key = GeminiKey.load(service) ?: return say("Primero guarda tu clave de Gemini en la app.", 4000)
        say("Entendí: “$said”", 3000)
        GeminiAgent(service, key, said) { }.start()
    }

    private fun finishListening() {
        listening = false
        bubble?.alpha = 1f
        recognizer?.destroy()
        recognizer = null
        ax?.let { GeminiListenService.end(it) }
    }

    private fun cancelListening() {
        if (!listening) return
        try { recognizer?.cancel() } catch (_: RuntimeException) {}
        finishListening()
    }
}
