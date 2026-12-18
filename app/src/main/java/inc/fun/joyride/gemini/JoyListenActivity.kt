package inc.`fun`.joyride.gemini

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import inc.`fun`.joyride.skydive.SkydiveWindows

/**
 * Pantalla invisible para «Ok Google, abre Joy escucha», el botón lateral (si Joy es tu asistente digital)
 * o el botón de los audífonos: empieza a escucharte y se cierra.
 */
class JoyListenActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (SkydiveWindows.instance == null) {
            Toast.makeText(this, "Primero activa los Controles de Joyride Gemini.", Toast.LENGTH_LONG).show()
            startActivity(Intent(this, GeminiActivity::class.java))
            finish()
            return
        }
        GeminiMic.listen()
        window.decorView.postDelayed({ finish() }, 300)
    }
}
