package inc.`fun`.joyride.gemini

import inc.`fun`.joyride.skydive.protectedApps

/** Reglas puras (sin Android) para que se puedan probar en la computadora. */
internal object GeminiPolicy {
    // Palabras de botones que mandan, pagan, borran o aceptan algo. Si el botón las tiene, se pide permiso.
    private val riskyWords = Regex(
        "(?iu)(?<!\\p{L})(" +
            "enviar|envía|envia|enviarlo|mandar|send|publicar|post|compartir|share|" +
            "pagar|pago|pay|comprar|compra ahora|buy|ordenar|pedir ahora|realizar pedido|place order|checkout|" +
            "confirmar|confirm|aceptar|accept|acepto|agree|" +
            "borrar|eliminar|delete|remove|quitar|vaciar|" +
            "transferir|transfer|depositar|retirar|" +
            "suscribir|suscribirse|subscribe|instalar|install|desinstalar|uninstall|" +
            "llamar|call|reservar|book" +
            ")(?!\\p{L})"
    )

    fun risky(label: String?): Boolean = !label.isNullOrBlank() && riskyWords.containsMatchIn(label)

    private val alsoBlocked = setOf(
        "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        "com.android.packageinstaller", "com.google.android.packageinstaller",
    )

    fun blockedApp(pkg: String?): Boolean = pkg != null && (pkg in protectedApps || pkg in alsoBlocked)

    /** Gemini usa una escala de 0 a 1000; esto la pasa a pixeles de la pantalla. */
    fun toPx(n: Int, size: Int): Float = n.coerceIn(0, 1000) * size / 1000f

    fun toScale(px: Int, size: Int): Int = if (size <= 0) 0 else (px * 1000L / size).toInt().coerceIn(0, 1000)

    /** Quita acentos y mayúsculas para comparar nombres de apps. */
    fun plain(s: String): String = java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD)
        .replace(Regex("\\p{Mn}+"), "").lowercase().trim()

    fun retryDelaySeconds(errorBody: String): Int =
        Regex("\"retryDelay\"\\s*:\\s*\"(\\d+)").find(errorBody)?.groupValues?.get(1)?.toIntOrNull()?.coerceIn(5, 60) ?: 20

    /**
     * Limpia la clave pegada: quita espacios, saltos de línea, caracteres invisibles y comillas.
     * Acepta los dos formatos de Google: el clásico "AIza…" y el nuevo "AQ.…".
     */
    fun cleanKey(raw: String): String {
        var k = raw.replace(Regex("[\\s\\u200B-\\u200D\\u2060\\uFEFF]+"), "")
        k = k.trim('"', '\'', '`', '\u201C', '\u201D', '\u2018', '\u2019')
        Regex("(?:^|[?&])key=([^&]+)").find(k)?.let { k = it.groupValues[1] }
        return k
    }

    /** Lo mínimo para que valga la pena probarla. No exige prefijo: Google cambia de formato. */
    fun keyLooksComplete(k: String): Boolean = k.length >= 20 && k.all { it.code in 33..126 }

    /** Saca el motivo corto del error de Google (p. ej. ACCESS_TOKEN_TYPE_UNSUPPORTED) para mostrarlo. */
    fun errorReason(errorBody: String): String? {
        Regex("\"reason\"\\s*:\\s*\"([A-Z_]+)\"").find(errorBody)?.let { return it.groupValues[1] }
        return Regex("\"status\"\\s*:\\s*\"([A-Z_]+)\"").find(errorBody)?.groupValues?.get(1)
    }

    /** ¿El error es de la clave (no del modelo)? Entonces hay que probar otra forma de mandarla. */
    fun isAuthError(code: Int, errorBody: String): Boolean = when (code) {
        401 -> true
        400 -> errorBody.contains("API_KEY_INVALID") || errorBody.contains("API key not valid")
        403 -> errorBody.contains("ACCESS_TOKEN_TYPE_UNSUPPORTED") || errorBody.contains("UNAUTHENTICATED") ||
            errorBody.contains("API_KEY_SERVICE_BLOCKED") || errorBody.contains("API_KEY_HTTP_REFERRER_BLOCKED") ||
            errorBody.contains("API_KEY_ANDROID_APP_BLOCKED")
        else -> false
    }

    private val stopWords = setOf("para", "parale", "detente", "deten", "detenla", "alto", "cancela", "cancelar",
        "cancelalo", "basta", "stop", "ya", "espera", "quieta", "quieto")

    /** "para", "detente", "Joy, ya para"… Solo frases cortas, para no confundir "abre YouTube para ver…". */
    fun isStopCommand(said: String): Boolean {
        val words = plain(said).replace(Regex("[^a-z ]"), " ").split(' ').filter { it.isNotBlank() && it != "joy" }
        return words.isNotEmpty() && words.size <= 3 && words.any { it in stopWords } &&
            words.all { it in stopWords || it in setOf("ya", "por", "favor", "porfa", "oye") }
    }

    // ---------- Órdenes directas (sin modelo y sin internet) ----------

    /** Devuelve (tipo, dato) si la frase es una orden sencilla que se hace al instante; null si necesita al modelo. */
    fun direct(said: String): Pair<String, String?>? {
        var t = plain(said).replace(Regex("[^a-z0-9 ]"), " ").replace(Regex("\\s+"), " ").trim()
        t = t.replace(Regex("^(oye |joy |porfa |por favor )+"), "").replace(Regex(" (porfa|por favor)$"), "").trim()
        if (t.isEmpty() || " y " in " $t ") return null
        return when {
            Regex("^(atras|regresa|regresar|regresate|vuelve|ve atras|ve para atras)$").matches(t) -> "atras" to null
            Regex("^(inicio|home|pantalla principal|(ve|vete|ir|regresa) al? inicio|pantalla de inicio)$").matches(t) -> "inicio" to null
            Regex("^(recientes|apps recientes|aplicaciones recientes)$").matches(t) -> "recientes" to null
            Regex("^((abre|muestra|ver|baja) )?(las )?notificaciones$").matches(t) -> "notificaciones" to null
            Regex("^((toma|tomar|haz|hacer|saca|sacar) )?(una )?captura( de pantalla)?$").matches(t) -> "captura" to null
            Regex("^(toma|tomame|tomar|saca|sacame|sacar)( me)? (una )?(foto|fotografia|selfie)$").matches(t) -> "foto" to null
            Regex("^(sube|subir|subele|aumenta|aumentar|mas)( al| el)? volumen$").matches(t) -> "volumen_mas" to null
            Regex("^(baja|bajar|bajale|disminuye|menos)( al| el)? volumen$").matches(t) -> "volumen_menos" to null
            Regex("^(silencio|silencia|mute|quita el sonido|sin sonido)$").matches(t) -> "silencio" to null
            Regex("^(prende|prender|enciende|encender|activa|pon) (la )?(linterna|lampara)$").matches(t) -> "linterna" to "on"
            Regex("^(apaga|apagar|desactiva|quita) (la )?(linterna|lampara)$").matches(t) -> "linterna" to "off"
            else -> Regex("^(abre|abrir|abreme|inicia|entra a|metete a)( la app| la aplicacion)?( de)? (.{2,30})$").find(t)
                ?.let { "abrir" to it.groupValues[4].removePrefix("el ").removePrefix("la ").trim() }
        }
    }

    // ---------- Respuesta del modelo sin internet ----------

    val localFunctions = setOf("tocar", "mantener_presionado", "deslizar", "escribir", "tecla_enter", "atras", "inicio",
        "abrir_app", "esperar", "terminar", "ver_pantalla")

    /** Saca la acción en JSON de lo que contestó el modelo local. Acepta texto alrededor y bloques ```json. */
    fun parseLocalAction(reply: String): org.json.JSONObject? {
        val start = reply.indexOf('{')
        val end = reply.lastIndexOf('}')
        if (start < 0 || end <= start) return null
        val json = try { org.json.JSONObject(reply.substring(start, end + 1)) } catch (e: org.json.JSONException) { return null }
        val name = json.optString("funcion").ifBlank { json.optString("accion") }.trim().lowercase()
            .replace('á', 'a').replace(' ', '_')
        if (name !in localFunctions) return null
        json.put("funcion", name)
        if (json.has("delicada") && !json.has("accion_delicada")) json.put("accion_delicada", json.optBoolean("delicada"))
        return json
    }

    // ---------- Varias claves, cuota y pasos fáciles ----------

    /** Acepta una o varias claves separadas por espacios, comas o renglones. */
    fun splitKeys(raw: String): List<String> {
        val many = raw.split(Regex("[\\s,;]+")).map { cleanKey(it) }.filter { keyLooksComplete(it) }.distinct()
        if (many.isNotEmpty()) return many
        return listOf(cleanKey(raw)).filter { keyLooksComplete(it) }
    }

    /** "limit: 0" = ese modelo no tiene capa gratis para tu cuenta; cambiar de clave no ayuda. */
    fun modelNotFree(errorBody: String): Boolean = errorBody.contains("limit: 0")

    /** Captura solo cuando el texto no alcanza: pocos elementos, la IA la pidió, o ya falló dos veces seguidas. */
    fun wantsImage(elements: Int, asked: Boolean, recentFails: Int): Boolean = asked || elements < 3 || recentFails >= 2

    /** Paso fácil = sin captura, pantalla sencilla y el paso anterior salió bien. Ahí basta Flash-Lite. */
    fun easyStep(step: Int, withImage: Boolean, elements: Int, lastFailed: Boolean): Boolean =
        step > 1 && !withImage && elements <= 40 && !lastFailed

    /** Cuántos de los últimos pasos fallaron seguidos. */
    fun recentFails(history: List<String>): Int = history.takeLastWhile { "falló" in it || "no encontr" in it }.size

    // ---------- Palabra para despertarla ----------

    const val WAKE_PHRASE = "oye joya"

    fun isWake(heard: String): Boolean {
        val t = plain(heard).replace(Regex("[^a-z ]"), " ").replace(Regex("\\s+"), " ").trim()
        return t == WAKE_PHRASE || t.endsWith(" $WAKE_PHRASE")
    }

    // ---------- Repetir, atajos y WhatsApp ----------

    /** Minúsculas, sin acentos ni signos, espacios simples. */
    fun words(s: String): String = plain(s).replace(Regex("[^a-z0-9ñ ]+"), " ").replace(Regex("\\s+"), " ").trim()

    private val please = Regex("\\s*(por favor|porfa|plis)$")
    private val repeatRx = Regex("^(repite|repitelo|repite lo ultimo|repite eso|repite la ultima|otra vez|hazlo otra vez|haz lo mismo|vuelve a hacerlo|lo mismo)$")
    private val saveRx = Regex("^(guarda|graba|guardar|crea)( esto| eso| lo ultimo| la ultima)?( como)?( el| un| mi)? atajo (.+)$")
    private val saveAsRx = Regex("^(guarda|graba) (esto|eso|lo ultimo|la ultima) como (.+)$")
    private val deleteRx = Regex("^(borra|elimina|quita)( el| mi)? atajo (.+)$")
    private val runRx = Regex("^(haz |usa |corre |abre )?(el |mi )?atajo (.+)$")

    /** «repite lo último», «guarda esto como café», «borra el atajo café», «atajo café». Null si no es eso. */
    fun memoryCommand(said: String): Pair<String, String?>? {
        val t = words(said).replace(please, "").trim()
        if (t.isEmpty()) return null
        if (repeatRx.matches(t)) return "repetir" to null
        saveAsRx.find(t)?.let { return "guardar" to it.groupValues[3].trim() }
        saveRx.find(t)?.let { return "guardar" to it.groupValues[5].trim() }
        deleteRx.find(t)?.let { return "borrar" to it.groupValues[3].trim() }
        runRx.find(t)?.let { return "atajo" to it.groupValues[3].trim() }
        return null
    }

    private val secretWords = Regex("(contrasen|password|\\bclave\\b|\\bnip\\b|\\bpin\\b|codigo|cvv|tarjeta|token)")

    /** No se guardan atajos que parezcan llevar contraseñas, códigos o datos de tarjeta. */
    fun looksSecret(text: String): Boolean = secretWords.containsMatchIn(words(text))

    fun isWhatsApp(pkg: String?) = pkg == "com.whatsapp" || pkg == "com.whatsapp.w4b"

    fun isSendLabel(label: String?): Boolean {
        val t = words(label ?: "")
        return t == "enviar" || t == "send" || t == "mandar" || t.startsWith("enviar ") || t.startsWith("send ")
    }
}
