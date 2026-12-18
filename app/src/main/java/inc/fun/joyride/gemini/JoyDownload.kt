package inc.`fun`.joyride.gemini

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import java.io.File

/** Descarga grande con el gestor de descargas de Android (sigue aunque cierres la app, se ve en notificaciones). */
internal class JoyDownload(
    private val id: String,
    private val url: String,
    private val title: String,
    private val minBytes: Long,
    private val target: (Context) -> File,
) {
    enum class State { MISSING, DOWNLOADING, PAUSED, DONE, FAILED }
    data class Status(val state: State, val percent: Int = 0)

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("joy_local", Context.MODE_PRIVATE)
    fun file(ctx: Context) = target(ctx)

    fun start(ctx: Context, allowMobileData: Boolean) {
        val dm = ctx.getSystemService(DownloadManager::class.java)
        prefs(ctx).getLong("dl_$id", -1L).takeIf { it >= 0 }?.let { try { dm.remove(it) } catch (_: Exception) {} }
        file(ctx).delete()
        val request = DownloadManager.Request(Uri.parse(url))
            .setTitle(title)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setAllowedOverMetered(allowMobileData)
            .setAllowedOverRoaming(false)
            .setDestinationUri(Uri.fromFile(file(ctx)))
        prefs(ctx).edit().putLong("dl_$id", dm.enqueue(request)).putBoolean("ok_$id", false).apply()
    }

    fun status(ctx: Context): Status {
        val f = file(ctx)
        if (prefs(ctx).getBoolean("ok_$id", false) && f.exists() && f.length() >= minBytes) return Status(State.DONE, 100)
        val dlId = prefs(ctx).getLong("dl_$id", -1L)
        if (dlId < 0) return Status(State.MISSING)
        val dm = ctx.getSystemService(DownloadManager::class.java)
        val cursor = try { dm.query(DownloadManager.Query().setFilterById(dlId)) } catch (_: Exception) { null } ?: return Status(State.MISSING)
        cursor.use { c ->
            if (!c.moveToFirst()) return Status(State.MISSING)
            val st = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            val done = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
            val total = c.getLong(c.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
            val pct = if (total > 0) (done * 100 / total).toInt() else 0
            return when (st) {
                DownloadManager.STATUS_SUCCESSFUL -> {
                    val ok = f.exists() && f.length() >= minBytes && (total <= 0 || f.length() == total)
                    prefs(ctx).edit().putBoolean("ok_$id", ok).apply()
                    if (ok) Status(State.DONE, 100) else Status(State.FAILED)
                }
                DownloadManager.STATUS_FAILED -> Status(State.FAILED)
                DownloadManager.STATUS_PAUSED -> Status(State.PAUSED, pct)
                else -> Status(State.DOWNLOADING, pct)
            }
        }
    }

    fun delete(ctx: Context) {
        val dlId = prefs(ctx).getLong("dl_$id", -1L)
        if (dlId >= 0) try { ctx.getSystemService(DownloadManager::class.java).remove(dlId) } catch (_: Exception) {}
        file(ctx).delete()
        prefs(ctx).edit().remove("dl_$id").putBoolean("ok_$id", false).apply()
    }
}
