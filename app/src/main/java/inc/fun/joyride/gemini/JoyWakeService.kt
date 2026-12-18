package inc.`fun`.joyride.gemini

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import inc.`fun`.joyride.R
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService

/**
 * «Oye Joya»: escucha solo esa frase, en el celular y sin internet (Vosk). Solo con la pantalla prendida y
 * desbloqueada. Siempre muestra una notificación con el botón Apagar.
 */
class JoyWakeService : Service() {
    companion object {
        private const val STOP = "apagar"
        private var instance: JoyWakeService? = null

        fun start(ctx: Context): Boolean = try {
            ctx.startForegroundService(Intent(ctx, JoyWakeService::class.java)); true
        } catch (_: Exception) { false }

        fun stop(ctx: Context) { try { ctx.stopService(Intent(ctx, JoyWakeService::class.java)) } catch (_: Exception) {} }

        val running get() = instance != null

        /** El micrófono lo usa otra cosa (Joy te está escuchando la orden): pausa o reanuda. Hilo principal. */
        fun hold(on: Boolean) {
            val s = instance ?: return
            s.held = on
            if (on) s.pause() else s.main.postDelayed({ s.resume() }, 800)
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var speech: SpeechService? = null
    private var recognizer: Recognizer? = null
    private var held = false
    private var loading = false

    private val screen = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (i.action == Intent.ACTION_SCREEN_OFF) pause() else resume()
        }
    }

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == STOP) {
            JoySettings.setWake(this, false)
            stopSelf()
            return START_NOT_STICKY
        }
        val channel = NotificationChannel("joy_wake", "Oye Joya", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val off = PendingIntent.getService(this, 7, Intent(this, JoyWakeService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        val open = PendingIntent.getActivity(this, 8, Intent(this, GeminiActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val note = Notification.Builder(this, channel.id)
            .setSmallIcon(R.drawable.notification_cursor)
            .setContentTitle("Joy está atenta a «Oye Joya»")
            .setContentText("Solo con la pantalla prendida. Gasta batería: apágalo si no lo usas.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Apagar", off).build())
            .setOngoing(true)
            .build()
        try {
            startForeground(4, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            if (Build.VERSION.SDK_INT >= 34) {
                try { startForeground(4, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) } catch (_: Exception) {}
            }
            stopSelf()
            return START_NOT_STICKY
        }
        if (instance == null) {
            instance = this
            registerReceiver(screen, IntentFilter().apply {
                addAction(Intent.ACTION_SCREEN_OFF); addAction(Intent.ACTION_SCREEN_ON); addAction(Intent.ACTION_USER_PRESENT)
            }, Context.RECEIVER_NOT_EXPORTED)
        }
        resume()
        return START_NOT_STICKY
    }

    private fun usable(): Boolean = getSystemService(PowerManager::class.java).isInteractive &&
        !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun resume() {
        if (instance !== this || held || speech != null || loading || !usable() || !JoySettings.wake(this)) return
        loading = true
        Thread({
            val model = JoyVosk.model(this)
            main.post {
                loading = false
                if (instance !== this) return@post
                if (model == null) { JoySettings.setWake(this, false); stopSelf(); return@post }
                if (held || speech != null || !usable()) return@post
                try {
                    val r = Recognizer(model, 16000f, "[\"${GeminiPolicy.WAKE_PHRASE}\", \"[unk]\"]")
                    recognizer = r
                    speech = SpeechService(r, 16000f).also { it.startListening(listener) }
                } catch (e: Throwable) {
                    pause()
                    main.postDelayed({ resume() }, 5000)
                }
            }
        }, "joy-wake").start()
    }

    private fun pause() {
        try { speech?.stop(); speech?.shutdown() } catch (_: Throwable) {}
        speech = null
        try { recognizer?.close() } catch (_: Throwable) {}
        recognizer = null
    }

    private val listener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) {}
        override fun onResult(hypothesis: String?) { if (GeminiPolicy.isWake(JoyVosk.textOf(hypothesis))) wake() }
        override fun onFinalResult(hypothesis: String?) {}
        override fun onError(exception: Exception?) { pause(); main.postDelayed({ resume() }, 3000) }
        override fun onTimeout() {}
    }

    private fun wake() {
        held = true
        pause()
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP, 150)
            main.postDelayed({ tone.release() }, 500)
        } catch (_: Exception) {}
        // GeminiMic avisa con hold(false) cuando termina de escuchar (o si no pudo).
        main.postDelayed({ GeminiMic.listen() }, 250)
    }

    override fun onDestroy() {
        if (instance === this) {
            instance = null
            try { unregisterReceiver(screen) } catch (_: Exception) {}
        }
        main.removeCallbacksAndMessages(null)
        pause()
        super.onDestroy()
    }

    override fun onTimeout(startId: Int) { stopSelf(startId) }
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf(startId) }
}
