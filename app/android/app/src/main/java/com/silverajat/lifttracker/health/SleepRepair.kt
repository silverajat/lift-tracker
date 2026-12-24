package com.silverajat.lifttracker.health

import java.time.Duration

/**
 * Obvious misreads in a night, put back to the most likely (24 Dec: the Fitbit called 4 h in the middle of the night
 * "awake" without one restless mark). A long "awake" stretch (45 min+) with sleep before and after it counts as light
 * sleep when the heart rate says so: none for most of it (the sensor lost him, so the watch had nothing to stage) or
 * no higher than while asleep the rest of the night (lying awake runs a few beats higher). Light, since it can't be
 * told which stage; most of a night is light. Waking at the start or the end of the night is never touched.
 */
object SleepRepair {
    const val MIN_BLOCK_MIN = 45L
    /** Up to this much above the night's asleep heart rate still reads as asleep. */
    const val ASLEEP_MARGIN = 5

    fun repair(s: SleepSummary, hr: List<HrSample>): SleepSummary {
        val st = s.stages.sortedBy { it.start }
        if (st.size < 3) return s
        val night = hr.filter { it.time >= s.start && it.time <= s.end }
        fun inside(a: SleepStage) = night.filter { it.time >= a.start && it.time < a.end }
        val asleep = st.filter { it.type >= 1 }.flatMap(::inside).map { it.bpm }.sorted()
        val ref = asleep.takeIf { it.size >= 20 }?.let { it[it.size / 2] }
        var moved = 0
        val out = st.mapIndexed { i, a ->
            val mins = Duration.between(a.start, a.end).toMinutes()
            if (a.type != 0 || mins < MIN_BLOCK_MIN) return@mapIndexed a
            if (st.subList(0, i).none { it.type >= 1 } || st.subList(i + 1, st.size).none { it.type >= 1 }) return@mapIndexed a
            val inBlock = inside(a)
            val bins = (mins / 5).coerceAtLeast(1)
            val covered = inBlock.map { Duration.between(a.start, it.time).toMinutes() / 5 }.toSet().size
            val lost = covered < bins / 2.0
            val sleepingRate = ref != null && inBlock.isNotEmpty() &&
                inBlock.map { it.bpm }.sorted().let { it[it.size / 2] } <= ref + ASLEEP_MARGIN
            if (lost || sleepingRate) { moved += mins.toInt(); a.copy(type = 1) } else a
        }
        if (moved == 0) return s
        return s.copy(totalMin = s.totalMin + moved, lightMin = s.lightMin + moved, awakeMin = (s.awakeMin - moved).coerceAtLeast(0),
            stages = out, repairedMin = s.repairedMin + moved)
    }
}
