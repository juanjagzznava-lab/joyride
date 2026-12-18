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
