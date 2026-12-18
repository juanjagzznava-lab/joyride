package inc.`fun`.joyride.gemini

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Llama a la API de Gemini con las claves del usuario. Prueba varios modelos hasta dar con uno gratis.
 * Si una clave llega a su límite, sigue con la siguiente. Los pasos fáciles van primero a Flash-Lite.
 */
internal class GeminiClient(private val ctx: Context, private val keys: List<String>, private val status: (String) -> Unit) {
    class Failure(message: String, val network: Boolean = false) : Exception(message)

    companion object {
        // Primero los alias que Google mueve al modelo más nuevo; luego modelos con capa gratis.
        val candidates = listOf(
            "gemini-flash-latest", "gemini-flash-lite-latest",
            "gemini-3.5-flash", "gemini-3.6-flash", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite",
            "gemini-3-flash-preview", "gemini-2.5-flash", "gemini-2.5-flash-lite",
        )
        val liteCandidates = listOf("gemini-flash-lite-latest", "gemini-3.5-flash-lite", "gemini-3.1-flash-lite", "gemini-2.5-flash-lite")
        private const val BASE = "https://generativelanguage.googleapis.com/v1beta/models/"
    }

    /** Formas de mandar la clave. Las claves nuevas "AQ." a veces solo entran por una de ellas. */
    private enum class Auth { HEADER, QUERY, BEARER }

    private var auth: Auth = GeminiKey.auth(ctx)?.let { runCatching { Auth.valueOf(it) }.getOrNull() } ?: Auth.HEADER
    private var keyIndex = GeminiKey.keyIndex(ctx).let { if (it in keys.indices) it else 0 }
    private val key get() = keys[keyIndex]

    private fun nextKey(tried: Set<Int>): Int? =
        (1 until keys.size).map { (keyIndex + it) % keys.size }.firstOrNull { it !in tried }

    fun generate(body: JSONObject, stopped: () -> Boolean, light: Boolean = false): JSONObject {
        if (keys.isEmpty()) throw Failure("Primero guarda tu clave de Gemini en la app.")
        val saved = if (light) GeminiKey.liteModel(ctx) else GeminiKey.model(ctx)
        val order = (listOfNotNull(saved) + (if (light) liteCandidates + candidates else candidates)).distinct()
        var lastError = "No encontré un modelo gratis de Gemini que acepte tu clave."
        val triedAuth = mutableSetOf<Auth>()
        var firstAuthError: String? = null
        val keysTried = mutableSetOf(keyIndex)
        for (model in order) {
            var waits = 0
            var netErrors = 0
            while (true) {
                if (stopped()) throw Failure("Detenido.")
                val (code, text) = try {
                    post(model, body)
                } catch (e: IOException) {
                    if (++netErrors > 1) throw Failure("No pude conectarme a Gemini. Revisa tu internet.", network = true)
                    Thread.sleep(2000)
                    continue
                }
                val reason = GeminiPolicy.errorReason(text)
                val detail = listOfNotNull(code.toString(), reason).joinToString(" ")
                when {
                    code == 200 -> {
                        if (model != saved) { if (light) GeminiKey.saveLiteModel(ctx, model) else GeminiKey.saveModel(ctx, model) }
                        GeminiKey.saveAuth(ctx, auth.name)
                        GeminiKey.saveKeyIndex(ctx, keyIndex)
                        return JSONObject(text)
                    }
                    GeminiPolicy.isAuthError(code, text) -> {
                        if (firstAuthError == null) firstAuthError = detail
                        triedAuth += auth
                        val next = Auth.values().firstOrNull { it !in triedAuth }
                        if (next != null) {
                            auth = next
                            status("Google no aceptó la clave así; pruebo otra forma de mandarla…")
                        } else {
                            val other = nextKey(keysTried) ?: throw Failure(authMessage(firstAuthError!!))
                            keyIndex = other; keysTried += other; triedAuth.clear(); auth = Auth.HEADER
                            status("Esa clave no entró; pruebo tu clave ${other + 1}…")
                        }
                    }
                    code == 429 && !GeminiPolicy.modelNotFree(text) && nextKey(keysTried) != null -> {
                        val other = nextKey(keysTried)!!
                        keyIndex = other; keysTried += other
                        status("Esa clave llegó a su límite gratis; sigo con tu clave ${other + 1}…")
                    }
                    code == 429 && !GeminiPolicy.modelNotFree(text) && waits < 3 -> {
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
                            429 -> "Se acabó tu cuota gratis de Gemini por ahora" +
                                (if (keys.size > 1) " en tus ${keys.size} claves" else "") + ". Intenta más tarde. (Error $detail)"
                            403 -> "Google no dejó usar tu clave. Revisa que la API de Gemini esté activa en AI Studio. (Error $detail)"
                            404 -> "No encontré un modelo gratis de Gemini que acepte tu clave. (Error $detail)"
                            else -> "Gemini respondió con error $detail."
                        }
                        break // probar el siguiente modelo
                    }
                }
            }
        }
        throw Failure(lastError)
    }

    private fun authMessage(detail: String) =
        "Google rechazó tu clave (error $detail). Probé mandarla de 3 formas y ninguna entró. " +
            "Si empieza con \"AQ.\", es el formato nuevo de Google y a algunas cuentas todavía no les funciona: " +
            "en AI Studio crea otra clave con \"Create API key\" dentro de un proyecto (si te da una \"AIza…\", úsala). " +
            "Si sigue igual, revisa que la copiaste completa."

    private fun sleepUnlessStopped(ms: Long, stopped: () -> Boolean) {
        var left = ms
        while (left > 0 && !stopped()) {
            Thread.sleep(minOf(left, 500))
            left -= 500
        }
    }

    private fun post(model: String, body: JSONObject): Pair<Int, String> {
        val url = "$BASE$model:generateContent" +
            if (auth == Auth.QUERY) "?key=" + URLEncoder.encode(key, "UTF-8") else ""
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 15_000
            conn.readTimeout = 90_000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            when (auth) {
                Auth.HEADER -> conn.setRequestProperty("x-goog-api-key", key)
                Auth.BEARER -> conn.setRequestProperty("Authorization", "Bearer $key")
                Auth.QUERY -> {}
            }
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
