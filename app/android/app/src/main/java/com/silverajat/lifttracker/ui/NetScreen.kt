package com.silverajat.lifttracker.ui

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.silverajat.lifttracker.health.Analysis
import com.silverajat.lifttracker.health.Energy
import com.silverajat.lifttracker.meals.MealEntry
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.roundToInt

private val shortDate = DateTimeFormatter.ofPattern("d MMM")

fun signedKcal(n: Int) = (if (n > 0) "+" else if (n < 0) "−" else "") + "%,d".format(abs(n))

fun todayNet(e: Energy.Result, entries: List<MealEntry>, today: LocalDate, now: LocalTime) = Energy.today(e, entries, today, now)

/** Colour for a net number against the goal (±150 kcal counts as on target). */
fun netColor(net: Int, goal: Int): Color = when {
    abs(net - goal) <= 150 -> Recover
    abs(net - goal) <= 400 -> Yellow
    else -> RedZ
}

/** The Net view (top of the Food tab). */
fun LazyListScope.netItems(a: Analysis.Result?, todayEntries: List<MealEntry>, goalKg: Double,
                           weights: List<com.silverajat.lifttracker.meals.WeightEntry> = emptyList(),
                           fullDays: Set<LocalDate> = emptySet(), onFullDay: (LocalDate, Boolean) -> Unit = { _, _ -> }, onWeight: () -> Unit = {}) {
    val e = a?.energy
    if (e == null) {
        item { Text("Working it out…", color = C.Muted) }
        return
    }
    val today = LocalDate.now()
    val goal = e.netFor(goalKg)
    val t = todayNet(e, todayEntries, today, LocalTime.now())

    item {
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                SectionLabel("Net calories today")
                // food is judged against the plan (eat exactly the plan: on plan), and how today's burn differs from the
                // burn the plan was built on is said separately: that part is what the next days pay back or give back
                val nowMin = LocalTime.now().let { it.hour * 60 + it.minute }
                val aim = com.silverajat.lifttracker.meals.ActivityFuel.aim(today)
                val target = Energy.todayTarget(e, today, nowMin) ?: goal
                val off = t.endOfDay - target            // = what you'll have eaten - the plan's aim
                val burnDiff = if (aim != null) Energy.burnVsPlan(e, today, nowMin) else 0
                // "by design" only when the plan itself asks for it (payback or the weight range), not on a quiet day
                val byDesign = if (aim != null) Energy.aimNet(e, today, nowMin) else 0
                val late = LocalTime.now().hour >= 21 && t.mainsToCome.isNotEmpty()
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(signedKcal(t.endOfDay), style = MaterialTheme.typography.displayMedium.merge(Tnum),
                        color = if (todayEntries.isEmpty()) C.Muted else netColor(off, 0))
                    Text("  kcal", color = C.Muted, modifier = Modifier.padding(bottom = 10.dp))
                }
                Text(if (todayEntries.isEmpty()) "projected burn so far, nothing logged yet"
                    else if (t.restOfPlan) "by tonight if you eat the rest of the plan (${signedKcal(t.soFar)} so far)"
                    else "by the end of the day (${signedKcal(t.soFar)} so far)",
                    style = MaterialTheme.typography.bodyMedium, color = C.Muted)
                Text(when {
                    todayEntries.isEmpty() -> aim?.let { "Today's plan: ${"%,d".format(it)} kcal." } ?: ""
                    late -> "${t.mainsToCome.joinToString(" and ") { it.title }} isn't logged yet."
                    abs(off) <= 150 && byDesign < -150 -> "On plan ✓ a lighter day by design"
                    abs(off) <= 150 && byDesign > 150 -> "On plan ✓ a bigger day by design"
                    abs(off) <= 150 -> "On plan ✓"
                    off < 0 -> "Eat about ${"%,d".format(-off)} more than the plan today."
                    else -> "${"%,d".format(off)} over today's plan: the next few days' plans take it off."
                }, style = MaterialTheme.typography.bodyLarge, color = if (todayEntries.isEmpty()) C.Text else if (abs(off) <= 150) C.Done else netColor(off, 0))
                if (todayEntries.isNotEmpty() && burnDiff < -150)
                    Text("A quieter day than usual so far: about ${"%,d".format(-burnDiff)} comes off the next few days.",
                        style = MaterialTheme.typography.bodyMedium, color = C.Muted)
            }
        }
    }

    item {
        val days = e.days.takeLast(14)
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Last two weeks")
                if (days.none { it.net != null }) {
                    Text("No food logged in the last two weeks.", style = MaterialTheme.typography.bodyMedium, color = C.Muted)
                } else {
                    // each day coloured against what its plan aimed for (a payback day is meant to be under)
                    NetBars(days.map { it.net }, days.map { Energy.aimNet(e, it.date) })
                    Row {
                        Text(days.firstOrNull()?.date?.format(shortDate) ?: "", style = MaterialTheme.typography.labelMedium, color = C.Muted, modifier = Modifier.weight(1f))
                        Text("Yesterday", style = MaterialTheme.typography.labelMedium, color = C.Muted)
                    }
                }
                // a grey day with food in it: a meal's missing from its slot, or it really was all you ate
                e.days.takeLast(7).filter { (it.eaten ?: 0) >= Energy.MIN_LOGGED && (!it.logged || it.date in fullDays) }.forEach { d ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("${d.date.format(shortDate)}: ${"%,d".format(d.eaten)} kcal" + if (d.logged) "" else ", not counted",
                            style = MaterialTheme.typography.bodyMedium, color = C.Muted, modifier = Modifier.weight(1f))
                        Text(if (d.logged) "Undo" else "That's all I ate", style = MaterialTheme.typography.titleSmall, color = C.Accent,
                            modifier = Modifier.clickable { onFullDay(d.date, !d.logged) }.padding(8.dp))
                    }
                }
                e.avgNet?.let { n ->
                    Text("Average ${signedKcal(n)} a day", style = MaterialTheme.typography.titleMedium, color = netColor(n, goal))
                }
            }
        }
    }

    item {
        Card(Modifier.fillMaxWidth()) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SectionLabel("Checked against the scale")
                // the same weight trend as the weight cards (and the one the plan's range steers)
                val shown = com.silverajat.lifttracker.health.WeightTrend.points(weights.sortedBy { it.date }).associate { it.date to it.trend }
                val trendNow = a.weight.trendKg ?: e.trendKg
                if (trendNow != null && e.days.any { it.scaleKg != null })
                    WeightChart(e.days.takeLast(42).map { d -> d.copy(trendKg = shown[d.date] ?: d.trendKg) })
                e.trendKgPerWeek?.let { k ->
                    Text("Trend ${"%.1f".format(trendNow)} kg, ${"%+.2f".format(k)} kg/week over 2 weeks", style = MaterialTheme.typography.titleMedium)
                }
                if (e.scaleSet && e.avgNet != null && e.scaleNet != null) {
                    // kcal a day: burn is set from the last 4 weeks, so those two agree; the last 2 can differ
                    val logs4w = e.days.takeLast(28).filter { it.logged }.mapNotNull { it.net }.takeIf { it.isNotEmpty() }?.average()?.roundToInt()
                    val num = MaterialTheme.typography.bodyLarge.merge(Tnum)
                    NetRow("kcal a day", "Scale", "Logs", MaterialTheme.typography.labelMedium, C.Muted)
                    NetRow("2 weeks", signedKcal(e.scaleNet), signedKcal(e.avgNet), num, C.Text)
                    if (e.scaleNet4w != null && logs4w != null) NetRow("4 weeks", signedKcal(e.scaleNet4w), signedKcal(logs4w), num, C.Text)
                } else if (e.avgNet != null && e.scaleNet != null) {
                    val diff = e.avgNet - e.scaleNet
                    Text("Your logs say ${signedKcal(e.avgNet)} a day; the scale says ${signedKcal(e.scaleNet)}.", style = MaterialTheme.typography.bodyLarge)
                    Text(when {
                        abs(diff) <= 200 -> "They agree ✓"
                        diff < 0 -> "The scale shows more surplus than the logs: some meals may be missing, or portions are bigger than estimated."
                        else -> "The scale shows less surplus than the logs: portions may be smaller than estimated, or it's still settling."
                    }, color = if (abs(diff) <= 200) Recover else Yellow, style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    if (e.scaleSet) "Burn matched to your scale: about ${"%,d".format(e.maintenance)} kcal a day on average."
                    else if (e.confidence >= 30) "Your Fitbit's burn runs ~${abs(e.fitbitOffPct)}% ${if (e.fitbitOffPct >= 0) "high" else "low"}: corrected using your weight."
                    else "Fitbit correction still learning.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Confidence ", style = MaterialTheme.typography.labelMedium, color = C.Muted)
                    LinearProgressIndicator(
                        progress = { e.confidence / 100f },
                        modifier = Modifier.weight(1f).height(6.dp).clip(RoundedCornerShape(3.dp)),
                        color = C.Accent, trackColor = C.Raised, gapSize = 0.dp, drawStopIndicator = {},
                    )
                    Text("  ${e.confidence}%", style = MaterialTheme.typography.labelMedium.merge(Tnum), color = C.Muted)
                }
                Text(e.note, style = MaterialTheme.typography.labelMedium, color = C.Muted)
            }
        }
    }

    // body weight: completed-week averages and what they mean for the goal
    a?.let { an ->
        item {
            Card(Modifier.fillMaxWidth(), onClick = onWeight) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SectionLabel("Body weight")
                    an.weight.trendKg?.let { w ->
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("%.1f kg".format(w), style = MaterialTheme.typography.displaySmall.merge(Tnum))
                            an.weight.rateKgPerWeek?.let {
                                Text("  ${"%+.2f".format(it)} kg/week, 3 weeks", style = MaterialTheme.typography.bodyMedium, color = C.Muted, modifier = Modifier.padding(bottom = 6.dp))
                            }
                        }
                        an.weight.lastWeighIn?.let { l ->
                            Text("Trend · " + (if (l.date == java.time.LocalDate.now()) "today's weigh-in" else "last weigh-in (${l.date.format(java.time.format.DateTimeFormatter.ofPattern("d MMM"))})") +
                                " %.1f kg".format(l.kg), style = MaterialTheme.typography.bodyMedium, color = C.Muted)
                        }
                    }
                    Text(an.weight.verdict + ".", style = MaterialTheme.typography.bodyMedium, color = if (an.weight.trendKg == null) C.Muted else C.Text)
                    Text("Tap for the graph, your rate and patterns", style = MaterialTheme.typography.titleSmall, color = C.Accent)
                }
            }
        }
    }
}

@Composable
private fun NetBars(values: List<Int?>, goals: List<Int>) {
    val lim = 700f
    Canvas(Modifier.fillMaxWidth().height(130.dp)) {
        val n = values.size
        if (n == 0) return@Canvas
        val gap = 4.dp.toPx()
        val w = (size.width - gap * (n - 1)) / n
        val mid = size.height / 2
        fun y(v: Float) = mid - (v.coerceIn(-lim, lim) / lim) * mid
        drawLine(C.Line, Offset(0f, mid), Offset(size.width, mid), 1.dp.toPx())
        values.forEachIndexed { i, v ->
            val x = i * (w + gap)
            if (v == null) {
                drawRoundRect(C.Line, Offset(x, mid - 3.dp.toPx()), Size(w, 6.dp.toPx()), CornerRadius(2.dp.toPx()))
            } else {
                val top = minOf(y(v.toFloat()), mid)
                val h = abs(y(v.toFloat()) - mid).coerceAtLeast(2.dp.toPx())
                drawRoundRect(netColor(v, goals.getOrElse(i) { 0 }), Offset(x, top), Size(w, h), CornerRadius(3.dp.toPx()))
            }
        }
        val gy = y(0f)
        drawLine(C.Text.copy(alpha = 0.7f), Offset(0f, gy), Offset(size.width, gy), 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 6f)))
    }
}

@Composable
private fun WeightChart(days: List<Energy.DayNet>) {
    val pts = days.filter { it.scaleKg != null || it.trendKg != null }
    if (pts.size < 2) return
    val all = pts.mapNotNull { it.scaleKg } + pts.mapNotNull { it.trendKg }
    val lo = all.min() - 0.3
    val hi = all.max() + 0.3
    Canvas(Modifier.fillMaxWidth().height(120.dp)) {
        val n = days.size
        fun x(i: Int) = if (n <= 1) 0f else i * size.width / (n - 1)
        fun y(v: Double) = (size.height * (1 - (v - lo) / (hi - lo))).toFloat()
        days.forEachIndexed { i, d -> d.scaleKg?.let { drawCircle(C.Muted, 3.dp.toPx(), Offset(x(i), y(it))) } }
        var prev: Offset? = null
        days.forEachIndexed { i, d ->
            d.trendKg?.let {
                val p = Offset(x(i), y(it))
                prev?.let { q -> drawLine(C.Accent, q, p, 2.5.dp.toPx(), cap = StrokeCap.Round) }
                prev = p
            }
        }
    }
}

/** One row of the scale card's small table: a label and two right-aligned numbers. */
@Composable
private fun NetRow(a: String, b: String, c: String, style: androidx.compose.ui.text.TextStyle, color: Color) = Row {
    Text(a, style = style, color = color, modifier = Modifier.weight(1f))
    Text(b, style = style, color = color, modifier = Modifier.width(80.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    Text(c, style = style, color = color, modifier = Modifier.width(80.dp), textAlign = androidx.compose.ui.text.style.TextAlign.End)
}
