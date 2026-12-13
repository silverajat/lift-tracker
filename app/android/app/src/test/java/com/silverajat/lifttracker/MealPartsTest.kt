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
            assertEquals(2263.0, t.kcal, 15.0)
            assertTrue("protein ${t.protein}", t.protein in 118.0..132.0)   // the 2.2 g/kg target, not more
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
            fuel.set(mapOf(d to (base - 250).toInt()))   // honey (-66), bread (-85), sweet potato 150 -> 50 g (-86), a little makhana
            val day = m.day(d)
            val bowl = day.single { it.food.id == "home_bowl" }.food
            assertEquals(85.0, bowl.amounts.getValue("rice"), 0.01)
            assertEquals(50.0, bowl.amounts.getValue("ubi"), 0.01)
            assertTrue(day.none { it.slot == com.silverajat.lifttracker.meals.Slot.BREAKFAST && it.food.id in setOf("honey20", "bread") })
            assertEquals(-250.0, m.plannedTotal(d).kcal - base, 20.0)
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
            // lunch stays the mixed rice he had; the 300 goes to dinner, the snack and the bowl
            assertTrue(plan.any { it.slot == com.silverajat.lifttracker.meals.Slot.LUNCH && it.food.id == "mixed_rice" })
            assertTrue(plan.none { it.slot == com.silverajat.lifttracker.meals.Slot.LUNCH && it.food.id == "chicken_rice" })
            val total = eaten.sumOf { it.macros.kcal } + m.remaining(plan, eaten).sumOf { it.food.macros.kcal }
            assertEquals(base + 300, total, 60.0)
            // the afternoon snack already logged too: extras can still go in it (it's eaten whenever)
            val withSnack = eaten + m.day(d).filter { it.slot == com.silverajat.lifttracker.meals.Slot.SNACK }.map { log(it.slot, it.food.id) }
            fuel.set(mapOf(d to (base + 600).toInt()))
            assertTrue(m.day(d, withSnack).any { it.slot == com.silverajat.lifttracker.meals.Slot.SNACK && m.isExtra(it.food.id) })
            // a big lunch instead (+300 over plan) with the aim back at base: the rest of the day trims for it
            fuel.set(mapOf(d to base.toInt()))
            val bigLunch = eaten + com.silverajat.lifttracker.meals.MealEntry("x", d, com.silverajat.lifttracker.meals.Slot.LUNCH, null, "extra", com.silverajat.lifttracker.meals.Macros(300.0, 8.0, 45.0, 9.0), 0)
            val trimmed = m.day(d, bigLunch)
            val total2 = bigLunch.sumOf { it.macros.kcal } + m.remaining(trimmed, bigLunch).sumOf { it.food.macros.kcal }
            assertEquals(base, total2, 60.0)
        } finally { fuel.set(emptyMap()) }
    }
}
