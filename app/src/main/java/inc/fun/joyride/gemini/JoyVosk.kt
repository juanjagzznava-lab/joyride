package inc.`fun`.joyride.gemini

import android.content.Context
import android.os.Handler
import android.os.Looper
import org.json.JSONObject
import org.vosk.LibVosk
import org.vosk.LogLevel
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import java.io.File
import java.util.zip.ZipInputStream

/**
 * Voz sin internet con Vosk (código abierto, gratis, sin cuenta): escucha «Oye Joya» y también entiende
 * órdenes cortas cuando no hay internet. El modelo en español pesa unos 39 MB y se baja una vez.
 */
internal object JoyVosk {
    const val URL = "https://alphacephei.com/vosk/models/vosk-model-small-es-0.42.zip"
    const val SIZE_TEXT = "39 MB"
    private val main = Handler(Looper.getMainLooper())

    val download = JoyDownload("vosk_es", URL, "Voz sin internet de Joy ($SIZE_TEXT)", 30_000_000L) {
        File(it.getExternalFilesDir("modelos"), "vosk-es.zip")
    }

    private fun dir(ctx: Context) = File(ctx.filesDir, "vosk-es")
    private fun marker(ctx: Context) = File(dir(ctx), ".listo")

    fun ready(ctx: Context) = marker(ctx).exists()

    /** Descomprime el zip bajado (una vez). Corre fuera del hilo principal. */
    @Synchronized
    fun unpackIfNeeded(ctx: Context): Boolean {
        if (ready(ctx)) return true
        if (download.status(ctx).state != JoyDownload.State.DONE) return false
        val out = dir(ctx)
        out.deleteRecursively()
        out.mkdirs()
        val base = out.canonicalPath + File.separator
        try {
            ZipInputStream(download.file(ctx).inputStream().buffered()).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    // Quita la carpeta de arriba (vosk-model-small-es-0.42/…).
                    val rel = entry.name.substringAfter('/', "")
                    if (rel.isEmpty()) continue
                    val f = File(out, rel)
                    if (!f.canonicalPath.startsWith(base)) continue
                    if (entry.isDirectory) f.mkdirs() else {
                        f.parentFile?.mkdirs()
                        f.outputStream().use { zip.copyTo(it) }
                    }
                }
            }
        } catch (e: Exception) {
            out.deleteRecursively()
            return false
        }
        if (!File(out, "am").exists() && !File(out, "conf").exists()) { out.deleteRecursively(); return false }
        marker(ctx).writeText("ok")
        download.file(ctx).delete()
        return true
    }

    fun delete(ctx: Context) {
        release()
        download.delete(ctx)
        dir(ctx).deleteRecursively()
    }

    @Volatile private var model: Model? = null

    /** Carga el modelo (tarda 1 o 2 segundos). Llamar fuera del hilo principal. */
    @Synchronized
    fun model(ctx: Context): Model? {
        model?.let { return it }
        if (!unpackIfNeeded(ctx)) return null
        return try {
            LibVosk.setLogLevel(LogLevel.WARNINGS)
            Model(dir(ctx).absolutePath).also { model = it }
        } catch (e: Throwable) { null }
    }

    @Synchronized
    fun release() {
        try { model?.close() } catch (_: Throwable) {}
        model = null
    }

    fun textOf(json: String?, field: String = "text"): String =
        try { JSONObject(json ?: "").optString(field).trim() } catch (_: Exception) { "" }

    /**
     * Escucha una frase libre (sin internet) hasta 8 s. [partial] y [done] llegan en el hilo principal.
     * Regresa una función para cancelar.
     */
    fun listenOnce(ctx: Context, partial: (String) -> Unit, done: (String) -> Unit): () -> Unit {
        var service: SpeechService? = null
        var recognizer: Recognizer? = null
        var finished = false
        fun finish(text: String) {
            if (finished) return
            finished = true
            try { service?.stop(); service?.shutdown() } catch (_: Throwable) {}
            try { recognizer?.close() } catch (_: Throwable) {}
            done(text)
        }
        Thread({
            val m = model(ctx)
            main.post {
                if (finished) return@post
                if (m == null) return@post finish("")
                try {
                    val r = Recognizer(m, 16000f).also { recognizer = it }
                    val s = SpeechService(r, 16000f).also { service = it }
                    s.startListening(object : RecognitionListener {
                        override fun onPartialResult(hypothesis: String?) { textOf(hypothesis, "partial").takeIf { it.isNotEmpty() }?.let(partial) }
                        override fun onResult(hypothesis: String?) { textOf(hypothesis).takeIf { it.isNotEmpty() }?.let { finish(it) } }
                        override fun onFinalResult(hypothesis: String?) { finish(textOf(hypothesis)) }
                        override fun onError(exception: Exception?) { finish("") }
                        override fun onTimeout() { finish("") }
                    }, 8000)
                } catch (e: Throwable) { finish("") }
            }
        }, "joy-vosk").start()
        return { main.post { finish("") } }
    }
}
