package family.heartwatch

import android.app.Activity
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import com.samsung.android.service.health.tracking.ConnectionListener
import com.samsung.android.service.health.tracking.HealthTracker
import com.samsung.android.service.health.tracking.HealthTrackerException
import com.samsung.android.service.health.tracking.HealthTrackingService
import com.samsung.android.service.health.tracking.data.DataPoint
import com.samsung.android.service.health.tracking.data.HealthTrackerType
import com.samsung.android.service.health.tracking.data.ValueKey
import kotlin.concurrent.thread

/** "Check now": 30 seconds with a finger on the top button. */
class CheckActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    internal lateinit var view: CheckView
    internal lateinit var again: Button
    private var sdk: HealthTrackingService? = null
    private var tracker: HealthTracker? = null
    private val samples = FloatArray(30 * EcgCheck.HZ)
    private var count = 0
    private var skip = SETTLE
    private var began = 0L
    private var busy = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        view = CheckView(this)
        again = Ui.pill(this, "Check again", 0xFFFF7A59.toInt(), 0xFFD6309A.toInt()) { begin() }
        setContentView(FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(view)
            addView(again, FrameLayout.LayoutParams(Ui.dp(context, 116f), Ui.dp(context, 36f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
                .apply { bottomMargin = Ui.dp(context, 10f) })
        })
        begin()
    }

    private fun begin() {
        if (!Permissions.has(this, Permissions.ecg)) { requestPermissions(Permissions.ecg, 1); return }
        halt()
        busy = true; count = 0; skip = SETTLE; began = SystemClock.elapsedRealtime()
        again.visibility = View.GONE
        view.waiting()
        sdk = HealthTrackingService(object : ConnectionListener {
            override fun onConnectionSuccess() { main.post { listen() } }
            override fun onConnectionEnded() { main.post { if (busy) stopWith("Sensor stopped", "Try again") } }
            override fun onConnectionFailed(e: HealthTrackerException) { Log.w(TAG, "ECG", e); main.post { if (busy) stopWith("No sensor", "Try again") } }
        }, this).also { it.connectService() }
        main.postDelayed(giveUp, 25_000)
    }

    private val giveUp = Runnable { if (busy && count == 0) stopWith("No finger felt", "Touch the top button") }

    private fun listen() {
        if (!busy) return
        try {
            tracker = sdk!!.getHealthTracker(HealthTrackerType.ECG_ON_DEMAND).also {
                it.setEventListener(object : HealthTracker.TrackerEventListener {
                    override fun onDataReceived(points: List<DataPoint>) { main.post { receive(points) } }
                    override fun onFlushCompleted() {}
                    override fun onError(error: HealthTracker.TrackerError) { Log.w(TAG, "ECG error $error"); main.post { if (busy) stopWith("Sensor blocked", "Not checked") } }
                })
            }
        } catch (e: Exception) { Log.w(TAG, "ECG", e); stopWith("No ECG here", "Not checked") }
    }

    internal fun receive(points: List<DataPoint>) {
        if (!busy || points.isEmpty()) return
        val lead: Int? = points[0].getValue(ValueKey.EcgSet.LEAD_OFF)        // sent with the first point only
        if (lead != null && lead != 0) {
            if (count > 0) { view.waiting(); main.removeCallbacks(giveUp); main.postDelayed(giveUp, 15_000) }
            count = 0; skip = SETTLE
            return
        }
        for (p in points) {
            val mv: Float = p.getValue(ValueKey.EcgSet.ECG_MV) ?: continue
            if (skip > 0) { skip--; continue }
            if (count < samples.size) { samples[count++] = mv; view.add(mv) }
        }
        view.progress(count / samples.size.toFloat())
        if (count >= samples.size) finishCheck()
    }

    private fun finishCheck() {
        halt()
        view.message("Working it out", "", Look.CHECKING)
        val data = samples.copyOf()
        thread {
            val r = EcgCheck.analyze(data)
            save(data)
            main.post { if (!isDestroyed) show(r) }
        }
    }

    private fun show(r: EcgResult) {
        Log.i(TAG, "ECG check $r")
        val pace = when { r.verdict != Verdict.EVEN -> ""; r.bpm > 110 -> "fast"; r.bpm < 50 -> "slow"; else -> "" }
        when (r.verdict) {
            Verdict.UNEVEN -> view.message("Uneven", "${r.bpm} bpm", Look.UNEVEN, "Could be AFib.\nCall your doctor.")
            Verdict.UNSURE -> view.message("Not sure", "${r.bpm} bpm", Look.PROBLEM, "Some uneven beats.\nRest, then try again.")
            Verdict.UNREADABLE -> view.message("No clear reading", "", Look.PROBLEM, "Dry finger, light touch.\nTry again.")
            Verdict.EVEN -> if (pace.isEmpty()) view.message("Even", "${r.bpm} bpm", Look.REGULAR, "For these 30 seconds.\nFeel ill? Call doctor.")
                else view.message("Even but $pace", "${r.bpm} bpm", Look.PROBLEM, "If you were resting,\ncall your doctor.")
        }
        val words = when (r.verdict) {
            Verdict.UNEVEN -> "Check: uneven, possible AFib, ${r.bpm} bpm"
            Verdict.UNSURE -> "Check: not sure, ${r.bpm} bpm"
            Verdict.EVEN -> "Check: even${if (pace.isEmpty()) "" else " but $pace"}, ${r.bpm} bpm"
            Verdict.UNREADABLE -> null
        }
        words?.let { Store(this).addLog(it, System.currentTimeMillis()) }
        again.visibility = View.VISIBLE
        try { getSystemService(android.os.Vibrator::class.java)?.vibrate(android.os.VibrationEffect.createOneShot(200, 160)) } catch (e: Exception) { Log.w(TAG, "Buzz", e) }
    }

    /** The last five traces stay private on the watch, for checking accuracy. */
    private fun save(mv: FloatArray) = try {
        java.io.File(filesDir, "ecg-${System.currentTimeMillis()}.txt").writeText(mv.joinToString("\n") { "%.4f".format(java.util.Locale.US, it) })
        filesDir.listFiles { f -> f.name.startsWith("ecg-") }?.sortedByDescending { it.name }?.drop(5)?.forEach { it.delete() }
        Unit
    } catch (e: java.io.IOException) { Log.w(TAG, "Save", e); Unit }

    private fun stopWith(title: String, hint: String) {
        halt()
        view.message(title, "", Look.PROBLEM, hint)
        again.visibility = View.VISIBLE
    }

    private fun halt() {
        busy = false
        main.removeCallbacks(giveUp)
        try { tracker?.unsetEventListener(); sdk?.disconnectService() } catch (e: Exception) { Log.w(TAG, "Release", e) }
        tracker = null; sdk = null
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (Permissions.has(this, Permissions.ecg)) begin() else stopWith("Needs permission", "Allow health sensors")
    }

    override fun onStop() { super.onStop(); if (busy) stopWith("Stopped early", "Rest, don't press") }
    override fun onDestroy() { halt(); super.onDestroy() }

    companion object { private const val TAG = "HeartWatch"; private const val SETTLE = EcgCheck.HZ }
}

/** Countdown ring, live trace and result. */
class CheckView(c: Context) : View(c) {
    private var title = ""; private var detail = ""; private var hint = ""
    private var look = Look.CHECKING
    private var part = 0f; private var tracing = false
    private val trace = FloatArray(3 * EcgCheck.HZ / 5); private var n = 0; private var hold = 0; private var peak = 0f
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }
    private val path = Path()

    fun waiting() { tracing = false; n = 0; hold = 0; part = 0f; set("Touch top button", "Rest a finger lightly", "Don't press it.\nArms on a table.", Look.CHECKING) }
    fun message(t: String, d: String, l: Look, h: String = "") { tracing = false; part = 1f; set(t, d, h, l) }
    fun progress(p: Float) { part = p; tracing = true; contentDescription = "Reading"; invalidate() }
    /** Keeps the tallest of every five samples so narrow spikes stay visible. */
    fun add(mv: Float) {
        if (hold == 0 || kotlin.math.abs(mv) > kotlin.math.abs(peak)) peak = mv
        if (++hold == 5) { trace[n++ % trace.size] = peak; hold = 0 }
    }
    private fun set(t: String, d: String, h: String, l: Look) { title = t; detail = d; hint = h; look = l; contentDescription = "$t. $d. $h"; invalidate() }

    private fun line(g: Canvas, s: String, y: Float, size: Float, color: Int, bold: Boolean, widest: Float) {
        words.typeface = if (bold) Typeface.create("sans-serif", Typeface.BOLD) else Typeface.create("sans-serif-medium", Typeface.NORMAL)
        words.textSize = size; words.color = color
        while (words.measureText(s) > widest) words.textSize *= .95f
        g.drawText(s, width / 2f, y, words)
    }

    override fun onDraw(g: Canvas) {
        val u = width / 100f; val cx = width / 2f; val r = 47.2f * u
        ring.strokeWidth = 1.8f * u
        ring.color = (look.deep and 0xFFFFFF) or (0x46 shl 24); g.drawCircle(cx, cx, r, ring)
        ring.color = look.light; g.drawArc(cx - r, cx - r, cx + r, cx + r, -90f, 360f * part, false, ring)
        if (tracing) {
            line(g, "${kotlin.math.ceil(30 * (1 - part)).toInt()}", 27f * u, 17f * u, Color.WHITE, true, 60f * u)
            if (n > 10) {
                val m = minOf(n, trace.size); val start = n - m
                var lo = Float.MAX_VALUE; var hi = -Float.MAX_VALUE
                for (k in 0 until m) { val v = trace[(start + k) % trace.size]; lo = minOf(lo, v); hi = maxOf(hi, v) }
                val span = maxOf(hi - lo, .2f); path.rewind()
                for (k in 0 until m) {
                    val x = 9f * u + 82f * u * k / (trace.size - 1); val y = 66f * u - 30f * u * (trace[(start + k) % trace.size] - lo) / span
                    if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                ring.strokeWidth = 1.3f * u; ring.strokeJoin = Paint.Join.ROUND; ring.color = 0xFFFF5C80.toInt(); g.drawPath(path, ring)
            }
            line(g, "Hold still", 82f * u, 8.2f * u, look.light, false, 60f * u)
            return
        }
        line(g, title, 31f * u, 13f * u, Color.WHITE, true, 76f * u)
        if (detail.isNotEmpty()) line(g, detail, 43f * u, 8.6f * u, look.light, false, 82f * u)
        hint.lines().forEachIndexed { k, s -> line(g, s, (57f + 9.5f * k) * u, 7.8f * u, 0xFFEDEAF5.toInt(), false, 84f * u) }
    }
}
