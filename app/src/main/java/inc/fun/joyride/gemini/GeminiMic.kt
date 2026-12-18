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
 * Escucha cuando lo tocas o cuando dices «Oye Joya» (si lo activas), solo con la pantalla prendida y desbloqueada.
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

    fun attach(service: SkydiveWindows) = main.post {
        ax = service
        refresh()
        // «Oye Joya» se vuelve a prender si lo dejaste activado (Android puede no dejarlo desde aquí; entonces desde la app).
        if (JoySettings.wake(service) && !JoyWakeService.running) JoyWakeService.start(service)
    }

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

    /** ¿Entender la voz sin internet? (modo sin internet, o automático y no hay internet). */
    private fun offlineVoice(ctx: android.content.Context) = when (JoySettings.mode(ctx)) {
        JoySettings.OFFLINE -> true
        JoySettings.ONLINE -> false
        else -> !JoySettings.online(ctx)
    }

    private var cancelVosk: (() -> Unit)? = null

    /** Escucha una sola frase. Se llama al tocar el botón, el 🎤 de la barrita o al decir «Oye Joya». */
    fun listen() = main.post {
        val service = ax
        if (service == null) { JoyWakeService.hold(false); return@post }
        if (listening) { cancelListening(); say("Dejé de escuchar.", 1500); return@post }
        val problem = when {
            service.getSystemService(KeyguardManager::class.java).isKeyguardLocked ||
                !service.getSystemService(PowerManager::class.java).isInteractive -> "Desbloquea el celular primero."
            service.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED -> {
                service.startActivity(Intent(service, GeminiActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK).putExtra(GeminiActivity.ASK_MIC, true))
                "Falta el permiso de micrófono. Te abro Joyride Gemini para darlo."
            }
            else -> null
        }
        if (problem != null) { toast(problem); JoyWakeService.hold(false); return@post }
        JoyWakeService.hold(true)
        GeminiListenService.begin(service)
        listening = true
        bubble?.alpha = 0.6f
        val offline = offlineVoice(service)
        say(if (offline) "Escuchando sin internet… di qué hago" else "Escuchando… di qué quieres que haga")
        if (offline && JoyVosk.ready(service)) {
            cancelVosk = JoyVosk.listenOnce(service, partial = { say("“$it”") }) { said ->
                cancelVosk = null
                if (!listening) return@listenOnce
                finishListening()
                handle(said)
            }
            return@post
        }
        val r = try {
            when {
                offline && SpeechRecognizer.isOnDeviceRecognitionAvailable(service) -> SpeechRecognizer.createOnDeviceSpeechRecognizer(service)
                SpeechRecognizer.isRecognitionAvailable(service) -> SpeechRecognizer.createSpeechRecognizer(service)
                else -> null
            }
        } catch (e: RuntimeException) { null }
        if (r == null) {
            finishListening()
            say(if (offline) "Sin internet necesito la voz sin internet: bájala en la app (39 MB)." else "Tu celular no tiene el reconocimiento de voz de Google activo.", 4500)
            return@post
        }
        recognizer = r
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
                    SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No te entendí. Vuelve a intentar."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Android no dejó usar el micrófono desde aquí (error $error)."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Sin internet para entenderte. Baja la voz sin internet en la app."
                    SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "Falta el español sin internet. Baja la voz sin internet en la app."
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
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, offline)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1))
    }

    private fun handle(said: String) {
        val service = ax ?: return
        if (said.isBlank()) return say("No te entendí. Vuelve a intentar.", 3000)
        JoyStart.go(service, said, say = { say(it, 3500) })
    }

    private fun finishListening() {
        if (!listening) return
        listening = false
        JoyWakeService.hold(false)
        bubble?.alpha = 1f
        try { recognizer?.destroy() } catch (_: RuntimeException) {}
        recognizer = null
        ax?.let { GeminiListenService.end(it) }
    }

    private fun cancelListening() {
        if (!listening) return
        cancelVosk?.invoke()
        cancelVosk = null
        try { recognizer?.cancel() } catch (_: RuntimeException) {}
        finishListening()
    }
}
