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
}
