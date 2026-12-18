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
}
