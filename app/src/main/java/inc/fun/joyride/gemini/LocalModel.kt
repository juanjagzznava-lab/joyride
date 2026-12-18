package inc.`fun`.joyride.gemini

import android.content.Context
import android.os.Handler
import android.os.Looper
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.SamplerConfig
import java.io.File

/**
 * Modelo que corre dentro del celular, sin internet: Gemma 4 E2B (Google, licencia Apache 2.0). Aquí solo se usa con texto.
 * Se baja una sola vez desde la página oficial de Google AI Edge en Hugging Face. No necesita cuenta ni token.
 */
internal object LocalModel {
    const val FILE = "gemma-4-E2B-it.litertlm"
    const val URL = "https://huggingface.co/litert-community/gemma-4-E2B-it-litert-lm/resolve/main/$FILE"
    const val SIZE_TEXT = "2.6 GB"
    private const val PREFS = "joy_local"
    private const val IDLE_CLOSE_MS = 3 * 60 * 1000L

    class Failure(message: String) : Exception(message)

    private val main = Handler(Looper.getMainLooper())
    private var engine: Engine? = null
    private val closeIdle = Runnable { release() }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun useGpu(ctx: Context) = prefs(ctx).getBoolean("local_gpu", false)
    fun setUseGpu(ctx: Context, on: Boolean) { prefs(ctx).edit().putBoolean("local_gpu", on).apply(); release() }

    // ---------- Descarga ----------

    val download = JoyDownload("gemma", URL, "Modelo sin internet de Joy (Gemma, $SIZE_TEXT)", 2_000_000_000L) {
        File(it.getExternalFilesDir("modelos"), FILE)
    }

    fun file(ctx: Context) = download.file(ctx)
    fun ready(ctx: Context) = download.status(ctx).state == JoyDownload.State.DONE

    fun delete(ctx: Context) {
        release()
        download.delete(ctx)
    }

    // ---------- Correr el modelo ----------

    @Synchronized
    private fun engine(ctx: Context, status: (String) -> Unit): Engine {
        main.removeCallbacks(closeIdle)
        engine?.let { return it }
        if (!ready(ctx)) throw Failure("Falta bajar el modelo sin internet. Ábreme y bájalo en el paso «Sin internet».")
        val gpu = useGpu(ctx)
        status("Cargando el modelo sin internet (unos segundos)…")
        val e = try {
            Engine(EngineConfig(modelPath = file(ctx).absolutePath, backend = if (gpu) Backend.GPU() else Backend.CPU(), cacheDir = ctx.cacheDir.path))
                .also { it.initialize() }
        } catch (e: Throwable) {
            throw Failure("No pude cargar el modelo sin internet (${e.javaClass.simpleName}). " +
                if (gpu) "Apaga «Usar GPU» e intenta de nuevo." else "Bórralo y bájalo otra vez.")
        }
        engine = e
        return e
    }

    /** Una pregunta sin memoria: el historial va dentro del texto. Corre en el hilo de Joy, nunca en el principal. */
    fun ask(ctx: Context, system: String, prompt: String, status: (String) -> Unit): String {
        val e = engine(ctx, status)
        val config = ConversationConfig(
            systemInstruction = Contents.of(system),
            samplerConfig = SamplerConfig(topK = 1, topP = 1.0, temperature = 0.0),
        )
        return try {
            e.createConversation(config).use { conversation ->
                conversation.sendMessage(Contents.of(Content.Text(prompt))).toString()
            }
        } catch (ex: Throwable) {
            throw Failure("El modelo sin internet falló (${ex.javaClass.simpleName}).")
        }
    }

    /** Lo suelta de la memoria un rato después de usarlo (es pesado y calienta el celular). */
    fun releaseLater() {
        main.removeCallbacks(closeIdle)
        main.postDelayed(closeIdle, IDLE_CLOSE_MS)
    }

    @Synchronized
    fun release() {
        main.removeCallbacks(closeIdle)
        try { engine?.close() } catch (_: Exception) {}
        engine = null
    }
}
