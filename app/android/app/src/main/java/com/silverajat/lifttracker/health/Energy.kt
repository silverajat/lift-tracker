package com.silverajat.lifttracker.health

import com.silverajat.lifttracker.meals.MealEntry
import com.silverajat.lifttracker.meals.MealStore
import com.silverajat.lifttracker.meals.WeightEntry
import java.time.LocalDate
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Net calories (eaten − burned), with "burned" checked against the scale.
 *
 * Wearables guess calories from heart rate and movement and are often
 * 10-25% off. Your weight, over a few weeks, isn't: if you ate 2,900 a day
 * and held steady, you burned ~2,900. MacroFactor and similar apps work the
 * same way: a smoothed weight trend plus logged intake, solved for burn.
 *
 * Here it's a small Kalman filter, run day by day:
 *   state:    W = your true (trend) weight, kg
 *             k = how far off the Fitbit is (real burn = k × Fitbit's number)
 *   each day: W' = W + (eaten − k × fitbit) / 7700
 *   measured: the morning scale = W + water noise (±~0.6 kg)
 *
 * It starts at k = 1 (trust the Fitbit) with ±15% doubt, and the weigh-ins
 * pull it to the truth over ~2-4 weeks. Because it corrects the Fitbit's
 * DAILY numbers, each day keeps its own burn (gym day vs lazy Sunday).
 *
 * A day only counts as logged when it has at least 1,200 kcal AND at least
 * 65% of that day's planned food: a day with a forgotten meal would otherwise
 * look like a big deficit and drag the burn down. On other days the filter
 * just widens its doubt about the weight instead of learning from them.
 *
 * The correction is kept within 0.8-1.25 x the Fitbit: wrist trackers are
 * typically 10-25% off on total burn, not 40%. Hitting a limit means the
 * logs are missing food, not that you burn like someone in bed all day.
 */
object Energy {
    /**
     * Eaten minus stored: over the last 28 days, the average logged intake on complete days, less the
     * weight trend's change in that time x 7,700 kcal/kg. Needs 10+ complete days spread over 2+ weeks.
     */
    fun maintenance(days: List<DayNet>, trendNow: Double?): Int? {
        val win = days.takeLast(28)
        val logged = win.filter { it.logged && it.net != null && it.burned != null }
        if (logged.size < 10 || trendNow == null) return null
        val span = java.time.temporal.ChronoUnit.DAYS.between(logged.first().date, logged.last().date)
        if (span < 14) return null
        val startTrend = win.firstOrNull { it.trendKg != null }?.trendKg ?: return null
        val n = win.size.coerceAtLeast(1)
        val eaten = logged.map { it.net!! + it.burned!! }.average()
        val storedPerDay = (trendNow - startTrend) * KCAL_PER_KG / n
        return (eaten - storedPerDay).roundToInt()
    }

    const val KCAL_PER_KG = 7700.0          // ~3,500 kcal/lb; early on, water and glycogen make it lower
    const val MIN_LOGGED = 1200.0
    private const val SCALE_SD = 0.6        // kg, day-to-day water/food/gut swing
    private const val LOG_SD_FRAC = 0.15    // logged intake is ±15% (hawker estimates)
    private const val K_DRIFT_SD = 0.004    // the correction can drift slowly (per day)
    const val DAYS = 60L
    /** Burn rate asleep vs the day's average: about BMR (sleeping metabolic rate) over a typical active day's total. */
    const val ASLEEP_RATE = 0.55

    /** Today's net: so far, and by the end of the day if you eat the rest of the plan. */
    data class TodayNet(val soFar: Int, val endOfDay: Int, val restOfPlan: Boolean)

    fun today(e: Result, entries: List<MealEntry>, date: LocalDate, now: java.time.LocalTime): TodayNet {
        val eaten = MealStore.totals(entries).kcal
        val min = now.hour * 60 + now.minute
        val burnedSoFar = e.todayFitbitSoFar?.let { it * e.k } ?: (e.typicalFitbit * e.k * min / 1440.0)
        val logged = entries.map { it.slot }.toSet()
        val rest = if (entries.isEmpty()) emptyList()
            else com.silverajat.lifttracker.meals.MealPlan.day(date).filter { !it.optional && it.slot !in logged }
        return TodayNet(
            soFar = (eaten - burnedSoFar).roundToInt(),
            endOfDay = (eaten + rest.sumOf { it.food.macros.kcal } - e.burnedToday(min)).roundToInt(),
            restOfPlan = rest.isNotEmpty(),
        )
    }

    /**
     * Maintenance that follows activity and what you actually ate (11-12 Dec): for each of the last [days] days, the
     * kcal the plan should add (+) or take off (-).
     *
     * Burn is put on your scale's terms: once there's a scale maintenance (what you logged minus what the weight trend
     * stored, last 4 weeks), each day's Fitbit burn is scaled so the last 4 weeks average exactly that. So if the scale
     * says you're gaining on what you log (missed meals, bigger portions, a Fitbit that runs high), the aim comes down
     * to match. Before that, the Fitbit is corrected by k.
     *
     * The aim is a typical day lately (the median of the 14 days before, so it settles to a new routine, like a holiday,
     * within a week or two), minus what's still owed from the last few days: each logged day's net (eaten - burned, sport
     * included) is paid back 60% the next day, 25% the day after, then 10% and 5%. So a big Sunday out and a football
     * Monday roughly cancel by Tuesday, and a big day on its own is spread over the next few. Days without a full log
     * count as even. The correction is held to -700..+1,000 a day.
     *
     * Outside the weight range ([RANGE_KG]) it also nudges you back toward it (see [rangeNudge]).
     *
     * Today also follows today: once the Fitbit shows you've burned 150+ more than a typical day by now (a morning
     * run, a day out walking), today's plan adds it straight away instead of tomorrow's. Tomorrow's payback then
     * finds today even, so nothing is counted twice.
     */
    fun planGaps(e: Result, today: LocalDate, basePlan: (LocalDate) -> Double, days: Long = 21,
                 nowMin: Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute }): Map<LocalDate, Int> {
        val fitbit = e.days.associate { it.date to (it.fitbit ?: e.typicalFitbit) }
        val win = e.days.takeLast(28).map { it.fitbit ?: e.typicalFitbit }
        val scale = e.maintenance?.let { m -> win.takeIf { it.size >= 14 }?.average()?.let { m / it } } ?: e.k
        val eaten = e.days.filter { it.logged && it.net != null && it.burned != null }.associate { it.date to (it.net!! + it.burned!!).toDouble() }
        val net = eaten.mapValues { (d, kcal) -> kcal - scale * fitbit.getValue(d) }
        val out = HashMap<LocalDate, Int>()
        var d = today.minusDays(days)
        while (d <= today) {
            val recent = (1L..14L).mapNotNull { fitbit[d.minusDays(it)] }.sorted()
            val typical = scale * (if (recent.size >= 5) recent[recent.size / 2] else e.typicalFitbit)
            val owed = PAYBACK.withIndex().sumOf { (i, w) -> w * (net[d.minusDays(i + 1L)] ?: 0.0) }
            val busy = if (d == today && e.todayFitbitSoFar != null)
                (e.burnedToday(nowMin) - e.k * e.typicalFitbit).takeIf { it >= 150 }?.coerceAtMost(1200.0) ?: 0.0 else 0.0
            val trend = if (d == today) e.trendKg else e.days.lastOrNull { it.date < d }?.trendKg
            out[d] = (typical + busy - owed.coerceIn(-1000.0, 700.0) + rangeNudge(trend) - basePlan(d)).roundToInt()
            d = d.plusDays(1)
        }
        return out
    }
    private val PAYBACK = listOf(0.6, 0.25, 0.1, 0.05)

    /**
     * The weight range to hold (12 Dec: 56.5-57.5 kg), steered toward its middle on the weight trend (not single
     * weigh-ins): inside the range the plan closes the gap to 57.0 over about 3 weeks, outside it over about 2
     * (7,700 kcal a kg), at most 300 kcal a day. So a gain shows up in the plan before it reaches the edge: at 57.4,
     * about 150 less a day.
     */
    val RANGE_KG = 56.5..57.5
    fun rangeNudge(trendKg: Double?): Double {
        val t = trendKg ?: return 0.0
        val mid = (RANGE_KG.start + RANGE_KG.endInclusive) / 2
        val days = if (t in RANGE_KG) 21 else 14
        return ((mid - t) * KCAL_PER_KG / days).coerceIn(-300.0, 300.0)
    }

    data class DayNet(val date: LocalDate, val net: Int?, val burned: Int?, val logged: Boolean, val trendKg: Double?, val scaleKg: Double?, val fitbit: Double? = null)

    data class Result(
        val k: Double,                  // real burn ÷ Fitbit burn
        val kSd: Double,
        val confidence: Int,            // 0..100: how settled k is
        val fitbitOffPct: Int,          // + = Fitbit says more than you burn
        val avgNet: Int?,               // last 14 logged days, eaten − corrected burn
        val scaleNet: Int?,             // what the weight trend alone implies per day (last 14 days)
        val trendKg: Double?,           // today's trend weight
        val trendKgPerWeek: Double?,    // trend slope over the last 14 days
        val todayFitbitSoFar: Double?,
        val typicalFitbit: Double,      // the Fitbit's median day
        val days: List<DayNet>,         // oldest first, up to [DAYS]
        val note: String,
        /** Maintenance from YOUR scale: what you ate on fully logged days (last 4 weeks) minus what the weight trend gained. */
        val maintenance: Int? = null,
        /** Burn is scaled to [maintenance] (see estimate), not only corrected by the filter's k. */
        val scaleSet: Boolean = false,
        /** The weight trend over the same 4 weeks [maintenance] uses, as kcal a day (logs agree with it by construction). */
        val scaleNet4w: Int? = null,
        /** Your usual bedtime (minutes after midnight, can be > 1440 for after-midnight bedtimes) and time in bed. */
        val bedClock: Int = 23 * 60,
        val sleepMin: Int = 480,
    ) {
        fun burned(fitbitKcal: Double) = (fitbitKcal * k).roundToInt()
        /**
         * Today's burn for the whole day: the Fitbit's number so far, plus the rest of the day the way
         * your days usually go, corrected by k. Asleep you burn about your BMR (~55% of the day's
         * average rate); awake, the rest of a typical day is spread over the waking hours. (It used
         * to assume resting rate for the whole rest of the day, which made mornings look ~800 kcal short.)
         */
        fun burnedToday(minutesNow: Int): Int {
            val soFar = todayFitbitSoFar ?: return (typicalFitbit * k).roundToInt()
            val avg = typicalFitbit / 1440
            val sl = sleepMin.coerceIn(300, 660)
            val awakeRate = (1440 - ASLEEP_RATE * sl) / (1440 - sl)
            val left = (1440 - minutesNow).coerceAtLeast(0)
            // tonight's sleep before midnight (none if you usually go to bed after midnight)
            val asleepLeft = if (bedClock >= 1440) 0 else (1440 - maxOf(bedClock, minutesNow)).coerceIn(0, left)
            val rest = avg * (awakeRate * (left - asleepLeft) + ASLEEP_RATE * asleepLeft)
            return ((soFar + rest) * k).roundToInt()
        }
        /** Net calories a day for a weekly weight change. */
        fun netFor(kgPerWeek: Double) = (kgPerWeek * KCAL_PER_KG / 7).roundToInt()
    }

    fun estimate(
        meals: Map<LocalDate, List<MealEntry>>, weights: List<WeightEntry>, health: Map<LocalDate, HealthDay>, today: LocalDate,
        fallbackBurn: Double = 3000.0,
    ): Result {
        val from = today.minusDays(DAYS)
        val scale = weights.filter { it.date >= from && it.date <= today }.associate { it.date to it.kg }
        val fitbitDays = health.filterKeys { it < today }.mapNotNull { (d, h) -> h.kcalTotal?.takeIf { it > 1000 }?.let { d to it } }.toMap()
        val typicalFitbit = fitbitDays.values.takeIf { it.isNotEmpty() }?.sorted()?.let { it[it.size / 2] } ?: fallbackBurn
        // your usual bedtime and time in bed (last 2 weeks), for projecting the rest of today
        val zone = java.time.ZoneId.systemDefault()
        val nights = health.values.mapNotNull { it.sleep }.sortedBy { it.end }.takeLast(14)
        val bedClock = nights.map { n -> n.start.atZone(zone).toLocalTime().let { t -> t.hour * 60 + t.minute }.let { m -> if (m < 12 * 60) m + 1440 else m } }
            .sorted().let { if (it.size >= 3) it[it.size / 2] else 23 * 60 }
        val sleepLen = nights.map { java.time.Duration.between(it.start, it.end).toMinutes().toInt() }.sorted().let { if (it.size >= 3) it[it.size / 2] else 480 }
        fun eaten(d: LocalDate) = meals[d]?.takeIf { it.isNotEmpty() }?.let { MealStore.totals(it).kcal }

        // start the day of the first weigh-in in the window
        val first = scale.keys.minOrNull()
        var w = first?.let { scale.getValue(it) } ?: 0.0
        var kk = 1.0
        // covariance [[pww, pwk],[pwk, pkk]]
        var pww = SCALE_SD * SCALE_SD
        var pwk = 0.0
        var pkk = 0.15 * 0.15
        val out = ArrayList<DayNet>()
        var d = first ?: today
        while (d < today) {
            val f = fitbitDays[d] ?: typicalFitbit
            val e = eaten(d)
            val logged = e != null && e >= MIN_LOGGED &&
                e >= 0.65 * com.silverajat.lifttracker.meals.MealPlan.plannedTotal(d).kcal
            // measurement update with this morning's weigh-in
            scale[d]?.let { z ->
                val r = SCALE_SD * SCALE_SD
                val s = pww + r
                val gw = pww / s
                val gk = pwk / s
                val y = z - w
                w += gw * y
                kk += gk * y
                val npww = (1 - gw) * pww
                val npwk = (1 - gw) * pwk
                val npkk = pkk - gk * pwk
                pww = npww; pwk = npwk; pkk = npkk
            }
            out += DayNet(d, if (logged) (e!! - kk * f).roundToInt() else null, (kk * f).roundToInt(), logged, w, scale[d], fitbitDays[d])
            // predict to tomorrow: W' = W + (eaten − k f)/ρ
            // dW'/dk: only a logged day says anything about k (an unlogged day is assumed in balance)
            val a = if (logged) -f / KCAL_PER_KG else 0.0
            val intake = if (logged) e!! else kk * f
            w += (intake - kk * f) / KCAL_PER_KG
            val qw = if (logged) (LOG_SD_FRAC * intake / KCAL_PER_KG).let { it * it } else (0.35 * 0.35)
            // P' = A P Aᵀ + Q, A = [[1, a],[0, 1]]
            val npww = pww + 2 * a * pwk + a * a * pkk + qw
            val npwk = pwk + a * pkk
            val npkk = pkk + K_DRIFT_SD * K_DRIFT_SD
            pww = npww; pwk = npwk; pkk = npkk
            d = d.plusDays(1)
        }
        // today: measurement only (the day isn't over)
        scale[today]?.let { z ->
            val s = pww + SCALE_SD * SCALE_SD
            val gw = pww / s; val gk = pwk / s; val y = z - w
            w += gw * y; kk += gk * y
            pkk -= gk * pwk; pww *= (1 - gw)
        }
        kk = kk.coerceIn(0.8, 1.25)
        val kSd = sqrt(max(pkk, 0.0))
        val conf = ((1 - (kSd / 0.15)) * 100).roundToInt().coerceIn(0, 100)

        // Burn on the scale's terms (12 Dec): once the scale gives a maintenance, every day's burn is the Fitbit's
        // scaled so the last 4 weeks average exactly that. The filter's k moves slowly and is held to 0.8-1.25, so on
        // its own it could leave the daily nets hundreds of kcal off what the scale shows, for weeks.
        val trendNow = if (first != null) w else null
        val maint = maintenance(out, trendNow)
        val win = out.takeLast(28).map { it.fitbit ?: typicalFitbit }
        val anchor = maint?.let { m -> win.takeIf { it.size >= 14 }?.average()?.let { (m / it).coerceIn(0.5, 1.3) } }
        val kEff = anchor ?: kk
        val days = if (anchor == null) out else out.map { d ->
            val f = d.fitbit ?: typicalFitbit
            val eaten = if (d.logged && d.net != null && d.burned != null) d.net + d.burned else null
            d.copy(burned = (kEff * f).roundToInt(), net = eaten?.let { (it - kEff * f).roundToInt() } ?: d.net)
        }
        val recent = days.takeLast(14)
        val loggedRecent = recent.filter { it.logged }
        val avgNet = loggedRecent.mapNotNull { it.net }.takeIf { it.size >= 3 }?.average()?.roundToInt()
        val trend14 = recent.firstOrNull()?.trendKg
        val slope = if (trendNow != null && trend14 != null && recent.size >= 7) (trendNow - trend14) / recent.size * 7 else null
        val note = when {
            first == null -> "Weigh in each morning (after the toilet, before food). Net calories get checked against your weight from week 2."
            scale.size < 7 || loggedRecent.size < 5 -> "Still learning: needs ~a week of weigh-ins and logged days. Until then burn = the Fitbit's number."
            conf < 50 -> "Early estimate: water and glycogen swings blur the first 2 weeks."
            else -> "Checked against ${scale.size} weigh-ins and ${out.count { it.logged }} logged days."
        }
        return Result(
            k = kEff, kSd = kSd, confidence = conf,
            fitbitOffPct = ((1 / kEff - 1) * 100).roundToInt(),
            avgNet = avgNet,
            scaleNet = slope?.let { (it * KCAL_PER_KG / 7).roundToInt() },
            trendKg = trendNow, trendKgPerWeek = slope,
            todayFitbitSoFar = health[today]?.kcalTotal,
            typicalFitbit = typicalFitbit,
            days = days, note = note,
            maintenance = maint, scaleSet = anchor != null,
            scaleNet4w = out.takeLast(28).let { w -> w.firstOrNull { it.trendKg != null }?.trendKg?.let { t0 -> trendNow?.let { ((it - t0) * KCAL_PER_KG / w.size.coerceAtLeast(1)).roundToInt() } } },
            bedClock = bedClock, sleepMin = sleepLen,
        )
    }
}
