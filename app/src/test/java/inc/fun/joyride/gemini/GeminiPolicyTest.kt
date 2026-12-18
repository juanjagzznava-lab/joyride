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
}
