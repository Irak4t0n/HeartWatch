package family.heartwatch

import android.app.AlarmManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.ValueKey

class MonitorService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var store: Store
    private var sdk: HealthTrackingService? = null
    private var tracker: HealthTracker? = null
    private var window = BeatWindow()
    private var rhythm = RhythmTracker()
    private var lastUsable = 0L
    private var warned = false
    private var running = false
    private var tries = 0
    private val retry = Runnable { if (running && tracker == null) connect() }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        store = Store(this)
        val byHand = intent?.getBooleanExtra(BY_HAND, false) == true
        try {
            val note = Notices.status(this, if (running) store.status else "Starting…")
            if (Build.VERSION.SDK_INT >= 34)
                startForeground(Notices.STATUS_ID, note, ServiceInfo.FOREGROUND_SERVICE_TYPE_HEALTH)
            else startForeground(Notices.STATUS_ID, note)
        } catch (e: Exception) {              // Android refused a background restart
            Log.w(TAG, "Could not start", e)
            store.status = "Stopped"
            Notices.problem(this, "Open Heart Watch and press Start.")
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            tries = if (byHand) MAX_TRIES else 0     // someone is looking: report problems at once
            lastUsable = System.currentTimeMillis()
            show("Checking…")
            connect()
        } else {
            if (byHand) { warned = false; tries = MAX_TRIES; lastUsable = System.currentTimeMillis() }
            tick()
        }
        scheduleTick()
        return START_STICKY
    }

    private fun connect() {
        release()
        sdk = HealthTrackingService(object : ConnectionListener {
            override fun onConnectionSuccess() { main.post { listen() } }
            override fun onConnectionEnded() { main.post { tracker = null; trouble("The watch sensor disconnected.") } }
            override fun onConnectionFailed(e: HealthTrackerException) {
                Log.w(TAG, "Samsung sensor service", e)
                main.post { tracker = null; trouble("The watch sensor would not connect.") }
            }
        }, this).also { it.connectService() }
    }

    private fun listen() {
        if (!running) return
        if (store.status in listOf("Starting…", "Connecting…", "Not checking")) show("Checking…")
        try {
            tracker = sdk!!.getHealthTracker(HealthTrackerType.HEART_RATE_CONTINUOUS).also {
                it.setEventListener(object : HealthTracker.TrackerEventListener {
                    override fun onDataReceived(points: List<DataPoint>) { main.post { receive(points) } }
                    override fun onFlushCompleted() {}
                    override fun onError(error: HealthTracker.TrackerError) {
                        main.post {
                            Log.w(TAG, "Sensor error $error")
                            tracker = null
                            trouble(if (error.toString().contains("POLICY")) "Turn on Health Sensor developer mode."
                                else "The heart sensor stopped ($error).")
                        }
                    }
                })
            }
        } catch (e: Exception) {
            Log.w(TAG, "Tracker", e)
            tracker = null
            trouble("The heart sensor is not available.")
        }
    }

    internal fun receive(points: List<DataPoint>) {
        if (!running || points.isEmpty()) return
        tries = 0
        val now = System.currentTimeMillis()
        // Screen on: one point a second. Screen off: minutes at once, with every beat in the first
        // point, so only the per-beat flags say which beats are good.
        val live = points.size == 1
        val last = points.last()
        val pulse: Int = last.getValue(ValueKey.HeartRateSet.HEART_RATE) ?: 0
        if (pulse in 30..220 && last.getValue(ValueKey.HeartRateSet.HEART_RATE_STATUS) == 1 && (store.status.startsWith("Checking") || store.status == "Charging" || store.status == "No recent reading"))
            "Checking… · $pulse bpm".let { if (it != store.status) show(it) }
        for (p in points) {
            val steady = !live || p.getValue(ValueKey.HeartRateSet.HEART_RATE_STATUS) == 1
            val gaps: List<Int>? = p.getValue(ValueKey.HeartRateSet.IBI_LIST)
            val flags: List<Int>? = p.getValue(ValueKey.HeartRateSet.IBI_STATUS_LIST)
            if (live && gaps.isNullOrEmpty()) window.gap()
            if (!gaps.isNullOrEmpty()) record(now, points.size, gaps, flags)
            gaps?.forEachIndexed { i, ms ->
                window.add(ms, steady && flags?.getOrNull(i) == 0, now)?.let { onReading(it) }
            }
        }
    }

    /** Beat timings kept privately on the watch for checking accuracy; stops at 3 MB. */
    private fun record(now: Long, points: Int, gaps: List<Int>, flags: List<Int>?) { try {
        val f = java.io.File(filesDir, "beats.csv")
        if (f.length() < 3_000_000) f.appendText("$now,$points,${gaps.joinToString(" ")},${flags?.joinToString(" ")}\n")
    } catch (e: java.io.IOException) { Log.w(TAG, "Record", e) } }

    private fun onReading(r: Reading) {
        lastUsable = r.time
        if (warned) { warned = false; Notices.clearProblem(this) }
        val before = store.status
        rhythm.add(r)
        when (rhythm.state(r.time)) {
            Rhythm.REGULAR -> show("Regular right now · ${r.bpm} bpm")
            Rhythm.IRREGULAR -> show("UNEVEN · ${r.bpm} bpm · call your doctor")
            Rhythm.CHECKING -> show("Checking… · ${r.bpm} bpm")
        }
        if (before.startsWith("UNEVEN") && store.status.startsWith("Regular")) store.addLog("Regular again", r.time)
        if (rhythm.shouldAlert(r.time)) {
            store.addLog("Possible AFib, ${r.bpm} bpm", r.time)
            Notices.irregular(this, r.bpm)
        }
    }

    /** Every half hour: reconnect if needed and never let silence look like good news. */
    private fun tick() {
        if (tracker == null) connect() else tracker?.flush()
        // On the charger it is off her wrist, so there is nothing to warn about
        if (getSystemService(android.os.BatteryManager::class.java)?.isCharging == true) {
            lastUsable = System.currentTimeMillis()
            if (!store.status.startsWith("Not checking")) show("Charging")
            return
        }
        val quiet = System.currentTimeMillis() - lastUsable
        if (quiet > RhythmTracker.HOUR / 2) show("No recent reading")
        if (quiet > 3 * RhythmTracker.HOUR && !warned)
            fail("No good reading for 3 hours. Wear the watch snugly, or open Heart Watch.")
    }

    /** Samsung's sensor service can be slow after a restart, so try for a few minutes before warning. */
    private fun trouble(why: String) {
        if (!running) return
        if (tries >= MAX_TRIES) { fail(why); return }
        tries++
        show("Connecting…")
        main.removeCallbacks(retry)
        main.postDelayed(retry, 30_000)
    }

    private fun fail(why: String) {
        show("Not checking")
        if (!warned) { warned = true; store.addLog("Not checking: $why", System.currentTimeMillis()); Notices.problem(this, why) }
    }

    private fun show(text: String) { store.status = text; Notices.updateStatus(this, text) }

    private fun tickIntent() = PendingIntent.getForegroundService(this, 1, Intent(this, MonitorService::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    private fun scheduleTick() = getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
        AlarmManager.ELAPSED_REALTIME_WAKEUP, SystemClock.elapsedRealtime() + RhythmTracker.HOUR / 2, tickIntent())

    private fun release() {
        try { tracker?.unsetEventListener(); sdk?.disconnectService() } catch (e: Exception) { Log.w(TAG, "Release", e) }
        tracker = null; sdk = null
    }

    override fun onDestroy() {
        if (running) {
            running = false
            main.removeCallbacks(retry)
            release()
            getSystemService(AlarmManager::class.java).cancel(tickIntent())
            store.status = "Off"
        }
        super.onDestroy()
    }

    companion object { private const val TAG = "HeartWatch"; const val BY_HAND = "by_hand"; private const val MAX_TRIES = 8 }
}
