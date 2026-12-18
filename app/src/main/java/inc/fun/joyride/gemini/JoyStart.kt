package inc.`fun`.joyride.gemini

import android.os.Handler
import android.os.Looper
import inc.`fun`.joyride.skydive.SkydiveWindows

/** Una sola puerta para lo que le pides a Joy (por voz, por «Oye Joya» o escrito). */
internal object JoyStart {
    private val main = Handler(Looper.getMainLooper())

    /**
     * 1) «para/detente» la detiene. 2) Órdenes rápidas se hacen al instante, sin IA.
     * 3) Lo demás va a Gemini (con internet) o al modelo del celular (sin internet), según el modo.
     * [say] siempre se llama en el hilo principal.
     */
    fun go(ax: SkydiveWindows, said: String, say: (String) -> Unit, log: (String) -> Unit = {}): Boolean {
        val tell: (String) -> Unit = { s -> main.post { say(s) } }
        val running = GeminiAgent.current
        if (GeminiPolicy.isStopCommand(said)) {
            running?.stop()
            tell(if (running != null) "Listo, detuve a Joy." else "Joy no estaba haciendo nada.")
            return true
        }
        if (running != null) { tell("Joy ya está trabajando. Di «para» si quieres detenerla."); return false }
        if (JoyCommands.run(ax, said, tell)) return true
        val mode = JoySettings.mode(ax)
        val online = JoySettings.online(ax)
        val local = mode == JoySettings.OFFLINE || (mode == JoySettings.AUTO && !(online && GeminiKey.has(ax)))
        if (local) {
            if (!LocalModel.ready(ax)) {
                tell(when {
                    mode == JoySettings.OFFLINE -> "Falta bajar el modelo sin internet. Ábreme y bájalo en «Sin internet»."
                    !online -> "No hay internet y no tienes el modelo sin internet. Bájalo en la app con Wi-Fi."
                    else -> "Primero guarda tu clave de Gemini en la app (o baja el modelo sin internet)."
                })
                return false
            }
            tell("Entendí: “$said” (sin internet)")
            GeminiAgent(ax, said, offline = true, keys = emptyList(), log = log).start()
            return true
        }
        val keys = GeminiKey.loadAll(ax)
        if (keys.isEmpty()) { tell("Primero guarda tu clave de Gemini en la app."); return false }
        tell("Entendí: “$said”")
        GeminiAgent(ax, said, offline = false, keys = keys, log = log).start()
        return true
    }
}
