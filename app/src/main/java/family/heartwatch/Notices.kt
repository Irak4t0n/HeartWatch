package family.heartwatch

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent

object Notices {
    const val STATUS_ID = 1
    const val ALERT_ID = 2
    const val PROBLEM_ID = 3

    private fun manager(c: Context) = c.getSystemService(NotificationManager::class.java)

    private fun build(c: Context, channel: String, title: String, text: String): Notification.Builder {
        manager(c).createNotificationChannel(
            NotificationChannel("status", "Current rhythm", NotificationManager.IMPORTANCE_LOW))
        manager(c).deleteNotificationChannel("alert")     // first version; buzzed too long
        manager(c).createNotificationChannel(
            NotificationChannel("alert2", "Heartbeat alerts", NotificationManager.IMPORTANCE_HIGH).apply {
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
            })
        val open = PendingIntent.getActivity(c, 0,
            Intent(c, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        return Notification.Builder(c, channel).setSmallIcon(R.drawable.ic_heart)
            .setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text)).setContentIntent(open)
    }

    fun status(c: Context, text: String): Notification =
        build(c, "status", "Heart Watch", text).setOngoing(true).setOnlyAlertOnce(true).build()

    fun updateStatus(c: Context, text: String) = manager(c).notify(STATUS_ID, status(c, text))

    fun irregular(c: Context, bpm: Int, test: Boolean = false) = manager(c).notify(ALERT_ID,
        build(c, "alert2", if (test) "TEST alert" else "Maybe AFib",
            "Call doctor. Uneven pulse, $bpm bpm. Feel very ill? Call 911.")
            .setAutoCancel(false).build())

    fun problem(c: Context, text: String) =
        manager(c).notify(PROBLEM_ID, build(c, "alert2", "Not checking", text).setAutoCancel(true).build())

    fun clearProblem(c: Context) = manager(c).cancel(PROBLEM_ID)
}
