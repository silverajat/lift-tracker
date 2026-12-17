package com.silverajat.lifttracker.health

import com.silverajat.lifttracker.meals.WeightEntry
import java.time.LocalDate
import java.time.temporal.ChronoUnit.DAYS
import kotlin.math.abs

/**
 * Water steps (17 Dec): a jump on the scale that stays, and that the food logged around it can't explain, is water and
 * gut contents, not fat. Fat can't come on that fast: 0.9 kg in a few days is ~7,000 kcal over, and the logs show it
 * or they don't. (28 Nov: three weeks of loose stools and bloating put ~1 kg on the scale; read as fat, it took the
 * maintenance down ~275 a day and the range steering took the full 250 cut.)
 *
 * Found by fitting the 10 days before and the 10 after each day with a line plus a jump (so a steady loss or gain isn't
 * mistaken for one): a jump of 0.6 kg+ that 70% of the days after stay on, less what the food logged over those days
 * explains (above or below your usual intake, 7,700 kcal a kg), is water. Either way: a fast drop (a glycogen whoosh)
 * isn't read as fat burned either.
 *
 * The water is taken back out as the scale returns to where it was before the jump, so water that leaves slowly isn't
 * read as fat lost. At most one jump every 2 weeks, and never more than 1.5 kg of water in all. Water that hasn't come
 * off after 4 weeks is counted as real over the next 2 (17 Dec: so it can't stay "water" for good) by the weight range;
 * the burn counts it as real from the day of the jump, so the maintenance doesn't move (see [apply]).
 *
 * Tuned on simulated weigh-ins (±0.3-0.4 kg a day): a flat weight gets a false jump in ~1-6% of 60-day stretches, a
 * 0.9 kg jump is found at about its size ~85% of the time, and one eaten (7,000 kcal over) isn't called water.
 */
object WaterSteps {
    /** From [date] on, [kg] of the scale (+ above, - below) is water; [base]: the scale's level before the jump. */
    data class Step(val date: LocalDate, val kg: Double, val base: Double) {
        /** Water doesn't stay for good: still there after [until], it's counted as real, a bit more each day, fully by [realBy]. */
        val until: LocalDate get() = date.plusDays(HOLD_DAYS)
        val realBy: LocalDate get() = until.plusDays(FADE_DAYS)
    }

    const val MIN_KG = 0.6
    private const val WINDOW = 10L
    private const val NEED = 6
    private const val STAYS = 0.7
    private const val MAX_KG = 1.5
    /** Gut contents and water from a salty or upset spell come off within days to a few weeks; 4 weeks on, it's likely real. */
    const val HOLD_DAYS = 28L
    /** Then it's counted as real over 2 weeks, so the plan doesn't change overnight. */
    const val FADE_DAYS = 14L

    /** The jumps the last analysis found (for the weight screen); set by the app. */
    @Volatile var current: List<Step> = emptyList()

    /** [eaten]: logged intake on complete days. */
    fun detect(weights: List<WeightEntry>, eaten: Map<LocalDate, Double>): List<Step> {
        val raw = byDay(weights)
        val days = raw.keys.sorted()
        if (days.size < 2 * NEED) return emptyList()
        val usual = eaten.values.sorted().takeIf { it.size >= 5 }?.let { median(it) }
        val near = near(raw)
        val steps = ArrayList<Step>()
        fun adj(x: LocalDate) = raw.getValue(x) - offset(steps, x, near, forBurn = true)
        fun jump(d: LocalDate): Double? {
            val b = days.filter { it >= d.minusDays(WINDOW) && it < d }
            val a = days.filter { it >= d && it < d.plusDays(WINDOW) }
            if (b.size < NEED || a.size < NEED) return null
            val s = fitJump((b + a).map { DAYS.between(d, it).toDouble() to adj(it) })
            val mb = median(b.map(::adj).sorted())
            return if (a.count { (adj(it) - mb) * s > 0.5 * s * s } < STAYS * a.size) 0.0 else s
        }
        var i = 0
        while (i < days.size) {
            val s0 = jump(days[i])
            if (s0 == null || abs(s0) < MIN_KG) { i++; continue }
            // the sharpest point of the jump
            val (x, s) = days.filter { abs(DAYS.between(it, days[i])) <= 3 }
                .mapNotNull { x -> jump(x)?.let { x to it } }.maxBy { abs(it.second) }
            val food = usual?.let { u -> (-5L..4L).sumOf { o -> eaten[x.plusDays(o)]?.let { (it - u) / Energy.KCAL_PER_KG } ?: 0.0 } } ?: 0.0
            val water = s - food
            val total = steps.sumOf { it.kg }
            if (abs(water) >= MIN_KG && water * s > 0) {
                val kg = (total + water).coerceIn(-MAX_KG, MAX_KG) - total
                if (abs(kg) >= 0.1) steps += Step(x, kg, median(days.filter { it >= x.minusDays(WINDOW) && it < x }.map { raw.getValue(it) }.sorted()))
                val next = days.indexOfFirst { it >= x.plusDays(14) }
                i = if (next < 0) days.size else maxOf(i + 1, next)
            } else i = maxOf(i + 1, days.indexOf(x) + 1)
        }
        return steps
    }

    /**
     * The weigh-ins with the water taken out. For the weight range (the default) water that stays past [Step.until]
     * becomes real over 2 weeks. [forBurn]: for the burn and maintenance, which only look at how the weight changes,
     * water that stays is real from the day of the jump, so what's left at [Step.until] stays taken out for good: read
     * as gained in January instead, it would take the maintenance down ~190 a day for a month (17 Dec review).
     */
    fun apply(weights: List<WeightEntry>, steps: List<Step> = current, forBurn: Boolean = false): List<WeightEntry> {
        if (steps.isEmpty()) return weights
        val near = near(byDay(weights))
        return weights.map { it.copy(kg = it.kg - offset(steps, it.date, near, forBurn)) }
    }

    /** kg of water on the scale on the last weigh-in up to [date] (+ = above). */
    fun waterOn(weights: List<WeightEntry>, date: LocalDate, steps: List<Step> = current): Double {
        if (steps.isEmpty()) return 0.0
        val near = near(byDay(weights))
        val last = near.keys.filter { it <= date }.maxOrNull() ?: return 0.0
        return offset(steps, last, near, forBurn = false)
    }

    private fun byDay(w: List<WeightEntry>) = w.associate { it.date to it.kg }

    /** The scale around each day (median of 3 days either side): how far it's come back from a jump. */
    private fun near(raw: Map<LocalDate, Double>): Map<LocalDate, Double> = raw.keys.associateWith { t ->
        median(raw.filterKeys { abs(DAYS.between(it, t)) <= 3 }.values.sorted())
    }

    /** The water on day [t] (a weigh-in day). */
    private fun offset(steps: List<Step>, t: LocalDate, near: Map<LocalDate, Double>, forBurn: Boolean): Double {
        val now = near[t] ?: return 0.0
        return steps.filter { t >= it.date }.sumOf { s ->
            when {
                t <= s.until -> held(s, now)
                // the burn: what was still there at the 4 weeks, from then on (later changes are real)
                forBurn -> near.keys.filter { it <= s.until }.maxOrNull()?.let { held(s, near.getValue(it)) } ?: 0.0
                // the range: real a bit more each day over 2 weeks
                else -> (1.0 - DAYS.between(s.until, t).toDouble() / FADE_DAYS).coerceAtLeast(0.0) * held(s, now)
            }
        }
    }

    /** How much of a jump is still on the scale: less as the scale comes back to where it was before. */
    private fun held(s: Step, nearKg: Double): Double {
        val back = nearKg - s.base
        return if (s.kg > 0) minOf(s.kg, maxOf(0.0, back)) else maxOf(s.kg, minOf(0.0, back))
    }

    /** Least squares y = a + b·x + s·[x ≥ 0]: the jump s, with the slope fitted across it. */
    private fun fitJump(p: List<Pair<Double, Double>>): Double {
        val m = Array(3) { DoubleArray(4) }
        for ((x, y) in p) {
            val r = doubleArrayOf(1.0, x, if (x >= 0) 1.0 else 0.0)
            for (i in 0..2) { for (j in 0..2) m[i][j] += r[i] * r[j]; m[i][3] += r[i] * y }
        }
        for (c in 0..2) {
            val piv = (c..2).maxBy { abs(m[it][c]) }
            val t = m[c]; m[c] = m[piv]; m[piv] = t
            if (abs(m[c][c]) < 1e-9) return 0.0
            for (r in 0..2) if (r != c) {
                val f = m[r][c] / m[c][c]
                for (k in c..3) m[r][k] -= f * m[c][k]
            }
        }
        return m[2][3] / m[2][2]
    }

    private fun median(sorted: List<Double>) =
        if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
}
