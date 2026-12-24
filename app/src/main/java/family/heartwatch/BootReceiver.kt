package family.heartwatch

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log

/** Picks up where it left off after the watch restarts or the app updates. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        if (i.action != Intent.ACTION_BOOT_COMPLETED && i.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val store = Store(c)
        if (!store.on) return
        if (Permissions.has(c, Permissions.basic) && Permissions.has(c, Permissions.background)) try {
            store.status = "Starting…"
            c.startForegroundService(Intent(c, MonitorService::class.java))
            return
        } catch (e: Exception) { Log.w("HeartWatch", "Automatic start refused", e) }
        store.status = "Stopped"
        Notices.problem(c, "The watch restarted. Tap here, then press Start.")
    }
}
