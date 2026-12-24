package family.heartwatch

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.graphics.SweepGradient
import android.graphics.Typeface
import android.view.View
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

/** What the main screen says and how it is colored. Words always carry the meaning, not color alone. */
enum class Look(val title: String, val light: Int, val deep: Int) {
    OFF("Off", 0xFFB9B3C9.toInt(), 0xFF6B6480.toInt()),
    CHECKING("Watching", 0xFF7FD8FF.toInt(), 0xFF7A5CFF.toInt()),
    REGULAR("Regular", 0xFF7DF5C5.toInt(), 0xFF12A28C.toInt()),
    UNEVEN("Uneven", 0xFFFFC65C.toInt(), 0xFFFF5A36.toInt()),
    PROBLEM("Not checking", 0xFFFFA3B1.toInt(), 0xFFC2375A.toInt());

    companion object {
        fun of(status: String) = when {
            status.startsWith("Regular") -> REGULAR
            status.startsWith("UNEVEN") -> UNEVEN
            status == "Not checking" || status == "Stopped" -> PROBLEM
            status == "Off" -> OFF
            else -> CHECKING
        }
        fun detail(status: String): String {
            val bpm = Regex("(\\d+) bpm").find(status)?.value
            return when (of(status)) {
                UNEVEN -> "Call your doctor"
                PROBLEM -> "Tap Try again"
                OFF -> "Tap Start"
                REGULAR -> bpm ?: "right now"
                CHECKING -> bpm ?: when (status) {
                    "Charging" -> "On charger"
                    "No recent reading" -> "Tap Check now"
                    "Starting…", "Connecting…" -> "Connecting"
                    else -> "In background"
                }
            }
        }
    }
}

class HeartDial(c: Context) : View(c) {
    var status = "Off"
        set(v) { if (field != v) { field = v; contentDescription = "${Look.of(v).title}. ${Look.detail(v)}"; shaders(); invalidate() } }
    var animate = false
        set(v) { field = v; if (v) postInvalidateOnAnimation() }
    /** Seconds; previews set this directly. */
    var clock: Float? = null

    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; color = Color.WHITE
    }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; color = Color.WHITE }
    private val bold = Typeface.create("sans-serif", Typeface.BOLD)
    private val medium = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    private val turn = Matrix()
    private var heartFill: Shader? = null
    private var halo: Shader? = null
    private var sweep: SweepGradient? = null

    // Drawn on a 100 x 90 grid centered on 0,0
    private val heart = Path().apply {
        moveTo(0f, 43f)
        cubicTo(-34f, 20f, -50f, 3f, -50f, -16f); cubicTo(-50f, -33f, -37f, -44f, -24f, -44f)
        cubicTo(-13f, -44f, -5f, -38f, 0f, -29f); cubicTo(5f, -38f, 13f, -44f, 24f, -44f)
        cubicTo(37f, -44f, 50f, -33f, 50f, -16f); cubicTo(50f, 3f, 34f, 20f, 0f, 43f); close()
    }
    private val shine = Path().apply { moveTo(-39f, -14f); cubicTo(-39f, -26f, -32f, -33f, -23f, -34f) }
    private val pulse = Path().apply {
        moveTo(-36f, 0f); lineTo(-17f, 0f); lineTo(-11f, -9f); lineTo(-3f, 17f); lineTo(6f, -22f); lineTo(13f, 6f); lineTo(18f, 0f); lineTo(36f, 0f)
    }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) = shaders()

    private fun mix(color: Int, alpha: Int) = Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun shaders() {
        if (width == 0) return
        val look = Look.of(status); val cx = width / 2f; val cy = height / 2f
        heartFill = if (look == Look.OFF || look == Look.PROBLEM) LinearGradient(-40f, -44f, 40f, 43f, 0xFF7C748F.toInt(), 0xFF3D374C.toInt(), Shader.TileMode.CLAMP)
            else LinearGradient(-40f, -44f, 40f, 43f, intArrayOf(0xFFFF9A6B.toInt(), 0xFFFF3D72.toInt(), 0xFFA81FB8.toInt()), null, Shader.TileMode.CLAMP)
        halo = RadialGradient(cx, cy, width / 2f, intArrayOf(mix(look.deep, 110), mix(look.deep, 40), Color.TRANSPARENT), floatArrayOf(0f, .55f, 1f), Shader.TileMode.CLAMP)
        sweep = SweepGradient(cx, cy, intArrayOf(look.deep, look.light, look.deep), null)
    }

    override fun onDraw(g: Canvas) {
        val look = Look.of(status); val u = min(width, height) / 100f; val cx = width / 2f; val cy = height / 2f
        val t = clock ?: ((android.os.SystemClock.uptimeMillis() % 3_600_000L) / 1000f)
        val live = look == Look.CHECKING || look == Look.REGULAR || look == Look.UNEVEN

        fill.color = Color.WHITE; fill.shader = halo; g.drawRect(0f, 0f, width.toFloat(), height.toFloat(), fill)

        // Ring: a travelling light while checking, a full circle once there is an answer
        val r = 47.2f * u
        ring.strokeWidth = 1.8f * u
        ring.shader = null; ring.color = mix(look.deep, 70); g.drawCircle(cx, cy, r, ring)
        if (live) {
            turn.setRotate(t * (if (look == Look.CHECKING) 90f else 24f) % 360f, cx, cy)
            sweep!!.setLocalMatrix(turn); ring.shader = sweep; ring.color = Color.WHITE
            if (look == Look.CHECKING) g.drawArc(cx - r, cy - r, cx + r, cy + r, t * 90f % 360f + 120f, 120f, false, ring)
            else g.drawCircle(cx, cy, r, ring)
            ring.shader = null
        }

        // The heart breathes gently. It is decoration, not her real heartbeat.
        val swell = if (live) 1f + .05f * sin(t * PI.toFloat() * .9f) else 1f
        g.save(); g.translate(cx, cy - 17f * u); g.scale(.36f * u * swell, .36f * u * swell)
        if (live) {
            glow.color = 0x88FF3D72.toInt(); glow.maskFilter = BlurMaskFilter(16f, BlurMaskFilter.Blur.NORMAL); g.drawPath(heart, glow)
        }
        fill.color = Color.WHITE; fill.shader = heartFill; g.drawPath(heart, fill)
        line.color = 0x66FFFFFF; line.strokeWidth = 5f; g.drawPath(shine, line)
        line.color = Color.WHITE; line.strokeWidth = 5f; g.drawPath(pulse, line)
        if (live) {                                   // a spark runs along the line
            val x = -36f + 72f * ((t * .55f) % 1f)
            fill.shader = null; fill.color = mix(look.light, (255 * exp(-((x / 30f) * (x / 30f)))).toInt().coerceIn(0, 255))
            g.drawCircle(x, 0f, 5f, fill)
        }
        g.restore()

        words.typeface = bold; words.textSize = 12.5f * u; words.color = Color.WHITE
        while (words.measureText(look.title) > 80f * u) words.textSize *= .95f
        g.drawText(look.title, cx, cy + 14.5f * u, words)
        words.typeface = medium; words.textSize = 8.2f * u; words.color = look.light
        if (live) g.drawText(Look.detail(status), cx, cy + 25f * u, words)

        if (animate && live && clock == null) postInvalidateDelayed(33)
    }
}
