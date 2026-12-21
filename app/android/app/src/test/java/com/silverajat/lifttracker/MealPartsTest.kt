package com.silverajat.lifttracker

import com.silverajat.lifttracker.meals.Foods
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MealPartsTest {
    @Test
    fun mixedRiceAddsUpAndLosesTheTofu() {
        val usual = Foods.withAmounts(Foods.base("mixed_rice_red")!!, null)
        assertEquals(700.0, usual.macros.kcal, 10.0)
        assertEquals(43.0, usual.macros.protein, 0.5)
        assertTrue(usual.name, usual.name.startsWith("Mixed rice with red rice:"))
        val noTofu = Foods.withAmounts(Foods.base("mixed_rice_red")!!, usual.amounts + ("tofu" to 0.0))
        assertEquals("Mixed rice with red rice (no braised tofu)", noTofu.name)
        assertEquals(37.0, noTofu.macros.protein, 0.5)
    }

    @Test
    fun saladSwapsChickpeasForKidneyBeans() {
        val b = Foods.base("salad_egg")!!
        val usual = Foods.withAmounts(b, null)
        assertEquals(700.0, usual.macros.kcal, 15.0)
        val swap = Foods.withAmounts(b, usual.amounts + ("chickpeas" to 0.0) + ("kidney" to 1.0))
        assertEquals("Salad bowl (no chickpeas, +kidney beans)", swap.name)
        val carrot = Foods.withAmounts(Foods.base("salad_carrot")!!, null)
        assertTrue(carrot.name, carrot.name.startsWith("Salad bowl:"))
    }

    @Test
    fun weetBixWeighed() {
        val w = Foods.get("weetbix")
        assertEquals(106.2, w.macros.kcal, 0.5)
        assertEquals(3.87, w.macros.fibre, 0.05)
        assertEquals("Weet-Bix Original, 30 g", w.name)
        assertEquals(141.6, Foods.withAmounts(Foods.base("weetbix")!!, mapOf("g" to 40.0)).macros.kcal, 0.5)
        val day = com.silverajat.lifttracker.meals.MealPlan.day(java.time.LocalDate.of(2026, 11, 30))
        assertTrue(day.none { it.food.id == "clusters" })
        assertEquals(2, day.count { it.food.id.startsWith("weetbix") })
    }

    @org.junit.Test
    fun jamInsteadOfPeanutButterAndHoney() {
        val j = Foods.get("jam")
        assertEquals(51.25, j.macros.kcal, 0.3)
        assertEquals(12.5, j.macros.carbs, 0.05)
        assertEquals(0.0, j.macros.fat, 1e-9)
        assertEquals(61.5, Foods.withAmounts(Foods.base("jam")!!, mapOf("g" to 30.0)).macros.kcal, 0.3)
        val day = com.silverajat.lifttracker.meals.MealPlan.day(java.time.LocalDate.of(2026, 12, 3))
        assertTrue(day.any { it.food.id == "honey15" })    // afternoon slice: 15 g honey since 6 Dec
        assertEquals(13.35, Foods.get("honey15").macros.carbs, 0.01)
        assertTrue(day.none { it.food.id == "mayvers10" || it.food.id == "honey10" })
        assertTrue(day.any { it.food.id == "sleep_tea" })
    }

    @org.junit.Test
    fun homePlanInIndonesiaMatchesTheDay() {
        val mp = com.silverajat.lifttracker.meals.MealPlan
        mp.home = true
        try {
            val d = java.time.LocalDate.of(2026, 12, 14)   // a Monday at home
            val day = mp.day(d)
            assertEquals(1, day.count { it.food.id == "home_shake" })
            assertTrue(day.any { it.food.id == "makhana" } && day.any { it.food.id == "oats" })
            assertEquals(1, day.count { it.food.id == "banana" })
            assertTrue(day.any { it.food.id == "coconut_fresh" && !it.optional })
            assertTrue(day.none { it.food.id.startsWith("weetbix") || it.food.id == "mixed_rice" || it.food.id == "shake" })
            val t = mp.plannedTotal(d)
            assertEquals(2335.0, t.kcal, 15.0)   // Monday's 2 kiwis, his Sari Roti, Greenfields yoghurt and skim milk (14 Dec)
            assertTrue(day.any { it.slot == com.silverajat.lifttracker.meals.Slot.YOGHURT && it.food.id == "kiwi2" })
            assertTrue("protein ${t.protein}", t.protein in 116.0..132.0)   // about the 2.2 g/kg target, not more
            assertTrue("carbs ${t.carbs}", t.carbs >= 320)
            assertTrue("fat ${t.fat}", t.fat in 46.0..62.0)              // above the 0.8 g/kg floor
            assertTrue("fibre ${t.fibre}", t.fibre >= 40)
            assertTrue(day.any { it.food.id == "home_dal_bowl" } && day.any { it.food.id == "home_bowl" })
            assertEquals(730.2, Foods.get("home_bowl").macros.kcal, 1.0)
            assertEquals(614.0, Foods.get("home_dal_bowl").macros.kcal, 1.0)
            // rotis by the piece: 30 g atta each, no ghee
            assertEquals(614.0 + 102.0, Foods.withAmounts(Foods.base("home_dal_bowl")!!, mapOf("roti" to 3.0)).macros.kcal, 1.0)
        } finally { mp.home = false }
    }

    @Test fun homeTrimsInASensibleOrder() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 15)
        m.home = true
        try {
            val base = m.plannedTotal(d).kcal
            fuel.set(mapOf(d to (base - 120).toInt()))   // a little from each: the snack and the oats stay
            val day = m.day(d)
            val bowl = day.single { it.food.id == "home_bowl" }.food
            val makhana = day.single { it.food.id == "makhana" }.food.amounts.getValue("g")
            val oats = day.single { it.food.id == "oats" }.food.amounts.getValue("g")
            assertTrue("makhana $makhana oats $oats", makhana in 10.0..25.0 && oats in 10.0..25.0)
            assertTrue(bowl.amounts.toString(), bowl.amounts.getValue("ubi") < 150.0 && bowl.amounts.getValue("rice") < 85.0)
            // the carbs before training stay
            assertTrue(day.any { it.slot == com.silverajat.lifttracker.meals.Slot.BREAKFAST && it.food.id == "honey20" })
            assertTrue(day.any { it.slot == com.silverajat.lifttracker.meals.Slot.BREAKFAST && it.food.id == "home_bread" })
            assertEquals(-120.0, m.plannedTotal(d).kcal - base, 12.0)
            fuel.set(mapOf(d to (base - 600).toInt()))   // as far as it goes: rice stops at 70 g
            assertEquals(70.0, m.day(d).single { it.food.id == "home_bowl" }.food.amounts.getValue("rice"), 0.01)
        } finally { m.home = false; fuel.set(emptyMap()) }
    }

    @Test fun restOfPlanCountsSubstitutesOnce() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val d = java.time.LocalDate.of(2026, 12, 14)   // a Monday: kiwi in the bowl
        val e = com.silverajat.lifttracker.health.Energy.Result(k = 1.0, kSd = 0.05, confidence = 80, fitbitOffPct = 0,
            avgNet = null, scaleNet = null, trendKg = 57.0, trendKgPerWeek = 0.0, todayFitbitSoFar = null,
            typicalFitbit = 2200.0, days = emptyList(), note = "")
        fun entry(slot: com.silverajat.lifttracker.meals.Slot, id: String?) = com.silverajat.lifttracker.meals.MealEntry(
            id ?: "x", d, slot, id, id ?: "photo", if (id != null) Foods.get(id).macros else com.silverajat.lifttracker.meals.Macros(400.0, 10.0, 60.0, 10.0), 0)
        val now = java.time.LocalTime.of(10, 0)
        val all = m.plannedTotal(d).kcal
        // mango instead of the kiwi: the kiwi no longer counts, the rest of the bowl still does
        val withMango = com.silverajat.lifttracker.health.Energy.today(e, listOf(entry(com.silverajat.lifttracker.meals.Slot.YOGHURT, "mango")), d, now)
        val kiwi = m.day(d).first { it.slot == com.silverajat.lifttracker.meals.Slot.YOGHURT && it.food.id == "kiwi2" }.food.macros.kcal
        val restMango = withMango.endOfDay + e.burnedToday(600) - Foods.get("mango").macros.kcal
        assertEquals(all - kiwi, restMango, 1.0)
        // a photo breakfast stands in for the whole planned breakfast
        val photo = com.silverajat.lifttracker.health.Energy.today(e, listOf(entry(com.silverajat.lifttracker.meals.Slot.BREAKFAST, null)), d, now)
        val breakfast = m.day(d).filter { it.slot == com.silverajat.lifttracker.meals.Slot.BREAKFAST && !it.optional }.sumOf { it.food.macros.kcal }
        assertEquals(all - breakfast, photo.endOfDay + e.burnedToday(600) - 400.0, 1.0)
    }

    @Test fun planChangesRollForwardToMealsNotYetEaten() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 13)   // a Sunday: mixed rice for lunch and dinner
        val base = m.plannedTotal(d).kcal
        fun log(slot: com.silverajat.lifttracker.meals.Slot, id: String) =
            com.silverajat.lifttracker.meals.MealEntry(id, d, slot, id, id, Foods.get(id).macros, 0)
        try {
            // breakfast, shake and lunch (mixed rice) eaten as planned; then the aim rises by 300
            val eaten = m.day(d).filter { it.slot in setOf(com.silverajat.lifttracker.meals.Slot.BREAKFAST, com.silverajat.lifttracker.meals.Slot.POST_WORKOUT, com.silverajat.lifttracker.meals.Slot.LUNCH) && !it.optional }.map { log(it.slot, it.food.id) }
            fuel.set(mapOf(d to (base + 300).toInt()))
            val plan = m.day(d, eaten)
            // lunch is done (nothing more planned there); the 300 goes to dinner, the snack and the bowl
            assertTrue(plan.none { it.slot == com.silverajat.lifttracker.meals.Slot.LUNCH })
            val total = eaten.sumOf { it.macros.kcal } + plan.sumOf { it.food.macros.kcal }
            assertEquals(base + 300, total, 60.0)
            // the afternoon snack already logged too: extras can still go in it (it's eaten whenever)
            val withSnack = eaten + m.day(d).filter { it.slot == com.silverajat.lifttracker.meals.Slot.SNACK }.map { log(it.slot, it.food.id) }
            fuel.set(mapOf(d to (base + 600).toInt()))
            assertTrue(m.day(d, withSnack).any { it.slot == com.silverajat.lifttracker.meals.Slot.SNACK && m.isExtra(it.food.id) })
            // a big lunch instead (+300 over plan) with the aim back at base: the rest of the day trims for it
            fuel.set(mapOf(d to base.toInt()))
            val bigLunch = eaten + com.silverajat.lifttracker.meals.MealEntry("x", d, com.silverajat.lifttracker.meals.Slot.LUNCH, null, "extra", com.silverajat.lifttracker.meals.Macros(300.0, 8.0, 45.0, 9.0), 0)
            val trimmed = m.day(d, bigLunch)
            val total2 = bigLunch.sumOf { it.macros.kcal } + trimmed.sumOf { it.food.macros.kcal }
            assertEquals(base, total2, 60.0)
        } finally { fuel.set(emptyMap()) }
    }

    private fun slot(name: String) = com.silverajat.lifttracker.meals.Slot.valueOf(name)
    private fun ms(d: java.time.LocalDate, min: Int) = d.atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() + min * 60_000L
    private fun logged(d: java.time.LocalDate, p: com.silverajat.lifttracker.meals.PlannedItem, min: Int) =
        com.silverajat.lifttracker.meals.MealEntry("e$min${p.food.id}", d, p.slot, p.food.id, p.food.name, p.food.macros, ms(d, min), amounts = p.food.amounts)

    /** Each meal's usual time (minutes after midnight). */
    private val usual = mapOf("BREAKFAST" to 420, "POST_WORKOUT" to 510, "LUNCH" to 750, "SNACK" to 960, "DINNER" to 1140,
        "YOGHURT" to 1260, "SUPPLEMENTS" to 1320, "EXTRA" to 1320)

    /** Log the plan item by item, re-planned after every tap, as he would; returns what was eaten. */
    private fun followTapByTap(d: java.time.LocalDate, start: List<com.silverajat.lifttracker.meals.MealEntry> = emptyList(), from: Int = 0): List<com.silverajat.lifttracker.meals.MealEntry> {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val log = start.toMutableList()
        var t = from
        repeat(80) {
            t += 2
            val first = m.day(d, log, ms(d, t)).firstOrNull { !it.optional } ?: return log
            t = maxOf(t, usual.getValue(first.slot.name))
            val next = m.day(d, log, ms(d, t)).firstOrNull { !it.optional } ?: return log
            log += logged(d, next, t)
        }
        return log
    }

    @Test fun followingThePlanTapByTapLandsOnTheAim() {
        // every aim the plan can serve, every day of the week, both plans: tapping in each item as the plan shows it
        // (it re-plans after every tap) lands within the plan's steps of the aim (13 Dec review: off by up to 369)
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val bad = ArrayList<String>()
        try {
            for (home in listOf(false, true)) {
                m.home = home
                for (k in 0L..6L) {
                    val d = java.time.LocalDate.of(2026, 12, 14).plusDays(k)
                    val r = m.range(d)
                    var aim = r.start + 25
                    while (aim <= r.endInclusive - 25) {
                        fuel.set(mapOf(d to aim.toInt()))
                        val eaten = followTapByTap(d).sumOf { it.macros.kcal }
                        if (kotlin.math.abs(eaten - aim.toInt()) > 60) bad += "${if (home) "home" else "sg"} $d aim ${aim.toInt()} ate ${eaten.toInt()}"
                        aim += 37
                    }
                }
            }
        } finally { m.home = false; fuel.set(emptyMap()) }
        assertTrue(bad.take(12).joinToString("\n") + "\n(${bad.size} off)", bad.isEmpty())
    }

    @Test fun trimmedFoodStaysOffOnceAMealIsStarted() {
        // home, at the trim floor: breakfast honey and bread are off; logging the coconut water mustn't bring them back
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 14)
        m.home = true
        try {
            val floor = m.range(d).start.toInt()
            fuel.set(mapOf(d to floor))
            val coconut = m.day(d).first { it.food.id == "coconut_fresh" }
            val log = listOf(logged(d, coconut, 420))
            val plan = m.day(d, log, ms(d, 421))
            assertTrue(plan.toString(), plan.none { it.slot == slot("BREAKFAST") && it.food.id in setOf("honey20", "bread", "home_bread") })
            assertEquals(floor.toDouble(), log.sumOf { it.macros.kcal } + plan.sumOf { it.food.macros.kcal }, 30.0)
        } finally { m.home = false; fuel.set(emptyMap()) }
    }

    @Test fun aLoggedExtraDoesntHideTheNextOne() {
        // Singapore at the most the plan can serve: the afternoon banana logged, the rest of the day still adds up
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 14)
        try {
            val top = m.range(d).endInclusive.toInt()
            fuel.set(mapOf(d to top))
            val upToSnack = followTapByTap(d).filter { it.slot.ordinal <= slot("SNACK").ordinal }
            val plan = m.day(d, upToSnack, ms(d, 17 * 60))
            assertEquals(top.toDouble(), upToSnack.sumOf { it.macros.kcal } + plan.sumOf { it.food.macros.kcal }, 60.0)
        } finally { fuel.set(emptyMap()) }
    }

    @Test fun moreFoodLaterGoesToMealsStillToCome() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 14)
        m.home = true
        try {
            val base = m.baseTotal(d)
            fuel.set(mapOf(d to base.toInt()))
            // lunch had at 12:30 as planned
            val morning = followTapByTap(d).filter { it.slot.ordinal <= slot("LUNCH").ordinal }
            // 1:45 PM: a walk lifts the aim by 300; lunch is done, so no more rotis there
            fuel.set(mapOf(d to base.toInt() + 300))
            val after = m.day(d, morning, ms(d, 13 * 60 + 45))
            assertTrue(after.toString(), after.none { it.slot == slot("LUNCH") })
            assertEquals(base + 300, morning.sumOf { it.macros.kcal } + after.sumOf { it.food.macros.kcal }, 60.0)
            // but right after logging the roti and sabzi (12:32), more rotis can still go with it
            val justLunch = m.day(d, morning, ms(d, 12 * 60 + 32))
            assertTrue(justLunch.toString(), justLunch.any { it.slot == slot("LUNCH") && it.food.id == "roti_extra" })
        } finally { m.home = false; fuel.set(emptyMap()) }
    }

    @Test fun extraLoggedFirstDoesntStandInForTheMain() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val d = java.time.LocalDate.of(2026, 12, 14)
        val extra = com.silverajat.lifttracker.meals.PlannedItem(slot("DINNER"), Foods.get("rice_extra"))
        val plan = m.day(d, listOf(logged(d, extra, 1140)), ms(d, 1141))
        assertTrue(plan.any { it.slot == slot("DINNER") && !m.isExtra(it.food.id) })
        // a photo of the bowl covers all of it
        val photo = com.silverajat.lifttracker.meals.MealEntry("p", d, slot("YOGHURT"), null, "photo", com.silverajat.lifttracker.meals.Macros(300.0, 20.0, 40.0, 5.0), ms(d, 1260))
        assertTrue(m.day(d, listOf(photo), ms(d, 1261)).none { it.slot == slot("YOGHURT") })
    }

    @Test fun pastDaysKeepThePlanTheyHad() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        try {
            m.home = true
            m.loadPlaces(null, true)   // home since 13 Dec
            assertTrue(!m.homeOn(java.time.LocalDate.of(2026, 12, 12)))
            assertTrue(m.homeOn(java.time.LocalDate.of(2026, 12, 13)))
            assertTrue(m.day(java.time.LocalDate.of(2026, 12, 12)).none { it.food.id.startsWith("home_") })
            m.places = m.places + (java.time.LocalDate.of(2027, 1, 10) to false)
            m.loadPlaces(m.savePlaces(), false)
            assertTrue(!m.homeOn(java.time.LocalDate.of(2027, 1, 11)))
            assertTrue(m.homeOn(java.time.LocalDate.of(2027, 1, 9)))
        } finally { m.home = false; m.places = emptyMap() }
    }

    @Test fun somethingElseInTheSnackIsOnTopNotInstead() {
        // a protein brownie and protein milk logged in the afternoon snack: the planned snack is still to come, trimmed
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 13)
        try {
            fuel.set(mapOf(d to m.baseTotal(d).toInt()))
            val brownie = com.silverajat.lifttracker.meals.MealEntry("b", d, slot("SNACK"), null, "protein brownie",
                com.silverajat.lifttracker.meals.Macros(150.0, 12.0, 15.0, 5.0), ms(d, 736))
            val plan = m.day(d, listOf(brownie), ms(d, 740))
            val snack = plan.filter { it.slot == slot("SNACK") }
            assertTrue(plan.toString(), snack.any { it.food.id == "bread" })
            assertTrue(snack.none { it.food.id == "weetbix" })   // the first trim: 106 off for the brownie's 150
            assertEquals(m.baseTotal(d), 150.0 + plan.sumOf { it.food.macros.kcal }, 60.0)
        } finally { fuel.set(emptyMap()) }
    }

    @Test fun switchingThereAndBackLeavesThePastAlone() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val d = java.time.LocalDate.of(2026, 12, 20)
        try {
            m.home = false; m.places = emptyMap()
            m.switchTo(true, d); m.switchTo(false, d)
            assertTrue(!m.homeOn(d.minusDays(5)) && !m.homeOn(d))
            m.switchTo(true, d)
            assertTrue(!m.homeOn(d.minusDays(1)) && m.homeOn(d) && m.homeOn(d.plusDays(3)))
        } finally { m.home = false; m.places = emptyMap() }
    }

    @Test fun aSnackBeforeLunchDoesntCloseLunch() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 14)
        m.home = true
        try {
            fuel.set(mapOf(d to m.range(d).endInclusive.toInt()))
            val brownie = com.silverajat.lifttracker.meals.MealEntry("b", d, slot("SNACK"), null, "brownie",
                com.silverajat.lifttracker.meals.Macros(300.0, 30.0, 30.0, 8.0), ms(d, 11 * 60))
            val lunch = m.day(d).first { it.slot == slot("LUNCH") && !m.isExtra(it.food.id) }
            val plan = m.day(d, listOf(brownie, logged(d, lunch, 12 * 60 + 30)), ms(d, 12 * 60 + 32))
            assertTrue(plan.toString(), plan.any { it.slot == slot("LUNCH") && it.food.id == "roti_extra" })
        } finally { m.home = false; fuel.set(emptyMap()) }
    }

    @Test fun aSmallDrinkIsOnTopOfTheMealAndADinnerOutUnderExtrasIsTheDinner() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val d = java.time.LocalDate.of(2026, 12, 14)
        val kopi = com.silverajat.lifttracker.meals.MealEntry("k", d, slot("LUNCH"), null, "kopi", com.silverajat.lifttracker.meals.Macros(80.0, 2.0, 12.0, 3.0), ms(d, 750))
        assertTrue(m.day(d, listOf(kopi), ms(d, 751)).any { it.slot == slot("LUNCH") })
        val out = com.silverajat.lifttracker.meals.MealEntry("o", d, slot("EXTRA"), null, "dinner out", com.silverajat.lifttracker.meals.Macros(1000.0, 40.0, 100.0, 40.0), ms(d, 19 * 60))
        val plan = m.day(d, listOf(out), ms(d, 19 * 60 + 5))
        assertTrue(plan.none { it.slot == slot("DINNER") })
        assertTrue(plan.any { it.slot == slot("LUNCH") })
    }

    @Test fun aSingaporeBreakfastCoversTheHomeOneAfterSwitching() {
        // breakfast logged on the Singapore plan, then Where I am switched to home the same day
        val m = com.silverajat.lifttracker.meals.MealPlan
        val d = java.time.LocalDate.of(2026, 12, 13)
        try {
            m.home = false
            val sg = m.day(d).filter { it.slot == slot("BREAKFAST") }.mapIndexed { i, p -> logged(d, p, 420 + i) }
            m.home = true
            assertTrue(m.day(d, sg, ms(d, 16 * 60)).none { it.slot == slot("BREAKFAST") })
        } finally { m.home = false }
    }

    @Test fun otherBreadAndHoneyDontCoverTheCoconutWater() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val d = java.time.LocalDate.of(2026, 12, 14)
        m.home = true
        try {
            fun custom(n: String, k: Double) = com.silverajat.lifttracker.meals.MealEntry(n, d, slot("BREAKFAST"), null, n,
                com.silverajat.lifttracker.meals.Macros(k, 2.0, k / 4, 1.0), ms(d, 400))
            val byId = m.day(d).filter { it.slot == slot("BREAKFAST") && it.food.id in setOf("banana", "caffeine") }.map { logged(d, it, 400) }
            val plan = m.day(d, byId + listOf(custom("Bread", 100.0), custom("Honey", 30.0)), ms(d, 401))
            val breakfast = plan.filter { it.slot == slot("BREAKFAST") }.map { it.food.id }
            assertTrue(breakfast.toString(), "coconut_fresh" in breakfast && "home_bread" !in breakfast)
        } finally { m.home = false }
    }

    @Test fun whatsLeftOfAMealIsSkippedOnceALaterOneIsLogged() {
        // home: breakfast without the coconut water, then the shake: the coconut water's calories go to the rest of the day
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 14)
        m.home = true
        try {
            val aim = m.baseTotal(d).toInt() - 200
            fuel.set(mapOf(d to aim))
            val full = m.day(d)
            val log = full.filter { it.slot == slot("BREAKFAST") && it.food.id != "coconut_fresh" }.map { logged(d, it, 420) } +
                full.filter { it.slot == slot("POST_WORKOUT") }.map { logged(d, it, 510) }
            val plan = m.day(d, log, ms(d, 600))
            assertTrue(plan.toString(), plan.none { it.slot == slot("BREAKFAST") })
            assertEquals(aim.toDouble(), log.sumOf { it.macros.kcal } + plan.sumOf { it.food.macros.kcal }, 60.0)
        } finally { m.home = false; fuel.set(emptyMap()) }
    }

    @Test fun aTrimmedDishKeepsAShortName() {
        // trimmed 5 g at a time, the dinner bowl's name says its amounts once, not once per step
        val b = Foods.get("home_bowl")
        var f = b
        for (g in listOf(145.0, 140.0, 135.0, 130.0)) f = Foods.withAmounts(f, f.amounts + ("ubi" to g))
        assertEquals(1, Regex("\\(").findAll(f.name).count())
        assertTrue(f.name, f.name.startsWith("Dinner bowl (") && "130" in f.name)
    }

    @Test fun homeEquipmentCountsSeparately() {
        val r = com.silverajat.lifttracker.data.Routines
        val home = com.silverajat.lifttracker.data.Place.HOME
        val sg = com.silverajat.lifttracker.data.Place.SG
        assertEquals(3, r.countKey(3, sg))
        assertTrue(r.countKey(3, home) != 3 && r.countKey(1, home) != 1 && r.countKey(6, home) != 6)
        assertEquals(5, r.countKey(5, home))   // lateral raises: the same at both gyms
        assertTrue(r.countKey(2, home) != 2 && r.countKey(8, home) != 8 && r.countKey(4, home) != 4)
        assertEquals(21, r.countKey(21, home))
    }

    @Test fun singaporeFrom17DecHasMakhanaAndOats() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2027, 1, 19)   // a Tuesday back in Singapore
        try {
            m.home = false; m.places = emptyMap()
            val day = m.day(d)
            assertTrue(day.toString(), day.none { it.food.id.startsWith("weetbix") })
            assertTrue(day.any { it.slot == slot("SNACK") && it.food.id == "makhana" })
            assertTrue(day.any { it.slot == slot("SNACK") && it.food.id == "bread" } && day.any { it.slot == slot("SNACK") && it.food.id == "honey15" })
            assertTrue(day.any { it.slot == slot("YOGHURT") && it.food.id == "oats_fp" })
            assertEquals(116.4, Foods.get("oats_fp").macros.kcal, 0.5)
            assertEquals(4.35, Foods.get("oats_fp").macros.protein, 0.05)
            // the day before the switch keeps Weet-Bix
            assertEquals(2, m.day(java.time.LocalDate.of(2026, 12, 15)).count { it.food.id.startsWith("weetbix") })
            val base = m.plannedTotal(d).kcal
            // a bigger day: more oats in the bowl
            fuel.set(mapOf(d to (base + 300).toInt()))
            assertTrue(m.day(d).any { it.slot == slot("YOGHURT") && it.food.id == "oats_fp_extra" })
            assertEquals(300.0, m.plannedTotal(d).kcal - base, 60.0)
            // a little lighter: some makhana comes off first, the bread stays
            fuel.set(mapOf(d to (base - 50).toInt()))
            val trim = m.day(d).single { it.slot == slot("SNACK") && it.food.id == "makhana" }
            assertEquals(15.0, trim.food.amounts.getValue("g"), 0.01)
            assertEquals(-50.0, m.plannedTotal(d).kcal - base, 15.0)
            fuel.set(mapOf(d to (base - 250).toInt()))
            val small = m.day(d)
            assertTrue(small.none { it.food.id == "makhana" } && small.any { it.food.id == "coconut_water" })
        } finally { m.home = false; m.places = emptyMap(); fuel.set(emptyMap()) }
    }

    @Test fun homeShakeInUltraMilkFrom18Dec() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        try {
            m.home = true; m.places = emptyMap()
            val after = m.day(java.time.LocalDate.of(2026, 12, 21))
            assertEquals(1, after.count { it.food.id == "home_shake_um" })
            assertTrue(after.none { it.food.id == "home_shake" })
            val um = Foods.get("home_shake_um").macros
            assertEquals(240.0, um.kcal, 1.0)       // 130 whey + 110 milk
            assertEquals(32.0, um.protein, 0.1)
            assertEquals(5.0, um.fat, 0.1)
            // days before keep the skim-milk shake, and shakes already logged keep their numbers
            assertEquals(1, m.day(java.time.LocalDate.of(2026, 12, 14)).count { it.food.id == "home_shake" })
            assertEquals(205.0, Foods.get("home_shake").macros.kcal, 1.0)
        } finally { m.home = false; m.places = emptyMap() }
    }

    @Test fun aBigHomeDayFillsTheBowlsOatsLast() {
        val m = com.silverajat.lifttracker.meals.MealPlan
        val fuel = com.silverajat.lifttracker.meals.ActivityFuel
        val d = java.time.LocalDate.of(2026, 12, 22)
        try {
            m.home = true; m.places = emptyMap()
            val base = m.plannedTotal(d).kcal
            fuel.set(mapOf(d to (base + 700).toInt()))
            val day = m.day(d)
            val oats = day.single { it.slot == slot("YOGHURT") && it.food.id == "oats" }
            assertTrue(oats.food.amounts.getValue("g") > 30.0)
            assertTrue(oats.food.amounts.getValue("g") <= 60.0)
            assertEquals(700.0, m.plannedTotal(d).kcal - base, 60.0)
        } finally { m.home = false; m.places = emptyMap(); fuel.set(emptyMap()) }
    }
}
