package com.silverajat.lifttracker.ui

import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.silverajat.lifttracker.HubViewModel
import com.silverajat.lifttracker.meals.Food
import com.silverajat.lifttracker.meals.Foods
import com.silverajat.lifttracker.meals.Macros
import com.silverajat.lifttracker.meals.MealEntry
import com.silverajat.lifttracker.meals.MealPlan
import com.silverajat.lifttracker.meals.MealStore
import com.silverajat.lifttracker.meals.Slot
import com.silverajat.lifttracker.meals.Targets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val hmFmt = DateTimeFormatter.ofPattern("H:mm")
private val dateFmt = DateTimeFormatter.ofPattern("EEE d MMM")

/** About 15 minutes of walking. */
private const val WALK_STEPS = 1200

/**
 * Food: Net (eaten − burned, checked against your weight) and Log (the plan
 * for a day: tap a planned item to log it now, tap a logged one to change
 * its time or portion). Calories are only used for the net number.
 */
@Composable
fun MealsScreen(hub: HubViewModel, startOnLog: Boolean = false) {
    var view by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(if (startOnLog) 1 else 0) }   // 0 Net, 1 Log
    val analysis by hub.analysis.collectAsStateWithLifecycle()
    val todayEntries by hub.todayEntries.collectAsStateWithLifecycle()
    val goal by hub.goal.collectAsStateWithLifecycle()
    val date by hub.date.collectAsStateWithLifecycle()
    val entries by hub.entries.collectAsStateWithLifecycle()
    val weights by hub.weights.collectAsStateWithLifecycle()
    val fullDays by hub.fullDays.collectAsStateWithLifecycle()
    val walks by hub.walks.collectAsStateWithLifecycle()
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val sportDays by hub.sportDays.collectAsStateWithLifecycle()
    val planHome by hub.planHome.collectAsStateWithLifecycle()
    val fuel by hub.fuel.collectAsStateWithLifecycle()
    // today's aim and the Net tab's verdict use the same time-of-day projection of today's burn: refresh both each minute
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(androidx.lifecycle.Lifecycle.State.RESUMED) {
            while (true) { hub.refreshFuel(); kotlinx.coroutines.delay(60_000) }
        }
    }
    // rolling: what's still to eat today, given what's logged (what you've had stays as it was)
    val plan = remember(date, date in sportDays, planHome, fuel, entries) { MealPlan.day(date, entries) }
    val rest = remember(plan) { plan.filter { !it.optional }.fold(com.silverajat.lifttracker.meals.Macros.ZERO) { a, p -> a + p.food.macros } }
    // the whole day as planned before anything's logged (for the choice of mains)
    val fullPlan = remember(date, planHome, fuel) { MealPlan.day(date) }
    // today's aim against a usual day's plan (what you ate doesn't change it: that's the Net tab's verdict)
    // vs today's usual burn, the same "by design" figure the Net tab judges by (17 Dec review: against the menu's total it
    // read +357 on a day asking ~+200)
    // vs a usual day's burn, today's extra burn included (18 Dec review: without it a walking day added 2 rotis with
    // the line still near 0)
    val adjusted = remember(date, planHome, fuel, analysis) { analysis?.energy?.let { com.silverajat.lifttracker.health.Energy.aimVsUsual(it, date) } ?: 0 }

    var editing by remember { mutableStateOf<MealEntry?>(null) }
    var timing by remember { mutableStateOf<MealEntry?>(null) }
    timing?.let { e ->
        val t = Instant.ofEpochMilli(e.timeMs).atZone(ZoneId.systemDefault())
        TimeDialog(t.hour, t.minute, onDismiss = { timing = null }) { h, m -> hub.setTime(e, h, m); timing = null }
    }
    var customSlot by remember { mutableStateOf<Slot?>(null) }
    var weightDialog by remember { mutableStateOf(false) }
    var weightOpen by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }

    editing?.let { e -> EntryDialog(e, onDismiss = { editing = null }, hub = hub) }
    // a meal from a photo
    var photoSlot by remember { mutableStateOf<Slot?>(null) }
    var choosing by remember { mutableStateOf(false) }
    var photo by remember { mutableStateOf<ByteArray?>(null) }
    val picker = rememberMealPhoto { photo = it }
    if (choosing) PhotoSourceDialog(onDismiss = { choosing = false; photoSlot = null },
        onCamera = { choosing = false; picker.camera() }, onGallery = { choosing = false; picker.gallery() })
    val ps = photoSlot; val pj = photo
    if (ps != null && pj != null) PhotoMealDialog(hub, ps, pj, onDone = { photo = null; photoSlot = null })
    customSlot?.let { s -> CustomDialog(s, hub, onDismiss = { customSlot = null }, onSave = { n, m -> hub.logCustom(s, n, m); customSlot = null }) }
    if (weightDialog) WeightDialog(onDismiss = { weightDialog = false }, onSave = { hub.setWeight(it, if (weightOpen) LocalDate.now() else date); weightDialog = false })
    if (weightOpen) {
        androidx.activity.compose.BackHandler { weightOpen = false }
        WeightDetail(weights, goal, onBack = { weightOpen = false }, onLog = { weightDialog = true })
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                listOf("Net", "Log").forEachIndexed { i, label ->
                    Text(label, style = MaterialTheme.typography.titleMedium,
                        color = if (view == i) C.Text else C.Muted,
                        modifier = Modifier.weight(1f).clip(RoundedCornerShape(14.dp))
                            .background(if (view == i) C.Raised else C.Surface)
                            .clickable { view = i }.padding(vertical = 10.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
                TopActionIcons()
            }
        }
        if (view == 0) {
            netItems(analysis, todayEntries, goal, onWeight = { weightOpen = true }, weights = weights, fullDays = fullDays, onFullDay = hub::markFullDay)
            return@LazyColumn
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { hub.setDate(date.minusDays(1)) }) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Previous day", tint = C.Text)
                }
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        PixelGlyph(Glyphs.apple, Color(0xFFE5323D), modifier = Modifier.padding(end = 10.dp))
                        Text(if (date == today) "Today" else date.format(dateFmt), style = MaterialTheme.typography.headlineMedium)
                    }
                    if (date == today) Text(date.format(dateFmt), color = C.Muted)
                    if (date == today && kotlin.math.abs(adjusted) >= 50) Text("Aim %+d kcal vs your usual burn".format(adjusted), color = C.Muted,
                        style = MaterialTheme.typography.labelMedium)
                }
                IconButton(onClick = { hub.setDate(date.plusDays(1)) }, enabled = date < today) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Next day", tint = if (date < today) C.Text else C.Line)
                }
            }
        }


        // ---- the day's macros ----
        item {
            // the plan's aim for the day (maintenance matched to your activity and recent eating); without one, the
            // same burn the Net tab uses: from your scale once there's a month of logs, else today's corrected Fitbit
            val nowMin = java.time.LocalTime.now().let { it.hour * 60 + it.minute }
            val fuelAim = remember(date, planHome, fuel) { com.silverajat.lifttracker.meals.ActivityFuel.aim(date)?.toDouble() }
            val tg = Targets.day(analysis?.weight?.trendKg ?: weights.lastOrNull()?.kg,
                fuelAim ?: analysis?.energy?.let { e ->
                    e.maintenance?.toDouble()
                        ?: if (date == today) e.burnedToday(nowMin).toDouble()
                        else e.days.firstOrNull { it.date == date }?.burned?.toDouble() ?: (e.typicalFitbit * e.k)
                }, goal)
            // with a plan aim the targets follow the plan itself: its trims and extras change carbs only, so fat's
            // ceiling is never under what the plan holds (12 Dec final review: "Fat's over" fired on the plan as eaten)
            // with a plan aim the targets are the day as planned: what you've had plus the rest of the plan (its trims and
            // extras change carbs only; protein stays your target, so a low-protein meal out still shows)
            val eaten = MealStore.totals(entries)
            // the day's plan as planned (not what you've eaten, or the bars could never be off): carbs as the plan has them;
            // fat's ceiling the plan's fat or 30% of calories (20% is the floor of the 20-35% guideline, not a ceiling)
            val tgPlan = if (fuelAim == null) tg else MealPlan.plannedTotal(date).let { pm ->
                tg.copy(fat = maxOf(kotlin.math.ceil(pm.fat).toInt(), (0.30 * tg.kcal / 9).roundToInt()), carbs = pm.carbs.roundToInt())
            }
            MacroCard(eaten, tgPlan, date == today, rest.takeIf { fuelAim != null })
        }

        // ---- the day's plan at a glance ----
        item {
            val aim = remember(date, planHome, fuel) { com.silverajat.lifttracker.meals.ActivityFuel.aim(date) ?: MealPlan.baseTotal(date).roundToInt() }
            val before = analysis?.energy?.days?.firstOrNull { it.date == date.minusDays(1) }
            // a past day: only what was eaten (food still "to come" on a day that's over never was)
            PlanTable(if (date < today) emptyList() else plan, entries, aim, if (before?.logged == true) before.net else null)
        }

        // ---- slots ----
        Slot.entries.forEach { slot ->
            val plannedHere = plan.filter { it.slot == slot }
            val logged = entries.filter { it.slot == slot }.sortedBy { it.timeMs }
            val isMain = slot == Slot.LUNCH || slot == Slot.DINNER
            item(key = slot.name) {
                Card(Modifier.fillMaxWidth()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(slot.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            if (logged.isNotEmpty()) Text("✓", style = MaterialTheme.typography.titleMedium, color = C.Done)
                        }
                        if (slot.hint.isNotEmpty()) Text(slot.hint, style = MaterialTheme.typography.labelMedium, color = C.Muted)

                        // logged items
                        logged.forEach { e ->
                            LoggedRow(e, zone, walk = if (isMain) walks[e.id] else null, onClick = { editing = e }, onTime = { timing = e })
                        }

                        // what's still to come here ([plan] is only that), as planned
                        val loggedIds = logged.mapNotNull { it.foodId }.toSet()
                        val usualHere = remember(date, planHome) { MealPlan.usual(date).filter { it.slot == slot && !MealPlan.isExtra(it.food.id) }.map { it.food } }
                        val mainLogged = logged.any { it.foodId == null || !MealPlan.isExtra(it.foodId) }
                        val options: List<Food> = when {
                            // a main: the choice of mains until one is logged (an extra logged first doesn't count);
                            // the plan's extras here (more rotis, extra rice) are on offer alongside
                            isMain -> {
                                val extras = plannedHere.map { it.food }.filter { MealPlan.isExtra(it.id) }
                                if (mainLogged) extras
                                else (plannedHere.map { it.food }.filter { !MealPlan.isExtra(it.id) } +
                                    fullPlan.filter { (it.slot == Slot.LUNCH || it.slot == Slot.DINNER) && !MealPlan.isExtra(it.food.id) }.map { it.food } +
                                    (if (MealPlan.homeOn(date)) emptyList() else listOf(Foods.get("chicken_rice"), Foods.get("chicken_rice_plain"), Foods.get("mixed_rice"),
                                        Foods.get("mixed_rice_red"), MealPlan.salad(date.dayOfWeek))) + extras).distinctBy { it.id }
                            }
                            slot == Slot.EXTRA -> listOf(Foods.get("meiji"), Foods.get("konjac"))
                            // the bowl: what's still to come first, then any of your fruits
                            // (20 Dec: and the usual items even when today's plan trimmed them away, so the oats can still be added)
                            slot == Slot.YOGHURT -> (plannedHere.map { it.food } + usualHere.filter { it.id !in loggedIds } +
                                MealPlan.allFruits.map { Foods.get(it) }.filter { it.id !in loggedIds })
                                .distinctBy { it.id }
                            else -> (plannedHere.map { it.food } + usualHere.filter { it.id !in loggedIds }).distinctBy { it.id }
                        }
                        val suggested = if (isMain) plannedHere.firstOrNull { !MealPlan.isExtra(it.food.id) }?.food?.id else null
                        if (options.isNotEmpty()) {
                            FlowRowCompat(spacing = 6.dp) {
                                options.forEach { f ->
                                    Tag("+ " + short(f), color = if (f.id == suggested) C.Accent else C.Text,
                                        modifier = Modifier.clickable { hub.log(slot, f) })
                                }
                                Tag("+ 📷 photo", color = C.Muted, modifier = Modifier.clickable { photoSlot = slot; choosing = true })
                                Tag("+ other", color = C.Muted, modifier = Modifier.clickable { customSlot = slot })
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                Text("+ add something else", color = C.Muted, style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.clickable { customSlot = slot })
                                Text("+ 📷 photo", color = C.Muted, style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.clickable { photoSlot = slot; choosing = true })
                            }
                        }
                        if (isMain && logged.isNotEmpty()) Text("Walk ${Targets.walkAfterMealMin} min after", style = MaterialTheme.typography.labelMedium, color = C.Muted)
                    }
                }
            }
        }

        // ---- weight ----
        item {
            val todays = weights.firstOrNull { it.date == date }
            Card(Modifier.fillMaxWidth(), onClick = { weightDialog = true }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        SectionLabel("Morning weight")
                        Text(todays?.let { "${"%.1f".format(it.kg)} kg" } ?: "Tap to log (after toilet, before food)",
                            style = if (todays != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                            color = if (todays != null) C.Text else C.Accent)
                    }
                    com.silverajat.lifttracker.health.WeightTrend.now(weights.sortedBy { it.date })?.let {
                        Text("trend %.1f".format(it), style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = C.Muted)
                    }
                }
            }
        }
    }
}

/**
 * The day's plan as a table: what to eat at each meal, with calories and protein. What you've logged is shown as
 * eaten (muted, ✓) and what's still to come as planned; the day total is the two together.
 */
@Composable
private fun PlanTable(plan: List<com.silverajat.lifttracker.meals.PlannedItem>, entries: List<MealEntry>, aim: Int, yesterday: Int?) {
    val amount = Regex(""",\s*([\d.]+\s*(g|ml))\s*$""")
    val items = plan.filter { !it.optional }
    val eatenTotal = MealStore.totals(entries)
    @Composable
    fun line(name: String, kcal: Double, protein: Double, done: Boolean) {
        val c = if (done) C.Muted else C.Text
        Row(verticalAlignment = Alignment.Top) {
            Text((if (done) "✓ " else "") + name, style = MaterialTheme.typography.bodyMedium, color = c,
                modifier = Modifier.weight(1f), maxLines = 2)
            Text("%.0f".format(kcal), style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = c,
                modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            Text("%.0f g".format(protein), style = MaterialTheme.typography.bodyMedium.merge(Tnum), color = c,
                modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
        }
    }
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row {
                Column(Modifier.weight(1f)) {
                    Text("Plan", style = MaterialTheme.typography.titleMedium)
                    Text("Aim %,d kcal".format(aim) + (yesterday?.let { ", day before %+,d".format(it) } ?: ", day before not counted"),
                        style = MaterialTheme.typography.labelMedium, color = C.Muted)
                }
                Text("kcal", style = MaterialTheme.typography.labelMedium, color = C.Muted, modifier = Modifier.width(48.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
                Text("protein", style = MaterialTheme.typography.labelMedium, color = C.Muted, modifier = Modifier.width(56.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
            Slot.entries.forEach { slot ->
                val had = entries.filter { it.slot == slot }.sortedBy { it.timeMs }
                val toCome = items.filter { it.slot == slot }
                if (had.isEmpty() && toCome.isEmpty()) return@forEach
                val done = had.isNotEmpty() && toCome.isEmpty()
                Text(slot.title, style = MaterialTheme.typography.labelLarge,
                    color = if (done) C.Done else C.Accent, modifier = Modifier.padding(top = 4.dp))
                had.forEach { e ->
                    val g = amount.find(e.name)?.groupValues?.get(1)
                    val n = e.foodId?.let { Foods.base(it) }?.let { short(it.copy(name = e.name, macros = e.macros)) } ?: e.name.substringBefore(",")
                    line(n + (g?.let { " $it" } ?: ""), e.macros.kcal, e.macros.protein, true)
                }
                toCome.forEach { p ->
                    val g = amount.find(p.food.name)?.groupValues?.get(1)
                    line(short(p.food) + (g?.let { " $it" } ?: ""), p.food.macros.kcal, p.food.macros.protein, false)
                    // a dish of parts (the dinner bowl, roti and sabzi): what goes in it, weighed
                    recipe(p.food)?.let { Text(it, style = MaterialTheme.typography.labelMedium, color = C.Muted, modifier = Modifier.padding(end = 104.dp)) }
                }
            }
            Row(Modifier.padding(top = 6.dp)) {
                Text("Day", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                Text("%.0f".format(eatenTotal.kcal + items.sumOf { it.food.macros.kcal }), style = MaterialTheme.typography.titleSmall.merge(Tnum),
                    modifier = Modifier.width(48.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
                Text("%.0f g".format(eatenTotal.protein + items.sumOf { it.food.macros.protein }), style = MaterialTheme.typography.titleSmall.merge(Tnum),
                    modifier = Modifier.width(56.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}

/** What goes in a dish of parts, as planned: "85 g red rice, 150 g sweet potato, …" (null for a single food or the shake). */
private fun recipe(f: Food): String? {
    if (f.id == "shake" || f.id == "home_shake" || f.id == "home_shake_um") return null
    val w = if (f.parts.isEmpty()) Foods.withAmounts(f, null) else f
    if (w.parts.size < 2) return null
    fun n(v: Double) = if (v == Math.floor(v)) "%.0f".format(v) else "%.1f".format(v)
    return w.parts.mapNotNull { p ->
        val v = w.amounts[p.key] ?: p.default
        if (v <= 0.0) null
        else if (p.unit == "roti") "${n(v)} ${if (v == 1.0) "roti" else "rotis"}"
        else if (p.key == "oil") "${n(v)} g oil"
        else "${n(v)} ${p.unit} ${p.label.substringBefore(",").substringBefore(" (").lowercase()}"
    }.joinToString(", ").ifEmpty { null }
}

private fun short(f: Food): String = when (f.id) {
    "salad_egg" -> "Salad bowl"
    "salad_carrot" -> "Salad bowl (carrot)"
    "chicken_rice" -> "Chicken rice + extras"
    "chicken_rice_plain" -> "Chicken rice"
    "mixed_rice" -> "Mixed rice"
    "mixed_rice_red" -> "Mixed rice (red)"
    "coconut_water" -> "Coconut water"
    "coconut_fresh" -> "Coconut water"
    "bread" -> "Bread"
    "honey10", "honey15" -> "Honey"
    "caffeine" -> "Caffeine"
    "shake" -> "Shake"
    "mayvers10" -> "Peanut butter"
    "jam" -> "Black cherry spread"
    "sleep_tea" -> "Sleep tea"
    "home_bowl" -> "Dinner bowl"
    "home_bowl_sport" -> "Dinner bowl, more rice"
    "home_dal_bowl" -> "Roti and sabzi"
    "home_shake" -> "Shake"
    "home_shake_um" -> "Shake"
    "home_bread" -> "Bread"
    "weetbix", "weetbix_bowl" -> "Weet-Bix"
    "weetbix_extra" -> "More Weet-Bix"
    "oats_fp" -> "Oats"
    "oats_fp_extra" -> "More oats"
    "roti_extra" -> (f.macros.kcal / 102.0).roundToInt().let { if (it == 1) "1 more roti" else "$it more rotis" }
    "banana_extra" -> "Another banana"
    "bread_honey_extra" -> "Another bread + honey"
    "rice_extra" -> "Extra rice"
    "honey20" -> "Honey"
    "banana" -> "Banana"
    "makhana" -> "Makhana"
    "oats" -> "Oats"
    "yoghurt_plain" -> "Yoghurt"
    "papaya" -> "Papaya"
    "pineapple" -> "Pineapple"
    "clusters" -> "Clusters"
    "yoghurt" -> "Yoghurt"
    "supplements" -> "Supplements"
    "psyllium" -> "Psyllium"
    "meiji" -> "Meiji protein"
    "konjac" -> "Konjac jelly"
    "mixed_fruit" -> "Mixed fruit"
    "kiwi2" -> "2 kiwis"
    "dragon_fruit" -> "Dragon fruit"
    else -> f.name.substringBefore(",")
}

@Composable
private fun LoggedRow(e: MealEntry, zone: ZoneId, walk: Long?, onClick: () -> Unit, onTime: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        // tap the time to change it
        Text(Instant.ofEpochMilli(e.timeMs).atZone(zone).format(hmFmt), style = MaterialTheme.typography.labelLarge.merge(Tnum),
            color = C.Done, modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(C.Raised).clickable(onClick = onTime)
                .padding(horizontal = 8.dp, vertical = 4.dp))
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(e.name + if (e.portion != 1.0) "  ×${fmtPortion(e.portion)}" else "", style = MaterialTheme.typography.bodyMedium, maxLines = 2)
        }
        walk?.let {
            Spacer(Modifier.width(6.dp))
            Tag(if (it >= WALK_STEPS) "walked ✓" else "$it steps", color = if (it >= WALK_STEPS) C.Done else C.Warm)
        }
    }
}

private fun fmtPortion(p: Double) = if (p == Math.floor(p)) "%.0f".format(p) else "%.2f".format(p).trimEnd('0').trimEnd('.')

@Composable
private fun fieldColors() = OutlinedTextFieldDefaults.colors(
    focusedBorderColor = C.Accent, unfocusedBorderColor = C.Line, focusedTextColor = C.Text, unfocusedTextColor = C.Text,
    cursorColor = C.Accent, focusedLabelColor = C.Accent, unfocusedLabelColor = C.Muted,
)

@Composable
private fun NumField(label: String, value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, modifier = modifier,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), colors = fieldColors())
}

@Composable
private fun EntryDialog(e: MealEntry, onDismiss: () -> Unit, hub: HubViewModel) {
    val zone = ZoneId.systemDefault()
    val t = Instant.ofEpochMilli(e.timeMs).atZone(zone)
    var hour by remember { mutableStateOf(t.hour) }
    var minute by remember { mutableStateOf(t.minute) }
    var picking by remember { mutableStateOf(false) }
    var portion by remember { mutableStateOf(e.portion) }
    // weighed foods: grams/ml per ingredient instead of a portion
    val parts = e.foodId?.let { Foods.base(it) }?.let { Foods.withAmounts(it, e.amounts.ifEmpty { null }) }
    val amountText = remember { mutableStateMapOf<String, String>().apply {
        parts?.amounts?.forEach { (k, v) -> put(k, if (v == Math.floor(v)) "%.0f".format(v) else v.toString()) } } }
    // a dish of scoops (mixed rice, salad): what's missing today is usually a one-off, so not your new usual
    var usual by remember { mutableStateOf(parts?.parts?.none { it.unit in Foods.COUNTED } ?: true) }
    val amounts = parts?.parts?.associate { p -> p.key to (amountText[p.key]?.toDoubleOrNull() ?: p.default) }
    if (picking) TimeDialog(hour, minute, onDismiss = { picking = false }) { h, m -> hour = h; minute = m; picking = false }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text(e.name, style = MaterialTheme.typography.titleMedium, maxLines = 3) },
        text = {
            // scrolls: the dinner bowl has nine parts, which squashed the last rows (15 Dec)
            Column(Modifier.heightIn(max = 460.dp).verticalScroll(androidx.compose.foundation.rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Eaten at", color = C.Muted, modifier = Modifier.weight(1f))
                    Text("%d:%02d".format(hour, minute), style = MaterialTheme.typography.headlineSmall.merge(Tnum),
                        modifier = Modifier.clip(RoundedCornerShape(10.dp)).background(C.Raised).clickable { picking = true }
                            .padding(horizontal = 14.dp, vertical = 6.dp))
                }
                if (parts != null && parts.parts.isNotEmpty()) {
                    parts.parts.forEach { p ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            val v = amountText[p.key]?.toDoubleOrNull() ?: 0.0
                            Text(p.label, modifier = Modifier.weight(1f), color = if (p.unit in Foods.COUNTED && v == 0.0) C.Muted else C.Text)
                            if (p.unit in Foods.COUNTED) {
                                // − n + : 0 leaves it out, more for an extra scoop
                                fun set(x: Double) { amountText[p.key] = if (x == Math.floor(x)) "%.0f".format(x) else x.toString() }
                                Text("−", style = MaterialTheme.typography.titleLarge, color = if (v > 0) C.Text else C.Muted,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable(enabled = v > 0) { set((v - 1).coerceAtLeast(0.0)) }
                                        .padding(horizontal = 12.dp, vertical = 2.dp))
                                Text(if (v == Math.floor(v)) "%.0f".format(v) else "%.1f".format(v), style = MaterialTheme.typography.titleMedium.merge(Tnum),
                                    modifier = Modifier.width(28.dp), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                                Text("+", style = MaterialTheme.typography.titleLarge, color = C.Text,
                                    modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { set(v + 1) }.padding(horizontal = 12.dp, vertical = 2.dp))
                            } else {
                                NumField(p.unit, amountText[p.key] ?: "", { amountText[p.key] = it.filter { c -> c.isDigit() || c == '.' } },
                                    Modifier.width(96.dp))
                            }
                        }
                    }
                    amounts?.let { a ->
                        val m = parts.parts.fold(com.silverajat.lifttracker.meals.Macros.ZERO) { acc, p -> acc + p.per * (a[p.key] ?: 0.0) }
                        Text("${m.kcal.toInt()} kcal · ${m.protein.toInt()} g protein", style = MaterialTheme.typography.labelLarge, color = C.Muted)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { usual = !usual }) {
                        androidx.compose.material3.Checkbox(usual, { usual = it },
                            colors = androidx.compose.material3.CheckboxDefaults.colors(checkedColor = C.Accent, uncheckedColor = C.Muted, checkmarkColor = C.OnAccent))
                        Text("Make this my usual", color = C.Text)
                    }
                } else {
                    Text("Portion", color = C.Muted)
                    FlowRowCompat(spacing = 6.dp) {
                        listOf(0.5, 0.75, 1.0, 1.25, 1.5, 2.0).forEach { p ->
                            Tag("×${fmtPortion(p)}", color = if (p == portion) C.Accent else C.Text, modifier = Modifier.clickable { portion = p })
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                hub.setTime(e, hour, minute)
                if (amounts != null && amounts.isNotEmpty() && (amounts != parts?.amounts || usual))
                    hub.setAmounts(e.copy(timeMs = e.date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()), amounts, usual)
                else if (portion != e.portion) hub.setPortion(e.copy(timeMs = e.date.atTime(hour, minute).atZone(zone).toInstant().toEpochMilli()), portion)
                onDismiss()
            }) { Text("Save", color = C.Accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { hub.remove(e); onDismiss() }) { Text("Remove", color = C.Stop) }
                TextButton(onClick = onDismiss) { Text("Cancel", color = C.Muted) }
            }
        },
    )
}

/** Clock picker (meals, activities, focus blocks). */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun TimeDialog(hour: Int, minute: Int, onDismiss: () -> Unit, title: String = "When did you eat it?",
               header: (@Composable () -> Unit)? = null, onPick: (Int, Int) -> Unit) {
    val state = androidx.compose.material3.rememberTimePickerState(hour, minute, is24Hour = true)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text(title) },
        text = {
          Column(Modifier.verticalScroll(androidx.compose.foundation.rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            header?.invoke()
            // the picker draws its hours/minutes in displayLarge; the app's is too big for its boxes
            MaterialTheme(typography = MaterialTheme.typography.copy(
                displayLarge = MaterialTheme.typography.displayLarge.copy(fontSize = 52.sp, lineHeight = 60.sp))) {
            androidx.compose.material3.TimePicker(
                state = state,
                colors = androidx.compose.material3.TimePickerDefaults.colors(
                    clockDialColor = C.Raised, clockDialSelectedContentColor = C.OnAccent, clockDialUnselectedContentColor = C.Text,
                    selectorColor = C.Accent, containerColor = C.Surface,
                    timeSelectorSelectedContainerColor = C.Accent, timeSelectorUnselectedContainerColor = C.Raised,
                    timeSelectorSelectedContentColor = C.OnAccent, timeSelectorUnselectedContentColor = C.Text,
                ),
            )
            }
          }
        },
        confirmButton = { TextButton(onClick = { onPick(state.hour, state.minute) }) { Text("Set time", color = C.Accent, fontWeight = FontWeight.Bold) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.Muted) } },
    )
}

@Composable
private fun CustomDialog(slot: Slot, hub: HubViewModel, onDismiss: () -> Unit, onSave: (String, Macros) -> Unit) {
    var name by remember { mutableStateOf("") }
    var kcal by remember { mutableStateOf("") }
    var p by remember { mutableStateOf("") }
    var c by remember { mutableStateOf("") }
    var f by remember { mutableStateOf("") }
    var fib by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    val key by hub.apiKey.collectAsStateWithLifecycle()
    fun n(v: Double) = if (v == 0.0) "" else "%.0f".format(v)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text("Add to ${slot.title}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(name, { name = it }, label = { Text("What (e.g. 2 kaya toast + kopi)") }, colors = fieldColors())
                if (key.isNotBlank()) Text(if (busy) "Estimating…" else if (failed) "Couldn't estimate: fill it in" else "Estimate it for me",
                    style = MaterialTheme.typography.titleSmall, color = if (busy || failed) C.Muted else C.Accent,
                    modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(enabled = !busy && name.isNotBlank()) {
                        busy = true; failed = false
                        hub.estimateFood(name.trim()) { m ->
                            busy = false
                            if (m == null) failed = true else { kcal = n(m.kcal); p = n(m.protein); c = n(m.carbs); f = n(m.fat); fib = n(m.fibre) }
                        }
                    }.padding(vertical = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("kcal", kcal, { kcal = it }, Modifier.weight(1f))
                    NumField("Protein g", p, { p = it }, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    NumField("Carbs g", c, { c = it }, Modifier.weight(1f))
                    NumField("Fat g", f, { f = it }, Modifier.weight(1f))
                    NumField("Fibre g", fib, { fib = it }, Modifier.weight(1f))
                }
            }
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = {
                fun d(s: String) = s.replace(',', '.').toDoubleOrNull() ?: 0.0
                onSave(name.trim(), Macros(d(kcal), d(p), d(c), d(f), d(fib)))
            }) { Text("Add", color = C.Accent, fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.Muted) } },
    )
}

@Composable
private fun WeightDialog(onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    var kg by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = C.Surface,
        title = { Text("Morning weight") },
        text = { NumField("kg", kg, { kg = it }) },
        confirmButton = {
            TextButton(enabled = kg.toDoubleOrNull()?.let { it in 30.0..200.0 } == true, onClick = { onSave(kg.toDouble()) }) {
                Text("Save", color = C.Accent, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = C.Muted) } },
    )
}

/** The day's calories and macros against the recomp targets, and the one thing to do next. */
@Composable
private fun MacroCard(t: Macros, tg: com.silverajat.lifttracker.meals.DayTargets, today: Boolean, rest: Macros? = null) {
    Card(Modifier.fillMaxWidth()) {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text("%,d".format(t.kcal.roundToInt()), style = MaterialTheme.typography.headlineMedium.merge(Tnum))
                Text(" / %,d kcal".format(tg.kcal), style = MaterialTheme.typography.bodyMedium, color = C.Muted, modifier = Modifier.padding(bottom = 4.dp))
            }
            MacroBar("Protein", t.protein, tg.protein.toDouble(), Plate.Blue)
            MacroBar("Carbs", t.carbs, tg.carbs.toDouble(), Plate.Yellow)
            MacroBar("Fat", t.fat, tg.fat.toDouble(), Plate.Red, ceiling = true)
            MacroBar("Fibre", t.fibre, tg.fibre.toDouble(), Plate.Green)
            if (today) advice(t, tg, rest)?.let { Text(it, style = MaterialTheme.typography.titleSmall, color = C.Accent) }
        }
    }
}

/**
 * One recommendation: the biggest gap first. With a plan, by the end of the day if you eat the rest of it ([rest]):
 * the plan already sees to calories and carbs, so only protein short of target or fat over is worth saying.
 */
private fun advice(t: Macros, tg: com.silverajat.lifttracker.meals.DayTargets, rest: Macros?): String? {
    if (rest != null) {
        val end = t + rest
        val p = tg.protein - end.protein; val f = end.fat - tg.fat; val over = end.kcal - tg.kcal
        return when {
            f > 5 -> "Fat's over: plain rice and steamed sides for the rest of today"
            p > 20 -> "%d g protein short with the rest of the plan: add a shake or a Meiji (32 g)".format(p.roundToInt())
            over > 150 && rest.kcal >= 50 -> "Eat the rest of the plan; the %,d over comes off the next few days".format(over.roundToInt())
            over > 150 -> "%,d over today's aim; it comes off the next few days".format(over.roundToInt())
            rest.kcal >= 50 -> "Eat the rest of the plan"
            else -> "Targets hit"
        }
    }
    val p = tg.protein - t.protein; val c = tg.carbs - t.carbs; val f = t.fat - tg.fat
    return when {
        f > 5 -> "Fat's over: plain rice and steamed sides for the rest of today"
        p > 25 -> "%d g protein to go: a shake (32 g) or a Meiji (32 g)".format(p.roundToInt())
        c > 60 -> "%d g carbs to go: rice, bread, fruit or honey".format(c.roundToInt())
        p > 5 -> "%d g protein to go".format(p.roundToInt())
        c > 15 -> "%d g carbs to go".format(c.roundToInt())
        else -> "Targets hit"
    }
}

@Composable
private fun MacroBar(label: String, g: Double, target: Double, color: Color, ceiling: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(64.dp))
        Box(Modifier.weight(1f).height(8.dp).clip(RoundedCornerShape(4.dp)).background(C.Raised)) {
            val frac = (g / target).toFloat().coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth(frac).height(8.dp).clip(RoundedCornerShape(4.dp))
                .background(if (ceiling && g > target) C.Stop else color))
        }
        Text("${g.roundToInt()} / ${if (ceiling) "≤" else ""}${target.roundToInt()} g", style = MaterialTheme.typography.labelLarge.merge(Tnum),
            color = C.Muted, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.width(96.dp))
    }
}
