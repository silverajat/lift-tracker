package com.silverajat.lifttracker

import com.silverajat.lifttracker.health.Energy
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class FuelTest {
    private val tue = LocalDate.of(2026, 12, 15)
    private fun result(nets: Map<LocalDate, Int>) = Energy.Result(
        k = 1.0, kSd = 0.05, confidence = 80, fitbitOffPct = 0, avgNet = null, scaleNet = null, trendKg = 57.0,
        trendKgPerWeek = 0.0, todayFitbitSoFar = null, typicalFitbit = 2200.0,
        days = (1L..20L).map { i -> tue.minusDays(i) }.reversed().map { d ->
            val n = nets[d]
            val burn = 2200 + (if (d == tue.minusDays(1)) 500 else 0)
            Energy.DayNet(d, n ?: 0, burn, n != null, 57.0, null, burn.toDouble())
        },
        note = "",
    )

    @Test fun bigSundayAndSportMondayCancel() {
        val sun = tue.minusDays(2); val mon = tue.minusDays(1)
        // Sunday out: +800; Monday football: -500 (normal food, big burn)
        val g = Energy.planGaps(result(mapOf(sun to 800, mon to -500)), tue, { 2200.0 }, days = 0)
        assertEquals(0.6 * 500 - 0.25 * 800, g.getValue(tue).toDouble(), 1.0)   // +100: under a chicken-rice swap
    }

    @Test fun sportOnItsOwnIsEatenBackMostlyNextDay() {
        val g = Energy.planGaps(result(mapOf(tue.minusDays(1) to -500)), tue, { 2200.0 }, days = 1)
        assertEquals(300, g.getValue(tue))
        assertEquals(0, g.getValue(tue.minusDays(1)))
    }

    @Test fun scaleMaintenanceSetsTheAim() {
        // logs say even, but the scale says maintenance is 1,900 on a Fitbit averaging ~2,225: the aim comes down
        val r = result(emptyMap()).copy(maintenance = 1900)
        val g = Energy.planGaps(r, tue, { 2200.0 }, days = 0)
        assertEquals(1900.0 / ((19 * 2200.0 + 2700) / 20) * 2200 - 2200, g.getValue(tue).toDouble(), 2.0)
    }

    @Test fun weightRange() {
        assertEquals(0.0, Energy.rangeNudge(57.0), 0.01)
        assertEquals(-146.7, Energy.rangeNudge(57.4), 0.5)     // inside, toward 57.0 over 3 weeks
        assertEquals(-300.0, Energy.rangeNudge(58.0), 0.01)    // outside: 2 weeks, capped
        assertEquals(146.7, Energy.rangeNudge(56.6), 0.5)
        assertEquals(300.0, Energy.rangeNudge(56.2), 0.01)
        val g = Energy.planGaps(result(emptyMap()).copy(trendKg = 58.0), tue, { 2200.0 }, days = 0)
        assertEquals(-300, g.getValue(tue))
    }

    @Test fun aBigDayIsPaidBackOverDays() {
        val g = Energy.planGaps(result(mapOf(tue.minusDays(1) to 1000)), tue, { 2200.0 }, days = 0)
        assertEquals(-600, g.getValue(tue))
    }
}
