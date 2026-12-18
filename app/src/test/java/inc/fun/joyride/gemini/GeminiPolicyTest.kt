package inc.`fun`.joyride.gemini

import org.junit.Assert.*
import org.junit.Test

class GeminiPolicyTest {
    @Test fun riskyButtonsNeedApproval() {
        for (label in listOf("Enviar", "Envía", "Send", "Pagar ahora", "Comprar", "Eliminar chat", "Confirmar pedido", "Aceptar"))
            assertTrue(label, GeminiPolicy.risky(label))
    }

    @Test fun ordinaryLabelsDoNot() {
        for (label in listOf("Calle 5", "Buscar", "Atrás", "Chats", "Recall", "Compartimiento", null, ""))
            assertFalse(label.toString(), GeminiPolicy.risky(label))
    }

    @Test fun protectedAppsAreBlocked() {
        assertTrue(GeminiPolicy.blockedApp("com.android.settings"))
        assertTrue(GeminiPolicy.blockedApp("com.android.vending"))
        assertTrue(GeminiPolicy.blockedApp("com.google.android.permissioncontroller"))
        assertFalse(GeminiPolicy.blockedApp("com.whatsapp"))
        assertFalse(GeminiPolicy.blockedApp(null))
    }

    @Test fun scaleMapsBothWays() {
        assertEquals(540f, GeminiPolicy.toPx(500, 1080), 0.01f)
        assertEquals(1080f, GeminiPolicy.toPx(2000, 1080), 0.01f)
        assertEquals(500, GeminiPolicy.toScale(540, 1080))
        assertEquals(0, GeminiPolicy.toScale(10, 0))
    }

    @Test fun plainIgnoresAccents() {
        assertEquals("camara", GeminiPolicy.plain(" Cámara "))
    }

    @Test fun retryDelayIsRead() {
        assertEquals(23, GeminiPolicy.retryDelaySeconds("{\"retryDelay\": \"23s\"}"))
        assertEquals(20, GeminiPolicy.retryDelaySeconds("nada"))
        assertEquals(60, GeminiPolicy.retryDelaySeconds("\"retryDelay\":\"300s\""))
    }

    @Test fun keyCleanupAcceptsBothFormats() {
        val aq = "AQ.Ab8RN6Ixx_yy-zz.0123456789abcdefghijKLMNOP_qrstuvwxy"
        assertEquals(aq, GeminiPolicy.cleanKey("  $aq\n"))
        assertEquals(aq, GeminiPolicy.cleanKey("\u201C$aq\u201D"))
        assertEquals(aq, GeminiPolicy.cleanKey("\u200B$aq "))
        assertEquals(aq, GeminiPolicy.cleanKey("https://x.googleapis.com/v1beta/models?key=$aq"))
        assertTrue(GeminiPolicy.keyLooksComplete(aq))
        val classic = "AIzaSyA1234567890abcdefghijklmnopqrstuv"
        assertEquals(classic, GeminiPolicy.cleanKey("'$classic'"))
        assertTrue(GeminiPolicy.keyLooksComplete(classic))
        assertFalse(GeminiPolicy.keyLooksComplete("AQ.corta"))
        assertFalse(GeminiPolicy.keyLooksComplete("AQ.conacentoáéíóú12345678"))
    }

    @Test fun authErrorsAreRecognized() {
        val aqError = """{"error":{"code":401,"status":"UNAUTHENTICATED","details":[{"reason":"ACCESS_TOKEN_TYPE_UNSUPPORTED"}]}}"""
        assertTrue(GeminiPolicy.isAuthError(401, aqError))
        assertEquals("ACCESS_TOKEN_TYPE_UNSUPPORTED", GeminiPolicy.errorReason(aqError))
        assertTrue(GeminiPolicy.isAuthError(400, """{"error":{"status":"INVALID_ARGUMENT","details":[{"reason":"API_KEY_INVALID"}]}}"""))
        assertFalse(GeminiPolicy.isAuthError(404, """{"error":{"status":"NOT_FOUND"}}"""))
        assertFalse(GeminiPolicy.isAuthError(429, """{"error":{"status":"RESOURCE_EXHAUSTED"}}"""))
        assertEquals("NOT_FOUND", GeminiPolicy.errorReason("""{"error":{"code":404,"status":"NOT_FOUND"}}"""))
        assertNull(GeminiPolicy.errorReason("nada"))
    }

    @Test fun stopCommands() {
        for (s in listOf("para", "Para.", "Detente", "Joy, para", "ya para", "Alto", "cancela", "stop", "para por favor"))
            assertTrue(s, GeminiPolicy.isStopCommand(s))
        for (s in listOf("abre YouTube para ver recetas", "para qué sirve esto", "manda un mensaje", "", "busca paracetamol"))
            assertFalse(s, GeminiPolicy.isStopCommand(s))
    }

    @Test fun directCommands() {
        assertEquals("abrir" to "whatsapp", GeminiPolicy.direct("Abre WhatsApp"))
        assertEquals("abrir" to "camara", GeminiPolicy.direct("abre la cámara"))
        assertEquals("abrir" to "youtube", GeminiPolicy.direct("Joy, abre la app de YouTube por favor"))
        assertEquals("atras" to null, GeminiPolicy.direct("Atrás"))
        assertEquals("inicio" to null, GeminiPolicy.direct("ve al inicio"))
        assertEquals("foto" to null, GeminiPolicy.direct("Tómame una foto"))
        assertEquals("captura" to null, GeminiPolicy.direct("toma captura de pantalla"))
        assertEquals("volumen_mas" to null, GeminiPolicy.direct("sube el volumen"))
        assertEquals("linterna" to "on", GeminiPolicy.direct("prende la linterna"))
        assertNull(GeminiPolicy.direct("abre WhatsApp y mándale hola a Juan"))
        assertNull(GeminiPolicy.direct("busca recetas de pozole en YouTube"))
        assertNull(GeminiPolicy.direct(""))
    }

    @Test fun localActionParsing() {
        val a = GeminiPolicy.parseLocalAction("Claro:\n```json\n{\"funcion\": \"tocar\", \"elemento\": 4, \"motivo\": \"abrir chat\", \"delicada\": false}\n```")
        assertNotNull(a)
        assertEquals("tocar", a!!.getString("funcion"))
        assertEquals(4, a.getInt("elemento"))
        assertFalse(a.getBoolean("accion_delicada"))
        assertEquals("abrir_app", GeminiPolicy.parseLocalAction("{\"accion\":\"abrir_app\",\"nombre\":\"YouTube\"}")!!.getString("funcion"))
        assertNull(GeminiPolicy.parseLocalAction("no sé"))
        assertNull(GeminiPolicy.parseLocalAction("{\"funcion\":\"borrar_todo\"}"))
        assertNull(GeminiPolicy.parseLocalAction("{roto"))
    }

    @Test fun severalKeys() {
        val a = "AIzaSyA1234567890abcdefghijklmnopqrstuv"
        val b = "AQ.Ab8RN6Ixx_yy-zz.0123456789abcdefghijKLMNOP_qrstuvwxy"
        assertEquals(listOf(a, b), GeminiPolicy.splitKeys("$a\n$b"))
        assertEquals(listOf(a, b), GeminiPolicy.splitKeys(" $a , $b ,$a"))
        assertEquals(listOf(a), GeminiPolicy.splitKeys("\u201C$a\u201D"))
        assertEquals(emptyList<String>(), GeminiPolicy.splitKeys("corta"))
    }

    @Test fun imageAndEasySteps() {
        assertFalse(GeminiPolicy.wantsImage(20, asked = false, recentFails = 0))
        assertTrue(GeminiPolicy.wantsImage(2, asked = false, recentFails = 0))
        assertTrue(GeminiPolicy.wantsImage(20, asked = true, recentFails = 0))
        assertTrue(GeminiPolicy.wantsImage(20, asked = false, recentFails = 2))
        assertFalse(GeminiPolicy.easyStep(1, false, 10, false))
        assertTrue(GeminiPolicy.easyStep(3, false, 10, false))
        assertFalse(GeminiPolicy.easyStep(3, true, 10, false))
        assertFalse(GeminiPolicy.easyStep(3, false, 10, true))
        assertEquals(2, GeminiPolicy.recentFails(listOf("toqué A", "tocar falló: x", "no encontré la app «x»")))
        assertEquals(0, GeminiPolicy.recentFails(listOf("toqué A")))
        assertTrue(GeminiPolicy.modelNotFree("Quota exceeded ... limit: 0, model: x"))
    }

    @Test fun wakePhrase() {
        assertTrue(GeminiPolicy.isWake("oye joya"))
        assertTrue(GeminiPolicy.isWake("Oye, Joya"))
        assertFalse(GeminiPolicy.isWake("oye"))
        assertFalse(GeminiPolicy.isWake("[unk]"))
        assertFalse(GeminiPolicy.isWake(""))
    }

    @Test fun memoryCommands() {
        assertEquals("repetir" to null, GeminiPolicy.memoryCommand("Repite lo último"))
        assertEquals("repetir" to null, GeminiPolicy.memoryCommand("otra vez, por favor"))
        assertEquals("guardar" to "cafe", GeminiPolicy.memoryCommand("Guarda esto como café"))
        assertEquals("guardar" to "mama", GeminiPolicy.memoryCommand("guarda como atajo mamá"))
        assertEquals("borrar" to "cafe", GeminiPolicy.memoryCommand("borra el atajo café"))
        assertEquals("atajo" to "cafe", GeminiPolicy.memoryCommand("Atajo café"))
        assertEquals(null, GeminiPolicy.memoryCommand("abre WhatsApp"))
        assertTrue(GeminiPolicy.looksSecret("escribe mi contraseña"))
        assertTrue(GeminiPolicy.looksSecret("pon el PIN 1234"))
        assertFalse(GeminiPolicy.looksSecret("manda hola a mamá"))
        assertTrue(GeminiPolicy.isSendLabel("Enviar"))
        assertFalse(GeminiPolicy.isSendLabel("Enviado"))
        assertTrue(GeminiPolicy.isWhatsApp("com.whatsapp"))
    }
}
