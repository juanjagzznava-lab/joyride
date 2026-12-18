package inc.`fun`.joyride.gemini

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities

/** Ajustes de Joy que no son secretos: modo, flecha y «Oye Joya». */
internal object JoySettings {
    private const val PREFS = "joy_settings"
    const val AUTO = "auto"
    const val ONLINE = "online"
    const val OFFLINE = "offline"

    private fun prefs(ctx: Context) = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun mode(ctx: Context): String = prefs(ctx).getString("mode", AUTO) ?: AUTO
    fun setMode(ctx: Context, mode: String) = prefs(ctx).edit().putString("mode", mode).apply()

    fun arrow(ctx: Context) = prefs(ctx).getBoolean("arrow", true)
    fun setArrow(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("arrow", on).apply()

    fun wake(ctx: Context) = prefs(ctx).getBoolean("wake", false)
    fun setWake(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("wake", on).apply()

    fun speak(ctx: Context) = prefs(ctx).getBoolean("speak", true)
    fun setSpeak(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("speak", on).apply()

    /** Al abrir la app (o «Ok Google, abre Joyride Gemini»), empezar a escuchar. */
    fun listenOnOpen(ctx: Context) = prefs(ctx).getBoolean("listen_on_open", false)
    fun setListenOnOpen(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("listen_on_open", on).apply()

    /** «Oye Joya» solo con el cargador conectado. */
    fun wakeChargingOnly(ctx: Context) = prefs(ctx).getBoolean("wake_charging", false)
    fun setWakeChargingOnly(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("wake_charging", on).apply()

    /** Minutos sin usar «Oye Joya» antes de pausarlo (0 = nunca). Se reactiva al desbloquear. */
    val IDLE_CHOICES = intArrayOf(0, 10, 15, 30, 60)
    fun wakeIdleMin(ctx: Context) = prefs(ctx).getInt("wake_idle", 15)
    fun setWakeIdleMin(ctx: Context, min: Int) = prefs(ctx).edit().putInt("wake_idle", min).apply()

    fun mobileData(ctx: Context) = prefs(ctx).getBoolean("mobile_data", false)
    fun setMobileData(ctx: Context, on: Boolean) = prefs(ctx).edit().putBoolean("mobile_data", on).apply()

    fun online(ctx: Context): Boolean {
        val cm = ctx.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun modeName(ctx: Context) = when (mode(ctx)) {
        ONLINE -> "Solo con internet (Gemini)"
        OFFLINE -> "Solo sin internet (en el celular)"
        else -> "Automático: Gemini con internet; sin internet, el modelo del celular"
    }
}
