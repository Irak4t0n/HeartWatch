package family.heartwatch

import java.util.Random
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

/** Simulated ECGs, not patient recordings. */
class EcgTest {
    private val rnd = Random(11)
    fun ecg(kind: String, noise: Double, flip: Boolean = false): FloatArray {
        val beats = ArrayList<Triple<Double, Double, Double>>(); var t = .3; val base = .65 + rnd.nextDouble() * .4; var pause = false
        while (t < 30.5) {
            var r = base * (1 + .03 * sin(2 * PI * .25 * t) + .01 * rnd.nextGaussian())
            if (kind == "afib") r = maxOf(.36, base * (1 + .2 * rnd.nextGaussian()))
            if (kind == "extra") { if (pause) { r = base * 1.35; pause = false } else if (rnd.nextDouble() < .07) { r = base * .65; pause = true } }
            beats += Triple(t, .5 + .08 * rnd.nextGaussian(), r); t += r
        }
        val phase = rnd.nextDouble() * 6
        return FloatArray(15000) { i ->
            val x = i / 500.0; var v = .25 * sin(2 * PI * .2 * x + phase) + .03 * noise * sin(2 * PI * 60 * x) + .04 * noise * rnd.nextGaussian()
            if (kind != "noise") for ((b, a, _) in beats) { val d = x - b; if (d > -.35 && d < .55) {
                fun bump(c: Double, w: Double, h: Double) = h * exp(-((d - c) / w) * ((d - c) / w))
                v += a * (bump(0.0, .012, 1.0) + bump(-.028, .010, -.12) + bump(.028, .011, -.25) + bump(.25, .05, .28)) + (if (kind == "afib") 0.0 else bump(-.16, .025, .06)) } }
            else v += .15 * rnd.nextGaussian()
            (if (flip) -v else v).toFloat()
        }
    }
    @Test fun simulatedEcgs() {
        for (noise in listOf(.5, 1.0, 2.0)) for (kind in listOf("even", "afib", "extra", "noise")) {
            val n = (1..150).groupingBy { EcgCheck.analyze(ecg(kind, noise, it % 2 == 0)).verdict }.eachCount()
            println("ecg noise=$noise $kind $n")
            if (noise <= 1.0) when (kind) {
                "even" -> assertTrue(n[Verdict.EVEN]!! >= 145)
                "afib" -> { assertTrue(n[Verdict.UNEVEN]!! >= 135); assertEquals(0, n[Verdict.EVEN] ?: 0) }
                "noise" -> assertEquals(150, n[Verdict.UNREADABLE])
            }
            if (kind == "even") assertEquals(0, n[Verdict.UNEVEN] ?: 0)
        }
    }
    @Test fun sensorSettlingIsNotABeat() {
        // Seen on the watch: a spike in the first second was counted as a heartbeat
        repeat(50) { val e = ecg("even", .5); val at = 150 + rnd.nextInt(300); for (k in -6..6) e[at + k] += (.7 * exp(-(k / 3.0) * (k / 3.0))).toFloat()
            assertEquals(Verdict.EVEN, EcgCheck.analyze(e).verdict) }
    }
    @Test fun nothingTouched() = assertEquals(Verdict.UNREADABLE, EcgCheck.analyze(FloatArray(15000)).verdict)
}
