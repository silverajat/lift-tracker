package com.silverajat.lifttracker

import com.silverajat.lifttracker.health.GoogleHealth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class GoogleHealthTest {
    @Test
    fun aFewWildWindowsDontMoveTheNight() {
        val night = List(40) { 32.0 + (it % 5) } + listOf(140.0, 160.0, 150.0)
        val m = GoogleHealth.robustMedian(night)!!
        assertTrue("$m", m in 32.0..36.0)
        assertNull(GoogleHealth.robustMedian(listOf(30.0, 31.0)))
    }

    @Test
    fun usesOursOnlyWhenItsSteadier() {
        val d0 = LocalDate.of(2026, 11, 1)
        // Fitbit's nightly number jumps about (one night doubles), ours stays close
        val fitbit = (0 until 10).associate { d0.plusDays(it.toLong()) to (if (it % 3 == 0) 66.0 else 34.0 + it % 2) }
        val ours = (0 until 10).associate { d0.plusDays(it.toLong()) to GoogleHealth.Night(d0.plusDays(it.toLong()), hrvOurs = 34.0 + it % 2) }
        val s = GoogleHealth.steadiness(ours, fitbit)
        assertEquals(10, s.nights)
        assertTrue(s.toString(), s.useOurs)
        // the other way round: keep Fitbit's
        val swapped = (0 until 10).associate { d0.plusDays(it.toLong()) to GoogleHealth.Night(d0.plusDays(it.toLong()), hrvOurs = fitbit.getValue(d0.plusDays(it.toLong()))) }
        assertFalse(GoogleHealth.steadiness(swapped, ours.mapValues { it.value.hrvOurs!! }).useOurs)
        // too few nights: not yet
        assertFalse(GoogleHealth.steadiness(ours.filterKeys { it < d0.plusDays(5) }, fitbit).useOurs)
    }

    @org.junit.Test fun pagingBackHoldsOnlyWhatsWanted() {
        // 20 pages of 1,000 readings, newest first; wanted: 12,500 down to 12,401 ago
        var held = 0; var asked = 0
        val got = GoogleHealth.pages(20, keep = { it.getInt("n") in 12_401..12_500 }, stop = { it.getInt("n") > 12_500 }) { page ->
            asked++
            val p = page?.toInt() ?: 0
            org.json.JSONObject().put("nextPageToken", "${p + 1}").put("dataPoints", org.json.JSONArray().apply {
                for (i in 0 until 1000) put(org.json.JSONObject().put("n", p * 1000 + i)) })
        }
        held = got.size
        org.junit.Assert.assertEquals(100, held)
        org.junit.Assert.assertEquals(13, asked)
        // the same page token again and again ends it
        asked = 0
        GoogleHealth.pages(20, { true }, { false }) { asked++; org.json.JSONObject().put("nextPageToken", "x") }
        org.junit.Assert.assertEquals(2, asked)
    }

    @org.junit.Test fun googleIsOnlyAskedForHeartRateThatCouldStillSync() {
        val end = 1_000_000_000_000L
        fun act(kcal: Int?) = com.silverajat.lifttracker.activity.Activity("a", com.silverajat.lifttracker.activity.Sport.OTHER, end - 6_300_000L, 6300, null, "Surf", kcal = kcal)
        val h = 3_600_000L
        org.junit.Assert.assertTrue(GoogleHealth.worthAsking(act(null), null, end + h))
        org.junit.Assert.assertFalse(GoogleHealth.worthAsking(act(500), null, end + h))          // the surf: watch off
        org.junit.Assert.assertFalse(GoogleHealth.worthAsking(act(null), null, end + 30 * h))    // too long ago
        org.junit.Assert.assertFalse(GoogleHealth.worthAsking(act(null), end + h, end + h + 60_000))
        org.junit.Assert.assertTrue(GoogleHealth.worthAsking(act(null), end + h, end + 2 * h))
    }

    @Test fun hrvReportShowsZerosAndGaps() {
        val zone = java.time.ZoneId.of("Asia/Jakarta")
        val d = LocalDate.of(2027, 1, 1)
        val from = d.atTime(0, 0).atZone(zone).toInstant()
        val to = d.atTime(1, 0).atZone(zone).toInstant()
        fun at(m: Long) = from.plusSeconds(m * 60)
        val t = com.silverajat.lifttracker.health.HrvReport.text(mapOf(d to (from to to)),
            listOf(at(5) to 20.0, at(600) to 90.0),                                   // the second is long after waking
            listOf(at(5) to 80.0, at(10) to 0.0, at(15) to null, at(20) to 90.0, at(25) to 70.0),
            mapOf(d to GoogleHealth.Night(d, hrvFitbit = 18.0)), zone)
        assertTrue(t, t.contains("2027-01-01, asleep 00:00-01:00"))
        assertTrue(t, t.contains("Fitbit night 18, deep -, ours -"))
        assertTrue(t, t.contains("Health Connect: 1 of ~12, zero/empty 0, median 20"))
        assertTrue(t, t.contains("Google Health: 5 of ~12, zero/empty 2, median 80, 70-90, average 80"))
        assertTrue(t, t.contains("80 0 x 90 70"))
    }
}
