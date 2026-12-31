package com.silverajat.lifttracker.ui

import kotlinx.coroutines.launch
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import com.silverajat.lifttracker.activity.ActivityItem
import com.silverajat.lifttracker.activity.ActivityLog
import com.silverajat.lifttracker.health.Analysis
import com.silverajat.lifttracker.health.HealthDay
import com.silverajat.lifttracker.health.SleepStage
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.roundToInt
import kotlin.math.sqrt

private val dShort = DateTimeFormatter.ofPattern("d MMM")
private val dDay = DateTimeFormatter.ofPattern("EEE d MMM")
private val hhmm = DateTimeFormatter.ofPattern("H:mm")

enum class Detail { RECOVERY, STRAIN, SLEEP, BODY, WEEK }

// Sleep stage colours (awake, light, deep, REM)
private val StageAwake = Plate.Chalk
private val StageLight = Color(0xFF7FA6F5)
private val StageDeep = Color(0xFF2E58C7)
private val StageRem = Color(0xFFA48CFF)
private fun stageColor(t: Int) = when (t) { 0 -> StageAwake; 1 -> StageLight; 2 -> StageDeep; else -> StageRem }

@Composable
private fun DetailPage(title: String, sub: String?, onBack: () -> Unit, content: LazyListScope.() -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar(title, sub, onBack)
        LazyColumn(
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            content = content,
        )
    }
}

private fun LazyListScope.block(title: String, note: String? = null, content: @Composable () -> Unit) {
    item {
        Column {
            Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
            Card(Modifier.fillMaxWidth()) { content() }
            note?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.padding(top = 8.dp, start = 4.dp)) }
        }
    }
}

@Composable
private fun Kv(label: String, value: String, sub: String? = null, color: Color = C.Text) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            sub?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = C.Muted) }
        }
        Text(value, style = MaterialTheme.typography.headlineSmall.merge(Tnum), color = color)
    }
}

/** A simple line over days with an optional "normal" band. */
@Composable
private fun TrendLine(values: List<Double?>, color: Color, band: Pair<Double, Double>? = null, height: Int = 110) {
    val v = values.filterNotNull()
    if (v.size < 2) { Text("Not enough nights yet.", style = MaterialTheme.typography.bodySmall, color = C.Muted); return }
    val lo = (v + listOfNotNull(band?.first)).min()
    val hi = (v + listOfNotNull(band?.second)).max()
    val pad = ((hi - lo) * 0.15).coerceAtLeast(1.0)
    val a = lo - pad; val b = hi + pad
    Canvas(Modifier.fillMaxWidth().height(height.dp)) {
        val n = values.size
        fun x(i: Int) = if (n <= 1) 0f else i * size.width / (n - 1)
        fun y(x: Double) = (size.height * (1 - (x - a) / (b - a))).toFloat()
        band?.let { (l, h) -> drawRect(color.copy(alpha = 0.12f), Offset(0f, y(h)), Size(size.width, y(l) - y(h))) }
        var prev: Offset? = null
        values.forEachIndexed { i, x ->
            if (x == null) { prev = null; return@forEachIndexed }
            val p = Offset(x(i), y(x))
            prev?.let { q -> drawLine(color, q, p, 2.5.dp.toPx(), cap = StrokeCap.Round) }
            drawCircle(color, 3.dp.toPx(), p)
            prev = p
        }
    }
}

@Composable
private fun DayBars(values: List<Float>, colors: List<Color>, height: Int = 90, marker: Float? = null) {
    Canvas(Modifier.fillMaxWidth().height(height.dp)) {
        val n = values.size
        if (n == 0) return@Canvas
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        values.forEachIndexed { i, v ->
            val empty = v <= 0f
            val h = if (empty) 3.dp.toPx() else (size.height * v.coerceIn(0f, 1f)).coerceAtLeast(3.dp.toPx())
            drawRoundRect(if (empty) C.Raised else colors[i], Offset(i * (w + gap), size.height - h), Size(w, h), CornerRadius(3.dp.toPx()))
        }
        marker?.let { m ->
            val y = size.height * (1 - m.coerceIn(0f, 1f))
            drawLine(C.Text.copy(alpha = 0.6f), Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
        }
    }
}

@Composable
private fun Axis(first: LocalDate?, last: String = "today") {
    Row(Modifier.fillMaxWidth().padding(top = 6.dp)) {
        Text(first?.format(dShort) ?: "", style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.weight(1f))
        Text(last, style = MaterialTheme.typography.bodySmall, color = C.Muted)
    }
}

private fun baseOf(v: List<Double>): Pair<Double, Double>? {
    if (v.size < 5) return null
    val m = v.average()
    val sd = sqrt(v.sumOf { (it - m) * (it - m) } / (v.size - 1)).coerceAtLeast(0.5)
    return m to sd
}

// ================================================================================================
// Recovery

@Composable
fun RecoveryDetail(a: Analysis.Result?, days: List<HealthDay>, hrvReport: (suspend () -> String)? = null, onBack: () -> Unit) {
    val r = a?.today?.recovery
    DetailPage("Recovery", a?.today?.date?.format(dDay), onBack) {
        item {
            val color = zoneColor(r?.zone)
            Column {
                if (r != null) {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text("${r.score}", style = MaterialTheme.typography.displayLarge.merge(Tnum), color = color)
                        Text("%", style = MaterialTheme.typography.displaySmall, color = color, modifier = Modifier.padding(bottom = 14.dp))
                        Spacer(Modifier.width(14.dp))
                        Text(r.zone.label, style = MaterialTheme.typography.headlineSmall, color = color, modifier = Modifier.padding(bottom = 18.dp))
                    }
                    val t = Analysis.strainTarget(r.zone)
                    Text(when (r.zone) {
                        Analysis.Zone.GREEN -> "Your body is ready for a hard day. Strain target ${t.start.toInt()} to ${t.endInclusive.toInt()}: push the top sets or go long on the run."
                        Analysis.Zone.YELLOW -> "Recovered enough to train as planned. Strain target ${t.start.toInt()} to ${t.endInclusive.toInt()}: skip the PR attempts."
                        Analysis.Zone.RED -> "Your body is still catching up. Strain target ${t.start.toInt()} to ${t.endInclusive.toInt()}: keep it light, sleep early."
                    }, style = MaterialTheme.typography.bodyLarge)
                } else Text("Recovery needs about 5 nights of heart-rate data from the Fitbit to know what's normal for you.",
                    style = MaterialTheme.typography.bodyLarge, color = C.Muted)
            }
        }
        r?.let { rr ->
            block("Why ${rr.score}%") {
                Column {
                    rr.contributors.forEachIndexed { i, c ->
                        if (i > 0) HorizontalDivider(color = C.Line, modifier = Modifier.padding(vertical = 10.dp))
                        Kv(c.name, c.value, c.vsNormal, when (c.good) { true -> Recover; false -> RedZ; null -> C.Text })
                    }
                }
            }
        }
        val ds = a?.days?.takeLast(30).orEmpty()
        if (ds.any { it.recovery != null }) block("Last 30 days", ds.mapNotNull { it.recovery?.score }.takeIf { it.isNotEmpty() }?.let { "Average ${it.average().roundToInt()}%." }) {
            Column {
                DayBars(ds.map { (it.recovery?.score ?: 0) / 100f }, ds.map { zoneColor(it.recovery?.zone) }, 100)
                Axis(ds.firstOrNull()?.date)
            }
        }
        a?.effects?.takeIf { it.isNotEmpty() }?.let { effects ->
            block("What moves your recovery") {
                Column {
                    effects.take(6).forEachIndexed { i, e ->
                        if (i > 0) HorizontalDivider(color = C.Line, modifier = Modifier.padding(vertical = 10.dp))
                        Kv(e.habit, "${if (e.delta >= 0) "+" else ""}${e.delta.roundToInt()}",
                            if (e.clear) "clear pattern, ${e.nWith + e.nWithout} days" else "early signal, ${e.nWith + e.nWithout} days",
                            if (!e.clear) C.Muted else if (e.delta >= 0) Recover else RedZ)
                    }
                }
            }
        }
        val hd = days.takeLast(30)
        val hrv = hd.map { it.hrvMs }
        block("Heart rate variability") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val b = baseOf(hrv.filterNotNull().dropLast(1).map { ln(it) })
                hrv.lastOrNull { it != null }?.let { v ->
                    Text("${v.roundToInt()} ms" + (b?.let { " · normal %d-%d".format(exp(it.first - it.second).roundToInt(), exp(it.first + it.second).roundToInt()) } ?: ""),
                        style = MaterialTheme.typography.titleMedium)
                }
                TrendLine(hrv, Plate.Green, b?.let { exp(it.first - it.second) to exp(it.first + it.second) })
                Axis(hd.firstOrNull()?.date)
                if (hrvReport != null) ShareReadings(hrvReport)
            }
        }
        // the heart rate the recovery score uses (19 Dec): the lowest 10-minute average asleep once there are 5 nights of
        // it, else Fitbit's resting heart rate
        val night = hd.map { it.nightHr?.toDouble() }
        val useNight = night.count { it != null } >= 5
        val hr = if (useNight) night else hd.map { it.restingHr?.toDouble() }
        block(if (useNight) "Lowest heart rate asleep" else "Resting heart rate") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val b = baseOf(hr.filterNotNull().dropLast(1))
                hr.lastOrNull { it != null }?.let { v ->
                    Text("${v.roundToInt()} bpm" + (b?.let { " · normal %d-%d".format((it.first - it.second).roundToInt(), (it.first + it.second).roundToInt()) } ?: ""),
                        style = MaterialTheme.typography.titleMedium)
                }
                TrendLine(hr, Plate.Red, b?.let { it.first - it.second to it.first + it.second })
                if (useNight) hd.lastOrNull { it.restingHr != null }?.restingHr?.let { Text("Fitbit resting $it bpm", color = C.Muted) }
                Axis(hd.firstOrNull()?.date)
            }
        }
        if (hd.any { it.respRate != null }) block("Breathing rate") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                hd.lastOrNull()?.respRate?.let { Text("%.1f per minute".format(it), style = MaterialTheme.typography.titleMedium) }
                TrendLine(hd.map { it.respRate }, Plate.Chalk)
                Axis(hd.firstOrNull()?.date)
            }
        }
    }
}

// ================================================================================================
// Strain (cardio load)

/** Weekly load against a range from your last 4 weeks, the same idea as Cardio Load's target. */
data class WeekLoad(val load: Int, val low: Int?, val high: Int?, val status: String)

fun weekLoad(days: List<HealthDay>): WeekLoad = weekLoadOf(days.map { it.load?.trimp ?: 0 })

/** From the analysis: heart-rate load plus the gym's muscular load. */
fun weekLoad(a: Analysis.Result): WeekLoad = weekLoadOf(a.days.map { it.strain?.trimp ?: 0 })

fun weekLoadOf(trimp: List<Int>): WeekLoad {
    val week = trimp.takeLast(7).sum()
    val prior = trimp.dropLast(7).takeLast(21)
    if (prior.count { it > 0 } < 10) return WeekLoad(week, null, null, "Needs about 3 more weeks of heart rate to set your range.")
    val avg = prior.sum() / 3.0
    val low = (avg * 0.8).roundToInt(); val high = (avg * 1.3).roundToInt()
    val status = when {
        week < low * 0.75 -> "Well under your usual: fitness slowly fades at this level."
        week < low -> "A bit under your usual: fine for a recovery week."
        week <= high -> "In your sweet spot: enough to improve without overdoing it."
        week <= high * 1.2 -> "Above your usual: you're building, watch your recovery."
        else -> "Far above your usual: injury and illness risk goes up. Ease off."
    }
    return WeekLoad(week, low, high, status)
}

@Composable
fun StrainDetail(a: Analysis.Result?, days: List<HealthDay>, items: List<ActivityItem>, goalKg: Double, onBack: () -> Unit, onLog: () -> Unit, onOpen: (ActivityItem) -> Unit) {
    val st = a?.today?.strain
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    DetailPage("Strain", "How hard your heart worked", onBack) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(st?.let { "%.1f".format(it.strain) } ?: "0.0", style = MaterialTheme.typography.displayLarge.merge(Tnum), color = StrainBlue)
                    Text("  of 21", style = MaterialTheme.typography.titleMedium, color = C.Muted, modifier = Modifier.padding(bottom = 18.dp))
                }
                st?.target?.let { t ->
                    val left = (t.start - st.strain)
                    Text(if (left > 0) "Target today ${t.start.toInt()} to ${t.endInclusive.toInt()}, from your recovery. About %.1f to go.".format(left)
                        else if (st.strain <= t.endInclusive) "In today's target (${t.start.toInt()} to ${t.endInclusive.toInt()}). Nice." else "Past today's target of ${t.endInclusive.toInt()}: rest up tonight.",
                        style = MaterialTheme.typography.bodyLarge)
                }
                st?.liftStrain?.let { ls ->
                    Text("Gym: muscular strain %.1f".format(ls),
                        style = MaterialTheme.typography.bodyMedium, color = StrainBlue)
                }
            }
        }
        val wl = if (a != null) weekLoad(a) else weekLoad(days)
        block("This week's load", wl.status) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${wl.load}", style = MaterialTheme.typography.displaySmall.merge(Tnum), color = StrainBlue)
                    if (wl.low != null) Text("  your range ${wl.low} to ${wl.high}", style = MaterialTheme.typography.bodyMedium, color = C.Muted, modifier = Modifier.padding(bottom = 6.dp))
                }
                if (wl.low != null && wl.high != null) LoadGauge(wl.load, wl.low, wl.high)
            }
        }
        a?.let { an ->
            val mg = com.silverajat.lifttracker.health.MoveGoal.compute(an.energy, goalKg, an.weight.lastWeekAvg)
            block("Moving enough for your goal?") {
                if (mg == null) Text("Needs about 2 weeks of food and weigh-ins.",
                    style = MaterialTheme.typography.bodyMedium, color = C.Muted)
                else Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(mg.verdict, style = MaterialTheme.typography.bodyLarge, color = if (abs(mg.gapPerDay) <= 100) Recover else C.Text)
                    HorizontalDivider(color = C.Line)
                    Kv("You burn", "%,d".format(mg.burnPerDay), "a typical day, scale-checked")
                    Kv("Your goal needs", "%,d".format(mg.burnGoalPerDay), "at what you eat now", if (abs(mg.gapPerDay) <= 100) Recover else Yellow)
                }
            }
        }
        val todayItems = items.filter { it.start.atZone(zone).toLocalDate() == today }
        item {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp)) {
                    Text("Today", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
                    Text("Log activity", style = MaterialTheme.typography.titleSmall, color = C.Accent, modifier = Modifier.clickable(onClick = onLog).padding(4.dp))
                }
                if (todayItems.isEmpty()) Text("No activities yet today. Runs, games and gym sessions show up here, plus anything your Fitbit picks up.",
                    style = MaterialTheme.typography.bodyMedium, color = C.Muted, modifier = Modifier.padding(start = 4.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { todayItems.forEach { ActivityRow(it, onOpen) } }
            }
        }
        days.lastOrNull()?.load?.zones?.takeIf { it.sum() > 0 }?.let { z ->
            block("Heart-rate zones today") { Zones(z) }
        }
        days.takeLast(90).filter { it.vo2max != null }.takeIf { it.isNotEmpty() }?.let { v ->
            block("Cardio fitness") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val now = v.last().vo2max!!
                    Text("VO2 max %.1f".format(now), style = MaterialTheme.typography.titleMedium)
                    if (v.size >= 2) {
                        TrendLine(v.map { it.vo2max }, StrainBlue)
                        Axis(v.first().date, v.last().date.format(dShort))
                    }
                }
            }
        }
        val ds = a?.days?.takeLast(14).orEmpty()
        if (ds.isNotEmpty()) block("Last 14 days", ds.mapNotNull { it.strain?.strain }.takeIf { it.isNotEmpty() }?.let { "Average %.1f a day.".format(it.average()) }) {
            Column {
                DayBars(ds.map { ((it.strain?.strain ?: 0.0) / 21.0).toFloat() }, ds.map { StrainBlue }, 110, marker = 14f / 21f)
                Axis(ds.firstOrNull()?.date)
            }
        }
        val past = items.filter { it.start.atZone(zone).toLocalDate() < today }.take(20)
        if (past.isNotEmpty()) item {
            Column {
                Text("Earlier", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { past.forEach { ActivityRow(it, onOpen, showDate = true) } }
            }
        }
    }
}

@Composable
private fun LoadGauge(v: Int, low: Int, high: Int) {
    val max = (high * 1.6).coerceAtLeast(v * 1.1)
    Canvas(Modifier.fillMaxWidth().height(18.dp)) {
        fun x(t: Double) = (size.width * (t / max)).toFloat().coerceIn(0f, size.width)
        drawRoundRect(C.Raised, cornerRadius = CornerRadius(6.dp.toPx()))
        drawRect(Recover.copy(alpha = 0.35f), Offset(x(low.toDouble()), 0f), Size(x(high.toDouble()) - x(low.toDouble()), size.height))
        drawCircle(StrainBlue, 8.dp.toPx(), Offset(x(v.toDouble()), size.height / 2))
        drawCircle(C.Surface, 3.dp.toPx(), Offset(x(v.toDouble()), size.height / 2))
    }
}

@Composable
private fun Zones(z: List<Int>) {
    val max = z.max().coerceAtLeast(1)
    val colors = listOf(Color(0xFF8F98A6), Plate.Green, Plate.Yellow, Color(0xFFF08A3C), Plate.Red)
    val names = listOf("Zone 1, 50-60%", "Zone 2, 60-70%", "Zone 3, 70-80%", "Zone 4, 80-90%", "Zone 5, 90%+")
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        z.forEachIndexed { i, m ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(names[i], style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.width(104.dp))
                Box(Modifier.weight(1f).height(12.dp)) {
                    Box(Modifier.fillMaxWidth(m / max.toFloat()).height(12.dp).clip(RoundedCornerShape(3.dp)).background(colors[i]))
                }
                Text("$m min", style = MaterialTheme.typography.labelLarge.merge(Tnum), modifier = Modifier.width(56.dp).padding(start = 8.dp))
            }
        }
    }
}

@Composable
fun ActivityRow(it: ActivityItem, onOpen: (ActivityItem) -> Unit, showDate: Boolean = false) {
    val zone = ZoneId.systemDefault()
    val s = it.start.atZone(zone)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(C.Surface).clickable { onOpen(it) }.padding(14.dp),
        verticalAlignment = Alignment.CenterVertically) {
        PixelSprite(Sprites.sport(it.sport), 30.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(it.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
            Text(listOfNotNull(
                (if (showDate) s.format(dDay) + ", " else "") + s.format(hhmm),
                "${it.minutes} min",
                it.distanceKm?.let { k -> "%.2f km".format(k) },
                it.avgHr?.let { h -> "avg $h bpm" },
                it.source,
            ).joinToString(", "), style = MaterialTheme.typography.bodySmall, color = C.Muted, maxLines = 2)
        }
        it.strain?.let { Text("%.1f".format(it), style = MaterialTheme.typography.headlineSmall.merge(Tnum), color = StrainBlue) }
    }
}

// ================================================================================================
// Sleep

@Composable
fun SleepDetail(a: Analysis.Result?, days: List<HealthDay>, misreadToday: Boolean = false, onMisread: (Boolean) -> Unit = {}, onBack: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val s = a?.today?.sleep
    DetailPage("Sleep", s?.let { "${it.bed.atZone(zone).format(hhmm)} to ${it.wake.atZone(zone).format(hhmm)}" }, onBack) {
        if (misreadToday) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Last night is marked as misread: left out of recovery and sleep averages.", color = C.Muted)
                    androidx.compose.material3.TextButton(onClick = { onMisread(false) }) { Text("Undo") }
                }
            }
            return@DetailPage
        }
        if (s == null) { item { Text("No sleep synced for last night yet. Wear the Fitbit to bed and open Google Health in the morning.", color = C.Muted) }; return@DetailPage }
        if (s.repairedMin > 0) item {
            Text("${hmin(s.repairedMin)} the watch called awake counted as sleep: your heart rate was at sleeping level or not read.", color = C.Muted)
        }
        item {
            androidx.compose.material3.OutlinedButton(onClick = { onMisread(true) }) { Text("This night's misread") }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                val zc = when (Analysis.sleepZone(s.score)) { Analysis.Zone.GREEN -> Recover; Analysis.Zone.YELLOW -> Yellow; Analysis.Zone.RED -> C.Stop }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text("${s.score}", style = MaterialTheme.typography.displayLarge.merge(Tnum), color = SleepPurple)
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.padding(bottom = 14.dp)) {
                        Text(when (Analysis.sleepZone(s.score)) { Analysis.Zone.GREEN -> "Optimal"; Analysis.Zone.YELLOW -> "Sufficient"; Analysis.Zone.RED -> "Poor" },
                            style = MaterialTheme.typography.headlineSmall, color = zc)
                        Text("sleep score", style = MaterialTheme.typography.titleSmall, color = C.Muted)
                    }
                }
                Text("${s.performance}% of the sleep you needed", style = MaterialTheme.typography.titleMedium)
                NeedBar(s.asleepMin, s.needMin)
                Row {
                    Text("${hmin(s.asleepMin)} asleep", style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f))
                    Text("${hmin(s.needMin)} needed", style = MaterialTheme.typography.titleSmall, color = C.Muted)
                }
            }
        }
        if (s.scoreParts.isNotEmpty()) block("What makes the score") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                s.scoreParts.forEach { p ->
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(p.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(p.value, style = MaterialTheme.typography.titleMedium.merge(Tnum), color = if (p.score >= 85) Recover else if (p.score >= 60) Yellow else C.Stop)
                        }
                        Box(Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)).background(C.Raised)) {
                            Box(Modifier.fillMaxWidth(p.score / 100f).fillMaxHeight().clip(RoundedCornerShape(3.dp)).background(SleepPurple))
                        }
                    }
                }
            }
        }
        if (s.stages.isNotEmpty()) block("Stages through the night") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Hypnogram(s.stages)
                Row {
                    Text(s.bed.atZone(zone).format(hhmm), style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.weight(1f))
                    Text(s.wake.atZone(zone).format(hhmm), style = MaterialTheme.typography.bodySmall, color = C.Muted)
                }
            }
        }
        val staged = s.deepMin + s.remMin + s.lightMin > 0
        if (staged) block("Time in each stage") {
            val total = (s.deepMin + s.remMin + s.lightMin + s.awakeMin).coerceAtLeast(1)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                StageRow("Awake", s.awakeMin, total, StageAwake)
                StageRow("Light", s.lightMin, total, StageLight)
                StageRow("Deep", s.deepMin, total, StageDeep)
                StageRow("REM", s.remMin, total, StageRem)
                HorizontalDivider(color = C.Line)
                Kv("Restorative sleep", hmin(s.deepMin + s.remMin), "deep plus REM, ${(s.deepMin + s.remMin) * 100 / s.asleepMin.coerceAtLeast(1)}% of your sleep", StageRem)
            }
        }
        block("What you needed") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Kv("Baseline", hmin(Analysis.SLEEP_BASE_MIN))
                Kv("From yesterday's strain", "+${s.needStrainMin}m")
                Kv("Paying back sleep debt", "+${s.needDebtMin}m", if (s.debtMin > 0) "${s.debtMin} min owed over the last 3 nights" else null)
                HorizontalDivider(color = C.Line)
                Kv("Needed", hmin(s.needMin))
            }
        }
        block("Quality") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                s.efficiency?.let { Kv("Efficiency", "$it%", null, if (it >= 85) Recover else Yellow) }
                s.consistency?.let { Kv("Regularity", "$it%", null, if (it >= 80) Recover else Yellow) }
                days.lastOrNull()?.respRate?.let { Kv("Breathing rate", "%.1f".format(it), "breaths a minute while asleep") }
                days.lastOrNull()?.spo2?.let { Kv("Blood oxygen", "${it.roundToInt()}%", "average overnight") }
            }
        }
        val nights = a?.days?.takeLast(14).orEmpty()
        block("Last 14 nights") {
            Column {
                DayBars(nights.map { n -> n.sleep?.let { (it.asleepMin / 600f) } ?: 0f },
                    nights.map { n -> n.sleep?.let { if (it.performance >= 85) SleepPurple else if (it.performance >= 70) Yellow else RedZ } ?: C.Raised }, 110, Analysis.SLEEP_BASE_MIN / 600f)
                Axis(nights.firstOrNull()?.date)
            }
        }
        block("Bed and wake times") {
            Column { Schedule(nights, zone); Axis(nights.firstOrNull()?.date) }
        }
        item {
            val tn = a?.let { Analysis.tonight(it, LocalDate.now(), zone) }
            if (tn?.bed != null && tn.wake != null) {
                val need = tn.needMin; val bed = tn.bed; val wake = tn.wake
                Card(Modifier.fillMaxWidth(), border = SleepPurple.copy(alpha = 0.4f)) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("Tonight", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                            Text("lights out ${bed.format(hhmm)}", style = MaterialTheme.typography.headlineSmall.merge(Tnum), color = SleepPurple)
                        }
                        Kv("Sleep needed", hmin(need), listOfNotNull("7h 30m base", tn.strainMin.takeIf { it > 0 }?.let { "+${it}m strain" },
                            tn.debtMin.takeIf { it > 0 }?.let { "+${it}m debt" }, tn.sickMin.takeIf { it > 0 }?.let { "+${it}m body" }).joinToString(" "))
                        Kv("In bed", hmin(tn.inBedMin + Analysis.FALL_ASLEEP_MIN))
                        if (tn.shortMin > 0 && tn.usualBed != null) {
                            Kv("Won't fit", "${tn.shortMin}m", "your usual is ${tn.usualBed.format(hhmm)}, earlier than ${Analysis.MAX_EARLIER_MIN}m before rarely works")
                        }
                        Kv("Wake-up", wake.format(hhmm), "your usual, ${tn.wakeFrom}")
                    }
                }
            }
        }
    }
}

@Composable
private fun NeedBar(asleep: Int, need: Int) {
    Canvas(Modifier.fillMaxWidth().height(14.dp)) {
        val max = maxOf(asleep, need) * 1.08f
        drawRoundRect(C.Raised, cornerRadius = CornerRadius(7.dp.toPx()))
        drawRoundRect(SleepPurple, size = Size(size.width * asleep / max, size.height), cornerRadius = CornerRadius(7.dp.toPx()))
        val nx = size.width * need / max
        drawLine(Plate.Yellow, Offset(nx, -4f), Offset(nx, size.height + 4f), 3.dp.toPx())
    }
}

@Composable
private fun StageRow(name: String, min: Int, total: Int, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(10.dp))
        Text(name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.width(56.dp))
        Box(Modifier.weight(1f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(C.Raised)) {
            Box(Modifier.fillMaxWidth(min / total.toFloat()).height(10.dp).clip(RoundedCornerShape(5.dp)).background(color))
        }
        Text(hmin(min), style = MaterialTheme.typography.labelLarge.merge(Tnum), modifier = Modifier.width(64.dp).padding(start = 10.dp))
        Text("${min * 100 / total}%", style = MaterialTheme.typography.labelLarge.merge(Tnum), color = C.Muted, modifier = Modifier.width(38.dp))
    }
}

/** Stage graph: awake at the top, deep at the bottom, like a sleep lab chart. */
@Composable
private fun Hypnogram(stages: List<SleepStage>) {
    val rows = mapOf(0 to 0, 3 to 1, 1 to 2, 2 to 3)       // awake, REM, light, deep
    val labels = listOf("Awake", "REM", "Light", "Deep")
    val t0 = stages.first().start.toEpochMilli()
    val t1 = stages.last().end.toEpochMilli()
    Row {
        Column(Modifier.height(140.dp).width(48.dp), verticalArrangement = Arrangement.SpaceAround) {
            labels.forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = C.Muted) }
        }
        Canvas(Modifier.weight(1f).height(140.dp)) {
            val rh = size.height / 4
            for (i in 0..3) drawLine(C.Line, Offset(0f, rh * i + rh / 2), Offset(size.width, rh * i + rh / 2), 1f)
            fun x(ms: Long) = ((ms - t0).toFloat() / (t1 - t0).coerceAtLeast(1)) * size.width
            var prev: Pair<Float, Float>? = null
            stages.forEach { st ->
                val r = rows[st.type] ?: return@forEach
                val x0 = x(st.start.toEpochMilli()); val x1 = x(st.end.toEpochMilli())
                val y = rh * r + rh * 0.15f
                drawRoundRect(stageColor(st.type), Offset(x0, y), Size((x1 - x0).coerceAtLeast(2f), rh * 0.7f), CornerRadius(3.dp.toPx()))
                prev?.let { (px, py) -> drawLine(C.Muted.copy(alpha = 0.5f), Offset(x0, py), Offset(x0, y + rh * 0.35f), 1.dp.toPx()) }
                prev = x1 to (y + rh * 0.35f)
            }
        }
    }
}

/** Each night as a bar from falling asleep to waking, on a 9 PM to noon axis. */
@Composable
private fun Schedule(nights: List<Analysis.Day>, zone: ZoneId) {
    // minutes since 9 PM of the evening before
    fun pos(i: java.time.Instant, d: LocalDate): Float =
        java.time.Duration.between(d.minusDays(1).atTime(21, 0).atZone(zone).toInstant(), i).toMinutes().toFloat()
    val span = 15 * 60f
    Row {
        Column(Modifier.height(150.dp).width(40.dp), verticalArrangement = Arrangement.SpaceBetween) {
            listOf("9 PM", "12 AM", "3 AM", "6 AM", "9 AM", "12 PM").forEach { Text(it, style = MaterialTheme.typography.labelSmall, color = C.Muted) }
        }
        Canvas(Modifier.weight(1f).height(150.dp)) {
            val n = nights.size.coerceAtLeast(1)
            val gap = 5.dp.toPx()
            val w = (size.width - gap * (n - 1)) / n
            for (k in 0..5) { val y = size.height * k / 5f; drawLine(C.Line, Offset(0f, y), Offset(size.width, y), 1f) }
            nights.forEachIndexed { i, d ->
                val s = d.sleep ?: return@forEachIndexed
                val a = (pos(s.bed, d.date) / span).coerceIn(0f, 1f) * size.height
                val b = (pos(s.wake, d.date) / span).coerceIn(0f, 1f) * size.height
                drawRoundRect(SleepPurple.copy(alpha = 0.85f), Offset(i * (w + gap), a), Size(w, (b - a).coerceAtLeast(4f)), CornerRadius(4.dp.toPx()))
            }
        }
    }
}

@Suppress("unused") private fun keep() = abs(1) + ActivityLog.pace(300).length

// ================================================================================================
// Body: what last night's signals say together

fun bodyColor(st: com.silverajat.lifttracker.health.BodyCheck.State) = when (st) {
    com.silverajat.lifttracker.health.BodyCheck.State.SICK -> RedZ
    com.silverajat.lifttracker.health.BodyCheck.State.WATCH, com.silverajat.lifttracker.health.BodyCheck.State.STRAINED,
    com.silverajat.lifttracker.health.BodyCheck.State.SETTLING -> Yellow
    else -> Recover
}

/** Off-normal colour; HRV above normal is the good direction, so it's blue, not a warning. */
private fun signalColor(r: com.silverajat.lifttracker.health.BodyCheck.Reading) =
    if (r.signal == com.silverajat.lifttracker.health.BodyCheck.Signal.HRV && r.change > 0) StrainBlue else levelColor(r.level)

private fun levelColor(l: com.silverajat.lifttracker.health.BodyCheck.Level) = when (l) {
    com.silverajat.lifttracker.health.BodyCheck.Level.STRONG -> RedZ
    com.silverajat.lifttracker.health.BodyCheck.Level.MILD -> Yellow
    com.silverajat.lifttracker.health.BodyCheck.Level.NORMAL -> Recover
}

@Composable
fun BodyDetail(a: Analysis.Result?, onBack: () -> Unit) {
    val b = a?.body
    DetailPage("Body", b?.night?.date?.let { "last night, ${it.minusDays(1).format(dShort)}" }, onBack) {
        if (b == null) { item { Text("Needs about 10 nights from the Fitbit to know your normal.", color = C.Muted) }; return@DetailPage }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(b.state.label, style = MaterialTheme.typography.displaySmall, color = bodyColor(b.state))
                Text(b.headline, style = MaterialTheme.typography.bodyLarge)
                b.since?.let { Text("Since ${it.format(dDay)}", style = MaterialTheme.typography.titleSmall, color = C.Muted) }
            }
        }
        if (b.reasons.isNotEmpty()) block("What it could be") {
            Column {
                b.reasons.forEachIndexed { i, r ->
                    if (i > 0) HorizontalDivider(color = C.Line, modifier = Modifier.padding(vertical = 12.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(r.title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                            Text(if (r.likely) "likely" else "possible", style = MaterialTheme.typography.labelLarge,
                                color = if (r.likely) C.Text else C.Muted,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(if (r.likely) C.Raised else Color.Transparent).padding(horizontal = 8.dp, vertical = 2.dp))
                        }
                        r.evidence.forEach { Text("· $it", style = MaterialTheme.typography.bodyMedium, color = C.Muted) }
                        Text(r.advice, style = MaterialTheme.typography.bodyMedium, color = C.Accent, modifier = Modifier.padding(top = 2.dp))
                    }
                }
            }
        }
        b.night?.let { n ->
            block("Last night vs your normal") {
                Column {
                    n.readings.forEachIndexed { i, r ->
                        if (i > 0) HorizontalDivider(color = C.Line, modifier = Modifier.padding(vertical = 10.dp))
                        Kv(r.signal.label, r.valueText(), "normal ${r.normalText()} · ${r.changeText()}", if (r.off) signalColor(r) else C.Text)
                    }
                }
            }
        }
        if (b.nights.size >= 2) block("Last 14 nights") { SignalGrid(b.nights) }
    }
}

/** One row per signal, one square per night: green normal, yellow a bit off, red well off. */
@Composable
private fun SignalGrid(nights: List<com.silverajat.lifttracker.health.BodyCheck.Night>) {
    val last = nights.maxOf { it.date }
    val dates = (13 downTo 0).map { last.minusDays(it.toLong()) }
    val byDate = nights.associateBy { it.date }
    val signals = com.silverajat.lifttracker.health.BodyCheck.Signal.entries.filter { s -> nights.any { it[s] != null } }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        signals.forEach { s ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(s.label, style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.width(96.dp), maxLines = 1)
                Canvas(Modifier.weight(1f).height(16.dp)) {
                    val gap = 3.dp.toPx()
                    val w = (size.width - gap * (dates.size - 1)) / dates.size
                    dates.forEachIndexed { i, d ->
                        val r = byDate[d]?.get(s)
                        val col = if (r == null) C.Raised.copy(alpha = 0.4f) else if (r.off) signalColor(r) else Recover.copy(alpha = 0.35f)
                        drawRoundRect(col, Offset(i * (w + gap), 0f), Size(w, size.height), CornerRadius(3.dp.toPx()))
                    }
                }
            }
        }
        Row(Modifier.padding(start = 96.dp)) {
            Text(dates.first().format(dShort), style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.weight(1f))
            Text("last night", style = MaterialTheme.typography.bodySmall, color = C.Muted)
        }
    }
}

// ================================================================================================
// Your week: Monday to Sunday next to the week before, and what to change

private val WeekUp = Color(0xFF4CC38A)
private val WeekDown = Color(0xFFE5645A)

@Composable
fun WeekDetail(load: (LocalDate) -> com.silverajat.lifttracker.insights.Weekly.Report?, onBack: () -> Unit) {
    val thisMonday = com.silverajat.lifttracker.insights.Weekly.monday(LocalDate.now())
    val backState = androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableIntStateOf(0) }
    val back = backState.intValue
    val monday = thisMonday.minusWeeks(back.toLong())
    val r = androidx.compose.runtime.produceState<com.silverajat.lifttracker.insights.Weekly.Report?>(null, monday) {
        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { load(monday) }
    }.value
    val fmt = java.time.format.DateTimeFormatter.ofPattern("d MMM")
    DetailPage("Your week", "${monday.format(fmt)} – ${monday.plusDays(6).format(fmt)}", onBack) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("This week" to 0, "Last week" to 1, "2 weeks ago" to 2).forEach { (label, n) ->
                    val on = back == n
                    Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) C.Bg else C.Text,
                        modifier = Modifier.clip(RoundedCornerShape(50)).background(if (on) C.Text else C.Raised)
                            .clickable { backState.intValue = n }.padding(horizontal = 14.dp, vertical = 8.dp))
                }
            }
        }
        val rep = r
        if (rep == null) { item { Text("Working it out…", color = C.Muted) }; return@DetailPage }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(rep.headline, style = MaterialTheme.typography.headlineSmall)
                if (!rep.complete) Text("So far, to ${rep.end.format(fmt)}", style = MaterialTheme.typography.bodyMedium, color = C.Muted)
            }
        }
        item { Card(Modifier.fillMaxWidth()) { WeekStrip(rep.days) } }
        block(if (rep.complete) "Next week" else "For the rest of the week") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                rep.next.forEach { n ->
                    Row { Text("›  ", style = MaterialTheme.typography.bodyLarge, color = C.Accent); Text(n, style = MaterialTheme.typography.bodyLarge) }
                }
            }
        }
        weekLines("Training", rep.training)
        if (rep.lifts.isNotEmpty()) block("Lifts vs last time") {
            Column {
                rep.lifts.forEachIndexed { i, l ->
                    if (i > 0) HorizontalDivider(color = C.Line, modifier = Modifier.padding(vertical = 10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(l.name + if (l.best) "  · new best" else "", style = MaterialTheme.typography.titleSmall, color = if (l.best) WeekUp else C.Text)
                            Text((l.was?.let { "$it → " } ?: "") + l.now, style = MaterialTheme.typography.bodySmall, color = C.Muted)
                        }
                        l.pct?.let { p ->
                            Text(if (p == 0) "same" else "%+d%%".format(p), style = MaterialTheme.typography.titleMedium.merge(Tnum),
                                color = when { p > 1 -> WeekUp; p < -2 -> WeekDown; else -> C.Muted })
                        }
                    }
                }
            }
        }
        weekLines("Recovery", rep.recovery)
        weekLines("Sleep", rep.sleep)
        weekLines("Food", rep.food)
        weekLines("Weight", rep.weight)
        weekLines("Body", rep.body)
        weekLines("Focus and reading", rep.mind)
    }
}

private fun LazyListScope.weekLines(title: String, lines: List<com.silverajat.lifttracker.insights.Weekly.Line>) {
    if (lines.isEmpty()) return
    block(title) {
        Column {
            lines.forEachIndexed { i, l ->
                if (i > 0) HorizontalDivider(color = C.Line, modifier = Modifier.padding(vertical = 10.dp))
                Kv(l.label, l.value, l.change, when (l.good) { true -> WeekUp; false -> WeekDown; null -> C.Text })
            }
        }
    }
}

/** Mon to Sun: recovery colour, hours asleep, strain, and a mark on gym days. */
@Composable
private fun WeekStrip(days: List<com.silverajat.lifttracker.insights.Weekly.DayMark>) {
    val today = LocalDate.now()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        @Composable fun row(label: String, cell: @Composable (com.silverajat.lifttracker.insights.Weekly.DayMark) -> Unit) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.width(64.dp))
                days.forEach { d -> Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { if (d.date <= today) cell(d) } }
            }
        }
        Row {
            Spacer(Modifier.width(64.dp))
            days.forEach { d ->
                Text(d.date.dayOfWeek.name.take(1), style = MaterialTheme.typography.labelLarge,
                    color = if (d.date == today) C.Accent else C.Muted, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
            }
        }
        row("Recovery") { d -> Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(d.recovery?.let { zoneColor(it) } ?: C.Raised)) }
        row("Sleep") { d -> Text(d.sleepH?.let { "%.1f".format(it) } ?: "–", style = MaterialTheme.typography.bodySmall.merge(Tnum)) }
        row("Strain") { d -> Text(d.strain?.let { "%.0f".format(it) } ?: "–", style = MaterialTheme.typography.bodySmall.merge(Tnum), color = StrainBlue) }
        row("Gym") { d -> if (d.gym) PixelGlyph(Glyphs.dumbbell, C.Text, px = 2.dp) }
    }
}

/** Shares the last nights' HRV readings as text (HrvReport). */
@Composable
private fun ShareReadings(report: suspend () -> String) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val busy = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.material3.TextButton(enabled = !busy.value, onClick = {
        busy.value = true
        scope.launch {
            try {
                val text = report()
                val send = android.content.Intent(android.content.Intent.ACTION_SEND).apply { type = "text/plain"; putExtra(android.content.Intent.EXTRA_TEXT, text) }
                ctx.startActivity(android.content.Intent.createChooser(send, "Share HRV readings"))
            } catch (e: kotlinx.coroutines.CancellationException) { throw e }
            catch (e: Exception) { com.silverajat.lifttracker.CrashLog.save(e, "HRV readings failed") }
            finally { busy.value = false }
        }
    }) { Text(if (busy.value) "Reading…" else "Share readings", color = C.Accent) }
}
