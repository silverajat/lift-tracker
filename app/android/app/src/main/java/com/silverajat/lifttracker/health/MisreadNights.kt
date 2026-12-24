package com.silverajat.lifttracker.health

import android.content.SharedPreferences
import java.time.LocalDate

/**
 * Nights the watch misread (24 Dec: 4 hours "awake" with not one restless mark, the heart rate lost, not him lying
 * awake): marked by hand, they're left out as if the watch wasn't worn that night, so they don't drag the recovery
 * score and the sleep averages. Only the overnight readings go; the day's steps and calories stay.
 */
object MisreadNights {
    private const val KEY = "misread_nights"

    fun load(prefs: SharedPreferences): Set<LocalDate> =
        prefs.getStringSet(KEY, emptySet()).orEmpty().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet()

    fun set(prefs: SharedPreferences, date: LocalDate, misread: Boolean) {
        val now = load(prefs)
        val next = if (misread) now + date else now - date
        prefs.edit().putStringSet(KEY, next.map { it.toString() }.toSet()).apply()
    }

    /** [days] with the marked nights' overnight readings taken out (a night belongs to the day it ended on). */
    fun apply(days: List<HealthDay>, marked: Set<LocalDate>): List<HealthDay> =
        if (marked.isEmpty()) days else days.map { d ->
            if (d.date !in marked) d
            else d.copy(sleep = null, hrvMs = null, nightHr = null, respRate = null, spo2 = null, skinTempC = null)
        }
}
