package inc.`fun`.joyride.gemini

import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.speech.RecognizerIntent
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import inc.`fun`.joyride.skydive.SkydiveWindows
import org.json.JSONArray
import org.json.JSONObject

/** Pantalla principal de Joyride Gemini: clave, controles y la tarea. */
class GeminiActivity : ComponentActivity() {
    companion object {
        const val ASK_MIC = "pedir_micro"
    }

    private lateinit var micStatus: TextView
    private lateinit var micToggle: Button

    private val askMic = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        refresh()
        toast(if (ok) "Listo. Toca el botón 🎤 flotante y dile qué hacer." else "Sin el permiso de micrófono no puedo escucharte fuera de la app.")
    }
    private lateinit var keyStatus: TextView
    private lateinit var keyInput: EditText
    private lateinit var controlsStatus: TextView
    private lateinit var taskInput: EditText
    private lateinit var logView: TextView

    private val dictate = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val said = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!said.isNullOrBlank()) taskInput.setText(said)
    }

    private fun dp(v: Int) = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, v.toFloat(), resources.displayMetrics).toInt()

    private fun label(text: String, size: Float = 15f, bold: Boolean = false, color: Int = Color.WHITE) = TextView(this).apply {
        this.text = text
        textSize = size
        setTextColor(color)
        if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
        setPadding(0, dp(6), 0, dp(6))
    }

    private fun button(text: String, primary: Boolean = false, click: () -> Unit) = Button(this).apply {
        this.text = text
        isAllCaps = false
        setTextColor(if (primary) Color.BLACK else Color.WHITE)
        background = GradientDrawable().apply {
            cornerRadius = dp(22).toFloat()
            setColor(if (primary) 0xFF459DFF.toInt() else 0xFF2A2A2E.toInt())
        }
        setOnClickListener { click() }
    }

    private fun field(hint: String, type: Int) = EditText(this).apply {
        this.hint = hint
        inputType = type
        setTextColor(Color.WHITE)
        setHintTextColor(0xFF8A8A8E.toInt())
        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(0xFF1C1C1F.toInt()) }
        setPadding(dp(12), dp(10), dp(12), dp(10))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(40), dp(20), dp(40))
        }
        fun add(v: View, top: Int = 8) = column.addView(v, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT).apply { topMargin = dp(top) })

        add(label("Joyride Gemini", 28f, bold = true), 0)
        add(label("Joy maneja tu celular con Gemini de Google, usando tu propia clave gratis. Antes de enviar, pagar, borrar o confirmar algo, te pide permiso.", 14f, color = 0xFFBBBBBB.toInt()))

        add(label("1. Tu clave de Gemini", 18f, bold = true), 24)
        keyStatus = label("", 14f, color = 0xFFBBBBBB.toInt()).apply { setTextIsSelectable(true) }
        add(keyStatus, 0)
        add(button("Sacar mi clave gratis en AI Studio") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        })
        keyInput = field("Pega aquí tu clave", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        add(keyInput)
        add(button("Guardar y probar la clave", primary = true) { saveKey() })
        add(button("Borrar la clave") {
            GeminiKey.clear(this)
            refresh()
            toast("Borré la clave de este celular.")
        })

        add(label("2. Controles", 18f, bold = true), 24)
        controlsStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(controlsStatus, 0)
        add(button("Abrir Accesibilidad") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        add(button("Permitir ajustes restringidos (si no te deja)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })

        add(label("3. Hablarle con la pantalla prendida", 18f, bold = true), 24)
        add(label("Con los Controles activos aparece un botón 🎤 flotante a la orilla. Tócalo y di qué quieres que haga, desde cualquier app. Di «para» o «detente» para pararla. Solo escucha cuando lo tocas. Arrástralo para moverlo; déjalo presionado para abrir esta app.", 14f, color = 0xFFBBBBBB.toInt()))
        micStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(micStatus, 0)
        add(button("Dar permiso de micrófono") { askMic.launch(android.Manifest.permission.RECORD_AUDIO) })
        micToggle = button("") {
            GeminiMic.setEnabled(this, !GeminiMic.enabled(this))
            refresh()
        }
        add(micToggle)

        add(label("4. O escríbelo aquí", 18f, bold = true), 24)
        taskInput = field("Ej.: abre YouTube y busca recetas de pozole",
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES).apply {
            minLines = 2
            gravity = Gravity.TOP or Gravity.START
        }
        add(taskInput)
        add(button("Dictar") { startDictation() })
        add(button("Hacerlo", primary = true) { startTask() })
        add(button("Detener") { GeminiAgent.current?.stop(); toast("Detenido.") })
        logView = label("", 13f, color = 0xFF9A9A9E.toInt())
        add(logView, 16)
        add(label("Ojo: en la capa gratis, Google puede usar lo que mandas (capturas de tu pantalla y tus instrucciones) para mejorar sus productos. No la uses con cosas privadas.", 12f, color = 0xFF8A8A8E.toInt()), 24)

        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(column) })
        maybeAskMic(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        maybeAskMic(intent)
    }

    private fun maybeAskMic(intent: Intent?) {
        if (intent?.getBooleanExtra(ASK_MIC, false) == true) {
            intent.removeExtra(ASK_MIC)
            askMic.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun refresh() {
        keyStatus.text = if (GeminiKey.has(this)) {
            val model = GeminiKey.model(this)
            "Clave guardada y cifrada en este celular." + (model?.let { "\nModelo: $it" } ?: "")
        } else "Todavía no tienes clave guardada."
        controlsStatus.text = if (SkydiveWindows.instance != null) "Controles de Joyride Gemini: activos."
        else "Controles de Joyride Gemini: apagados. Ve a Accesibilidad > Apps instaladas y actívalos."
        val micOk = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        micStatus.text = if (micOk) "Permiso de micrófono: dado." else "Permiso de micrófono: falta."
        micToggle.text = if (GeminiMic.enabled(this)) "Ocultar el botón 🎤 flotante" else "Mostrar el botón 🎤 flotante"
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun saveKey() {
        val value = GeminiPolicy.cleanKey(keyInput.text.toString())
        if (!GeminiPolicy.keyLooksComplete(value)) return toast("Esa clave se ve incompleta. Cópiala completa desde AI Studio.")
        GeminiKey.save(this, value)
        keyInput.setText("")
        keyStatus.text = "Probando la clave…"
        Thread {
            val message = try {
                val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", "Responde solo: OK")))))
                GeminiClient(this, value) { s -> runOnUiThread { keyStatus.text = s } }.generate(body) { false }
                "La clave funciona."
            } catch (e: GeminiClient.Failure) {
                e.message ?: "No pude probar la clave."
            } catch (e: Exception) {
                "No pude probar la clave (${e.javaClass.simpleName})."
            }
            runOnUiThread {
                refresh()
                keyStatus.text = keyStatus.text.toString() + "\nPrueba: " + message
                toast(message)
            }
        }.start()
    }

    private fun startDictation() {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "es-MX")
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "¿Qué quieres que haga Joy?")
        try { dictate.launch(intent) } catch (e: Exception) { toast("No encontré el dictado de Google en tu celular.") }
    }

    private fun startTask() {
        val task = taskInput.text.toString().trim()
        if (task.isEmpty()) return toast("Escribe o dicta qué quieres que haga.")
        val key = GeminiKey.load(this) ?: return toast("Primero guarda tu clave de Gemini (paso 1).")
        val ax = SkydiveWindows.instance ?: return toast("Primero activa los Controles de Joyride Gemini (paso 2).")
        if (GeminiAgent.current != null) return toast("Joy ya está trabajando. Tócale Detener primero.")
        logView.text = ""
        GeminiAgent(ax, key, task) { line -> logView.append("• $line\n") }.start()
        moveTaskToBack(true)
    }
}
