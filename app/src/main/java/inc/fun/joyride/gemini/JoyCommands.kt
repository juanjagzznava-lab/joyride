package inc.`fun`.joyride.gemini

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.content.pm.ResolveInfo
import android.graphics.Path
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import android.accessibilityservice.GestureDescription
import android.os.Handler
import android.os.Looper
import inc.`fun`.joyride.skydive.SkydiveWindows

/** Órdenes rápidas: se hacen al instante, sin internet y sin preguntarle a ninguna IA. */
internal object JoyCommands {
    private val main = Handler(Looper.getMainLooper())

    /** Busca una app instalada por su nombre (sin acentos ni mayúsculas). */
    fun findApp(ax: SkydiveWindows, name: String): ResolveInfo? {
        val pm = ax.packageManager
        val wanted = GeminiPolicy.plain(name)
        if (wanted.length < 2) return null
        val apps = pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        return apps.firstOrNull { GeminiPolicy.plain(it.loadLabel(pm).toString()) == wanted }
            ?: apps.firstOrNull { GeminiPolicy.plain(it.loadLabel(pm).toString()).startsWith(wanted) }
            ?: apps.firstOrNull { GeminiPolicy.plain(it.loadLabel(pm).toString()).contains(wanted) }
    }

    /**
     * Si la frase es una orden rápida, la hace y regresa true (el resultado llega por [say]).
     * Si no lo es (o no encontró la app), regresa false para que la maneje la IA.
     */
    fun run(ax: SkydiveWindows, said: String, say: (String) -> Unit): Boolean {
        val (kind, arg) = GeminiPolicy.direct(said) ?: return false
        when (kind) {
            "atras" -> { ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK); say("Atrás.") }
            "inicio" -> { ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME); say("Listo, en inicio.") }
            "recientes" -> { ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_RECENTS); say("Apps recientes.") }
            "notificaciones" -> { ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_NOTIFICATIONS); say("Tus notificaciones.") }
            "captura" -> main.postDelayed({
                val ok = ax.performGlobalAction(AccessibilityService.GLOBAL_ACTION_TAKE_SCREENSHOT)
                say(if (ok) "Tomé la captura." else "No pude tomar la captura.")
            }, 1200)
            "volumen_mas", "volumen_menos", "silencio" -> {
                val audio = ax.getSystemService(AudioManager::class.java)
                val dir = when (kind) { "volumen_mas" -> AudioManager.ADJUST_RAISE; "volumen_menos" -> AudioManager.ADJUST_LOWER; else -> AudioManager.ADJUST_MUTE }
                try {
                    repeat(if (kind == "silencio") 1 else 2) { audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, dir, AudioManager.FLAG_SHOW_UI) }
                    say(when (kind) { "volumen_mas" -> "Subí el volumen."; "volumen_menos" -> "Bajé el volumen."; else -> "Silencié el sonido." })
                } catch (e: SecurityException) { say("Android no me dejó cambiar el volumen.") }
            }
            "linterna" -> {
                val cams = ax.getSystemService(CameraManager::class.java)
                val id = try {
                    cams.cameraIdList.firstOrNull { cams.getCameraCharacteristics(it).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true }
                } catch (e: Exception) { null }
                if (id == null) say("No encontré la linterna.") else try {
                    cams.setTorchMode(id, arg == "on")
                    say(if (arg == "on") "Prendí la linterna." else "Apagué la linterna.")
                } catch (e: Exception) { say("No pude usar la linterna (la cámara puede estar ocupada).") }
            }
            "foto" -> takePhoto(ax, say)
            "abrir" -> {
                val app = findApp(ax, arg.orEmpty()) ?: return false
                val pkg = app.activityInfo.packageName
                val name = app.loadLabel(ax.packageManager).toString()
                if (GeminiPolicy.blockedApp(pkg) || pkg == ax.packageName) { say("Por seguridad no abro «$name»."); return true }
                val intent = ax.packageManager.getLaunchIntentForPackage(pkg)?.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) ?: return false
                try { ax.startActivity(intent); say("Abrí $name.") } catch (e: RuntimeException) { say("No pude abrir $name.") }
            }
            else -> return false
        }
        return true
    }

    private val shutterWords = Regex("(?iu)(tomar foto|tomar fotograf|tomar imagen|capturar|obturador|disparador|shutter|take (a )?(photo|picture)|capture)")

    /** Abre la cámara de fotos y toca el botón de disparar (si lo encuentra; si no, te deja la cámara lista). */
    private fun takePhoto(ax: SkydiveWindows, say: (String) -> Unit) {
        val intent = Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try { ax.startActivity(intent) } catch (e: RuntimeException) { return say("No encontré la cámara.") }
        say("Abrí la cámara…")
        Thread({
            var shutter: AccessibilityNodeInfo? = null
            for (i in 0 until 8) {
                Thread.sleep(600)
                shutter = find(ax.rootInActiveWindow)
                if (shutter != null) break
            }
            val node = shutter ?: return@Thread say("Abrí la cámara. No encontré el botón de disparar; tócalo tú.")
            val r = Rect().also { node.getBoundsInScreen(it) }
            val pointer = JoyPointer(ax)
            pointer.show(r.exactCenterX(), r.exactCenterY(), "foto", waitMs = 600)
            val ok = node.performAction(AccessibilityNodeInfo.ACTION_CLICK) || tap(ax, r.exactCenterX(), r.exactCenterY())
            pointer.hide(300)
            say(if (ok) "Listo, tomé la foto." else "No pude tocar el botón; tómala tú.")
        }, "joy-foto").start()
    }

    private fun find(root: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        root ?: return null
        val queue = ArrayDeque<AccessibilityNodeInfo>().apply { add(root) }
        var seen = 0
        while (queue.isNotEmpty() && seen < 500) {
            val n = queue.removeFirst(); seen++
            val text = listOfNotNull(n.contentDescription, n.text, n.viewIdResourceName).joinToString(" ")
            if (n.isVisibleToUser && (n.isClickable || n.isLongClickable) && shutterWords.containsMatchIn(text)) return n
            for (i in 0 until n.childCount) n.getChild(i)?.let(queue::addLast)
        }
        return null
    }

    private fun tap(ax: SkydiveWindows, x: Float, y: Float): Boolean {
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 60)).build()
        return try { ax.dispatchGesture(gesture, null, null) } catch (e: RuntimeException) { false }
    }
}
