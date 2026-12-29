package com.silverajat.lifttracker.meals

import java.time.DayOfWeek
import kotlin.math.roundToInt
import java.time.LocalDate

/**
 * Rajat's meal plan (Nov 2026) as data, with estimated macros per item.
 *
 * Estimates: packaged items use their usual label values (whey and milks
 * from the plan's own numbers); hawker meals are educated guesses from
 * typical portions and are the least certain (+-20%). Everything is per
 * portion as eaten.
 */
data class Macros(val kcal: Double, val protein: Double, val carbs: Double, val fat: Double, val fibre: Double = 0.0) {
    operator fun plus(o: Macros) = Macros(kcal + o.kcal, protein + o.protein, carbs + o.carbs, fat + o.fat, fibre + o.fibre)
    operator fun times(k: Double) = Macros(kcal * k, protein * k, carbs * k, fat * k, fibre * k)

    companion object {
        val ZERO = Macros(0.0, 0.0, 0.0, 0.0)
    }
}

/** A weighed ingredient: [per] is the macros for one gram or ml. */
data class Part(val key: String, val label: String, val unit: String, val default: Double, val per: Macros)

/** [parts] = the amounts you can change (grams/ml); [amounts] = what this one has. */
data class Food(val id: String, val name: String, val macros: Macros, val note: String = "",
                val parts: List<Part> = emptyList(), val amounts: Map<String, Double> = emptyMap())

object Foods {
    private fun per(m: Macros, amount: Double) = m * (1.0 / amount)
    private fun one(key: String, label: String, unit: String, amount: Double, m: Macros) = listOf(Part(key, label, unit, amount, per(m, amount)))

    /** Macros with calories worked out from them (4/4/9 + 2 per g fibre), so the parts add up. */
    private fun at(p: Double, c: Double, f: Double, fib: Double = 0.0) = Macros(4 * p + 4 * c + 9 * f + 2 * fib, p, c, f, fib)

    /** Units counted in whole servings (steppers in the app), not weighed. */
    val COUNTED = setOf("scoop", "cup", "portion", "egg", "roti")

    // mixed rice, scoop by scoop (see the breakdown below): 0 to leave a dish out, 2 for an extra scoop
    private fun mixedRice(red: Boolean) = listOf(
        if (red) Part("rice", "Red rice", "cup", 1.0, at(5.0, 52.0, 1.5, 3.0)) else Part("rice", "White rice", "cup", 1.0, at(5.0, 57.0, 0.6, 0.8)),
        Part("chicken", "Braised chicken & mushroom", "scoop", 3.0, at(25.0 / 3, 3.0, 10.0 / 3, 2.0 / 3)),
        Part("egg", "Tomato egg", "scoop", 1.0, at(6.0, 6.0, 7.0, 0.5)),
        Part("tofu", "Braised tofu", "scoop", 1.0, at(6.0, 2.0, 3.5, 1.3)),
        Part("greens", "Greens", "scoop", 1.0, at(1.0, 3.0, 3.0, 1.2)),
    )

    // salad bowl: chickpeas swap for kidney beans when they run out, egg for carrot
    private fun salad(egg: Boolean) = listOf(
        Part("rice", "Brown/red rice", "portion", 1.0, at(6.0, 49.0, 2.0, 4.0)),
        Part("chicken", "Citrus-lime chicken", "portion", 1.0, at(22.0, 4.0, 6.0)),
        Part("chickpeas", "Chickpeas", "scoop", 1.0, at(3.5, 11.0, 1.0, 3.0)),
        Part("kidney", "Kidney beans", "scoop", 0.0, at(3.5, 9.0, 0.2, 2.5)),
        Part("edamame", "Edamame", "scoop", 1.0, at(4.5, 3.5, 2.5, 2.0)),
        Part("egg", "Egg", "egg", if (egg) 1.0 else 0.0, at(6.0, 0.5, 5.0)),
        Part("carrot", "Carrot", "scoop", if (egg) 0.0 else 1.0, at(0.5, 5.0, 0.1, 1.4)),
        Part("broccoli", "Broccoli", "scoop", 1.0, at(1.5, 3.0, 0.2, 1.0)),
        Part("dressing", "Sesame dressing", "portion", 1.0, at(0.5, 2.0, 7.0)),
    )

    // Home (Indonesia) bowl, cooked yourself, every part weighed (tempeh and tofu raw, rice cooked). Per gram, from
    // USDA: brown/red rice cooked 123 kcal, 2.7 g protein, 25.6 g carbs, 1.0 g fat, 1.6 g fibre per 100 g; tempeh
    // 192 / 20.3 / 7.6 / 10.8; regular tofu (tahu) 76 / 8.1 / 1.9 / 4.8 / 0.3; edamame, shelled 121 / 11.9 / 8.9 /
    // 5.2 / 5.2; mixed vegetables 35 / 2.4 / 7.2 / 0.4 / 3.3; oil 9 kcal and 1 g fat a gram.
    private fun g100(kcal: Double, p: Double, c: Double, f: Double, fib: Double = 0.0) = Macros(kcal, p, c, f, fib) * 0.01
    private fun homeBowl(riceG: Double) = listOf(
        // weighed dry (USDA brown/red rice, raw: 367 kcal, 7.5 g protein, 76 g carbs, 3.2 g fat, 3.6 g fibre per 100 g);
        // 85 g dry is about 255 g cooked
        Part("rice", "Red rice, dry", "g", riceG, g100(367.0, 7.54, 76.25, 3.2, 3.6)),
        // sweet potato (ubi), raw, USDA: 86 / 1.6 / 20.1 / 0.05 / 3.0 per 100 g; boiled, steamed or air-fried
        Part("ubi", "Sweet potato, raw", "g", 150.0, g100(86.0, 1.57, 20.12, 0.05, 3.0)),
        Part("tofu", "Tofu (tahu), raw", "g", 150.0, g100(76.0, 8.08, 1.87, 4.78, 0.3)),
        // kept for protein: without it the day falls to ~111 g
        Part("tempeh", "Tempeh, raw", "g", 60.0, g100(192.0, 20.3, 7.64, 10.8)),
        Part("edamame", "Edamame, shelled", "g", 0.0, g100(121.0, 11.9, 8.91, 5.2, 5.2)),
        Part("veg", "Vegetables", "g", 0.0, g100(35.0, 2.4, 7.2, 0.4, 3.3)),
        Part("oil", "Oil", "g", 5.0, Macros(9.0, 0.0, 0.0, 1.0)),
        // green chutney (mint, coriander, chilli, lime, no coconut: an estimate, ~50 kcal per 100 g); no sambal
        Part("chutney", "Green chutney", "g", 30.0, g100(50.0, 2.0, 8.3, 1.0, 3.3)),
        Part("kecap", "Kecap manis", "g", 0.0, g100(270.0, 2.0, 65.0, 0.0)),
    )
    // home dal-rice plate, Indian style: white basmati rice; dal (lentils, USDA cooked: 116 kcal, 9.0 g protein,
    // 20.1 g carbs, 0.4 g fat, 7.9 g fibre per 100 g) with a 5 g oil tadka; a sabzi of 150 g vegetables cooked in
    // 5 g oil; tofu.
    // Roti (whole wheat, no ghee, 40 g: USDA chapati) and paneer (~296 kcal, 18 g protein, 23 g fat per 100 g) are
    // there to swap in, at 0.
    private fun dalBowl() = listOf(
        Part("rice", "Rice, cooked", "g", 0.0, g100(130.0, 2.69, 28.2, 0.28, 0.4)),
        // a roti = 30 g whole-wheat atta, no ghee (USDA whole-wheat flour: 340 / 13.2 / 72 / 2.5 / 10.7 per 100 g)
        Part("roti", "Roti (30 g atta)", "roti", 2.0, g100(340.0, 13.2, 72.0, 2.5, 10.7) * 30.0),
        // one creamy pot: whole urad dal (weighed dry; USDA mungo beans, raw: 341 / 25.2 / 59.0 / 1.6 / 18.3 per 100 g),
        // all the vegetables (onion and tomato included) and the tofu, half of it blended in instead of cream
        Part("dal", "Whole urad dal, dry", "g", 50.0, g100(341.0, 25.2, 59.0, 1.64, 18.3)),
        Part("veg", "Vegetables (onion, tomato and the rest)", "g", 230.0, g100(35.0, 2.4, 7.2, 0.4, 3.3)),
        Part("tofu", "Tofu, raw (half blended in)", "g", 150.0, g100(76.0, 8.08, 1.87, 4.78, 0.3)),
        Part("oil", "Butter, ghee or oil", "g", 5.0, Macros(9.0, 0.0, 0.0, 1.0)),
        Part("paneer", "Paneer", "g", 0.0, g100(296.0, 18.0, 3.0, 23.0)),
    )
    // home shake: the same whey, in milk. His skim milk's label (14 Dec): 60 kcal, 6 g protein, 9 g carbs, 0 g fat per
    // 200 ml (kept under the key "lowfat" so amounts already saved still apply); full cream if that's all there is
    private val homeShake = listOf(
        Part("whey", "Whey (ON Gold Standard)", "g", 32.0, Macros(4.0625, 0.75, 0.09375, 0.0625)),
        Part("creatine", "Creatine", "g", 5.0, Macros.ZERO),
        Part("lowfat", "Skim milk", "ml", 250.0, g100(30.0, 3.0, 4.5, 0.0)),
        Part("fullcream", "Plain full cream milk", "ml", 0.0, g100(61.0, 3.2, 4.8, 3.3)),
    )
    // from 18 Dec: Ultra Milk (Ultrajaya) UHT, his label per 250 ml: 110 kcal, 8 g protein, 13 g carbs, 3 g fat, 2 g
    // fibre. Its own food so the shakes already logged with skim milk keep their numbers
    private val homeShakeUltra = listOf(
        Part("whey", "Whey (ON Gold Standard)", "g", 32.0, Macros(4.0625, 0.75, 0.09375, 0.0625)),
        Part("creatine", "Creatine", "g", 5.0, Macros.ZERO),
        Part("ultra", "Ultra Milk", "ml", 250.0, g100(44.0, 3.2, 5.2, 1.2, 0.8)),
    )

    /** Things you weigh or measure, and their ingredients. */
    private val weighed: Map<String, List<Part>> = mapOf(
        "home_bowl" to homeBowl(85.0),
        "home_bowl_sport" to homeBowl(125.0),
        "home_dal_bowl" to dalBowl(),
        "home_shake" to homeShake,
        "home_shake_um" to homeShakeUltra,
        // makhana (fox nuts), plain or dry-roasted: 347 kcal, 9.7 g protein, 76.9 g carbs, 0.1 g fat, 14.7 g fibre per 100 g (ICMR)
        "makhana" to one("g", "Makhana", "g", 30.0, g100(347.0, 9.7, 76.9, 0.1, 14.7) * 30.0),
        // rolled oats (USDA): 379 / 13.2 / 67.7 / 6.5 / 10.1 per 100 g; in the yoghurt bowl at home, for the Weet-Bix
        "oats" to one("g", "Rolled oats", "g", 30.0, g100(379.0, 13.2, 67.7, 6.5, 10.1) * 30.0),
        // FairPrice Rolled Oats 1 kg ($4.80), label per 100 g: 388 kcal, 14.5 g protein, 60.4 g carbs, 7.7 g fat, 8.5 g
        // fibre; in the Singapore yoghurt bowl from 17 Dec, for the Weet-Bix
        "oats_fp" to one("g", "FairPrice rolled oats", "g", 30.0, g100(388.0, 14.5, 60.4, 7.7, 8.5) * 30.0),
        // added to the 9 PM bowl after an active day (ActivityFuel), from 17 Dec
        "oats_fp_extra" to one("g", "FairPrice rolled oats", "g", 30.0, g100(388.0, 14.5, 60.4, 7.7, 8.5) * 30.0),
        // Greenfields blueberry yoghurt, his label (14 Dec): 140 kcal, 3 g protein, 22 g carbs, 4 g fat, 4 g fibre per 120 g
        "yoghurt_plain" to one("g", "Greenfields blueberry yoghurt", "g", 125.0, g100(116.67, 2.5, 18.33, 3.33, 3.33) * 125.0),
        "mixed_rice" to mixedRice(false),
        "mixed_rice_red" to mixedRice(true),
        "salad_egg" to salad(true),
        "salad_carrot" to salad(false),
        // your labels: whey 130 kcal / 32 g; milks from the plan's shake totals
        "shake" to listOf(
            Part("whey", "Whey (ON Gold Standard)", "g", 32.0, Macros(4.0625, 0.75, 0.09375, 0.0625)),
            Part("creatine", "Creatine", "g", 3.0, Macros.ZERO),
            Part("hl", "Marigold HL milk", "ml", 100.0, Macros(0.49, 0.042, 0.067, 0.006)),
            Part("soy", "NutriSoy no sugar", "ml", 100.0, Macros(0.40, 0.043, 0.012, 0.020, 0.013)),
        ),
        "coconut_water" to one("ml", "Coconut water", "ml", 250.0, Macros(55.0, 0.5, 13.0, 0.0)),
        // fresh young coconut (USDA coconut water: 19 kcal, 0.7 g protein, 3.7 g carbs, 0.2 g fat, 1.1 g fibre per 100 g);
        // it varies with the coconut, roughly 40-60 kcal a glass
        "coconut_fresh" to one("ml", "Fresh coconut water", "ml", 250.0, Macros(47.5, 1.8, 9.3, 0.5, 2.75)),
        "honey20" to one("g", "Honey", "g", 20.0, Macros(66.0, 0.1, 17.8, 0.0)),
        "honey10" to one("g", "Honey", "g", 10.0, Macros(33.0, 0.0, 8.9, 0.0)),
        // afternoon slice since 6 Dec (in place of 25 g black cherry spread: same carbs)
        "honey15" to one("g", "Honey", "g", 15.0, Macros(49.5, 0.0, 13.35, 0.0)),
        "mayvers10" to one("g", "Peanut butter", "g", 10.0, Macros(58.5, 2.45, 2.15, 4.2, 0.75)),
        // label values are per 50 g; you have 25 g (from 28 Nov)
        "clusters" to listOf(Part("g", "Protein clusters", "g", 25.0, per(Macros(207.0, 8.3, 16.2, 10.1, 8.5), 50.0))),
        // Sanitarium label: 2 biscuits (31 g) = 459 kJ (110 kcal), 3.8 g protein, 20.4 g carbs, 0.4 g fat, 4.0 g fibre
        // Sanitarium label, per 100 g: 1480 kJ (354 kcal), 12.4 g protein, 65.9 g carbs, 1.3 g fat, 12.9 g fibre
        "weetbix" to one("g", "Weet-Bix", "g", 30.0, per(Macros(354.0, 12.4, 65.9, 1.3, 12.9), 100.0) * 30.0),
        "weetbix_bowl" to one("g", "Weet-Bix", "g", 30.0, per(Macros(354.0, 12.4, 65.9, 1.3, 12.9), 100.0) * 30.0),
        // added to the 9 PM bowl after an active day (ActivityFuel)
        "weetbix_extra" to one("g", "Weet-Bix", "g", 30.0, per(Macros(354.0, 12.4, 65.9, 1.3, 12.9), 100.0) * 30.0),
        // added to lunch at home after an active day: 30 g whole-wheat atta, no ghee (USDA flour: 340 / 13.2 / 72 / 2.5 / 10.7)
        "roti_extra" to one("roti", "Roti (30 g atta)", "roti", 1.0, g100(340.0, 13.2, 72.0, 2.5, 10.7) * 30.0),
        "yoghurt" to one("g", "Yoghurt", "g", 125.0, Macros(95.0, 5.0, 18.1, 0.2)),
        "blueberries" to one("g", "Blueberries", "g", 125.0, Macros(71.0, 0.9, 18.0, 0.4, 3.0)),
        "psyllium" to one("g", "Psyllium husk", "g", 5.0, Macros(20.0, 0.0, 4.0, 0.0, 4.0)),
        // St Dalfour label, per 100 g: 205 kcal (869 kJ), 0.6 g protein, 0 g fat, 50 g carbs (47 g sugars), 1.1 g fibre.
        // 25 g on the afternoon slice, weighed, in place of 10 g peanut butter + 10 g honey (2 Dec)
        "jam" to one("g", "Black cherry spread", "g", 25.0, per(Macros(205.0, 0.6, 50.0, 0.0, 1.1), 100.0) * 25.0),
    )

    /** Your usual amounts (food id -> part -> amount), loaded from the meal store. */
    @Volatile var usual: Map<String, Map<String, Double>> = emptyMap()

    /** [f] with these amounts: macros and name worked out from the grams. */
    fun withAmounts(f: Food, amounts: Map<String, Double>?): Food {
        val parts = weighed[f.id] ?: return f
        val a = parts.associate { it.key to (amounts?.get(it.key) ?: it.default) }
        val m = parts.fold(Macros.ZERO) { acc, p -> acc + p.per * a.getValue(p.key) }
        fun n(v: Double) = if (v == Math.floor(v)) "%.0f".format(v) else "%.1f".format(v)
        val name = if (f.id == "shake")
            "Whey ${n(a.getValue("whey"))} g + creatine ${n(a.getValue("creatine"))} g, ${n(a.getValue("hl"))} ml HL milk + ${n(a.getValue("soy"))} ml NutriSoy"
            else if (parts.size > 1) {
                // a dish of parts: its name, plus what's different from how it usually comes
                val diff = parts.mapNotNull { p ->
                    val v = a.getValue(p.key)
                    when {
                        v == p.default -> null
                        v == 0.0 -> "no ${p.label.lowercase()}"
                        p.default == 0.0 -> "+${if (v == 1.0) "" else n(v) + " "}${p.label.lowercase()}"
                        else -> "${n(v)} ${p.label.lowercase()}"
                    }
                }
                // from the dish as listed, not [f]'s own name: an already-changed dish (a trim 5 g at a time) kept
                // adding its amounts to the name (15 Dec)
                val listed = byId[f.id]?.name ?: f.name
                listed.substringBefore(":") + (if (diff.isEmpty()) ": " + listed.substringAfter(":").trim() else " (${diff.joinToString(", ")})")
            }
            else f.name.substringBeforeLast(",") + ", ${n(a.values.first())} ${parts.first().unit}"
        return f.copy(name = name, macros = m, parts = parts, amounts = a)
    }

    private val base: List<Food> = listOf(
        Food("coconut_water", "UFC Refresh coconut water, 250 ml", Macros(55.0, 0.5, 13.0, 0.0)),
        Food("coconut_fresh", "Fresh young coconut water, 250 ml", Macros(47.5, 1.8, 9.3, 0.5, 2.75), "USDA"),
        Food("bread", "FairPrice Enriched White Bread, 1 slice", Macros(85.0, 3.5, 15.9, 0.8, 1.05), "label"),
        Food("honey20", "Honey, 20 g", Macros(66.0, 0.1, 17.8, 0.0)),
        Food("honey10", "Honey, 10 g", Macros(33.0, 0.0, 8.9, 0.0)),
        Food("honey15", "Honey, 15 g", Macros(49.5, 0.0, 13.35, 0.0)),
        Food("banana", "Banana, 1 medium", Macros(105.0, 1.3, 27.0, 0.4, 3.1)),
        Food("caffeine", "Caffeine pill, 200 mg", Macros.ZERO),
        Food("shake", "Whey 32 g + creatine 3 g, 100 ml HL milk + 100 ml NutriSoy", Macros(219.0, 32.5, 10.9, 4.6, 1.3),
            "labels"),
        // salad: brown/red rice ~220 g (246 kcal, 6 g protein), citrus-lime chicken ~75 g with its coating (164 kcal, 23 g),
        // chickpeas ~40 g (66 kcal, 4 g), edamame ~40 g (49 kcal, 4 g), egg (72 kcal, 6 g), broccoli, ~15 ml sesame dressing (70 kcal)
        Food("salad_egg", "Salad bowl: citrus-lime chicken, brown rice, broccoli, chickpeas, edamame, egg, sesame dressing",
            Macros(700.0, 44.0, 73.0, 26.0, 10.0), "built from its parts"),
        Food("salad_carrot", "Salad bowl: citrus-lime chicken, brown rice, broccoli, chickpeas, edamame, carrot, sesame dressing", Macros(640.0, 38.0, 76.0, 21.0, 11.0), "built from its parts"),
        // HPB steamed chicken rice plate (346 g, 488 kcal, ~21 g protein, 3.6 g fat per 100 g: ~12.5 g fat), ~half of it
        // from the rice (cooked in chicken fat and stock). Skinless: the skin on ~70 g of chicken is ~3 g fat, ~30 kcal.
        // + kailan in oyster sauce (~60 kcal, ~4 g fat: hawkers drizzle oil or garlic oil over it) + half a braised egg
        // (~40 kcal, 3 g protein, 2.5 g fat) + soup.
        // Extras: skinless chicken ~50 g (75 kcal, 14 g protein, 2 g fat) + extra rice ~half a plate (~200 kcal, 4 g fat).
        // Fibre: white rice is only ~0.4 g per 100 g cooked (~400 g: 1.6 g), a small side of kailan ~1 g, cucumber ~0.3 g
        Food("chicken_rice", "Chicken rice (steamed, no skin) + extra chicken & rice, kailan, half a braised egg, soup",
            Macros(850.0, 44.0, 122.0, 22.5, 3.0), "HPB plate + sides"),
        Food("chicken_rice_plain", "Chicken rice (steamed, no skin), kailan, half a braised egg, soup",
            Macros(575.0, 27.0, 89.0, 15.5, 2.5), "HPB plate + sides"),
        // Mixed rice (cai fan), from a photo of the plate, each scoop anchored to typical stall portions
        // (Nutri Kaki's cai fan guide: rice scoop 180-200 kcal, braised chicken portion 140-180, braised tofu 80-100,
        // braised cabbage 40-55), split into macros by what the food is. Calories = 4P + 4C + 9F + 2 fibre, so they add up.
        //  rice, one cup (~1.3 scoops, ~210 g): red/white mix 5 g protein, 52 g carbs, 1.5 g fat, 3 g fibre;
        //    white 5 g, 57 g, 0.6 g, 0.8 g
        //  ~3 scoops braised chicken & wood ear mushroom, much of it mushroom and sauce: ~90 g thigh meat
        //    (24 g protein, 8 g fat) + sauce (9 g carbs, 2 g fat) + wood ear (~30 g soaked, ~2 g fibre)
        //  1 scoop tomato egg, about 1 egg: 6 g, 6 g carbs, 7 g fat, 0.5 g fibre
        //  1 scoop braised tofu slices with wood ear and cucumber: 6 g, 2 g carbs, 3.5 g fat, 1.3 g fibre
        //  1 scoop stir-fried napa cabbage: 1 g, 3 g carbs, 3 g fat, 1.2 g fibre (napa is mostly water: green, little fibre)
        Food("mixed_rice", "Mixed rice: rice, braised chicken & mushroom, tofu, tomato egg, greens",
            Macros(710.0, 43.0, 77.0, 24.0, 5.8), "photo + stall portions"),
        Food("mixed_rice_red", "Mixed rice with red rice: braised chicken & mushroom, tofu, tomato egg, greens",
            Macros(700.0, 43.0, 72.0, 25.0, 8.0), "photo + stall portions"),
        Food("mayvers10", "Peanut butter (unsalted), 10 g", Macros(58.5, 2.45, 2.15, 4.2, 0.75), "label"),
        Food("clusters", "Red Tractor protein clusters, 25 g", Macros(103.5, 4.15, 8.1, 5.05, 4.25), "label"),
        Food("weetbix", "Weet-Bix Original, 30 g", Macros(106.2, 3.72, 19.77, 0.39, 3.87), "label"),
        Food("weetbix_bowl", "Weet-Bix Original crushed in, 30 g", Macros(106.2, 3.72, 19.77, 0.39, 3.87), "label"),
        Food("weetbix_extra", "More Weet-Bix in the bowl, 30 g", Macros(106.2, 3.72, 19.77, 0.39, 3.87), "label"),
        Food("roti_extra", "More roti, 30 g atta each, no ghee, 1 roti", Macros(102.0, 3.96, 21.6, 0.75, 3.21)),
        // more food for big sport days (ActivityFuel)
        Food("banana_extra", "Another banana", Macros(105.0, 1.3, 27.0, 0.4, 3.1)),
        Food("bread_honey_extra", "Another slice of bread with 15 g honey", Macros(135.0, 3.6, 28.4, 0.8, 1.0)),
        // USDA white rice, cooked: 130 kcal, 2.7 g protein, 28.2 g carbs, 0.3 g fat, 0.4 g fibre per 100 g; ~150 g is a hawker "add rice"
        Food("rice_extra", "Extra rice, about 150 g cooked", Macros(195.0, 4.05, 42.3, 0.45, 0.6), "USDA"),
        Food("yoghurt", "Marigold mixed berries non-fat yoghurt, 125 g", Macros(95.0, 5.0, 18.1, 0.2)),
        // fruit: one serving of about 150 g (USDA values per 100 g x 1.5)
        Food("kiwi2", "2 green kiwis (150 g)", Macros(92.0, 1.7, 22.0, 0.8, 4.5)),
        Food("blueberries", "Blueberries, 125 g", Macros(71.0, 0.9, 18.0, 0.4, 3.0)),
        Food("mixed_fruit", "Mixed fruit (apple, orange, guava), 150 g", Macros(84.0, 1.3, 20.0, 0.4, 4.0)),
        Food("guava", "Guava, 150 g", Macros(102.0, 3.9, 21.5, 1.4, 8.1)),
        Food("dragon_fruit", "Red dragon fruit, 150 g", Macros(90.0, 1.8, 19.5, 0.6, 4.5)),
        Food("mango", "Mango, 150 g", Macros(90.0, 1.2, 22.5, 0.6, 2.4)),
        Food("papaya", "Papaya, 1 cup (145 g)", Macros(62.0, 0.7, 15.7, 0.4, 2.5)),
        Food("pineapple", "Pineapple, 1 cup (165 g)", Macros(82.0, 0.9, 21.6, 0.2, 2.3)),
        Food("home_bowl", "Dinner bowl: red rice, sweet potato, tofu, tempeh, green chutney", Macros.ZERO),
        Food("home_bowl_sport", "Dinner bowl, sport day: more red rice, sweet potato, tofu, tempeh, green chutney", Macros.ZERO),
        Food("home_dal_bowl", "Lunch: 2 rotis and a creamy dal, vegetable and tofu sabzi", Macros.ZERO),
        Food("home_shake", "Shake: whey 32 g + creatine 5 g in 250 ml skim milk", Macros.ZERO),
        Food("home_shake_um", "Shake: whey 32 g + creatine 5 g in 250 ml Ultra Milk", Macros.ZERO, "label"),
        // Sari Roti, his label (14 Dec): 200 kcal, 6 g protein, 35 g carbs, 3 g fat, 5 g fibre per 74 g serving (2 slices)
        Food("home_bread", "Sari Roti bread, 1 slice (37 g)", Macros(100.0, 3.0, 17.5, 1.5, 2.5), "label"),
        Food("makhana", "Makhana (fox nuts), 30 g", Macros.ZERO, "ICMR"),
        Food("oats", "Rolled oats, 30 g", Macros.ZERO),
        Food("oats_fp", "FairPrice rolled oats stirred in, 30 g", Macros.ZERO, "label"),
        Food("oats_fp_extra", "More oats in the bowl, 30 g", Macros.ZERO, "label"),
        Food("yoghurt_plain", "Greenfields blueberry yoghurt, 125 g", Macros.ZERO),
        Food("apple", "Apple, 150 g", Macros(78.0, 0.4, 20.7, 0.3, 3.6)),
        Food("orange", "Orange, 150 g", Macros(70.0, 1.4, 17.7, 0.2, 3.6)),
        Food("supplements", "Zinc 30 mg, magnesium glycinate 200 mg, D3/K2, omega-3", Macros(10.0, 0.0, 0.0, 1.0)),
        Food("psyllium", "Psyllium husk, 5 g (with water)", Macros(20.0, 0.0, 4.0, 0.0, 4.0), "label"),
        Food("jam", "St Dalfour Black Cherry spread, 25 g", Macros(51.25, 0.15, 12.5, 0.0, 0.275), "label"),
        // herbal (apple, vanilla, camomile, passionflower): about 2 kcal a cup
        Food("sleep_tea", "Twinings Sleep tea (camomile, passionflower), 1 cup", Macros(2.0, 0.0, 0.4, 0.0)),
        Food("meiji", "Meiji High Protein milk, 350 ml", Macros(240.0, 32.0, 20.0, 3.5), "online values"),
        Food("konjac", "Konjac jelly", Macros(5.0, 0.0, 1.2, 0.0, 0.3)),
    )
    private val byId = base.associateBy { it.id }
    val all: List<Food> get() = base.map { withAmounts(it, usual[it.id]) }
    /** The food with your usual amounts. */
    fun get(id: String): Food = withAmounts(byId.getValue(id), usual[id])
    fun find(id: String): Food? = byId[id]?.let { withAmounts(it, usual[id]) }
    /** The food as listed (no amounts applied). */
    fun base(id: String): Food? = byId[id]
}

/** Parts of the day, in order. */
enum class Slot(val title: String, val hint: String) {
    BREAKFAST("Breakfast", "pre-workout, on waking"),
    POST_WORKOUT("Post-workout", "shake, measure everything"),
    LUNCH("Lunch", "salad early on weekdays: the shop may close"),
    SNACK("Afternoon snack", "before dinner"),
    DINNER("Dinner", ""),
    YOGHURT("Yoghurt bowl", "9 PM"),
    SUPPLEMENTS("Supplements", "10 PM"),
    EXTRA("Extras", "going out, lab days, anything else"),
}

/** A day's targets for a recomp: protein high, fat at the healthy floor, carbs fill the rest. */
data class DayTargets(val kcal: Int, val protein: Int, val fat: Int, val carbs: Int, val fibre: Int = 30)

object Targets {
    /**
     * Calories = your scale-checked burn (+/- the weight goal). Protein 2.2 g per kg of body weight,
     * the top of the range where muscle gain stops improving (Morton et al. 2018: 1.6, up to 2.2).
     * Fat 20% of calories, the low end of the 20-35% guideline (lower risks hormones), at least 0.8 g/kg.
     * Carbs: everything left, for training energy.
     */
    fun day(weightKg: Double?, burn: Double?, goalKgPerWeek: Double): DayTargets {
        val w = weightKg ?: 57.0
        val kcal = (burn ?: burnKcal.toDouble()) + goalKgPerWeek * 7700 / 7
        val p = PROTEIN_G_PER_KG * w
        // 20% of calories, but never under 0.8 g per kg
        val f = maxOf(0.20 * kcal / 9, 0.8 * w)
        val c = ((kcal - p * 4 - f * 9) / 4).coerceAtLeast(0.0)
        // fibre: 14 g per 1,000 kcal (US Dietary Guidelines / IOM), never under HPB's 26 g for men
        val fib = maxOf(14.0 * kcal / 1000, 26.0)
        return DayTargets(kcal.toInt(), p.toInt(), f.toInt(), c.toInt(), fib.toInt())
    }

    const val PROTEIN_G_PER_KG = 2.2
    const val burnKcal = 3000          // daily average burned (tracker estimate)
    const val cardioLoadGoogle = 800   // Google Health's Cardio Load target (not readable by apps)
    const val walkAfterMealMin = 15
    const val psylliumG = 5
    val reviewDate: LocalDate = LocalDate.of(2026, 11, 13)
}

data class PlannedItem(val slot: Slot, val food: Food, val optional: Boolean = false)

/**
 * Each day's plan aim in kcal (maintenance matched to activity, what you ate and the weight range), from
 * Energy.planGaps, filled in after each analysis. Kept as the aim itself, not a difference from the plan, so switching
 * between the Singapore and home plans can't leave a stale offset (12 Dec review).
 */
object ActivityFuel {
    @Volatile private var aims: Map<LocalDate, Int> = emptyMap()
    @Volatile private var ver = 0
    fun set(m: Map<LocalDate, Int>) { aims = m; ver++ }
    fun aim(d: LocalDate): Int? = aims[d]
    fun has(d: LocalDate): Boolean = d in aims
    /** Changes whenever the aims do (for redrawing the plan). */
    fun version(): Int = ver
}

/**
 * Days with sport (football, badminton, a run, swim or ride of 30+ min), from the activity list. The plan no longer
 * keys off this (ActivityFuel does, from the burn itself); it's kept for the activity screens.
 */
object SportDays {
    val SPORTS = setOf("Run", "Football", "Badminton", "Swim", "Cycle")
    const val MIN_MINUTES = 30

    @Volatile private var days: Set<LocalDate> = emptySet()
    fun set(d: Set<LocalDate>) { days = d }
    fun has(date: LocalDate) = date in days
}

object MealPlan {
    /** Every fruit you have in the bowl, for swapping on any day. */
    val allFruits: List<String> = listOf("kiwi2", "blueberries", "mixed_fruit", "apple", "orange", "guava", "dragon_fruit", "mango")

    /** Fruit for the 9 PM yoghurt bowl (his list, 10 Dec). */
    fun fruit(d: DayOfWeek): List<Food> = when (d) {
        DayOfWeek.MONDAY, DayOfWeek.THURSDAY -> listOf(Foods.get("kiwi2"))
        DayOfWeek.TUESDAY, DayOfWeek.FRIDAY -> listOf(Foods.get("blueberries"))
        DayOfWeek.WEDNESDAY -> listOf(Foods.get("mixed_fruit"))
        DayOfWeek.SATURDAY -> listOf(Foods.get("guava"))
        DayOfWeek.SUNDAY -> listOf(Foods.get("mango"))
    }

    fun weekend(d: DayOfWeek) = d == DayOfWeek.SATURDAY || d == DayOfWeek.SUNDAY

    /** The salad has carrot instead of egg on Tuesdays and Thursdays. */
    fun salad(d: DayOfWeek): Food =
        if (d == DayOfWeek.TUESDAY || d == DayOfWeek.THURSDAY) Foods.get("salad_carrot") else Foods.get("salad_egg")

    /**
     * Main-meal choices for lunch and dinner (order is flexible). Chicken rice with extras (~850 kcal, 122 g carbs)
     * only on days with sport, for the fuel; mixed rice (~710 kcal, same protein, 3x the fibre) on every other day,
     * gym days included (lifting burns far less than a match). Set 30 Nov.
     */
    fun mains(d: DayOfWeek, sport: Boolean = false, h: Boolean = home): List<Food> {
        if (h) return listOf(Foods.get("home_dal_bowl"), Foods.get(if (sport) "home_bowl_sport" else "home_bowl"))
        val rice = Foods.get(if (sport) "chicken_rice" else "mixed_rice")
        return if (weekend(d)) listOf(rice, Foods.get("mixed_rice")) else listOf(salad(d), rice)
    }

    /**
     * At home in Indonesia (vegetarian, cooking for yourself), from Dec 2026: Settings > Food. Same slots and about
     * the same day, at maintenance (no sport at home, 11 Dec): ~2,260 kcal, ~126 g protein, ~50 g fat, ~351 g carbs, ~49 g fibre.
     */
    @Volatile var home: Boolean = false

    /**
     * Where you were from each date on (true: home), from Settings > Where I am, which records the day of each change.
     * Past days keep the plan they had: judged by today's plan, the days before a switch were owed for a plan that
     * didn't apply (13 Dec review).
     */
    @Volatile var places: Map<LocalDate, Boolean> = emptyMap()

    /** Whether [date] was on the home plan. */
    fun homeOn(date: LocalDate): Boolean {
        val p = places
        if (p.isEmpty()) return home
        return p.filterKeys { it <= date }.maxByOrNull { it.key }?.value ?: !p.minBy { it.key }.value
    }

    /** [places] as saved ("2026-12-13=1,..."); with nothing saved yet, home since you flew home on 13 Dec. */
    fun loadPlaces(saved: String?, homeNow: Boolean) {
        places = saved?.split(',')?.mapNotNull { e ->
            e.split('=').takeIf { it.size == 2 }?.let { (d, v) -> runCatching { LocalDate.parse(d) to (v == "1") }.getOrNull() }
        }?.toMap()?.takeIf { it.isNotEmpty() } ?: if (homeNow) mapOf(LocalDate.of(2026, 12, 13) to true) else emptyMap()
    }
    /**
     * Settings > Where I am: [on] from [today]; days before keep the plan they had (13 Dec review: with nothing recorded
     * yet, a switch there and back on one day turned every earlier day into the other plan).
     */
    fun switchTo(on: Boolean, today: LocalDate) {
        if (places.isEmpty()) places = mapOf(LocalDate.of(2000, 1, 1) to homeOn(today.minusDays(1)))
        val before = homeOn(today.minusDays(1))
        places = if (on == before) places - today else places + (today to on)
        home = on
    }
    fun savePlaces(): String = places.entries.sortedBy { it.key }.joinToString(",") { "${it.key}=${if (it.value) 1 else 0}" }


    /** Home, from 18 Dec: the shake in Ultra Milk instead of skim milk. */
    val ULTRA_FROM: LocalDate = LocalDate.of(2026, 12, 18)

    private fun homeDay(date: LocalDate): List<PlannedItem> {
        val (lunch, dinner) = mains(date.dayOfWeek, h = true)
        return buildList {
            add(PlannedItem(Slot.BREAKFAST, Foods.get("coconut_fresh")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("home_bread")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("honey20")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("banana")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("caffeine")))
            add(PlannedItem(Slot.POST_WORKOUT, Foods.get(if (date >= ULTRA_FROM) "home_shake_um" else "home_shake")))
            add(PlannedItem(Slot.LUNCH, lunch))
            add(PlannedItem(Slot.SNACK, Foods.get("makhana")))
            // one shake a day at home: protein ~125 g (the 2.2 g/kg target); no afternoon banana, coconut water instead (6 Dec)
            add(PlannedItem(Slot.DINNER, dinner))
            add(PlannedItem(Slot.YOGHURT, Foods.get("yoghurt_plain")))
            add(PlannedItem(Slot.YOGHURT, Foods.get("oats")))
            // the same fruit days as in Singapore (14 Dec)
            fruit(date.dayOfWeek).forEachIndexed { i, f -> add(PlannedItem(Slot.YOGHURT, f, optional = i > 0)) }
            add(PlannedItem(Slot.SUPPLEMENTS, Foods.get("sleep_tea")))
            add(PlannedItem(Slot.SUPPLEMENTS, Foods.get("supplements")))
            // no psyllium: the dal and makhana already bring ~54 g of fibre
        }
    }

    /**
     * What's still to eat on [date], slot by slot, matched to the day's aim (see [adjust]). Rolling (13 Dec): with
     * nothing logged it's the whole day's plan; after that it's only what's still to come. The gap is the aim minus
     * what you logged and what's still to come, and it changes only food you haven't had, item by item (logging the
     * coconut water leaves the rest of breakfast to trim). Food is added only where a meal is still open ([closed]),
     * so an aim that rises at 1:45 PM adds to the snack, dinner or bowl, never to the lunch you've had.
     */
    fun day(date: LocalDate, eaten: List<MealEntry> = emptyList(), nowMs: Long = System.currentTimeMillis()): List<PlannedItem> {
        val h = homeOn(date)
        val base = baseDay(date, h)
        val logged = eaten.filter { it.date == date }
        // what's left of a meal you started, once a later meal is logged, was skipped: its calories go to the meals still
        // ahead (14 Dec: the coconut water he didn't have stayed "to come" all day). A meal with nothing logged at all
        // stays on the plan (more likely not logged yet), and the snack is eaten whenever
        val passed = logged.map { it.slot }.toSet().filter { s ->
            s in MEALS && s != Slot.SNACK && logged.any { it.slot in MEALS && it.slot != Slot.SNACK && it.slot.ordinal > s.ordinal }
        }.toSet()
        val todo = (if (logged.isEmpty()) base else remaining(base, logged)).filter { it.slot !in passed }
        val aim = ActivityFuel.aim(date) ?: return todo
        val have = logged.sumOf { it.macros.kcal } + todo.filter { !it.optional }.sumOf { it.food.macros.kcal }
        return adjust(todo, aim - have, closed(logged, nowMs), h).sortedBy { it.slot.ordinal }
    }

    private val MEALS = listOf(Slot.BREAKFAST, Slot.POST_WORKOUT, Slot.LUNCH, Slot.SNACK, Slot.DINNER, Slot.YOGHURT)

    /**
     * Meals that can't take more food: logged, and either a later meal is logged too (not the snack: anything gets
     * logged there, any time) or it was started over 45 minutes ago (so the extra rice you log right after the chicken rice stays on the plan). The afternoon snack never closes:
     * you can have it whenever (13 Dec).
     */
    fun closed(logged: List<MealEntry>, nowMs: Long): Set<Slot> = logged.map { it.slot }.toSet()
        .filter { s ->
            s in MEALS && s != Slot.SNACK && (
                logged.any { it.slot in MEALS && it.slot != Slot.SNACK && it.slot.ordinal > s.ordinal } ||
                    nowMs - logged.filter { it.slot == s }.minOf { it.timeMs } > 45 * 60_000L)
        }.toSet()

    /**
     * What's still to come of a day's plan, given what's logged: item by item (logging the afternoon bread leaves its
     * honey and Weet-Bix to come). Something logged in a slot that isn't on its plan (another dish, a photo, a custom
     * entry) stands in for that slot's planned food, so it isn't counted twice, except in the afternoon snack; in the bowl, another fruit stands in
     * for the planned fruit only, and a photo or custom entry for the whole bowl. Extras (another banana, more rotis)
     * never stand in for anything, and a planned extra is always still to come: the ones you've had are counted as
     * logged (13 Dec review: a logged banana hid the next one the plan added).
     */
    fun remaining(plan: List<PlannedItem>, entries: List<MealEntry>): List<PlannedItem> {
        if (entries.isEmpty()) return plan.filter { !it.optional }
        val fruits = allFruits.toSet() + setOf("papaya", "pineapple", "banana")
        // a meal out logged under Extras (no food id, 400+ kcal) stands in for lunch (before 4 PM) or dinner, when that
        // meal has nothing logged itself (13 Dec review: a 1,000 kcal dinner out left the planned dinner on top)
        val zone = java.time.ZoneId.systemDefault()
        val out = entries.filter { it.slot == Slot.EXTRA && it.foodId == null && it.macros.kcal >= 400 }
            .map { if (java.time.Instant.ofEpochMilli(it.timeMs).atZone(zone).hour < 16) Slot.LUNCH else Slot.DINNER }.toSet()
        val covered = HashSet<Int>()   // indices into plan
        for (slot in plan.map { it.slot }.distinct()) {
            val idx = plan.indices.filter { plan[it].slot == slot && !plan[it].optional && !isExtra(plan[it].food.id) }
            val inSlot = entries.filter { it.slot == slot }
            if (inSlot.isEmpty()) { if (slot in out) covered += idx; continue }
            covered += idx.filter { i -> inSlot.any { it.foodId == plan[i].food.id } }
            // the afternoon snack is where anything else gets logged (a protein brownie, a drink): that's food on top,
            // not instead, so the planned snack stays and the day's gap trims it (13 Dec: a brownie at 12:16 marked the
            // whole snack as eaten)
            if (slot == Slot.SNACK) continue
            val plannedIds = plan.filter { it.slot == slot }.map { it.food.id }.toSet()
            val subs = inSlot.filter { it.foodId == null || (it.foodId !in plannedIds && !isExtra(it.foodId)) }
            // in the bowl, another fruit stands in for the planned fruit only
            if (subs.any { it.foodId in fruits }) covered += idx.filter { plan[it].food.id in fruits }
            // anything else stands in for planned food up to its calories, biggest first, each item when at least half
            // of it is matched: a photo of the whole meal covers the meal, an 80 kcal kopi doesn't cover a 600 kcal
            // salad, and bread and honey from another packet cover the bread and honey but not the coconut water (14 Dec)
            // first by name ("Bread" from another packet for the planned bread), then by calories
            val rest = subs.filter { it.foodId !in fruits }.filter { e ->
                val w = e.name.substringBefore(",").trim().split(' ').first().lowercase()
                val i = if (w.length < 4) null else idx.firstOrNull { it !in covered && plan[it].food.name.lowercase().contains(w) }
                if (i != null) covered += i
                i == null
            }
            var left = rest.sumOf { it.macros.kcal }
            idx.filter { it !in covered }.sortedByDescending { plan[it].food.macros.kcal }.forEach { i ->
                val k = plan[i].food.macros.kcal
                if (left > 0 && left >= 0.5 * k) { covered += i; left -= k }
            }
        }
        return plan.indices.filter { !plan[it].optional && it !in covered }.map { plan[it] }
    }

    /** The lowest and highest day total the plan can reach on [date] (its trims and extras all the way). */
    fun range(date: LocalDate): ClosedFloatingPointRange<Double> {
        val h = homeOn(date)
        val base = baseDay(date, h)
        fun total(gap: Double) = adjust(base, gap, emptySet(), h).filter { !it.optional }.sumOf { it.food.macros.kcal }
        return total(-10_000.0)..total(10_000.0)
    }

    /** Food the plan adds on a bigger day (more Weet-Bix, rotis, rice, a banana, bread and honey). */
    fun isExtra(id: String) = id.endsWith("_extra")

    /** kcal the day's plan was changed by for activity (0 on an ordinary day). */
    fun adjusted(date: LocalDate): Int = (plannedTotal(date).kcal - baseTotal(date)).roundToInt()

    /** The day's plan before any change for activity. */
    fun baseTotal(date: LocalDate): Double = baseDay(date, homeOn(date)).filter { !it.optional }.sumOf { it.food.macros.kcal }

    /** The day's usual plan, before any trims or additions: what's always on offer to log (20 Dec). */
    fun usual(date: LocalDate): List<PlannedItem> = baseDay(date, homeOn(date))

    /**
     * Fills a gap with food you'd eat anyway, carbs only, protein and fat untouched: weighed foods change in 5 g
     * steps (10 g of Weet-Bix instead of 30), counted ones (a banana, a roti) come or go whole, so it lands within about
     * 50 kcal; what's left over is picked up the next days.
     * Coconut water always stays.
     *  - Singapore, less: afternoon makhana (Weet-Bix before 17 Dec), then afternoon honey, the afternoon bread, the
     *    oats (Weet-Bix) in the 9 PM bowl, then breakfast honey (up to ~-410). More: chicken rice for mixed rice (~+140),
     *    up to 60 g more oats (Weet-Bix) in the
     *    bowl, another banana and another slice of bread with honey in the afternoon, then extra rice at dinner
     *    (up to ~+790, for a sport-heavy term).
     *  - Home, less: breakfast honey, the breakfast bread, sweet potato down to 50 g, makhana, then dinner rice down
     *    to 70 g dry (up to ~-400). More: the bigger rice bowl (+147), up to 3 more rotis, another banana, then the
     *    bowl's oats up to 60 g.
     */
    private fun adjust(items: List<PlannedItem>, gap: Double, noAdding: Set<Slot>, home: Boolean): List<PlannedItem> {
        if (kotlin.math.abs(gap) < 15) return items
        var g = gap
        // [items] is only what's still to come, so anything here can be trimmed; meals in [noAdding] get nothing more
        val out = items.toMutableList()
        fun kcal(id: String) = Foods.get(id).macros.kcal
        fun at(slot: Slot, id: String) = out.indexOfFirst { it.slot == slot && it.food.id == id }
        fun amount(f: Food, part: String) = f.amounts.ifEmpty { Foods.withAmounts(f, null).amounts }[part] ?: 0.0
        fun swap(from: String, to: String) {
            val i = out.indexOfFirst { it.food.id == from && it.slot !in noAdding }
            if (i >= 0) { g -= kcal(to) - kcal(from); out[i] = out[i].copy(food = Foods.get(to)) }
        }
        /** Weighed food: down by what's left of the gap, in 5 g steps, to [floor] (0 takes it off the plan). */
        fun less(slot: Slot, id: String, part: String, floor: Double = 0.0) {
            if (g > -7) return
            val i = at(slot, id); if (i < 0) return
            val f = out[i].food
            val cur = amount(f, part)
            // kcal per gram of just this part (a bowl's rice, not the whole bowl)
            val perG = Foods.withAmounts(f, f.amounts + (part to cur + 1)).macros.kcal - f.macros.kcal
            if (perG <= 0) return
            if (cur <= floor) return
            val to = (Math.round((cur + g / perG) / 5.0) * 5.0).coerceIn(floor, cur)
            if (to == cur) return
            g += f.macros.kcal
            if (to <= 0.0) out.removeAt(i)
            else { val nf = Foods.withAmounts(f, f.amounts + (part to to)); out[i] = out[i].copy(food = nf); g -= nf.macros.kcal }
        }
        /**
         * Weighed foods trimmed together, 5 g at a time, each giving up about as many kcal as the others, down to their
         * floors (14 Dec: one food at a time took the whole afternoon snack off on a day only ~100 under the plan).
         * [levers]: slot, food id, part, floor in g.
         */
        fun spread(vararg levers: Triple<Slot, String, Pair<String, Double>>) {
            val removed = DoubleArray(levers.size)
            while (g <= -7) {
                var best = -1; var bestStep = 0.0
                levers.forEachIndexed { k, (slot, id, pf) ->
                    val i = at(slot, id); if (i < 0) return@forEachIndexed
                    val f = out[i].food
                    val cur = amount(f, pf.first)
                    if (cur - 5.0 < pf.second - 1e-9) return@forEachIndexed
                    val step = f.macros.kcal - Foods.withAmounts(f, f.amounts + (pf.first to cur - 5.0)).macros.kcal
                    if (step <= 0 || step / 2 > -g) return@forEachIndexed
                    if (best < 0 || removed[k] < removed[best]) { best = k; bestStep = step }
                }
                if (best < 0) break
                val (slot, id, pf) = levers[best]
                val i = at(slot, id)
                val f = out[i].food
                val to = amount(f, pf.first) - 5.0
                if (to <= 0.0) out.removeAt(i) else out[i] = out[i].copy(food = Foods.withAmounts(f, f.amounts + (pf.first to to)))
                g += bestStep; removed[best] += bestStep
            }
        }
        /** Counted food: off the plan when at least half of it is over. */
        fun drop(slot: Slot, id: String) {
            val i = at(slot, id)
            if (i >= 0 && g <= -out[i].food.macros.kcal / 2) { g += out[i].food.macros.kcal; out.removeAt(i) }
        }
        fun one(id: String, slot: Slot) {
            val k = kcal(id)
            if (g < k / 2 || slot in noAdding) return
            val i = out.indexOfLast { it.slot == slot }
            out.add(if (i < 0) out.size else i + 1, PlannedItem(slot, Foods.get(id)))
            g -= k
        }
        /** Weighed extra, in 5 g steps up to [max] g; [step] > 5 for things counted whole. */
        fun more(id: String, part: String, max: Double, slot: Slot, after: String, step: Double = 5.0) {
            if (g < 7 || slot in noAdding) return
            val perUnit = Foods.withAmounts(Foods.base(id)!!, mapOf(part to 1.0)).macros.kcal
            val n = (Math.round(g / perUnit / step) * step).coerceIn(0.0, max)
            if (n <= 0.0) return
            val f = Foods.withAmounts(Foods.base(id)!!, mapOf(part to n))
            val i = out.indexOfLast { it.food.id == after }.let { if (it < 0) out.indexOfLast { p -> p.slot == slot } else it }
            out.add(i + 1, PlannedItem(slot, f))
            g -= f.macros.kcal
        }
        /** Weighed food already planned: up by what's left of the gap, in 5 g steps, to [max] g. */
        fun grow(slot: Slot, id: String, part: String, max: Double) {
            if (g < 7 || slot in noAdding) return
            val i = at(slot, id); if (i < 0) return
            val f = out[i].food
            val cur = amount(f, part)
            if (cur >= max) return   // already past it (your own usual amount): coerceIn would throw
            val perG = Foods.withAmounts(f, f.amounts + (part to cur + 1)).macros.kcal - f.macros.kcal
            if (perG <= 0) return
            val to = (Math.round((cur + g / perG) / 5.0) * 5.0).coerceIn(cur, max)
            if (to == cur) return
            g += f.macros.kcal
            val nf = Foods.withAmounts(f, f.amounts + (part to to)); out[i] = out[i].copy(food = nf); g -= nf.macros.kcal
        }
        if (home) {
            if (g >= 0.75 * (kcal("home_bowl_sport") - kcal("home_bowl"))) swap("home_bowl", "home_bowl_sport")
            more("roti_extra", "roti", 3.0, Slot.LUNCH, "home_dal_bowl", step = 1.0)
            one("banana_extra", Slot.SNACK)
            // then the bowl's oats, up to 60 g (21 Dec: with lunch eaten the rotis can't come, and a day 204 short of its
            // aim had nowhere to put it)
            grow(Slot.YOGHURT, "oats", "g", 60.0)
            // less (14 Dec): a little from each of the makhana, the bowl's oats, sweet potato (down to 50 g) and dinner
            // rice (never under 70 g dry), so every meal stays; the carbs before training only after all of those
            spread(Triple(Slot.SNACK, "makhana", "g" to 0.0), Triple(Slot.YOGHURT, "oats", "g" to 0.0),
                Triple(Slot.DINNER, "home_bowl", "ubi" to 50.0), Triple(Slot.DINNER, "home_bowl", "rice" to 70.0))
            less(Slot.BREAKFAST, "honey20", "g")
            drop(Slot.BREAKFAST, "home_bread")
        } else {
            if (g >= 0.75 * (kcal("chicken_rice") - kcal("mixed_rice"))) swap("mixed_rice", "chicken_rice")
            // from 17 Dec: makhana in the afternoon for the Weet-Bix, oats in the bowl (days before keep their plan)
            if (out.any { it.food.id == "weetbix_bowl" }) more("weetbix_extra", "g", 60.0, Slot.YOGHURT, "weetbix_bowl")
            else more("oats_fp_extra", "g", 60.0, Slot.YOGHURT, "oats_fp")
            one("banana_extra", Slot.SNACK)
            one("bread_honey_extra", Slot.SNACK)
            one("rice_extra", Slot.DINNER)
            less(Slot.SNACK, "weetbix", "g")
            less(Slot.SNACK, "makhana", "g")
            less(Slot.SNACK, "honey15", "g")
            drop(Slot.SNACK, "bread")
            less(Slot.YOGHURT, "weetbix_bowl", "g")
            less(Slot.YOGHURT, "oats_fp", "g")
            less(Slot.BREAKFAST, "honey20", "g")
        }
        return out
    }

    /** Singapore, from 17 Dec: 30 g makhana in the afternoon and 30 g FairPrice rolled oats in the 9 PM bowl, for the Weet-Bix. */
    val OATS_FROM: LocalDate = LocalDate.of(2026, 12, 17)

    private fun baseDay(date: LocalDate, home: Boolean): List<PlannedItem> {
        if (home) return homeDay(date)
        val d = date.dayOfWeek
        val (lunch, dinner) = mains(d, h = false)
        val fruits = fruit(d)
        val oats = date >= OATS_FROM
        return buildList {
            add(PlannedItem(Slot.BREAKFAST, Foods.get("coconut_water")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("bread")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("honey20")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("banana")))
            add(PlannedItem(Slot.BREAKFAST, Foods.get("caffeine")))
            add(PlannedItem(Slot.POST_WORKOUT, Foods.get("shake")))
            add(PlannedItem(Slot.LUNCH, lunch))
            add(PlannedItem(Slot.SNACK, Foods.get("bread")))
            add(PlannedItem(Slot.SNACK, Foods.get("honey15")))
            add(PlannedItem(Slot.SNACK, Foods.get(if (oats) "makhana" else "weetbix")))
            add(PlannedItem(Slot.DINNER, dinner))
            add(PlannedItem(Slot.YOGHURT, Foods.get(if (oats) "oats_fp" else "weetbix_bowl")))
            add(PlannedItem(Slot.YOGHURT, Foods.get("yoghurt")))
            fruits.forEachIndexed { i, f -> add(PlannedItem(Slot.YOGHURT, f, optional = i > 0)) }
            add(PlannedItem(Slot.SUPPLEMENTS, Foods.get("sleep_tea")))
            add(PlannedItem(Slot.SUPPLEMENTS, Foods.get("supplements")))
            // no psyllium since 12 Dec (he stopped taking it)
        }
    }

    /** The whole day's plan totals, as planned before anything's logged. */
    fun plannedTotal(date: LocalDate): Macros =
        day(date).filter { !it.optional }.fold(Macros.ZERO) { a, p -> a + p.food.macros }

    /** The plan as text, for the chat's context. */
    fun describe(): String = if (home) describeHome() + "\n\nHis usual plan in Singapore, for reference:\n" + describeSg() else describeSg()

    private fun describeHome(): String = """
        NOW AT HOME IN INDONESIA (Dec 2026 holidays, with his parents): vegetarian, cooking his own meals. Same targets as below.
        Breakfast (pre-workout): 1 slice Sari Roti bread, 20 g honey, 1 banana, caffeine pill 200 mg, 250 ml fresh coconut water.
        Post-workout shake (one a day at home; a second only on a low-protein day): 32 g Optimum Nutrition Gold Standard whey (bought locally; official Tokopedia store) + 5 g creatine (post-workout) in 250 ml Ultra Milk UHT from 18 Dec (his label per 250 ml: 110 kcal, 8 g protein, 13 g carbs, 3 g fat, 2 g fibre; before that skim milk, 30 kcal, 3 g protein, 4.5 g carbs, 0 g fat per 100 ml).
        Bread at home: Sari Roti, 1 slice (37 g): 100 kcal, 3 g protein, 17.5 g carbs, 1.5 g fat, 2.5 g fibre. Yoghurt at home: Greenfields blueberry, 125 g: 146 kcal, 3 g protein, 23 g carbs, 4 g fat, 4 g fibre (sweetened; 11 g added sugar per 120 g).
        Lunch (made fresh daily, weighed dry/raw): 2 rotis from 60 g whole-wheat atta (no ghee) + one creamy sabzi in one pot: 50 g dry whole urad dal, 230 g vegetables (onion and tomato included), 150 g tofu (half blended in instead of cream), 1 tsp butter, ghee or oil. ~614 kcal, ~39 g protein, ~95 g carbs, ~16 g fat, ~24 g fibre.
        Dinner bowl, weighed: 85 g dry red rice (~255 g cooked), 150 g sweet potato (ubi, raw; boiled, steamed or air-fried), 150 g tofu + 60 g tempeh (raw; pan-fried, baked or air-fried with 5 g oil, not deep-fried), 30 g green chutney (no coconut). No sambal. ~730 kcal, ~34 g protein, ~105 g carbs, ~22 g fat, ~9 g fibre. On sport days 125 g dry rice.
        Afternoon snack: 30 g makhana (fox nuts), plain or dry-roasted (~104 kcal, 23 g carbs, 4.4 g fibre). No banana.
        Vegetables (230 g in the lunch sabzi): any non-starchy ones: kangkung, bayam, sawi/caisim, buncis, broccoli, cauliflower, cabbage, carrot, labu siam, tomato, cucumber. Potato, corn and peas count as carbs, not vegetables.
        9 PM yoghurt bowl: 125 g Greenfields blueberry yoghurt + 30 g rolled oats + fruit, the same days as in Singapore (Mon 2 kiwis, Tue 125 g blueberries, Wed 1 cup mixed fruit, Thu 2 kiwis, Fri 125 g blueberries, Sat 1 cup guava, Sun 1 cup mango).
        Supplements and sleep tea as in Singapore; no psyllium (the dal already brings the fibre). Each gym has its own lift history in the app (weights there are a fresh start). Other vegetarian protein there: kacang hijau and other beans, peanuts (count peanut sauce as fat), soy milk, eggs and paneer if the family eats them.
        Day total ~2,330 kcal before the daily aim adjusts it (maintenance: no sport at home, unlike Singapore), ~122 g protein (just under his 2.2 g/kg target since his labels went in on 14 Dec: the Greenfields yoghurt has 3 g protein per 120 g, plain yoghurt about 6), ~49 g fat, ~49 g fibre.
    """.trimIndent()

    private fun describeSg(): String = """
        Daily targets (the app works these out each day): calories = his scale-checked burn (maintenance, recomp); protein 2.2 g per kg; fat 20% of calories but at least 0.8 g per kg; carbs fill the rest; fibre 14 g per 1,000 kcal (at least 26 g). Walk 15 min after every meal. Plan review date: ${Targets.reviewDate}.
        Breakfast (pre-workout): 250 ml UFC Refresh coconut water on waking, 1 slice FairPrice Enriched White Bread, 20 g honey, 1 banana, caffeine pill 200 mg.
        Post-workout: ${Foods.get("shake").amounts["whey"]?.toInt() ?: 32} g Optimum Nutrition Gold Standard Whey (Mocha Cappuccino) + 3 g creatine in 100 ml Marigold HL Green + 100 ml NutriSoy No Sugar Added (~32 g protein, ~4.8 g fat). Measure everything.
        Mains: (1) Salad bowl: citrus-lime chicken breast, Japanese roasted sesame dressing (ask for less), brown rice + broccoli, chickpeas + edamame + egg (carrot instead of egg on Tue/Thu). (2) Steamed chicken rice set + extra skinless chicken (ask for breast), extra rice, bok choy, half a boiled egg. (3) Mixed rice: rice, 2 portions curry chicken, tofu, egg, cabbage or broccoli.
        Rotation: Mon-Fri salad + mixed rice; Sat and Sun mixed rice twice. On days he plays sport (football, badminton, a run, swim or ride of 30+ min, from the Fitbit or logged), one mixed rice becomes chicken rice with extras for the carbs; gym days stay mixed rice (set 30 Nov). Salad is usually weekday lunch and should be early (shop may close); order flexible.
        Afternoon snack: 1 slice bread with 15 g honey, weighed (6 Dec; before that 25 g black cherry spread from 2 Dec, and 10 g peanut butter + 10 g honey before that), 30 g makhana (fox nuts), plain or dry-roasted, weighed (from 17 Dec, for 30 g Weet-Bix Original that was there from 28 Nov; ~104 kcal, 2.9 g protein, 23 g carbs, 0 g fat, 4.4 g fibre).
        9 PM yoghurt bowl: 30 g FairPrice Rolled Oats stirred in, weighed (from 17 Dec, for 30 g Weet-Bix Original crushed in from 28 Nov, which had replaced 50 g Red Tractor protein clusters with 10 g fat; label per 100 g: 388 kcal, 14.5 g protein, 60.4 g carbs, 7.7 g fat, 8.5 g fibre, so 30 g = ~116 kcal, 4.4 g protein) + 125 g Marigold mixed berries non-fat yoghurt + fruit (Mon 2 kiwis, Tue 125 g blueberries, Wed 1 cup apple/orange/guava, Thu 2 kiwis, Fri 125 g blueberries, Sat 1 cup guava, Sun 1 cup mango).
        10 PM supplements: NOW L-OptiZinc 30 mg, NOW magnesium glycinate 200 mg, NOW D3/K2 1,000 IU + 45 mcg, NOW Ultra Omega-3 500 mg EPA + 250 mg DHA.
        No psyllium (stopped 12 Dec). Honey 35 g/day (20 g breakfast, 15 g afternoon). No peanut butter since 2 Dec. Twinings Sleep tea (camomile, passionflower, caffeine-free) every night with the 10 PM supplements, from 2 Dec. Coconut water 250 ml on waking.
        Going out: Meiji 30 g protein drink, skip afternoon snack, enjoy dessert. Lab days: no unnecessary snacking, konjac jelly if needed, no candy or gum.
        Monitor morning weight and compare completed 7-day averages. Review: compare 7-day averages, strength progression, recovery, hunger; if gaining too fast, small calorie cut (peanut butter is already gone since 2 Dec; next would be the second slice of bread or the honey); if on track, keep the plan. Give any change two weeks before judging it.
    """.trimIndent()
}
