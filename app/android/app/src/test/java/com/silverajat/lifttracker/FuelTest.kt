package com.silverajat.lifttracker

import com.silverajat.lifttracker.health.Energy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FuelTest {
    private val tue = LocalDate.of(2026, 12, 15)
    private fun result(nets: Map<LocalDate, Int>, k: Double = 1.0, trend: Double = 57.0) = Energy.Result(
        k = k, kSd = 0.05, confidence = 80, fitbitOffPct = 0, avgNet = null, scaleNet = null, trendKg = trend,
        trendKgPerWeek = 0.0, todayFitbitSoFar = null, typicalFitbit = 2200.0,
        days = (1L..20L).map { i -> tue.minusDays(i) }.reversed().map { d ->
            val n = nets[d]
            val burn = 2200 + (if (d == tue.minusDays(1)) 500 else 0)
            Energy.DayNet(d, n ?: 0, (k * burn).toInt(), n != null, trend, null, burn.toDouble())
        },
        note = "",
    )
    private fun gap(r: Energy.Result, d: LocalDate = tue, days: Long = 0) = Energy.planGaps(r, tue, days).getValue(d) - (r.k * 2200).toInt()

    @Test fun sportOnItsOwnIsEatenBackOverTheWeek() {
        assertEquals(150, gap(result(mapOf(tue.minusDays(1) to -500))))   // 30% the next day
    }

    @Test fun aBigDayIsPaidBackOverDays() {
        assertEquals(-250, gap(result(mapOf(tue.minusDays(1) to 1000))))   // 30% is 300, capped at 250 (the rest carries)
    }

    @Test fun aPaybackDayIsntPaidBackAgain() {
        // Sunday +800; Monday's plan meant -240 and he landed there: only Sunday's second share (20%) is owed
        val sun = tue.minusDays(2); val mon = tue.minusDays(1)
        assertEquals(-(0.2 * 800).toInt(), gap(result(mapOf(sun to 800, mon to -240))))
    }

    @Test fun daysBeforeThePlanArentOwedTheNudge() {
        // 10 Dec, before the plan: +200 net at a 57.4 trend is owed as +200, not +200 plus the range's -147
        val d = LocalDate.of(2026, 12, 11)
        val r = result(emptyMap(), trend = 57.4).let { r0 -> r0.copy(days = r0.days.filter { it.date < d }.map {
            if (it.date == d.minusDays(1)) it.copy(net = 200, logged = true) else it }) }
        val aim = Energy.planGaps(r, d, 0).getValue(d)
        assertEquals(2200 - 0.3 * 200 + Energy.rangeNudge(57.4), aim.toDouble(), 1.0)
    }

    @Test fun aDayNotFollowedDoesntRunAway() {
        // before the plan, nobody paid anything back: 60 days of +300 must not pile up into the cap
        val d = LocalDate.of(2026, 12, 11)
        val r = result(emptyMap()).let { r0 -> r0.copy(days = r0.days.filter { it.date < d }.map { it.copy(net = 300, logged = true) }) }
        assertEquals(2200 - Energy.MAX_DEFICIT, Energy.planGaps(r, d, 0).getValue(d).toDouble(), 1.0)
    }

    @Test fun theDaysNetIsJudgedOnTheBurnItsAimAssumed() {
        val r = result(emptyMap(), k = 0.9)
        assertEquals(0.9 * 2200, Energy.plannedBurn(r, tue.minusDays(1)), 1.0)
    }

    @Test fun scaleFactorSetsTheAim() {
        assertEquals(1760, Energy.planGaps(result(emptyMap(), k = 0.8), tue, 0).getValue(tue))
    }

    @Test fun weightRange() {
        assertEquals(0.0, Energy.rangeNudge(57.0), 0.01)
        assertEquals(-146.7, Energy.rangeNudge(57.4), 0.5)     // inside, toward 57.0 over 3 weeks
        assertEquals(-300.0, Energy.rangeNudge(58.0), 0.01)    // outside: 2 weeks, capped
        assertEquals(146.7, Energy.rangeNudge(56.6), 0.5)
        assertEquals(300.0, Energy.rangeNudge(56.2), 0.01)
        assertEquals(-Energy.MAX_DEFICIT.toInt(), gap(result(emptyMap(), trend = 58.0)))   // the nudge, capped
    }

    /** The loop over many days: eat the plan's aim (plus one-off surprises), burn a steady 2,200, track the weight. */
    private fun simulate(days: Int, startKg: Double, weightFeedback: Boolean = true, surprise: (Int) -> Int): Pair<List<Int>, Double> {
        val start = tue
        var kg = startKg
        val log = ArrayList<Energy.DayNet>()
        val nets = ArrayList<Int>()
        for (i in 0 until days) {
            val d = start.plusDays(i.toLong())
            val r = Energy.Result(k = 1.0, kSd = 0.05, confidence = 80, fitbitOffPct = 0, avgNet = null, scaleNet = null,
                trendKg = if (weightFeedback) kg else startKg, trendKgPerWeek = 0.0, todayFitbitSoFar = null, typicalFitbit = 2200.0, days = log.toList(), note = "")
            val aim = Energy.planGaps(r, d, 0).getValue(d)
            val net = aim + surprise(i) - 2200
            nets += net
            kg += net / 7700.0
            val t = if (weightFeedback) kg else startKg
            log += Energy.DayNet(d, net, 2200, true, t, t, 2200.0)
        }
        return nets to kg
    }

    @Test fun theTrimFloorDoesntWindUp() {
        // above the range (nudge -300) but the plan can't go under 2,000: eating that floor every day must not pile up
        val start = tue
        val log = ArrayList<Energy.DayNet>()
        val aims = ArrayList<Int>()
        for (i in 0 until 30) {
            val d = start.plusDays(i.toLong())
            val r = Energy.Result(k = 1.0, kSd = 0.05, confidence = 80, fitbitOffPct = 0, avgNet = null, scaleNet = null,
                trendKg = 58.0, trendKgPerWeek = 0.0, todayFitbitSoFar = null, typicalFitbit = 2200.0, days = log.toList(), note = "")
            val aim = Energy.planGaps(r, d, 0, planRange = { 2000.0..3000.0 }).getValue(d)
            aims += aim
            log += Energy.DayNet(d, aim - 2200, 2200, true, 58.0, 58.0, 2200.0)
        }
        assertTrue(aims.toString(), aims.all { it == 2000 })
    }

    @Test fun aBigDayIsPaidBackInFull() {
        // the payback on its own (weight range held still): every kcal of a +1,000 day comes back off
        val (nets, _) = simulate(12, 57.0, weightFeedback = false) { if (it == 1) 1000 else 0 }
        assertEquals(0.0, nets.sum().toDouble(), 30.0)
    }

    @Test fun theRangeIsReachedOnTime() {
        // from 58.0 the plan should bring the trend to ~57.0 within about 6 weeks, without overshooting below the range
        val (_, kg) = simulate(42, 58.0) { 0 }
        assertTrue("$kg", kg in 56.9..57.25)
        val (_, later) = simulate(90, 58.0) { 0 }
        assertTrue("$later", later in 56.95..57.05)
    }

    @Test fun theNightIsProjectedAsSleep() {
        // 1 AM, asleep since 23:30 until a usual 7:30: the rest of the night is sleep, not awake time (13 Dec review:
        // projected as awake it added ~500 to the day's burn)
        val avg = 2800.0 / 1440
        val r = result(emptyMap()).copy(typicalFitbit = 2800.0, todayFitbitSoFar = 60 * avg * Energy.ASLEEP_RATE, todayReadMin = 60,
            bedClock = 23 * 60 + 30, sleepMin = 480)
        assertEquals(2800.0, r.burnedToday(60).toDouble(), 30.0)
        // up at 6 (the night's sleep synced): from then on it's awake time
        val up = r.copy(wakeMin = 6 * 60, todayFitbitSoFar = 360 * avg * Energy.ASLEEP_RATE, todayReadMin = 6 * 60)
        assertTrue(up.burnedToday(6 * 60) > 2800)
    }

    @Test fun aForgottenDinnerDoesntCount() {
        val d = tue
        val plan = com.silverajat.lifttracker.meals.MealPlan.baseTotal(d)
        fun e(slot: com.silverajat.lifttracker.meals.Slot) = com.silverajat.lifttracker.meals.MealEntry("x", d, slot, null, "x",
            com.silverajat.lifttracker.meals.Macros(1.0, 0.0, 0.0, 0.0), 0)
        val noDinner = listOf(e(com.silverajat.lifttracker.meals.Slot.BREAKFAST), e(com.silverajat.lifttracker.meals.Slot.LUNCH))
        assertTrue(!Energy.complete(noDinner, 0.72 * plan, d))
        assertTrue(Energy.complete(noDinner + e(com.silverajat.lifttracker.meals.Slot.DINNER), 0.72 * plan, d))
        assertTrue(Energy.complete(noDinner, 0.95 * plan, d))   // dinner out logged under Extras
    }

    @Test fun aWeeklyNightOutStaysInRange() {
        val (_, kg) = simulate(120, 57.0) { if (it % 7 == 5) 1200 else 0 }
        assertTrue("$kg", kg in 56.8..57.3)
    }

    @Test fun noDayGoesFarUnderButNothingIsDropped() {
        // a +1,500 night: no day after it is more than 250 under the burn, and it still comes back off in full
        val (nets, _) = simulate(20, 57.0, weightFeedback = false) { if (it == 1) 1500 else 0 }
        assertTrue(nets.toString(), nets.drop(2).all { it >= -Energy.MAX_DEFICIT - 1 })
        assertEquals(0.0, nets.sum().toDouble(), 30.0)
    }

    @Test fun onHoldTheWeightRangeDoesntSteer() {
        try {
            Energy.hold = Energy.Hold(tue.minusDays(20), tue.minusDays(1), tue.plusDays(7))
            assertEquals(0, gap(result(emptyMap(), trend = 58.0)))
        } finally { Energy.hold = null }
        assertEquals(-Energy.MAX_DEFICIT.toInt(), gap(result(emptyMap(), trend = 58.0)))
    }

    // water steps (17 Dec): a jump on the scale the food can't explain is water, not fat
    private val wStart = LocalDate.of(2026, 10, 20)
    private val wobble = doubleArrayOf(0.25, -0.1, 0.05, -0.3, 0.15, -0.05, 0.2, -0.2, 0.0, 0.1, -0.15)
    private fun scale(n: Int, f: (Int) -> Double) = (0 until n).map { i ->
        com.silverajat.lifttracker.meals.WeightEntry(wStart.plusDays(i.toLong()), f(i) + wobble[i % wobble.size], 0) }
    private fun ate(n: Int, f: (Int) -> Double = { 2200.0 }) = (0 until n).associate { wStart.plusDays(it.toLong()) to f(it) }
    private val Water = com.silverajat.lifttracker.health.WaterSteps

    @Test fun aJumpTheFoodDoesntExplainIsWater() {
        val w = scale(50) { if (it < 30) 56.8 else 57.7 }
        val steps = Water.detect(w, ate(50))
        assertEquals(steps.toString(), 1, steps.size)
        assertTrue(steps.toString(), kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(wStart.plusDays(30), steps[0].date)) <= 1)
        assertEquals(0.9, steps[0].kg, 0.2)
        assertEquals(56.8, Water.apply(w, steps).takeLast(10).map { it.kg }.average(), 0.15)
    }

    @Test fun aJumpTheFoodExplainsIsntWater() {
        // ~7,000 kcal over in 4 days: that one's real
        assertEquals(emptyList<Any>(), Water.detect(scale(50) { if (it < 30) 56.8 else 57.7 }, ate(50) { if (it in 27..30) 3950.0 else 2200.0 }))
    }

    @Test fun aSteadyTrendOrNoiseIsntAJump() {
        assertEquals(emptyList<Any>(), Water.detect(scale(60) { 57.5 - 0.5 / 7 * it }, ate(60)))
        assertEquals(emptyList<Any>(), Water.detect(scale(60) { 57.0 + 0.3 / 7 * it }, ate(60)))
        assertEquals(emptyList<Any>(), Water.detect(scale(60) { 57.0 }, ate(60)))
    }

    @Test fun waterThatLeavesSlowlyIsntReadAsFatLost() {
        val w = scale(60) { if (it < 25) 56.8 else if (it < 45) 57.7 else 57.7 - 0.9 * minOf(1.0, (it - 45) / 10.0) }
        val steps = Water.detect(w, ate(60))
        assertEquals(steps.toString(), 1, steps.size)
        assertTrue(Water.waterOn(w, wStart.plusDays(35), steps) > 0.6)
        assertTrue(Water.waterOn(w, wStart.plusDays(59), steps) < 0.15)
    }

    private fun loggedDays(n: Int) = (0 until n).associate { i -> wStart.plusDays(i.toLong()).let { d ->
        d to listOf(com.silverajat.lifttracker.meals.MealEntry(d.toString(), d, com.silverajat.lifttracker.meals.Slot.LUNCH, null, "food",
            com.silverajat.lifttracker.meals.Macros(2400.0, 0.0, 0.0, 0.0), 0)) } }
    private fun fitbitDays(n: Int) = (0 until n).associate { i -> wStart.plusDays(i.toLong()).let { d ->
        d to com.silverajat.lifttracker.health.HealthDay(d, 9000, 2700.0, 700.0, 55, 60.0, 97.0, 15.0, null, emptyList(), null) } }

    @Test fun waterDoesntTakeTheBurnDown() {
        val n = 50
        val today = wStart.plusDays(n.toLong())
        val meals = loggedDays(n)
        val health = fitbitDays(n)
        val flat = Energy.estimate(meals, scale(n) { 57.0 }, health, today)
        val jump = Energy.estimate(meals, scale(n) { if (it < 30) 57.0 else 57.9 }, health, today)
        assertEquals(1, jump.water.size)
        assertEquals(flat.maintenance!!.toDouble(), jump.maintenance!!.toDouble(), 100.0)
        assertEquals(flat.trendKg!!, jump.trendKg!!, 0.15)
    }

    @Test fun waterThatStaysCountsAsRealAfterFourWeeks() {
        val w = scale(90) { if (it < 30) 56.8 else 57.7 }
        val steps = Water.detect(w, ate(90))
        assertEquals(steps.toString(), 1, steps.size)
        val s = steps[0]
        assertTrue(Water.waterOn(w, s.until, steps) > 0.6)
        val mid = Water.waterOn(w, s.until.plusDays(7), steps)
        assertTrue("$mid", mid in 0.2..0.6)
        assertEquals(0.0, Water.waterOn(w, s.realBy, steps), 0.01)
        assertEquals(0.0, Water.waterOn(w, wStart.plusDays(89), steps), 0.01)
    }

    @Test fun waterThatTurnsOutRealDoesntTakeTheBurnDownLater() {
        // the jump on day 30 never comes off: through the 4 weeks, the 2 weeks it becomes real and after, the maintenance
        // stays where it would be had the weight been there all along; only the weight range sees it as real
        for (n in listOf(45, 58, 62, 66, 72, 80)) {
            val today = wStart.plusDays(n.toLong())
            val flat = Energy.estimate(loggedDays(n), scale(n) { 57.0 }, fitbitDays(n), today)
            val w = scale(n) { if (it < 30) 57.0 else 57.9 }
            val jump = Energy.estimate(loggedDays(n), w, fitbitDays(n), today)
            assertEquals("day $n", flat.maintenance!!.toDouble(), jump.maintenance!!.toDouble(), 100.0)
            assertEquals("day $n", flat.k, jump.k, 0.04)
            val range = com.silverajat.lifttracker.health.WeightTrend.now(Water.apply(w, jump.water), today)!!
            if (n >= 80) assertTrue("day $n: range sees $range", range > 57.5)
            if (n <= 58) assertTrue("day $n: range sees $range", range < 57.3)
        }
    }

    // 17 Dec review
    @Test fun waterLeavingAfterFourWeeksIsntReadAsFatLostOrAsBloatComingBack() {
        val ways = listOf<(Int) -> Double>(
            { if (it in 30 until 70) 57.9 else 57.0 },                                                       // all at once
            { 57.0 + (if (it >= 30) 0.9 else 0.0) - (if (it >= 70) 0.9 * minOf(1.0, (it - 70) / 7.0) else 0.0) }, // over a week
        )
        for ((k, f) in ways.withIndex()) for (n in listOf(75, 80, 90, 100, 110)) {
            val today = wStart.plusDays(n.toLong())
            val flat = Energy.estimate(loggedDays(n), scale(n) { 57.0 }, fitbitDays(n), today)
            val w = scale(n, f)
            val e = Energy.estimate(loggedDays(n), w, fitbitDays(n), today)
            assertTrue("way $k day $n: ${e.water}", e.water.all { it.kg > 0 })
            assertEquals("way $k day $n", flat.maintenance!!.toDouble(), e.maintenance!!.toDouble(), 100.0)
            val range = com.silverajat.lifttracker.health.WeightTrend.now(Water.apply(w, e.water), today)!!
            if (n >= 90) assertTrue("way $k day $n: range sees $range", range < 57.3)
        }
    }

    @Test fun aRiseSpreadOverTwoWeeksThenASuddenDropIsntWater() {
        assertEquals(emptyList<Any>(), Water.detect(scale(110) { 57.0 + 0.9 * minOf(1.0, maxOf(0.0, (it - 30) / 14.0)) - (if (it >= 70) 0.9 else 0.0) }, ate(110)))
    }

    @Test fun aJumpThatLeftDoesntHideALaterGainAsWater() {
        // the water leaves on day 40; days 45-52 are eaten 880 over, and the scale rises 0.8 kg: that's real
        val w = scale(61) { 57.0 + (if (it in 30 until 40) 0.9 else 0.0) + (if (it >= 46) 0.8 else 0.0) }
        val steps = Water.detect(w, ate(60) { if (it in 45..52) 3280.0 else 2400.0 })
        assertEquals(steps.toString(), 1, steps.size)
        assertTrue(Water.waterOn(w, wStart.plusDays(38), steps) > 0.6)
        assertEquals(0.0, Water.waterOn(w, wStart.plusDays(60), steps), 0.05)
    }

    @Test fun waterLeavingTodayIsntTakenOutTwice() {
        val w = scale(46) { if (it in 30 until 45) 57.9 else 57.0 }
        val steps = Water.detect(w, ate(45))
        assertEquals(1, steps.size)
        assertEquals(w.last().kg, Water.apply(w, steps).last().kg, 0.01)
    }

    @Test fun aPastDayIsJudgedOnWhatItsPlanAskedAsShown() {
        // yesterday was asked for 250 under and ate exactly that: nothing is owed, even though worked out again today
        // its aim would be even
        val r = result(mapOf(tue.minusDays(1) to -250))
        assertEquals(75.0, gap(r).toDouble(), 2.0)
        val served = Energy.planGaps(r, tue, 0, served = mapOf(tue.minusDays(1) to -250)).getValue(tue) - (r.k * 2200).toInt()
        assertEquals(0.0, served.toDouble(), 2.0)
        assertEquals(mapOf(tue.minusDays(1) to -250, tue to 30), Energy.parseServed(Energy.saveServed(Energy.parseServed("2026-12-14=-250"), tue, 30)))
    }

    @Test fun aUsualMorningGymSessionIsntExtraBurn() {
        // a usual day: asleep to 7 (60 an hour), gym 7-9 (350 an hour), then 100 an hour: 2,820 by midnight
        val hours = (0 until 24).map { h -> if (h < 7) 60.0 else if (h < 9) 350.0 else 100.0 }
        val p = hours.runningFold(0.0) { a, b -> a + b }
        val r = result(emptyMap()).copy(typicalFitbit = 2820.0, burnByHour = p)
        // 10 AM after the usual session: a usual day, all day long
        for (m in listOf(10 * 60, 14 * 60, 19 * 60, 23 * 60)) {
            assertEquals("at $m", 2820.0, r.copy(todayFitbitSoFar = p[m / 60], todayReadMin = m).burnedToday(m).toDouble(), 1.0)
        }
        // a 400 kcal run on top, at 6 AM: +400 from then on
        assertEquals(3220.0, r.copy(todayFitbitSoFar = p[10] + 400, todayReadMin = 600).burnedToday(600).toDouble(), 1.0)
        assertEquals(3220.0, r.copy(todayFitbitSoFar = p[20] + 400, todayReadMin = 1200).burnedToday(1200).toDouble(), 1.0)
        // halfway through an hour
        assertEquals(2820.0, r.copy(todayFitbitSoFar = (p[7] + p[8]) / 2, todayReadMin = 7 * 60 + 30).burnedToday(7 * 60 + 30).toDouble(), 1.0)
    }

    @Test fun catchUpIsSpreadNeverMoreThan300Over() {
        assertEquals(150, gap(result(mapOf(tue.minusDays(1) to -500))))
        assertEquals(Energy.MAX_SURPLUS.toInt(), gap(result(mapOf(tue.minusDays(1) to -1500))))   // 30% is 450: 300, the rest carries
        // a -1,500 day: no day after it is more than 300 over, and it all comes back
        val (nets, _) = simulate(20, 57.0, weightFeedback = false) { if (it == 1) -1500 else 0 }
        assertTrue(nets.toString(), nets.drop(2).all { it <= Energy.MAX_SURPLUS + 1 })
        assertEquals(0.0, nets.sum().toDouble(), 30.0)
    }

    @Test fun aMissingHourByHourHistoryIsReadStraightAway() {
        val today = LocalDate.of(2026, 12, 18)
        fun day(i: Int, hours: Boolean) = com.silverajat.lifttracker.health.HealthDay(today.minusDays(i.toLong()), 9000, 2400.0, 700.0, 55, 60.0, 97.0, 15.0,
            null, emptyList(), null, kcalHours = if (hours) List(24) { 100.0 } else null)
        val old = System.currentTimeMillis() - 7 * 3600_000L
        val HC = com.silverajat.lifttracker.health.HealthCache
        assertTrue(HC.needsHours((1..14).map { day(it, it <= 2) }, old, today))         // only the quick read's 2 days
        assertTrue(!HC.needsHours((1..14).map { day(it, true) }, old, today))           // all there
        assertTrue(!HC.needsHours((1..14).map { day(it, false) }, System.currentTimeMillis(), today))   // read just now
    }

    @Test fun activityDoneUpTo2HoursEarlyOrLateIsntExtraOrLess() {
        // a usual day: asleep to 7 (60 an hour), 100 an hour awake, the after-lunch walk 13-14 (250)
        val hours = (0 until 24).map { h -> if (h < 7) 60.0 else if (h == 13) 250.0 else 100.0 }
        val p = hours.runningFold(0.0) { a, b -> a + b }
        val r = result(emptyMap()).copy(typicalFitbit = p[24], burnByHour = p)
        fun burned(soFar: Double, m: Int) = r.copy(todayFitbitSoFar = soFar, todayReadMin = m).burnedToday(m).toDouble()
        // the walk at 11 instead of 1: not extra at noon, nor after 1 when the usual one didn't happen
        assertEquals(p[24], burned(p[12] + 150, 12 * 60), 1.0)
        assertEquals(p[24], burned(p[15], 15 * 60), 1.0)
        // the walk at 3 instead of 1: not a quieter day at 2
        assertEquals(p[24], burned(p[14] - 150, 14 * 60), 1.0)
        // a second walk at 4: extra, in full, straight away
        assertEquals(p[24] + 150, burned(p[17] + 150, 17 * 60), 1.0)
        // a 400 kcal run at 9 AM, no usual activity due till 1: in full
        assertEquals(p[24] + 400, burned(p[10] + 400, 10 * 60), 1.0)
    }

    @Test fun aMisreadNightIsLeftOutLikeTheWatchWasntWorn() {
        val d = LocalDate.of(2026, 12, 24)
        val sleep = com.silverajat.lifttracker.health.SleepSummary(java.time.Instant.EPOCH, java.time.Instant.EPOCH.plusSeconds(8 * 3600L), 252, 17, 46, 189, 272)
        fun day(x: LocalDate) = com.silverajat.lifttracker.health.HealthDay(x, 9000, 2400.0, 700.0, 55, 60.0, 97.0, 15.0, sleep, emptyList(), null, nightHr = 50)
        val out = com.silverajat.lifttracker.health.MisreadNights.apply(listOf(day(d.minusDays(1)), day(d)), setOf(d))
        assertTrue(out[1].sleep == null && out[1].hrvMs == null && out[1].nightHr == null)
        assertEquals(9000L, out[1].steps)                       // the day itself stays
        assertTrue(out[0].sleep != null && out[0].nightHr == 50)  // other nights untouched
    }

    @Test fun aLongAwakeStretchTheHeartRateSaysWasSleepCountsAsSleep() {
        val t0 = java.time.Instant.parse("2026-12-23T16:08:00Z")   // 11:08 PM Jakarta
        fun at(min: Long) = t0.plusSeconds(min * 60)
        fun H(t: java.time.Instant, bpm: Int) = com.silverajat.lifttracker.health.HrSample(t, bpm)
        val stages = listOf(
            com.silverajat.lifttracker.health.SleepStage(at(0), at(16), 1),
            com.silverajat.lifttracker.health.SleepStage(at(16), at(262), 0),     // 4 h 6 min "awake"
            com.silverajat.lifttracker.health.SleepStage(at(262), at(400), 1),
            com.silverajat.lifttracker.health.SleepStage(at(400), at(430), 3),
            com.silverajat.lifttracker.health.SleepStage(at(430), at(524), 1),
            com.silverajat.lifttracker.health.SleepStage(at(524), at(526), 0),
        )
        val s = com.silverajat.lifttracker.health.SleepSummary(at(0), at(526), 278, 0, 30, 248, 248, stages)
        val asleepHr = (0L until 16L).map { H(at(it), 55) } + (262L until 524L).map { H(at(it), 54 + (it % 3).toInt()) }
        val R = com.silverajat.lifttracker.health.SleepRepair
        // no heart rate in the stretch: the sensor lost him
        val lost = R.repair(s, asleepHr)
        assertEquals(246, lost.repairedMin); assertEquals(278 + 246, lost.totalMin); assertEquals(2, lost.awakeMin)
        // heart rate there at sleeping level
        assertEquals(246, R.repair(s, asleepHr + (16L until 262L).map { H(at(it), 56) }).repairedMin)
        // heart rate clearly up: really awake, left alone
        assertEquals(0, R.repair(s, asleepHr + (16L until 262L).map { H(at(it), 72) }).repairedMin)
        // waking at the end of the night is never touched, nor a short stretch
        val endAwake = s.copy(stages = stages.dropLast(1) + com.silverajat.lifttracker.health.SleepStage(at(524), at(600), 0))
        assertEquals(246, R.repair(endAwake, asleepHr).repairedMin)
        val short = s.copy(stages = listOf(stages[0], com.silverajat.lifttracker.health.SleepStage(at(16), at(46), 0), stages[2]))
        assertEquals(0, R.repair(short, asleepHr).repairedMin)
    }

    @Test fun caloriesYouEnterCountOnTopOfWhatTheWatchLogged() {
        val zone = java.time.ZoneId.of("Asia/Makassar")
        val d = LocalDate.of(2026, 12, 26)
        val start = d.atTime(10, 30).atZone(zone).toInstant().toEpochMilli()
        fun act(rec: Double?) = com.silverajat.lifttracker.activity.Activity("a1", com.silverajat.lifttracker.activity.Sport.OTHER, start, 105 * 60,
            note = "Surf", kcal = 500, recordedKcal = rec)
        // resting from the night hours: 60 an hour = 1 a minute
        fun day(x: LocalDate) = com.silverajat.lifttracker.health.HealthDay(x, 9000, 2400.0, 700.0, 55, 60.0, 97.0, 15.0, null, emptyList(), null,
            kcalHours = (0 until 24).map { h -> if (h < 7) 60.0 else 2400.0 / 24 })
        val days = (5 downTo 0).map { day(d.minusDays(it.toLong())) }
        val MB = com.silverajat.lifttracker.health.ManualBurn
        assertEquals(1.0, MB.restPerMin(days), 0.01)
        // watch off: it logged resting (105), the rest is added, spread over 10:30-12:15
        val off = MB.apply(days, listOf(act(105.0)), zone).last()
        assertEquals(2400.0 + 395, off.kcalTotal!!, 0.1)
        assertEquals(395.0, off.kcalManual, 0.1)
        assertEquals(395.0, off.kcalHours!!.sum() - days.last().kcalHours!!.sum(), 0.1)
        assertEquals(395.0 * 30 / 105, off.kcalHours!![10] - 100.0, 0.1)
        assertEquals(395.0 * 15 / 105, off.kcalHours!![12] - 100.0, 0.1)
        // not synced yet: never less than resting is taken as logged
        assertEquals(395.0, MB.apply(days, listOf(act(0.0)), zone).last().kcalManual, 0.1)
        assertEquals(395.0, MB.apply(days, listOf(act(null)), zone).last().kcalManual, 0.1)
        // watch on: it already counted most of it
        assertEquals(20.0, MB.apply(days, listOf(act(480.0)), zone).last().kcalManual, 0.1)
        assertEquals(0.0, MB.apply(days, listOf(act(650.0)), zone).last().kcalManual, 0.1)
        // other days untouched, and nothing without calories entered
        assertEquals(2400.0, MB.apply(days, listOf(act(105.0)), zone)[4].kcalTotal!!, 0.1)
        assertEquals(2400.0, MB.apply(days, listOf(act(105.0).copy(kcal = null)), zone).last().kcalTotal!!, 0.1)
    }

    @Test fun loggedCaloriesCountInFullTodayNotEatenByTheLeeway() {
        val hours = (0 until 24).map { h -> if (h < 7) 60.0 else if (h == 13) 250.0 else 100.0 }
        val p = hours.runningFold(0.0) { a, b -> a + b }
        val r = result(emptyMap()).copy(typicalFitbit = p[24], burnByHour = p)
        // 395 logged at 10:30-12:15, the usual walk due 1-2 PM: all 395 extra, at 1 PM and after
        assertEquals(p[24] + 395, r.copy(todayFitbitSoFar = p[13] + 395, todayManual = 395.0, todayReadMin = 13 * 60).burnedToday(13 * 60).toDouble(), 1.0)
        // the same 395 from the watch alone at 1 PM: the walk's 150 counts as early, not extra
        assertEquals(p[24] + 245, r.copy(todayFitbitSoFar = p[13] + 395, todayReadMin = 13 * 60).burnedToday(13 * 60).toDouble(), 1.0)
    }

    @Test fun aDayMarkedAsAllYouAteCountsAndGivesFoodBack() {
        val FD = com.silverajat.lifttracker.health.FullDays
        val n = 40
        val today = wStart.plusDays(n.toLong())
        val y = today.minusDays(1)
        val light = loggedDays(n) + (y to listOf(com.silverajat.lifttracker.meals.MealEntry("y", y, com.silverajat.lifttracker.meals.Slot.LUNCH, null, "food",
            com.silverajat.lifttracker.meals.Macros(1500.0, 0.0, 0.0, 0.0), 0)))
        try {
            FD.use(emptySet())
            val before = Energy.estimate(light, scale(n) { 57.0 }, fitbitDays(n), today)
            assertTrue(!before.days.last().logged && before.days.last().net == null)
            assertEquals(1500, before.days.last().eaten)
            FD.use(setOf(y))
            val after = Energy.estimate(light, scale(n) { 57.0 }, fitbitDays(n), today)
            assertTrue(after.days.last().logged && after.days.last().net!! < -500)
            // only that day changes: the ones before keep their status
            assertEquals(before.days.dropLast(1).map { it.logged }, after.days.dropLast(1).map { it.logged })
            // eaten well under: today's aim goes up, never down
            val a0 = Energy.planGaps(before, today, 0, 720).getValue(today)
            val a1 = Energy.planGaps(after, today, 0, 720).getValue(today)
            assertTrue("$a0 -> $a1", a1 > a0)
        } finally { FD.use(emptySet()) }
    }

    @Test fun aUsualAmountPastThePlansMaxDoesntCrash() {
        val F = com.silverajat.lifttracker.meals.Foods
        val P = com.silverajat.lifttracker.meals.MealPlan
        val was = F.usual
        val wasHome = P.home
        try {
            P.home = true
            for (oats in listOf(5.0, 60.0, 80.0)) {
                F.usual = mapOf("oats" to mapOf("g" to oats))
                for (i in 0L..6L) P.range(LocalDate.of(2026, 12, 28).plusDays(i)).let { assertTrue(it.start <= it.endInclusive) }
            }
        } finally { F.usual = was; P.home = wasHome }
    }

    @Test fun crashLoopNeedsTwoRecentCrashes() {
        val c = com.silverajat.lifttracker.CrashLog
        assertTrue(!c.looping(listOf(1_000_000L), 1_010_000L))
        assertTrue(c.looping(listOf(1_000_000L, 1_020_000L), 1_030_000L))
        assertTrue(!c.looping(listOf(1_000_000L, 1_020_000L), 2_000_000L))
    }

    @Test fun theDailyReadIsShortOnceTheresHistory() {
        val HC = com.silverajat.lifttracker.health.HealthCache
        fun saved(n: Int) = com.silverajat.lifttracker.health.HealthCache.Saved((0 until n).map {
            com.silverajat.lifttracker.health.HealthDay(LocalDate.of(2026, 12, 29).minusDays(it.toLong()), 1, 2000.0, 1.0, 55, 60.0, 97.0, 15.0, null, emptyList(), null) }, 0, 0)
        assertEquals(90, HC.span(null, false))
        assertEquals(90, HC.span(saved(5), false))
        assertEquals(16, HC.span(saved(60), false))
        assertEquals(90, HC.span(saved(60), true))    // a new max heart rate: every day's strain again
    }
}
