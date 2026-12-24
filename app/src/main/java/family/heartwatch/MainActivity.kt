package family.heartwatch

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

class MainActivity : Activity() {
    private lateinit var store: Store
    private lateinit var dial: HeartDial
    private lateinit var start: Button
    private lateinit var stop: Button
    private lateinit var check: Button
    private lateinit var checkBelow: Button
    private lateinit var log: LinearLayout
    private var shownLog: String? = null
    private var askedBackground = false
    private val main = Handler(Looper.getMainLooper())
    private val refresh = object : Runnable { override fun run() { render(); main.postDelayed(this, 2000) } }

    private fun allowed() = Permissions.has(this, Permissions.basic)
    private fun dp(v: Float) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        store = Store(this)
        val screen = resources.displayMetrics

        // First screen: the dial, with Start on it only when it is needed
        dial = HeartDial(this)
        start = Ui.pill(this, "Start", 0xFFFF7A59.toInt(), 0xFFD6309A.toInt()) { start() }
        val openCheck = { startActivity(Intent(this, CheckActivity::class.java)) }
        check = Ui.pill(this, "Check now", 0xFFFF7A59.toInt(), 0xFFD6309A.toInt()) { openCheck() }
        checkBelow = Ui.pill(this, "Check now", 0xFFFF7A59.toInt(), 0xFFD6309A.toInt()) { openCheck() }
        val face = FrameLayout(this).apply {
            addView(dial, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            addView(start, FrameLayout.LayoutParams(dp(112f), dp(40f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(9f) })
            addView(check, FrameLayout.LayoutParams(dp(112f), dp(36f), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(9f) })
        }

        // Below it: everything she rarely needs, so nothing gets stopped by accident
        val more = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            val side = (screen.widthPixels * .1f).toInt()
            setPadding(side, dp(6f), side, (screen.heightPixels * .24f).toInt())
        }
        fun add(v: View, gap: Float, height: Int = WRAP_CONTENT) =
            more.addView(v, LinearLayout.LayoutParams(MATCH_PARENT, height).apply { bottomMargin = dp(gap) })
        add(checkBelow, 8f, dp(50f))
        add(Ui.pill(this, "Test the alert", 0xFF5B46C9.toInt(), 0xFF3A2C8C.toInt()) {
            if (allowed()) Notices.irregular(this, 88, test = true) else requestPermissions(Permissions.basic, 2)
        }, 8f, dp(50f))
        stop = Ui.pill(this, "Stop", 0xFF3A3547.toInt(), 0xFF2A2634.toInt()) { stop() }
        add(stop, 12f, dp(50f))
        add(card("Good to know", "Homemade. Can miss AFib or be wrong. \"Regular\" does not mean you are fine. " +
            "If you feel unwell, call your doctor.", 0xFF7FD8FF.toInt()), 8f)
        add(card("Call 911 for", "Chest pain, fainting, trouble breathing or stroke signs.", 0xFFFF8A9B.toInt()), 12f)
        log = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        add(log, 0f)

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(face, LinearLayout.LayoutParams(MATCH_PARENT, screen.heightPixels))
            addView(more, LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        }
        setContentView(ScrollView(this).apply {
            setBackgroundColor(Color.BLACK); isVerticalScrollBarEnabled = true
            isFocusableInTouchMode = true; requestFocus()                     // lets the bezel scroll
            addView(column)
        })
    }

    private fun label(value: String, size: Float, color: Int) = TextView(this).apply {
        text = value; textSize = size; setTextColor(color); gravity = Gravity.CENTER
    }

    private fun card(title: String, body: String, accent: Int) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(13f), dp(10f), dp(13f), dp(11f))
        background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF241F33.toInt(), 0xFF171421.toInt())).apply { cornerRadius = dp(18f).toFloat() }
        addView(label(title, 15f, accent).apply { gravity = Gravity.START; setTypeface(typeface, android.graphics.Typeface.BOLD) })
        addView(label(body, 15f, 0xFFEDEAF5.toInt()).apply { gravity = Gravity.START })
    }

    private fun isOn() = store.on && store.status !in listOf("Off", "Stopped", "Not checking")

    private fun start() {
        if (!allowed()) { requestPermissions(Permissions.basic, 1); return }
        if (!askedBackground && !Permissions.has(this, Permissions.background)) {
            askedBackground = true                    // if declined, it still runs until the next restart
            requestPermissions(Permissions.background, 1)
            return
        }
        store.on = true
        store.status = "Starting…"
        Notices.clearProblem(this)
        startForegroundService(Intent(this, MonitorService::class.java).putExtra(MonitorService.BY_HAND, true))
        render()
    }

    private fun stop() {
        store.on = false
        stopService(Intent(this, MonitorService::class.java))
        store.status = "Off"
        render()
        (dial.parent.parent.parent as ScrollView).smoothScrollTo(0, 0)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        if (!allowed()) android.widget.Toast.makeText(this, "Allow heart rate and notifications in Settings, then tap Start.",
            android.widget.Toast.LENGTH_LONG).show()
        else if (code == 1) start()
    }

    private fun render() {
        val on = isOn()
        dial.status = if (on || store.status in listOf("Stopped", "Not checking")) store.status else "Off"
        start.text = if (store.status == "Not checking" || store.status == "Stopped") "Try again" else "Start"
        start.visibility = if (on) View.GONE else View.VISIBLE
        stop.visibility = if (on) View.VISIBLE else View.GONE
        check.visibility = if (on) View.VISIBLE else View.GONE
        checkBelow.visibility = if (on) View.GONE else View.VISIBLE
        // One record only. A solved "Not checking" note must not hide an AFib alert.
        val latest = store.log.lines().firstOrNull { it.isNotBlank() && !(on && "Not checking" in it) }.orEmpty()
        if (shownLog != latest) {
            shownLog = latest
            log.removeAllViews()
            val lines = listOf(latest).filter { it.isNotBlank() }
            if (lines.isNotEmpty()) log.addView(label("Most recent", 16f, 0xFFB9B3C9.toInt()).apply { setPadding(0, 0, 0, dp(6f)) })
            for (l in lines) {
                val (time, what) = (l.split("  ", limit = 2) + "").let { it[0] to it[1] }
                log.addView(card(time, what, if ("AFib" in what) 0xFFFFC65C.toInt() else 0xFFB9B3C9.toInt()),
                    LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { bottomMargin = dp(6f) })
            }
        }
    }

    override fun onResume() { super.onResume(); main.removeCallbacks(refresh); refresh.run(); dial.animate = true }
    override fun onPause() { super.onPause(); main.removeCallbacks(refresh); dial.animate = false }
}
