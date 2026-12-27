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
 * A day only counts as logged when it has at least 1,200 kcal and looks
 * complete (see [complete]): a day with a forgotten meal would otherwise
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

    /**
     * A hold on the weight range: from [from] through [until] the plan doesn't steer the trend to the middle of the
     * range. 16 Dec: three weeks of loose stools and bloating since 28 Nov put ~1.5 kg on the scale that's likely gut
     * contents and water, and steering against it took the full 250 a day. (Matching burn to the scale before 28 Nov
     * was tried the same day and dropped: that stretch was more active, so it read the weeks since as big deficits and
     * set a 2,885 aim.) [scaleBefore]: when the jump began, for reference. After [until] the range steers as usual.
     */
    data class Hold(val scaleBefore: LocalDate, val from: LocalDate, val until: LocalDate)
    val GUT_HOLD = Hold(LocalDate.of(2026, 11, 28), LocalDate.of(2026, 12, 16), LocalDate.of(2026, 12, 30))
    /** Set by the app ([GUT_HOLD]); none in tests. */
    @Volatile var hold: Hold? = null
    fun holding(d: LocalDate) = hold?.let { d >= it.from && d <= it.until } == true

    const val KCAL_PER_KG = 7700.0          // ~3,500 kcal/lb; early on, water and glycogen make it lower
    const val MIN_LOGGED = 1200.0
    private const val SCALE_SD = 0.6        // kg, day-to-day water/food/gut swing
    private const val LOG_SD_FRAC = 0.15    // logged intake is ±15% (hawker estimates)
    private const val K_DRIFT_SD = 0.004    // the correction can drift slowly (per day)
    const val DAYS = 60L
    /** Burn rate asleep vs the day's average: about BMR (sleeping metabolic rate) over a typical active day's total. */
    const val ASLEEP_RATE = 0.55

    /** Today's net: so far, and by the end of the day if you eat the rest of the plan. */
    data class TodayNet(val soFar: Int, val endOfDay: Int, val restOfPlan: Boolean,
                        /** Lunch or dinner still to come on the plan: late in the day, likely eaten and not logged. */
                        val mainsToCome: List<com.silverajat.lifttracker.meals.Slot> = emptyList())

    fun today(e: Result, entries: List<MealEntry>, date: LocalDate, now: java.time.LocalTime): TodayNet {
        val eaten = MealStore.totals(entries).kcal
        val min = now.hour * 60 + now.minute
        val burnedSoFar = e.todayFitbitSoFar?.let { it * e.k } ?: (e.typicalFitbit * e.k * min / 1440.0)
        // the rest of today's plan (rolling: worked out with what's logged), item by item: see MealPlan.day
        val rest = if (entries.isEmpty()) emptyList()
            else com.silverajat.lifttracker.meals.MealPlan.day(date, entries).filter { !it.optional }
        val mains = setOf(com.silverajat.lifttracker.meals.Slot.LUNCH, com.silverajat.lifttracker.meals.Slot.DINNER)
        return TodayNet(
            soFar = (eaten - burnedSoFar).roundToInt(),
            endOfDay = (eaten + rest.sumOf { it.food.macros.kcal } - e.burnedToday(min)).roundToInt(),
            restOfPlan = rest.isNotEmpty(),
            mainsToCome = rest.filter { !com.silverajat.lifttracker.meals.MealPlan.isExtra(it.food.id) }.map { it.slot }.filter { it in mains }.distinct(),
        )
    }

    /**
     * Each day's plan aim in kcal (11-12 Dec): maintenance that follows your activity, what you actually ate, and your
     * weight range.
     *
     * Burn is on the scale's terms (k: see estimate). The aim is a typical day lately (the Fitbit's median over the 14
     * days before, x k, so it settles to a new routine, like a holiday, within a week or two), minus what's still owed,
     * plus the weight range's nudge ([rangeNudge]).
     *
     * What's owed is each logged day's deviation from what its plan meant (its net, eaten - burned, minus the net its
     * aim asked for), paid back over the next week: 30% the next day, then 20, 15, 12, 10, 8 and 5%. Measuring the deviation, not the
     * raw net, means a payback day isn't paid back again, so a big day is paid back in full and the range's nudge
     * isn't cancelled (12 Dec review: paying back raw nets recovered only half of any surplus). A big Sunday out and a
     * football Monday roughly cancel; days without a full log count as on plan. Held to -700..+1,000 a day.
     *
     * Today also follows today: once today's projected burn is 150+ above the same typical day (a morning run, a day
     * out walking), today's aim adds it straight away; tomorrow then finds today on plan, so nothing is counted twice.
     */
    fun planGaps(e: Result, today: LocalDate, days: Long = 60,
                 nowMin: Int = java.time.LocalTime.now().let { it.hour * 60 + it.minute },
                 planRange: ((LocalDate) -> ClosedFloatingPointRange<Double>)? = null,
                 trendOf: ((LocalDate) -> Double?)? = null,
                 served: Map<LocalDate, Int> = emptyMap()): Map<LocalDate, Int> {
        val fitbit = e.days.associate { it.date to (it.fitbit ?: e.typicalFitbit) }
        val net = e.days.filter { it.logged && it.net != null }.associate { it.date to it.net!!.toDouble() }
        val dev = HashMap<LocalDate, Double>()
        val out = HashMap<LocalDate, Int>()
        var carry = 0.0
        var d = minOf(e.days.firstOrNull()?.date ?: today, today.minusDays(days))
        while (d <= today) {
            val owed = (PAYBACK.withIndex().sumOf { (i, w) -> w * (dev[d.minusDays(i + 1L)] ?: 0.0) } + carry).coerceIn(-1000.0, 700.0)
            // a past day's trend as it stood that day, after its morning weigh-in (what its aim was built on)
            // the range steers the weight trend you see (WeightTrend, passed in by the app); the model's own trend if not
            val trend = trendOf?.invoke(d)
                ?: if (d == today) e.trendKg else (e.days.firstOrNull { it.date == d } ?: e.days.lastOrNull { it.date < d })?.trendKg
            val nudge = if (holding(d)) 0.0 else rangeNudge(trend)
            val pb = plannedBurn(e, fitbit, d, today, nowMin)
            // the aim the plan can actually serve: past the most it can trim or add, the rest isn't owed again the next
            // day (12 Dec final review: at the trim floor "owed" wound up to its cap on a day that was eaten as planned)
            // never more than MAX_DEFICIT under the burn on any one day (14 Dec, for the recomp: muscle gain suffers on
            // big single-day deficits, fat loss only cares about the week); the part of what's owed that doesn't fit
            // today carries to the next days instead of being dropped (the weight range's nudge is recomputed daily)
            // and never more than MAX_SURPLUS over it (17 Dec review): catch-up is spread too, so a short week comes back
            // over the next days, not as one +700 day
            val wanted = pb - owed + nudge
            val capped = wanted.coerceIn(pb - MAX_DEFICIT, pb + MAX_SURPLUS)
            carry = if (d < PLAN_FROM) 0.0 else when {
                capped > wanted -> minOf(capped - wanted, maxOf(owed, 0.0))   // still owed: eaten over
                capped < wanted -> maxOf(capped - wanted, minOf(owed, 0.0))   // still to eat: eaten under
                else -> 0.0
            }
            val aim = capped.let { a -> planRange?.invoke(d)?.let { a.coerceIn(it) } ?: a }
            if (d >= today.minusDays(days)) out[d] = aim.roundToInt()
            // before the plan existed nothing was asked of a day, so it's judged against even: otherwise the range's
            // nudge would be "owed" for days nobody was told about, doubling it for the first few days
            // judged against what the day's plan asked as the app showed it ([served]), when it was saved: worked out
            // again today, a past day's aim moves with anything learned since (the water found later, a new
            // maintenance), so a day eaten exactly to plan was "owed" (17 Dec review: ~100-150 on top of the catch-up)
            net[d]?.let { dev[d] = if (d < PLAN_FROM) it else it - (served[d]?.takeIf { d < today }?.toDouble() ?: (aim - pb)) }
            d = d.plusDays(1)
        }
        return out
    }
    /**
     * The burn a day's aim is built on: a typical day lately (the Fitbit's median of the 14 days before, x k), plus,
     * for today, the projected burn above that once it's 150+ (a morning run). The plan's net for a day is its aim
     * minus this, so the Net tab, bars and notifications judge against the same burn the aim assumed (12 Dec: judging
     * against the live projection instead showed "156 carries" on a day that was on plan).
     */
    fun plannedBurn(e: Result, date: LocalDate, nowMin: Int? = null, today: LocalDate = java.time.LocalDate.now()): Double =
        plannedBurn(e, e.days.associate { it.date to (it.fitbit ?: e.typicalFitbit) }, date, today,
            nowMin ?: java.time.LocalTime.now().let { it.hour * 60 + it.minute })
    private fun plannedBurn(e: Result, fitbit: Map<LocalDate, Double>, d: LocalDate, today: LocalDate, nowMin: Int): Double {
        val recent = (1L..14L).mapNotNull { fitbit[d.minusDays(it)] }.sorted()
        val typical = e.k * (if (recent.size >= 5) median(recent) else e.typicalFitbit)
        val man = e.todayManual * e.k
        val busy = if (d == today && e.todayFitbitSoFar != null)
            ((e.burnedToday(nowMin) - man - typical).takeIf { it >= 150 }?.coerceAtMost(1200.0) ?: 0.0) + man else 0.0
        return typical + busy
    }

    private fun median(sorted: List<Double>) =
        if (sorted.size % 2 == 1) sorted[sorted.size / 2] else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
    // over a week (13 Dec review): paid back 60/25/10/5% the aim hit the plan's trim floor on 17% of days and the
    // part past the floor was never paid back (trend ~57.1-57.3); spread out, the same days fit inside the plan
    private val PAYBACK = listOf(0.3, 0.2, 0.15, 0.12, 0.1, 0.08, 0.05)
    /** The most a day's aim goes under its planned burn (~10% of a typical day). */
    const val MAX_DEFICIT = 250.0
    /** The most a day's aim goes over its planned burn for catch-up or the range (more activity adds on top). */
    const val MAX_SURPLUS = 300.0
    /** The day this plan (payback of deviations and the weight range) started. */
    private val PLAN_FROM: LocalDate = LocalDate.of(2026, 12, 12)

    /**
     * The net (eaten - burned) the plan aims for on [date]: its aim minus the burn (today, the projected burn at
     * [nowMin]). On a payback day that's below 0 on purpose, so the Today tab, widget, notifications and bars judge
     * against it instead of 0 (12 Dec review). 0 for a day without an aim.
     */
    /**
     * Today: the net you land on by eating exactly the plan, given today's projected burn so far. The verdict compares
     * food with the plan (end of day minus this); how today's burn differs from a usual day is a separate matter that
     * the next days' payback deals with ([burnVsPlan]).
     */
    fun todayTarget(e: Result, date: LocalDate, nowMin: Int): Int? =
        com.silverajat.lifttracker.meals.ActivityFuel.aim(date)?.let { it - e.burnedToday(nowMin) }

    /** Today's projected burn minus the burn today's aim was built on (below 0: a quieter day than usual). */
    fun burnVsPlan(e: Result, date: LocalDate, nowMin: Int): Int =
        (e.burnedToday(nowMin) - plannedBurn(e, date, nowMin)).roundToInt()

    /** What each day's plan asked (aim minus planned burn, see [aimNet]), saved as "2026-12-17=207,..." for [planGaps]. */
    fun parseServed(s: String?): Map<LocalDate, Int> = s.orEmpty().split(',').mapNotNull { p ->
        p.split('=').takeIf { it.size == 2 }?.let { (d, v) -> runCatching { LocalDate.parse(d) to v.toInt() }.getOrNull() }
    }.toMap()
    fun saveServed(saved: Map<LocalDate, Int>, d: LocalDate, aimNet: Int): String =
        (saved + (d to aimNet)).filterKeys { it > d.minusDays(21) }.toSortedMap().entries.joinToString(",") { "${it.key}=${it.value}" }

    fun aimNet(e: Result, date: LocalDate, nowMin: Int? = null, today: LocalDate = java.time.LocalDate.now()): Int {
        if (date < PLAN_FROM) return 0   // nothing was asked of days before the plan
        val aim = com.silverajat.lifttracker.meals.ActivityFuel.aim(date) ?: return 0
        return (aim - plannedBurn(e, date, nowMin, today)).roundToInt()
    }

    /** Today's aim against a usual day's burn (today's extra burn included): what the Log tab's line shows. */
    fun aimVsUsual(e: Result, date: LocalDate): Int? =
        com.silverajat.lifttracker.meals.ActivityFuel.aim(date)?.let { (it - e.k * e.typicalFitbit).roundToInt() }

    /**
     * The clock for a plan run of [today] (18 Dec review: a background run that crossed midnight worked out "today" with
     * the next day's clock, read the whole day as extra burn and saved a served aim ~+600 too high): now's minute, or
     * the end of the day once it's over, and whether today is still today.
     */
    fun clockFor(today: LocalDate): Pair<Int, Boolean> {
        val now = java.time.LocalDateTime.now()
        return if (now.toLocalDate() == today) (now.hour * 60 + now.minute) to true else 1440 to false
    }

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

    data class DayNet(val date: LocalDate, val net: Int?, val burned: Int?, val logged: Boolean, val trendKg: Double?, val scaleKg: Double?, val fitbit: Double? = null,
                      /** What's logged that day, also when it isn't counted as fully logged. */
                      val eaten: Int? = null)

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
        /** Minute of the day today's Fitbit figure was read at (null: assume now). */
        val todayReadMin: Int? = null,
        /** When you woke this morning (minute of the day), once last night's sleep has synced. */
        val wakeMin: Int? = null,
        /** Jumps on the scale read as water, not fat ([WaterSteps]): taken out of the weigh-ins the burn and range use. */
        val water: List<WaterSteps.Step> = emptyList(),
        /**
         * The Fitbit's typical burn by each hour of the day (25 values, kcal from midnight to hour 0..24; the median of
         * the last 2 weeks), when there are 5+ days of it: today's extra burn is what's above this by now.
         */
        val burnByHour: List<Double>? = null,
        /** Of [todayFitbitSoFar]: calories from activities you logged yourself (ManualBurn); always counted in full. */
        val todayManual: Double = 0.0,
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
            // a usual day plus whatever's above a usual day by this time (17 Dec review: spreading the usual day evenly
            // over the waking hours took a usual morning gym session for +400 extra, which then shrank ~30 kcal an hour)
            burnByHour?.takeIf { it.size == 25 }?.let { p ->
                val m = (todayReadMin?.coerceAtMost(minutesNow) ?: minutesNow).coerceIn(0, 1440)
                fun at(c: List<Double>, x: Int): Double {
                    val t = x.coerceIn(0, 1440); val h = t / 60
                    return if (h >= 24) c[24] else c[h] + (c[h + 1] - c[h]) * (t % 60) / 60.0
                }
                // what you logged yourself is extra by definition: kept out of the leeway below and added in full
                val extra = soFar - todayManual - at(p, m)
                // 2 hours' leeway for when in the day it happens (18 Dec): the usual day's activity (what it burns above a
                // quiet waking hour) due in the next 2 hours, done early, isn't extra (a walk at 11 for the usual one at
                // 1 added 2 rotis at noon); nor is that of the last 2 hours, not done yet, a quieter day. Real extra
                // outside the usual activity counts in full, straight away.
                val inc = (0 until 24).map { p[it + 1] - p[it] }
                val quiet = inc.subList(7, 23).sorted().let { it[it.size / 4] }
                val act = inc.map { maxOf(0.0, it - quiet) }.runningFold(0.0) { a, b -> a + b }
                val shifted = if (extra > 0) maxOf(0.0, extra - (at(act, m + 120) - at(act, m)))
                    else minOf(0.0, extra + (at(act, m) - at(act, m - 120)))
                return ((typicalFitbit + shifted + todayManual) * k).roundToInt()
            }
            val avg = typicalFitbit / 1440
            val sl = sleepMin.coerceIn(300, 660)
            val awakeRate = (1440 - ASLEEP_RATE * sl) / (1440 - sl)
            // the rest of the day from when today's figure was read (it covers up to then), not from now: between
            // syncs the projection otherwise sank ~2 kcal a minute (12 Dec final review)
            val from = todayReadMin?.coerceAtMost(minutesNow) ?: minutesNow
            val left = (1440 - from).coerceAtLeast(0)
            // the sleep still ahead today: the rest of last night if you're not up yet (13 Dec review: projected as
            // awake, the hours after midnight added up to ~500 to today's aim), and tonight's before midnight
            fun overlap(a: Int, b: Int) = (minOf(b, 1440) - maxOf(a, from)).coerceAtLeast(0)
            val wake = wakeMin ?: (bedClock + sl - 1440).coerceIn(0, 1440)
            val morning = if (wakeMin != null && wakeMin <= from) 0 else overlap(maxOf(bedClock - 1440, 0), wake)
            val asleepLeft = (morning + if (bedClock >= 1440) 0 else overlap(bedClock, 1440)).coerceIn(0, left)
            val rest = avg * (awakeRate * (left - asleepLeft) + ASLEEP_RATE * asleepLeft)
            return ((soFar + rest) * k).roundToInt()
        }
        /** Net calories a day for a weekly weight change. */
        fun netFor(kgPerWeek: Double) = (kgPerWeek * KCAL_PER_KG / 7).roundToInt()
    }

    /**
     * A day counts as fully logged with 65% of its plan and both lunch and dinner logged, or 90% of its plan (dinner out
     * logged under Extras). A forgotten dinner otherwise read as a 700 kcal deficit that the next days fed back (13 Dec
     * review). A day you marked as all you ate ([FullDays]) counts as it is.
     */
    fun complete(entries: List<MealEntry>, eaten: Double, d: LocalDate): Boolean {
        if (FullDays.has(d)) return true
        val plan = com.silverajat.lifttracker.meals.MealPlan.baseTotal(d)
        val mains = entries.map { it.slot }.containsAll(listOf(com.silverajat.lifttracker.meals.Slot.LUNCH, com.silverajat.lifttracker.meals.Slot.DINNER))
        return eaten >= 0.9 * plan || (mains && eaten >= 0.65 * plan)
    }

    fun estimate(
        meals: Map<LocalDate, List<MealEntry>>, weights: List<WeightEntry>, health: Map<LocalDate, HealthDay>, today: LocalDate,
        fallbackBurn: Double = 3000.0,
    ): Result {
        val from = today.minusDays(DAYS)
        // jumps the food can't explain are water, not fat (WaterSteps): the filter works from the scale without them
        val loggedKcal = meals.mapNotNull { (d, m) -> MealStore.totals(m).kcal.takeIf { d < today && it >= MIN_LOGGED && complete(m, it, d) }?.let { d to it } }.toMap()
        // 50 days before the window too (17 Dec review): a jump stays known while its water can still be leaving inside
        // the window (up to 6 weeks on), so the water leaving isn't read as fat lost once the jump itself drops out
        val inWindow = weights.filter { it.date >= from.minusDays(50) && it.date <= today }.sortedBy { it.date }
        val water = WaterSteps.detect(inWindow, loggedKcal)
        val rawScale = inWindow.filter { it.date >= from }.associate { it.date to it.kg }
        val scale = WaterSteps.apply(inWindow, water, forBurn = true).filter { it.date >= from }.associate { it.date to it.kg }
        // a day counts when the Fitbit was worn: Health Connect fills gaps with resting burn, so a day with the watch
        // off still shows ~1,500 kcal; under 1,000 steps it's treated as missing
        val fitbitDays = health.filterKeys { it < today }.mapNotNull { (d, h) ->
            h.kcalTotal?.takeIf { it > 1000 && (h.steps == null || h.steps >= 1000) }?.let { d to it } }.toMap()
        // a typical day is the last 14 (all days until there are 5), the same as the plan's typical day
        val typicalFitbit = (fitbitDays.filterKeys { it >= today.minusDays(14) }.values.takeIf { it.size >= 5 } ?: fitbitDays.values)
            .takeIf { it.isNotEmpty() }?.sorted()?.let { median(it) } ?: fallbackBurn
        // your usual bedtime and time in bed (last 2 weeks), for projecting the rest of today
        val zone = java.time.ZoneId.systemDefault()
        val nights = health.values.mapNotNull { it.sleep }.sortedBy { it.end }.takeLast(14)
        val bedClock = nights.map { n -> n.start.atZone(zone).toLocalTime().let { t -> t.hour * 60 + t.minute }.let { m -> if (m < 12 * 60) m + 1440 else m } }
            .sorted().let { if (it.size >= 3) it[it.size / 2] else 23 * 60 }
        val sleepLen = nights.map { java.time.Duration.between(it.start, it.end).toMinutes().toInt() }.sorted().let { if (it.size >= 3) it[it.size / 2] else 480 }
        fun eaten(d: LocalDate) = meals[d]?.takeIf { it.isNotEmpty() }?.let { MealStore.totals(it).kcal }
        // the usual day hour by hour: the median, at each hour, of how much the last 2 weeks' worn days had burned by then
        val hourly = health.filterKeys { it < today && it >= today.minusDays(14) && it in fitbitDays }.values
            .mapNotNull { h -> h.kcalHours?.takeIf { it.size == 24 && it.sum() > 1000 } }
        val hourDays = hourly.size
        val burnByHour = hourly
            .takeIf { it.size >= 5 }?.let { ds ->
                val cum = ds.map { h -> h.runningFold(0.0) { a, b -> a + b } }
                (0..24).map { i -> median(cum.map { it[i] }.sorted()) }
            }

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
            val logged = e != null && e >= MIN_LOGGED && complete(meals[d].orEmpty(), e, d)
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
            out += DayNet(d, if (logged) (e!! - kk * f).roundToInt() else null, (kk * f).roundToInt(), logged, w, rawScale[d], fitbitDays[d], e?.roundToInt())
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
            else -> "Checked against ${scale.size} weigh-ins and ${out.count { it.logged }} logged days." +
                // whether today's extra burn is judged hour by hour yet (18 Dec: so it can be seen, not guessed)
                (if (burnByHour != null) " Today's extra burn: checked hour by hour ($hourDays days)." else " Today's extra burn: hour-by-hour history not loaded yet ($hourDays of 5 days).")
        }
        return Result(
            k = kEff, kSd = kSd, confidence = conf,
            fitbitOffPct = ((1 / kEff - 1) * 100).roundToInt(),
            avgNet = avgNet,
            scaleNet = slope?.let { (it * KCAL_PER_KG / 7).roundToInt() },
            trendKg = trendNow, trendKgPerWeek = slope,
            todayFitbitSoFar = health[today]?.kcalTotal, todayManual = health[today]?.takeIf { it.kcalTotal != null }?.kcalManual ?: 0.0,
            todayReadMin = health[today]?.readMin,
            wakeMin = health[today]?.sleep?.end?.atZone(zone)?.toLocalTime()?.let { it.hour * 60 + it.minute },
            typicalFitbit = typicalFitbit,
            days = days, note = note,
            maintenance = maint, scaleSet = anchor != null,
            scaleNet4w = out.takeLast(28).let { w -> w.firstOrNull { it.trendKg != null }?.trendKg?.let { t0 -> trendNow?.let { ((it - t0) * KCAL_PER_KG / w.size.coerceAtLeast(1)).roundToInt() } } },
            bedClock = bedClock, sleepMin = sleepLen,
            water = water, burnByHour = burnByHour,
        )
    }
}
