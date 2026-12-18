package inc.`fun`.joyride.gemini

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/**
 * Historial de lo que le pediste a Joy y tus atajos con nombre. Solo en este celular (no se respalda ni se sube).
 * Un atajo guarda lo que pediste y los pasos que hizo Joy, para repetirlos rápido. Nunca guarda contraseñas.
 */
internal object JoyMemory {
    private const val PREFS = "joy_memory"
    private const val MAX_HISTORY = 30

    data class Run(val task: String, val at: Long, val result: String, val steps: List<JSONObject>, val ok: Boolean) {
        fun toJson(): JSONObject = JSONObject().put("task", task).put("at", at).put("result", result)
            .put("ok", ok).put("steps", JSONArray().also { a -> steps.forEach { a.put(it) } })

        companion object {
            fun of(o: JSONObject): Run {
                val a = o.optJSONArray("steps") ?: JSONArray()
                return Run(o.optString("task"), o.optLong("at"), o.optString("result"),
                    (0 until a.length()).mapNotNull { a.optJSONObject(it) }, o.optBoolean("ok"))
            }
        }
    }

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    @Synchronized fun add(ctx: Context, task: String, result: String, steps: List<JSONObject>, ok: Boolean) {
        if (task.isBlank()) return
        val list = JSONArray().put(Run(task.take(300), System.currentTimeMillis(), result.take(200), steps.take(40), ok).toJson())
        val old = JSONArray(prefs(ctx).getString("history", "[]") ?: "[]")
        for (i in 0 until minOf(old.length(), MAX_HISTORY - 1)) list.put(old.get(i))
        prefs(ctx).edit().putString("history", list.toString()).apply()
    }

    fun history(ctx: Context): List<Run> = try {
        val a = JSONArray(prefs(ctx).getString("history", "[]") ?: "[]")
        (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let { Run.of(it) } }
    } catch (e: Exception) { emptyList() }

    fun last(ctx: Context): Run? = history(ctx).firstOrNull()

    fun clearHistory(ctx: Context) = prefs(ctx).edit().remove("history").apply()

    private fun shortcutsJson(ctx: Context) = try { JSONObject(prefs(ctx).getString("shortcuts", "{}") ?: "{}") } catch (e: Exception) { JSONObject() }

    fun key(name: String) = GeminiPolicy.words(name)

    @Synchronized fun saveShortcut(ctx: Context, name: String, run: Run) {
        val all = shortcutsJson(ctx)
        all.put(key(name), run.toJson().put("name", name.trim()))
        prefs(ctx).edit().putString("shortcuts", all.toString()).apply()
    }

    fun shortcut(ctx: Context, name: String): Run? = shortcutsJson(ctx).optJSONObject(key(name))?.let { Run.of(it) }

    fun shortcutNames(ctx: Context): List<String> {
        val all = shortcutsJson(ctx)
        return all.keys().asSequence().map { all.optJSONObject(it)?.optString("name")?.ifBlank { it } ?: it }.sorted().toList()
    }

    @Synchronized fun deleteShortcut(ctx: Context, name: String): Boolean {
        val all = shortcutsJson(ctx)
        if (all.remove(key(name)) == null) return false
        prefs(ctx).edit().putString("shortcuts", all.toString()).apply()
        return true
    }

    fun clearShortcuts(ctx: Context) = prefs(ctx).edit().remove("shortcuts").apply()
}
