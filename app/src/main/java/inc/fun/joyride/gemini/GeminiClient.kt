package inc.`fun`.joyride.gemini

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Llama a la API de Gemini con la clave del usuario. Prueba varios modelos hasta dar con uno gratis. */
internal class GeminiClient(private val ctx: Context, private val key: String, private val status: (String) -> Unit) {
    class Failure(message: String) : Exception(message)

    companion object {
        // Primero los alias que Google mueve al modelo más nuevo; luego modelos con capa gratis.
        val candidates = listOf(
            "gemini-flash-latest", "gemini-flash-lite-latest",
            "gemini-3.5-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite",
            "gemini-3-flash-preview", "gemini-2.5-flash", "gemini-2.5-flash-lite",
        )
        private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
    }

    fun generate(body: JSONObject, stopped: () -> Boolean): JSONObject {
        val saved = GeminiKey.model(ctx)
        val order = (listOfNotNull(saved) + candidates).distinct()
        var lastError = "No encontré un modelo gratis de Gemini que acepte tu clave."
        for (model in order) {
            var waits = 0
            var netErrors = 0
            while (true) {
                if (stopped()) throw Failure("Detenido.")
                val (code, text) = try {
                    post(model, body)
                } catch (e: IOException) {
                    if (++netErrors > 1) throw Failure("No pude conectarme a Gemini. Revisa tu internet.")
                    Thread.sleep(2000)
                    continue
                }
                when {
                    code == 200 -> {
                        if (model != saved) GeminiKey.saveModel(ctx, model)
                        return JSONObject(text)
                    }
                    code == 400 && (text.contains("API_KEY_INVALID") || text.contains("API key not valid")) ->
                        throw Failure("Tu clave de Gemini no es válida. Cópiala de nuevo desde AI Studio.")
                    code == 429 && !text.contains("limit: 0") && waits < 3 -> {
                        waits++
                        val seconds = GeminiPolicy.retryDelaySeconds(text)
                        status("Llegué al límite gratis de Gemini. Espero $seconds segundos…")
                        sleepUnlessStopped(seconds * 1000L, stopped)
                    }
                    code in 500..599 && waits < 2 -> {
                        waits++
                        sleepUnlessStopped(3000, stopped)
                    }
                    else -> {
                        lastError = when (code) {
                            429 -> "Se acabó tu cuota gratis de Gemini por ahora. Intenta más tarde."
                            403 -> "Google no dejó usar tu clave. Revisa que la API de Gemini esté activa en AI Studio."
                            else -> "Gemini respondió con error $code."
                        }
                        break // probar el siguiente modelo
                    }
                }
            }
        }
        throw Failure(lastError)
    }

    private fun sleepUnlessStopped(ms: Long, stopped: () -> Boolean) {
        var left = ms
        while (left > 0 && !stopped()) {
            Thread.sleep(minOf(left, 500))
            left -= 500
        }
    }

    private fun post(model: String, body: JSONObject): Pair<Int, String> {
        val conn = URL("$BASE$model:generateContent").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader()?.use { it.readText() }.orEmpty()
            return code to text
        } finally {
            conn.disconnect()
        }
    }
}
