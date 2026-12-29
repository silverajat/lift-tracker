package com.silverajat.lifttracker.health

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.Instant
import java.time.LocalDate

/**
 * The last Fitbit days read from Health Connect, saved on the phone so the
 * app opens with data straight away (reading 31 days of heart rate takes a
 * while). Refreshed in the background and on every open.
 */
class HealthCache(root: File) {
    private val f = File(root, "health_cache.json")

    data class Saved(val days: List<HealthDay>, val savedMs: Long, val fullMs: Long)

    fun load(): Saved? = runCatching {
        val o = JSONObject(f.readText())
        val a = o.getJSONArray("days")
        Saved((0 until a.length()).map { day(a.getJSONObject(it)) }, o.getLong("saved"), o.optLong("full", 0))
    }.getOrNull()

    fun save(days: List<HealthDay>, full: Boolean) {
        runCatching {
            val prevFull = load()?.fullMs ?: 0
            val o = JSONObject().put("saved", System.currentTimeMillis()).put("full", if (full) System.currentTimeMillis() else prevFull)
                .put("days", JSONArray(days.map { json(it) }))
            val tmp = File(f.parentFile, f.name + ".tmp")
            tmp.writeText(o.toString())
            tmp.renameTo(f)
        }
    }

    /** Older days from the cache, the most recent ones fresh. */
    fun merge(cached: List<HealthDay>, fresh: List<HealthDay>): List<HealthDay> {
        val byDate = cached.associateBy { it.date }.toMutableMap()
        // field by field: a read that failed for one kind of data (null) keeps the saved value (12 Dec review)
        fresh.forEach { f ->
            val c = byDate[f.date]
            byDate[f.date] = if (c == null) f else f.copy(
                steps = f.steps ?: c.steps, kcalTotal = f.kcalTotal ?: c.kcalTotal, kcalActive = f.kcalActive ?: c.kcalActive,
                restingHr = f.restingHr ?: c.restingHr, hrvMs = f.hrvMs ?: c.hrvMs, spo2 = f.spo2 ?: c.spo2,
                respRate = f.respRate ?: c.respRate, sleep = f.sleep ?: c.sleep, load = f.load ?: c.load,
                skinTempC = f.skinTempC ?: c.skinTempC, vo2max = f.vo2max ?: c.vo2max, nightHr = f.nightHr ?: c.nightHr,
                workouts = f.workouts.ifEmpty { c.workouts },
                readMin = if (f.kcalTotal != null) f.readMin else c.readMin,
                kcalHours = f.kcalHours ?: c.kcalHours,
            )
        }
        val today = LocalDate.now()
        return byDate.values.filter { !it.date.isBefore(today.minusDays(100)) }.sortedBy { it.date }
    }

    private fun Instant.ms() = toEpochMilli()
    private fun ins(ms: Long) = Instant.ofEpochMilli(ms)

    private fun json(d: HealthDay): JSONObject = JSONObject().apply {
        put("date", d.date.toString())
        d.steps?.let { put("steps", it) }
        d.kcalTotal?.let { put("kcal", it) }
        d.kcalActive?.let { put("kcalA", it) }
        d.restingHr?.let { put("rhr", it) }
        d.hrvMs?.let { put("hrv", it) }
        d.spo2?.let { put("spo2", it) }
        d.respRate?.let { put("resp", it) }
        d.skinTempC?.let { put("temp", it) }
        d.vo2max?.let { put("vo2", it) }
        d.sleep?.let { s ->
            put("sleep", JSONObject().put("s", s.start.ms()).put("e", s.end.ms()).put("tot", s.totalMin).put("deep", s.deepMin)
                .put("rem", s.remMin).put("light", s.lightMin).put("awake", s.awakeMin).put("rep", s.repairedMin)
                .put("st", JSONArray().apply { s.stages.forEach { put(it.start.ms()); put(it.end.ms()); put(it.type) } }))
        }
        put("w", JSONArray(d.workouts.map { w ->
            JSONObject().put("s", w.start.ms()).put("e", w.end.ms()).put("type", w.type).put("title", w.title ?: "")
                .apply { w.avgHr?.let { put("avg", it) }; w.maxHr?.let { put("max", it) }; w.trimp?.let { put("trimp", it) }; w.distanceKm?.let { put("km", it) } }
        }))
        d.nightHr?.let { put("nhr", it) }
        d.readMin?.let { put("rmin", it) }
        d.kcalHours?.let { put("kh", JSONArray(it)) }
        d.load?.let { l -> put("load", JSONObject().put("t", l.trimp).put("m", l.moderateMin).put("v", l.vigorousMin).put("n", l.samples).put("z", JSONArray(l.zones))) }
    }

    private fun day(o: JSONObject): HealthDay {
        fun dbl(k: String) = if (o.has(k)) o.getDouble(k) else null
        fun int(k: String) = if (o.has(k)) o.getInt(k) else null
        val sleep = o.optJSONObject("sleep")?.let { s ->
            val st = s.optJSONArray("st") ?: JSONArray()
            SleepSummary(ins(s.getLong("s")), ins(s.getLong("e")), s.getInt("tot"), s.getInt("deep"), s.getInt("rem"), s.getInt("light"), s.getInt("awake"),
                (0 until st.length() / 3).map { i -> SleepStage(ins(st.getLong(i * 3)), ins(st.getLong(i * 3 + 1)), st.getInt(i * 3 + 2)) },
                s.optInt("rep", 0))
        }
        val wa = o.optJSONArray("w") ?: JSONArray()
        val workouts = (0 until wa.length()).map { i ->
            val w = wa.getJSONObject(i)
            Workout(ins(w.getLong("s")), ins(w.getLong("e")), w.getString("type"), w.optString("title").ifEmpty { null },
                if (w.has("avg")) w.getInt("avg") else null, if (w.has("max")) w.getInt("max") else null,
                if (w.has("trimp")) w.getInt("trimp") else null, if (w.has("km")) w.getDouble("km") else null)
        }
        val load = o.optJSONObject("load")?.let { l ->
            val z = l.optJSONArray("z") ?: JSONArray()
            Load(l.getInt("t"), l.getInt("m"), l.getInt("v"), l.getInt("n"), (0 until z.length()).map { z.getInt(it) })
        }
        return HealthDay(
            date = LocalDate.parse(o.getString("date")), steps = if (o.has("steps")) o.getLong("steps") else null,
            kcalTotal = dbl("kcal"), kcalActive = dbl("kcalA"), restingHr = int("rhr"), hrvMs = dbl("hrv"), spo2 = dbl("spo2"),
            respRate = dbl("resp"), sleep = sleep, workouts = workouts, load = load,
            skinTempC = dbl("temp"), vo2max = dbl("vo2"), nightHr = int("nhr"), readMin = int("rmin"),
            kcalHours = o.optJSONArray("kh")?.let { a -> (0 until a.length()).map { a.getDouble(it) } }?.takeIf { it.size == 24 },
        )
    }

    companion object {
        /** The daily re-read: enough for late syncs and the 2 weeks of hourly burn; older days are final in the saved copy. */
        const val DAILY_DAYS = 16
        /** How many days a re-read of everything recent needs: all of them only the first time or when [everything]. */
        fun span(saved: Saved?, everything: Boolean) =
            if (everything || saved == null || saved.days.size < 20) com.silverajat.lifttracker.FIRST_DAYS else DAILY_DAYS

        /**
         * The saved copy has the burn hour by hour for fewer than 5 of the last 2 weeks (18 Dec: the quick 3-day re-read
         * only fetches 2 days of it, so until the next daily full read today's extra burn fell back to the old projection,
         * which took a usual morning gym session for +180): re-read everything now.
         */
        fun needsHours(days: List<HealthDay>, fullMs: Long, today: LocalDate = LocalDate.now()): Boolean =
                // at most every 6 hours, in case Health Connect can't give it at all (18 Dec review: hourly was ~24
                // full 90-day reads a day)
                System.currentTimeMillis() - fullMs > 6 * 3600_000L &&
                days.count { it.date < today && it.date >= today.minusDays(14) && it.kcalHours != null } < 5 &&
                days.count { it.date < today && it.date >= today.minusDays(14) && (it.kcalTotal ?: 0.0) > 1000 } >= 5
    }
}
