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
}
