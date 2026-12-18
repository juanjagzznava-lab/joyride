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
    private lateinit var modeStatus: TextView
    private lateinit var localStatus: TextView
    private lateinit var localButton: Button
    private lateinit var dataToggle: Button
    private lateinit var gpuToggle: Button
    private lateinit var voskStatus: TextView
    private lateinit var voskButton: Button
    private lateinit var wakeToggle: Button
    private lateinit var arrowToggle: Button
    private lateinit var speakToggle: Button
    private lateinit var openToggle: Button
    private lateinit var assistantStatus: TextView
    private lateinit var chargingToggle: Button
    private lateinit var idleToggle: Button
    private lateinit var memoryView: TextView
    private val ticker = android.os.Handler(android.os.Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refresh(); ticker.postDelayed(this, 2000) }
    }

    private val askNotify = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startWake() }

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
        add(label("Joy maneja tu celular. Con internet piensa con Gemini (tu clave gratis); sin internet, con un modelo dentro del celular. Lo sencillo (abrir apps, volumen, foto, linterna) lo hace al instante. Antes de enviar, pagar, borrar o confirmar algo, te pide permiso.", 14f, color = 0xFFBBBBBB.toInt()))

        add(label("1. ¿Cómo piensa Joy?", 18f, bold = true), 24)
        modeStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(modeStatus, 0)
        add(button("Automático (recomendado)") { JoySettings.setMode(this, JoySettings.AUTO); refresh() })
        add(button("Solo con internet (Gemini)") { JoySettings.setMode(this, JoySettings.ONLINE); refresh() })
        add(button("Solo sin internet (en el celular)") { JoySettings.setMode(this, JoySettings.OFFLINE); refresh() })

        add(label("2. Tus claves de Gemini (con internet)", 18f, bold = true), 24)
        keyStatus = label("", 14f, color = 0xFFBBBBBB.toInt()).apply { setTextIsSelectable(true) }
        add(keyStatus, 0)
        add(button("Sacar mi clave gratis en AI Studio") {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/apikey")))
        })
        add(label("Puedes pegar varias claves, una por renglón. Si una se queda sin cuota, Joy sigue con la siguiente. Solo ayuda si cada clave es de un proyecto distinto en AI Studio.", 13f, color = 0xFF8A8A8E.toInt()))
        keyInput = field("Pega aquí tu clave (o varias)", InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD).apply { minLines = 2 }
        add(keyInput)
        add(button("Guardar y probar", primary = true) { saveKey() })
        add(button("Borrar mis claves") {
            GeminiKey.clear(this)
            refresh()
            toast("Borré las claves de este celular.")
        })

        add(label("3. Sin internet", 18f, bold = true), 24)
        add(label("Modelo Gemma 4 de Google (gratis, ${LocalModel.SIZE_TEXT}). Se baja una vez, de preferencia con Wi-Fi y cargando. Sirve para órdenes sencillas; es más lento que Gemini y calienta el celular.", 13f, color = 0xFF8A8A8E.toInt()))
        localStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(localStatus, 0)
        localButton = button("") {
            when (LocalModel.download.status(this).state) {
                JoyDownload.State.DONE -> { LocalModel.delete(this); toast("Borré el modelo sin internet.") }
                JoyDownload.State.DOWNLOADING, JoyDownload.State.PAUSED -> { LocalModel.delete(this); toast("Cancelé la descarga.") }
                else -> { LocalModel.download.start(this, JoySettings.mobileData(this)); toast("Bajando el modelo. Puedes salir de la app.") }
            }
            refresh()
        }
        add(localButton)
        dataToggle = button("") { JoySettings.setMobileData(this, !JoySettings.mobileData(this)); refresh() }
        add(dataToggle)
        gpuToggle = button("") { LocalModel.setUseGpu(this, !LocalModel.useGpu(this)); refresh() }
        add(gpuToggle)

        add(label("4. Controles", 18f, bold = true), 24)
        controlsStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(controlsStatus, 0)
        add(button("Abrir Accesibilidad") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) })
        add(button("Permitir ajustes restringidos (si no te deja)") {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
        })

        add(label("5. Hablarle", 18f, bold = true), 24)
        add(label("Toca el botón 🎤 flotante o di «Oye Joya» (pronunciado en español) y luego qué quieres. Di «para» o «detente» para pararla. Solo con la pantalla prendida y desbloqueada.", 14f, color = 0xFFBBBBBB.toInt()))
        micStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(micStatus, 0)
        add(button("Dar permiso de micrófono") { askMic.launch(android.Manifest.permission.RECORD_AUDIO) })
        micToggle = button("") {
            GeminiMic.setEnabled(this, !GeminiMic.enabled(this))
            refresh()
        }
        add(micToggle)
        voskStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(voskStatus)
        voskButton = button("") {
            when (JoyVosk.download.status(this).state) {
                JoyDownload.State.DOWNLOADING, JoyDownload.State.PAUSED -> { JoyVosk.delete(this); toast("Cancelé la descarga.") }
                else -> if (JoyVosk.ready(this)) {
                    JoySettings.setWake(this, false); JoyWakeService.stop(this); JoyVosk.delete(this); toast("Borré la voz sin internet.")
                } else { JoyVosk.download.start(this, true); toast("Bajando la voz sin internet (${JoyVosk.SIZE_TEXT}).") }
            }
            refresh()
        }
        add(voskButton)
        wakeToggle = button("") {
            if (JoySettings.wake(this)) {
                JoySettings.setWake(this, false); JoyWakeService.stop(this); refresh()
            } else when {
                !JoyVosk.ready(this) -> toast("Primero baja la voz sin internet (botón de arriba).")
                checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) != android.content.pm.PackageManager.PERMISSION_GRANTED ->
                    askMic.launch(android.Manifest.permission.RECORD_AUDIO)
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED ->
                    askNotify.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                else -> startWake()
            }
        }
        add(wakeToggle)
        chargingToggle = button("") {
            JoySettings.setWakeChargingOnly(this, !JoySettings.wakeChargingOnly(this)); JoyWakeService.settingsChanged(); refresh()
        }
        add(chargingToggle)
        idleToggle = button("") {
            val choices = JoySettings.IDLE_CHOICES
            val now = choices.indexOf(JoySettings.wakeIdleMin(this))
            JoySettings.setWakeIdleMin(this, choices[(now + 1) % choices.size]); JoyWakeService.settingsChanged(); refresh()
        }
        add(idleToggle)
        arrowToggle = button("") { JoySettings.setArrow(this, !JoySettings.arrow(this)); refresh() }
        add(arrowToggle)
        speakToggle = button("") { JoySettings.setSpeak(this, !JoySettings.speak(this)); refresh() }
        add(speakToggle)

        add(label("Abrir a Joy sin tocar la pantalla", 16f, bold = true), 16)
        add(label("• Di «Ok Google, abre Joy escucha»: se abre y te escucha de una vez.\n• O hazla tu asistente: Ajustes > Aplicaciones > Aplicaciones predeterminadas > Asistente digital > Joyride Gemini. Luego en Funciones avanzadas > Botón lateral > Mantener presionado, elige Asistente digital. Ojo: así «Ok Google» deja de abrirse con el botón.", 13f, color = 0xFF8A8A8E.toInt()))
        assistantStatus = label("", 14f, color = 0xFFBBBBBB.toInt())
        add(assistantStatus)
        add(button("Abrir apps predeterminadas") {
            try { startActivity(Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS)) }
            catch (e: Exception) { startActivity(Intent(Settings.ACTION_SETTINGS)) }
        })
        openToggle = button("") { JoySettings.setListenOnOpen(this, !JoySettings.listenOnOpen(this)); refresh() }
        add(openToggle)

        add(label("6. O escríbelo aquí", 18f, bold = true), 24)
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
        add(label("7. Atajos e historial", 18f, bold = true), 24)
        add(label("Después de una tarea, di «guarda esto como café». Luego di «café» (o «atajo café») y Joy repite los pasos; si algo cambió en la pantalla, la IA termina. Di «repite lo último» para hacer otra vez lo anterior. «Borra el atajo café» lo quita. Los pasos de enviar, pagar o borrar te vuelven a pedir Sí. No guarda contraseñas ni códigos. Todo se queda solo en este celular.", 13f, color = 0xFF8A8A8E.toInt()))
        memoryView = label("", 13f, color = 0xFFBBBBBB.toInt())
        add(memoryView)
        add(button("Borrar historial") { JoyMemory.clearHistory(this); refresh(); toast("Borré el historial.") })
        add(button("Borrar todos los atajos") { JoyMemory.clearShortcuts(this); refresh(); toast("Borré los atajos.") })
        add(label("Ojo: con internet, en la capa gratis Google puede usar lo que mandas (el texto de tu pantalla, a veces una captura, y tus instrucciones) para mejorar sus productos. No la uses con cosas privadas. Sin internet, nada sale del celular.", 12f, color = 0xFF8A8A8E.toInt()), 24)

        setContentView(ScrollView(this).apply { setBackgroundColor(Color.BLACK); addView(column) })
        maybeAskMic(intent)
        if (savedInstanceState == null) maybeListenOnOpen(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        maybeAskMic(intent)
        maybeListenOnOpen(intent)
    }

    /** «Ok Google, abre Joyride Gemini»: si lo prendiste, empieza a escucharte al abrir. */
    private fun maybeListenOnOpen(intent: Intent?) {
        if (intent?.action != Intent.ACTION_MAIN || !JoySettings.listenOnOpen(this)) return
        if (SkydiveWindows.instance == null) return
        GeminiMic.listen()
    }

    private fun maybeAskMic(intent: Intent?) {
        if (intent?.getBooleanExtra(ASK_MIC, false) == true) {
            intent.removeExtra(ASK_MIC)
            askMic.launch(android.Manifest.permission.RECORD_AUDIO)
        }
    }

    override fun onResume() {
        super.onResume()
        ticker.post(tick)
    }

    override fun onPause() {
        ticker.removeCallbacks(tick)
        super.onPause()
    }

    private fun startWake() {
        JoySettings.setWake(this, true)
        if (!JoyWakeService.start(this)) { JoySettings.setWake(this, false); toast("Android no dejó prender «Oye Joya».") }
        else toast("Listo. Di «Oye Joya» con la pantalla prendida.")
        refresh()
    }

    private var unpacking = false

    private fun pct(st: JoyDownload.Status) = if (st.percent > 0) " ${st.percent}%" else ""

    private fun refresh() {
        modeStatus.text = "Ahora: " + JoySettings.modeName(this)
        val keys = GeminiKey.loadAll(this)
        keyStatus.text = when {
            keys.isEmpty() -> "Todavía no tienes claves guardadas."
            else -> "${if (keys.size == 1) "1 clave guardada" else "${keys.size} claves guardadas"} y cifradas en este celular." +
                (GeminiKey.model(this)?.let { "\nModelo: $it" } ?: "") + (GeminiKey.liteModel(this)?.let { "\nPasos fáciles: $it" } ?: "")
        }
        val local = LocalModel.download.status(this)
        localStatus.text = when (local.state) {
            JoyDownload.State.DONE -> "Modelo sin internet: listo."
            JoyDownload.State.DOWNLOADING -> "Bajando el modelo…${pct(local)}"
            JoyDownload.State.PAUSED -> "Descarga en pausa${pct(local)} (espera Wi-Fi o señal)."
            JoyDownload.State.FAILED -> "La descarga falló. Vuelve a intentar."
            JoyDownload.State.MISSING -> "Modelo sin internet: no lo has bajado."
        }
        localButton.text = when (local.state) {
            JoyDownload.State.DONE -> "Borrar el modelo sin internet"
            JoyDownload.State.DOWNLOADING, JoyDownload.State.PAUSED -> "Cancelar la descarga"
            else -> "Bajar el modelo sin internet (${LocalModel.SIZE_TEXT})"
        }
        dataToggle.text = if (JoySettings.mobileData(this)) "Bajar también con datos: sí" else "Bajar solo con Wi-Fi: sí"
        gpuToggle.text = if (LocalModel.useGpu(this)) "Usar GPU (experimental): sí" else "Usar GPU (experimental): no"
        controlsStatus.text = if (SkydiveWindows.instance != null) "Controles de Joyride Gemini: activos."
        else "Controles de Joyride Gemini: apagados. Ve a Accesibilidad > Apps instaladas y actívalos."
        val micOk = checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED
        micStatus.text = if (micOk) "Permiso de micrófono: dado." else "Permiso de micrófono: falta."
        micToggle.text = if (GeminiMic.enabled(this)) "Ocultar el botón 🎤 flotante" else "Mostrar el botón 🎤 flotante"
        val vosk = JoyVosk.download.status(this)
        if (!JoyVosk.ready(this) && vosk.state == JoyDownload.State.DONE && !unpacking) {
            unpacking = true
            Thread { JoyVosk.unpackIfNeeded(this); runOnUiThread { unpacking = false; refresh() } }.start()
        }
        voskStatus.text = when {
            JoyVosk.ready(this) -> "Voz sin internet: lista."
            unpacking -> "Preparando la voz sin internet…"
            vosk.state == JoyDownload.State.DOWNLOADING -> "Bajando la voz sin internet…${pct(vosk)}"
            vosk.state == JoyDownload.State.PAUSED -> "Descarga de la voz en pausa${pct(vosk)}."
            vosk.state == JoyDownload.State.FAILED -> "La descarga de la voz falló. Vuelve a intentar."
            else -> "Voz sin internet: falta (sirve para «Oye Joya» y para hablarle sin internet)."
        }
        voskButton.text = when {
            vosk.state == JoyDownload.State.DOWNLOADING || vosk.state == JoyDownload.State.PAUSED -> "Cancelar la descarga de la voz"
            JoyVosk.ready(this) -> "Borrar la voz sin internet"
            else -> "Bajar la voz sin internet (${JoyVosk.SIZE_TEXT})"
        }
        wakeToggle.text = if (JoySettings.wake(this)) "«Oye Joya»: prendido (tocar para apagar)" else "«Oye Joya»: apagado (tocar para prender)"
        val idle = JoySettings.wakeIdleMin(this)
        chargingToggle.text = if (JoySettings.wakeChargingOnly(this)) "«Oye Joya» solo cargando: sí" else "«Oye Joya» solo cargando: no"
        idleToggle.text = if (idle == 0) "Pausar «Oye Joya» sin uso: nunca" else "Pausar «Oye Joya» tras $idle min sin uso"
        speakToggle.text = if (JoySettings.speak(this)) "Joy habla en voz alta: sí" else "Joy habla en voz alta: no"
        openToggle.text = if (JoySettings.listenOnOpen(this)) "Escuchar al abrir esta app: sí" else "Escuchar al abrir esta app: no"
        val roles = getSystemService(android.app.role.RoleManager::class.java)
        val isAssistant = try { roles?.isRoleHeld(android.app.role.RoleManager.ROLE_ASSISTANT) == true } catch (e: Exception) { false }
        assistantStatus.text = if (isAssistant) "Joy es tu asistente digital." else "Joy no es tu asistente digital (opcional)."
        val names = JoyMemory.shortcutNames(this)
        val recent = JoyMemory.history(this).take(5)
        memoryView.text = (if (names.isEmpty()) "Atajos: ninguno todavía." else "Atajos: " + names.joinToString(", ")) +
            "\n" + (if (recent.isEmpty()) "Historial: vacío." else "Lo último:\n" + recent.joinToString("\n") { "• ${it.task.take(60)}${if (it.ok) "" else " (no terminó)"}" })
        arrowToggle.text = if (JoySettings.arrow(this)) "Flecha que marca dónde toca: sí" else "Flecha que marca dónde toca: no"
    }

    private fun toast(s: String) = Toast.makeText(this, s, Toast.LENGTH_LONG).show()

    private fun saveKey() {
        val keys = GeminiPolicy.splitKeys(keyInput.text.toString())
        if (keys.isEmpty()) return toast("Esa clave se ve incompleta. Cópiala completa desde AI Studio.")
        GeminiKey.save(this, keys)
        keyInput.setText("")
        keyStatus.text = "Probando…"
        Thread {
            val message = try {
                val body = JSONObject().put("contents", JSONArray().put(JSONObject().put("role", "user")
                    .put("parts", JSONArray().put(JSONObject().put("text", "Responde solo: OK")))))
                GeminiClient(this, keys) { s -> runOnUiThread { keyStatus.text = s } }.generate(body, { false })
                if (keys.size == 1) "La clave funciona." else "Funciona. Guardé ${keys.size} claves."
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
        val ax = SkydiveWindows.instance ?: return toast("Primero activa los Controles de Joyride Gemini (paso 4).")
        logView.text = ""
        val started = JoyStart.go(ax, task, say = { toast(it); logView.append("• $it\n") }) { line -> logView.append("• $line\n") }
        if (started) moveTaskToBack(true)
    }
}
