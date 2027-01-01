package com.silverajat.lifttracker.health

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

/** Every HRV reading of the last nights, as text to share: is a low night low all through, or zeros and gaps in it? */
object HrvReport {
    private val hm = DateTimeFormatter.ofPattern("HH:mm")

    /**
     * [connect]: Health Connect's readings; [google]: Google Health's, null value = none given (kept, unlike in the
     * night's own HRV, which drops zeros); [nights]: Fitbit's own nightly numbers.
     */
    fun text(sleeps: Map<LocalDate, Pair<Instant, Instant>>, connect: List<Pair<Instant, Double>>, google: List<Pair<Instant, Double?>>,
             nights: Map<LocalDate, GoogleHealth.Night>, zone: ZoneId, note: String? = null): String = buildString {
        append("HRV readings (ms)\n")
        if (note != null) append(note).append('\n')
        for ((date, w) in sleeps.toSortedMap(reverseOrder())) {
            val (from, to) = w
            append("\n$date, asleep ${from.atZone(zone).format(hm)}-${to.atZone(zone).format(hm)}\n")
            val n = nights[date]
            append("Fitbit night ${n?.hrvFitbit?.roundToInt() ?: "-"}, deep ${n?.hrvDeep?.roundToInt() ?: "-"}, average ${n?.hrvAll?.roundToInt() ?: "-"}\n")
            append(line("Health Connect", connect.filter { it.first >= from && it.first <= to.plus(Duration.ofHours(1)) }, from, to))
            append(line("Google Health", google.filter { it.first >= from && it.first <= to }, from, to))
        }
    }

    private fun line(name: String, r: List<Pair<Instant, Double?>>, from: Instant, to: Instant): String {
        if (r.isEmpty()) return "$name: none\n"
        val s = r.sortedBy { it.first }
        val good = s.mapNotNull { it.second }.filter { it > 0 }
        val slots = (Duration.between(from, to).toMinutes() / 5).coerceAtLeast(1)
        val sum = if (good.isEmpty()) "no real values" else
            "median ${Analysis.median(good).roundToInt()}, ${good.min().roundToInt()}-${good.max().roundToInt()}, average ${good.average().roundToInt()}"
        return "$name: ${s.size} of ~$slots, zero/empty ${s.size - good.size}, $sum\n  " +
            s.joinToString(" ") { it.second?.roundToInt()?.toString() ?: "x" } + "\n"
    }
}
