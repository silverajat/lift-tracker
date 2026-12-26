package com.silverajat.lifttracker.health

import com.silverajat.lifttracker.activity.Activity
import java.time.Instant
import java.time.ZoneId

/**
 * Calories you enter for something you logged (surfing with the watch off, say) count as burn on top of the watch's.
 * Only the part above what the watch logged over the same time is added: with the watch off it logs your resting
 * burn, and with it on it has already counted the activity. That is never taken as less than resting burn, since a
 * watch that hasn't synced yet will.
 */
object ManualBurn {
    /** Resting calories a minute: the watch's 1-5 AM hours on recent days (asleep, about resting), else 1.05. */
    fun restPerMin(days: List<HealthDay>): Double {
        val night = days.takeLast(15).mapNotNull { d -> d.kcalHours?.takeIf { it.size == 24 && it.sum() > 1000 }?.subList(1, 5)?.average() }
        if (night.size < 3) return 1.05
        return (night.sorted()[night.size / 2] / 60).coerceIn(0.7, 1.6)
    }

    fun extra(a: Activity, restPerMin: Double): Double {
        val kcal = a.kcal ?: return 0.0
        val logged = maxOf(a.recordedKcal ?: 0.0, restPerMin * a.elapsedS / 60.0)
        return (kcal - logged).coerceAtLeast(0.0)
    }

    fun apply(days: List<HealthDay>, acts: List<Activity>, zone: ZoneId): List<HealthDay> {
        val withKcal = acts.filter { it.kcal != null }
        if (withKcal.isEmpty()) return days
        val rest = restPerMin(days)
        val byDay = withKcal.groupBy { Instant.ofEpochMilli(it.startMs).atZone(zone).toLocalDate() }
        return days.map { d ->
            val list = byDay[d.date] ?: return@map d
            val total = d.kcalTotal ?: return@map d
            val hours = d.kcalHours?.toMutableList()
            var add = 0.0
            for (a in list) {
                val x = extra(a, rest)
                if (x <= 0) continue
                add += x
                // spread over the hours it covered, so the usual-day profile sees it when it happened
                hours?.let { h ->
                    val s = Instant.ofEpochMilli(a.startMs).atZone(zone)
                    val startMin = s.hour * 60 + s.minute
                    val endMin = (startMin + a.elapsedS / 60).coerceIn(startMin + 1, 1440)
                    val span = (endMin - startMin).toDouble()
                    for (hr in 0 until 24) {
                        val ov = (minOf(endMin, (hr + 1) * 60) - maxOf(startMin, hr * 60)).coerceAtLeast(0)
                        if (ov > 0) h[hr] += x * ov / span
                    }
                }
            }
            if (add <= 0) d else d.copy(kcalTotal = total + add, kcalActive = (d.kcalActive ?: 0.0) + add,
                kcalHours = hours, kcalManual = d.kcalManual + add)
        }
    }
}
