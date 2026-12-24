package family.heartwatch

import java.util.Random
import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.*
import org.junit.Test

class RhythmTest {
    private val rnd = Random(7)

    /** Simulated beat gaps, not patient data. */
    private fun beats(kind: String, n: Int): List<Int> {
        val base = 650 + rnd.nextInt(400); var t = 0.0; var pause = false
        return List(n) {
            var ms = base * (1 + 0.04 * sin(2 * PI * 0.25 * t) + 0.012 * rnd.nextGaussian())
            if (kind == "afib") ms = maxOf(380.0, base * (1 + 0.2 * rnd.nextGaussian()))
            if (kind == "extra") { if (pause) { ms = base * 1.35; pause = false } else if (rnd.nextDouble() < 0.07) { ms = base * 0.65; pause = true } }
            t += ms / 1000; (ms + 8 * rnd.nextGaussian()).toInt()
        }
    }

    private fun run(kind: String): Pair<Rhythm, Int> {
        val w = BeatWindow(); val t = RhythmTracker(); var now = 1_000_000_000L; var alerts = 0
        for (ms in beats(kind, 1800)) { now += ms; w.add(ms, true, now)?.let { t.add(it); if (t.shouldAlert(now)) alerts++ } }
        return t.state(now) to alerts
    }

    private fun rate(kind: String, want: Rhythm): Int = (1..200).count { run(kind).first == want }

    @Test fun simulatedRhythms() {
        val a = rate("afib", Rhythm.IRREGULAR); val n = rate("normal", Rhythm.REGULAR); val e = rate("extra", Rhythm.REGULAR)
        println("of 200: afib flagged $a, normal regular $n, occasional extra beats regular $e")
        assertTrue(a >= 190); assertEquals(200, n); assertTrue(e >= 190)
    }
    @Test fun oneAlertPerEpisode() = assertEquals(1, run("afib").second)
    @Test fun alertsAgainAfterTwoHours() {
        val t = RhythmTracker(); val alerts = ArrayList<Long>(); val min = 60_000L
        for (i in 1..130) { val now = i * 2 * min; t.add(Reading(true, 90, now)); if (t.shouldAlert(now)) alerts += now / min }
        assertEquals(listOf(10L, 130L, 250L), alerts)
    }
    @Test fun briefFidgetingDoesNotStopReadings() {
        val w = BeatWindow(); var got: Reading? = null
        for ((i, ms) in beats("normal", 200).withIndex()) { if (i % 8 == 0) w.gap(); got = got ?: w.add(ms, true, 0) }
        assertNotNull(got); assertFalse(got!!.irregular)
    }
    @Test fun mostlyFuzzyDataGivesNoAnswer() {
        val w = BeatWindow(); val b = beats("normal", 2000); var now = 1_000_000L
        assertTrue(b.withIndex().all { (i, ms) -> now += ms; w.add(ms, i % 30 < 11, now) == null })
    }
    @Test fun badBeatsNeverCount() {
        val w = BeatWindow(); assertTrue((1..5000).all { w.add(800, false, 0) == null })
    }
    @Test fun oldReadingsAreNotCalledRegular() {
        val t = RhythmTracker(); for (i in 1..6) t.add(Reading(false, 70, i * 120_000L))
        assertEquals(Rhythm.REGULAR, t.state(720_000)); assertEquals(Rhythm.CHECKING, t.state(720_000 + 31 * 60_000L))
    }
}
