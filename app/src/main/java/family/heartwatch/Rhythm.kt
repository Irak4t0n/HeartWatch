package family.heartwatch

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One two-minute stretch of usable beats. */
data class Reading(val irregular: Boolean, val bpm: Int, val time: Long)

enum class Rhythm { CHECKING, REGULAR, IRREGULAR }

/** Groups beat-to-beat gaps into stretches and measures how uneven they are. */
class BeatWindow {
    private val gaps = ArrayList<Int>()
    private val changes = ArrayList<Int>()
    private var previous = 0
    private var good = 0
    private var bad = 0
    private var started = 0L

    /** Contact was lost or the wrist moved: beats either side are not neighbours. */
    fun gap() { previous = 0 }

    fun add(ms: Int, valid: Boolean, now: Long): Reading? {
        if (started > 0 && now - started > 20 * 60_000L) reset()    // too patchy to finish
        if (started == 0L) started = now
        if (!valid || ms !in 300..2200) { previous = 0; bad++; return null }
        good++
        gaps += ms
        if (previous > 0) changes += abs(ms - previous)
        previous = ms
        if (gaps.sum() < WINDOW_MS) return null
        val clean = good >= 0.5 * (good + bad) && changes.size >= 60
        val mean = gaps.average()
        val rel = changes.map { it / mean }
        reset()
        if (!clean) return null
        val variation = sqrt(rel.sumOf { it * it } / rel.size)
        // AFib is uneven almost all the time; a few extra beats are not.
        val share = rel.count { it > 0.08 }.toDouble() / rel.size
        return Reading(variation > 0.115 && share > 0.45, (60000 / mean).roundToInt(), now)
    }

    private fun reset() { gaps.clear(); changes.clear(); previous = 0; good = 0; bad = 0; started = 0 }

    companion object { const val WINDOW_MS = 120_000 }
}

/** Needs 5 of the last 6 stretches to agree before saying anything. */
class RhythmTracker {
    private val recent = ArrayDeque<Reading>()
    private var lastAlert = Long.MIN_VALUE / 2

    fun add(r: Reading) {
        recent.addLast(r)
        while (recent.size > 6 || r.time - recent.first().time > 2 * HOUR) recent.removeFirst()
    }

    fun state(now: Long): Rhythm {
        if (recent.isEmpty() || now - recent.last().time > HOUR / 2) return Rhythm.CHECKING
        val uneven = recent.count { it.irregular }
        return when {
            uneven >= 5 -> Rhythm.IRREGULAR
            recent.size - uneven >= 5 -> Rhythm.REGULAR
            else -> Rhythm.CHECKING
        }
    }

    /** True once per episode, then at most every two hours. */
    fun shouldAlert(now: Long): Boolean {
        if (state(now) != Rhythm.IRREGULAR || now - lastAlert < 2 * HOUR) return false
        lastAlert = now
        return true
    }

    companion object { const val HOUR = 3_600_000L }
}
