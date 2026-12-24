package family.heartwatch

import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

enum class Verdict { EVEN, UNEVEN, UNSURE, UNREADABLE }
data class EcgResult(val verdict: Verdict, val bpm: Int, val beats: Int, val variation: Double, val share: Double, val quality: Double)

/** Finds heartbeats in a 30-second single-lead ECG and measures how evenly spaced they are. Timing only. */
object EcgCheck {
    const val HZ = 500

    private fun smooth(x: DoubleArray, width: Int): DoubleArray {
        val sum = DoubleArray(x.size + 1); for (i in x.indices) sum[i + 1] = sum[i] + x[i]
        val h = width / 2
        return DoubleArray(x.size) { val a = maxOf(0, it - h); val b = minOf(x.size, it + h + 1); (sum[b] - sum[a]) / (b - a) }
    }

    fun analyze(mv: FloatArray): EcgResult {
        fun unreadable(q: Double = 0.0, n: Int = 0) = EcgResult(Verdict.UNREADABLE, 0, n, 0.0, 0.0, q)
        if (mv.size < 20 * HZ) return unreadable()
        val raw = DoubleArray(mv.size) { mv[it].toDouble() }
        val fine = smooth(smooth(raw, 13), 13)                 // drops muscle and mains noise
        val slow = smooth(smooth(raw, 75), 75)                 // drift, T waves
        val band = DoubleArray(raw.size) { fine[it] - slow[it] }
        val slope = DoubleArray(raw.size) { if (it < 4) 0.0 else (band[it] - band[it - 4]).let { d -> d * d } }
        val energy = smooth(slope, 45)

        // Typical beat height: median of the tallest point in each second and a half
        val step = HZ * 3 / 2
        val tops = (0 until energy.size / step).map { k -> (k * step until (k + 1) * step).maxOf { energy[it] } }.sorted()
        val limit = tops[tops.size / 2] * .10
        if (limit < 1e-9) return unreadable()
        val peaks = ArrayList<Int>()
        var i = 2 * HZ                                         // the first beats are distorted while the sensor settles
        while (i < energy.size - HZ / 5) {
            if (energy[i] > limit) {
                var end = i; while (end < energy.size - HZ / 5 && energy[end] > limit) end++
                val top = (i until end).maxByOrNull { energy[it] }!!
                val r = (maxOf(0, top - 40)..minOf(band.size - 1, top + 40)).maxByOrNull { abs(band[it]) }!!
                val last = peaks.lastOrNull()
                if (last == null || r - last > HZ * .27) peaks += r
                else if (abs(band[r]) > abs(band[last])) peaks[peaks.size - 1] = r
                i = end
            }
            i++
        }
        val w = 35
        peaks.retainAll { it > w && it < band.size - w }
        if (peaks.size < 12) return unreadable(n = peaks.size)

        // Real beats look alike; noise does not
        val shapes = peaks.map { p ->
            val s = DoubleArray(2 * w + 1) { k -> band[p - w + k] }; val m = s.average()
            val n = sqrt(s.sumOf { (it - m) * (it - m) }).coerceAtLeast(1e-9); DoubleArray(s.size) { k -> (s[k] - m) / n }
        }
        val typical = DoubleArray(2 * w + 1) { k -> shapes.map { it[k] }.sorted()[shapes.size / 2] }
        val tn = sqrt(typical.sumOf { it * it }).coerceAtLeast(1e-9)
        val match = shapes.map { s -> s.indices.sumOf { s[it] * typical[it] } / tn }
        val quality = match.count { it > .8 }.toDouble() / match.size
        if (quality < .85) return unreadable(quality, peaks.size)

        val rr = peaks.zipWithNext { a, b -> (b - a) * 1000.0 / HZ }
        if (rr.any { it > 3000 }) return unreadable(quality, peaks.size)
        val mean = rr.average()
        val change = rr.zipWithNext { a, b -> abs(b - a) / mean }
        val variation = sqrt(change.sumOf { it * it } / change.size)
        val share = change.count { it > .08 }.toDouble() / change.size
        val verdict = when {
            variation > .115 && share > .45 -> Verdict.UNEVEN
            variation < .10 && share < .25 -> Verdict.EVEN
            else -> Verdict.UNSURE
        }
        return EcgResult(verdict, (60000 / mean).roundToInt(), peaks.size, variation, share, quality)
    }
}
