package inc.`fun`.joyride.gemini

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.Looper
import inc.`fun`.joyride.R

/**
 * Servicio corto en primer plano que solo vive mientras Joy te escucha (máx. 30 s), para que Android
 * deje usar el micrófono aunque la app no esté abierta. Muestra una notificación mientras escucha.
 */
class GeminiListenService : Service() {
    companion object {
        fun begin(ctx: Context) {
            try { ctx.startForegroundService(Intent(ctx, GeminiListenService::class.java)) } catch (_: Exception) {
                // Android no dejó arrancarlo desde aquí; el reconocimiento se intenta igual.
            }
        }

        fun end(ctx: Context) {
            try { ctx.stopService(Intent(ctx, GeminiListenService::class.java)) } catch (_: Exception) {}
        }
    }

    private val main = Handler(Looper.getMainLooper())

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val channel = NotificationChannel("gemini_mic", "Joy te escucha", NotificationManager.IMPORTANCE_LOW)
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        val note = Notification.Builder(this, channel.id)
            .setSmallIcon(R.drawable.notification_cursor)
            .setContentTitle("Joy te está escuchando")
            .setOngoing(true)
            .build()
        try {
            startForeground(3, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            // Si Android no deja el tipo micrófono, cumplimos con un servicio corto y nos vamos (para no cerrar la app).
            if (Build.VERSION.SDK_INT >= 34) {
                try { startForeground(3, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_SHORT_SERVICE) } catch (_: Exception) {}
            }
            stopSelf()
            return START_NOT_STICKY
        }
        main.removeCallbacksAndMessages(null)
        main.postDelayed({ stopSelf() }, 30_000)
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        main.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    override fun onTimeout(startId: Int) { stopSelf(startId) }
    override fun onTimeout(startId: Int, fgsType: Int) { stopSelf(startId) }
}
