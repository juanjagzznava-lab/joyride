package inc.`fun`.joyride.gemini

import android.os.Handler
import android.os.Looper
import inc.`fun`.joyride.skydive.SkydiveWindows

/** Una sola puerta para lo que le pides a Joy (por voz, por «Oye Joya» o escrito). */
internal object JoyStart {
    private val main = Handler(Looper.getMainLooper())

    /**
     * 1) «para/detente» la detiene. 2) Repetir, guardar, borrar o usar un atajo.
     * 3) Órdenes rápidas se hacen al instante, sin IA. 4) Lo demás va a Gemini (con internet)
     * o al modelo del celular (sin internet), según el modo. [say] siempre se llama en el hilo principal.
     */
    fun go(ax: SkydiveWindows, said: String, say: (String) -> Unit, log: (String) -> Unit = {}): Boolean {
        val show: (String) -> Unit = { s -> main.post { say(s) } }
        val tell: (String) -> Unit = { s -> show(s); JoyVoice.say(ax, s) }
        val running = GeminiAgent.current
        if (GeminiPolicy.isStopCommand(said)) {
            running?.stop()
            JoyVoice.stop()
            tell(if (running != null) "Listo, detuve a Joy." else "Joy no estaba haciendo nada.")
            return true
        }
        GeminiPolicy.memoryCommand(said)?.let { (kind, name) ->
            when (kind) {
                "guardar" -> { tell(save(ax, name.orEmpty())); return true }
                "borrar" -> {
                    tell(if (JoyMemory.deleteShortcut(ax, name.orEmpty())) "Borré el atajo «$name»." else "No tengo un atajo «$name».")
                    return true
                }
            }
            if (running != null) { tell("Joy ya está trabajando. Di «para» si quieres detenerla."); return false }
            val run = if (kind == "repetir") JoyMemory.last(ax) else JoyMemory.shortcut(ax, name.orEmpty())
            if (run == null) {
                tell(if (kind == "repetir") "Todavía no hay nada que repetir." else "No tengo un atajo «$name». Di «guarda esto como $name» después de una tarea.")
                return false
            }
            return again(ax, run, if (kind == "repetir") "Repito: “${run.task}”" else "Atajo «$name»", say, show, tell, log)
        }
        if (running != null) { tell("Joy ya está trabajando. Di «para» si quieres detenerla."); return false }
        JoyMemory.shortcut(ax, said)?.let { return again(ax, it, "Atajo «${said.trim()}»", say, show, tell, log) }
        if (JoyCommands.run(ax, said, tell)) {
            JoyMemory.add(ax, said, "orden rápida", emptyList(), true)
            return true
        }
        val engine = engine(ax) ?: run { tell(problem(ax)); return false }
        show(if (engine.offline) "Entendí: “$said” (sin internet)" else "Entendí: “$said”")
        GeminiAgent(ax, said, engine.offline, engine.keys, log).start()
        return true
    }

    private class Engine(val offline: Boolean, val keys: List<String>)

    /** Con qué piensa Joy ahora: Gemini (con internet y clave) o el modelo del celular. Null si no hay ninguno. */
    private fun engine(ax: SkydiveWindows): Engine? {
        val mode = JoySettings.mode(ax)
        val online = JoySettings.online(ax)
        val keys = GeminiKey.loadAll(ax)
        val local = mode == JoySettings.OFFLINE || (mode == JoySettings.AUTO && !(online && keys.isNotEmpty()))
        return when {
            local && LocalModel.ready(ax) -> Engine(true, emptyList())
            !local && keys.isNotEmpty() -> Engine(false, keys)
            else -> null
        }
    }

    private fun problem(ax: SkydiveWindows): String {
        val mode = JoySettings.mode(ax)
        return when {
            mode == JoySettings.OFFLINE -> "Falta bajar el modelo sin internet. Ábreme y bájalo en «Sin internet»."
            mode == JoySettings.AUTO && !JoySettings.online(ax) -> "No hay internet y no tienes el modelo sin internet. Bájalo en la app con Wi-Fi."
            else -> "Primero guarda tu clave de Gemini en la app (o baja el modelo sin internet)."
        }
    }

    private fun again(
        ax: SkydiveWindows, run: JoyMemory.Run, intro: String, say: (String) -> Unit,
        show: (String) -> Unit, tell: (String) -> Unit, log: (String) -> Unit,
    ): Boolean {
        if (run.steps.isEmpty()) return go(ax, run.task, say, log) // órdenes rápidas o tareas sin pasos grabados
        val engine = engine(ax)
        show(intro)
        GeminiAgent(ax, run.task, engine?.offline ?: false, engine?.keys ?: emptyList(), log, replay = run.steps).start()
        return true
    }

    private fun save(ax: SkydiveWindows, name: String): String {
        if (name.isBlank()) return "Dime el nombre: «guarda esto como café»."
        if (name.length > 40) return "Ese nombre es muy largo. Usa una o dos palabras."
        if (GeminiPolicy.isStopCommand(name) || GeminiPolicy.memoryCommand(name) != null || GeminiPolicy.direct(name) != null)
            return "Ese nombre se confunde con otra orden. Usa otro."
        val last = JoyMemory.history(ax).firstOrNull() ?: return "Todavía no hay nada que guardar. Pídeme algo primero."
        if (!last.ok) return "Lo último no terminó bien, así que no lo guardo."
        val secret = GeminiPolicy.looksSecret(last.task) || last.steps.any { GeminiPolicy.looksSecret(it.optString("texto")) }
        if (secret) return "No guardo atajos con contraseñas, códigos ni datos de tarjeta."
        JoyMemory.saveShortcut(ax, name, last)
        return "Guardé el atajo «$name»: “${last.task.take(60)}”. Dilo cuando quieras."
    }
}
