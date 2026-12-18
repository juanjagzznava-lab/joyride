package inc.`fun`.joyride.gemini

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale

/** La voz de Joy (texto a voz del celular, en español). Se apaga sola al minuto sin usarse. */
internal object JoyVoice {
    private val main = Handler(Looper.getMainLooper())
    private var tts: TextToSpeech? = null
    private var ready = false
    private val pending = ArrayList<String>()
    private val release = Runnable {
        try { tts?.shutdown() } catch (_: Exception) {}
        tts = null
        ready = false
        pending.clear()
    }

    /** Habla solo si «Joy habla en voz alta» está prendido. */
    fun say(ctx: Context, text: String) { if (JoySettings.speak(ctx)) sayAlways(ctx, text) }

    /** Habla aunque la voz esté apagada (por ejemplo, para leerte un WhatsApp antes de enviarlo). */
    fun sayAlways(ctx: Context, text: String) {
        val clean = text.replace(Regex("[«»“”*_]"), "").trim().take(400)
        if (clean.isEmpty()) return
        main.post {
            main.removeCallbacks(release)
            if (tts == null) {
                ready = false
                tts = TextToSpeech(ctx.applicationContext) { status ->
                    main.post {
                        if (status == TextToSpeech.SUCCESS) {
                            tts?.language = Locale.forLanguageTag("es-MX")
                            ready = true
                            pending.forEach { speakNow(it) }
                        }
                        pending.clear()
                    }
                }
            }
            if (ready) speakNow(clean) else pending += clean
            main.postDelayed(release, 60_000)
        }
    }

    fun stop() = main.post { try { tts?.stop() } catch (_: Exception) {} }

    private fun speakNow(text: String) {
        try { tts?.speak(text, TextToSpeech.QUEUE_ADD, null, "joy-${System.nanoTime()}") } catch (_: Exception) {}
    }
}
