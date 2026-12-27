package com.silverajat.lifttracker.health

import android.content.SharedPreferences
import java.time.LocalDate

/**
 * Days you marked as fully logged by hand ("That's all I ate"), so a light day counts even when a meal's missing from
 * its slot (see [Energy.complete]). Held here for the calculations, saved in the prefs.
 */
object FullDays {
    private const val KEY = "full_days"

    @Volatile private var days: Set<LocalDate> = emptySet()
    fun has(date: LocalDate) = date in days
    fun use(d: Set<LocalDate>) { days = d }

    fun load(prefs: SharedPreferences): Set<LocalDate> =
        prefs.getStringSet(KEY, emptySet()).orEmpty().mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }.toSet().also { days = it }

    fun set(prefs: SharedPreferences, date: LocalDate, full: Boolean) {
        val next = load(prefs).let { if (full) it + date else it - date }
        prefs.edit().putStringSet(KEY, next.map { it.toString() }.toSet()).apply()
        days = next
    }
}
