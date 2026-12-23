package com.silverajat.lifttracker.garden

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract

/** Reads Prep Bench's events from the calendars synced to this phone (needs READ_CALENDAR). */
object PrepBenchCalendar {
    fun canRead(ctx: Context) =
        ctx.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    /** Events whose title starts with "Prep Bench" in the last [days] days. Empty when not allowed or on any error. */
    fun read(ctx: Context, now: Long, days: Int = 30): List<PrepBenchImport.Event> {
        if (!canRead(ctx)) return emptyList()
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also {
            ContentUris.appendId(it, now - days * 86_400_000L)
            ContentUris.appendId(it, now + 86_400_000L)
        }.build()
        val cols = arrayOf(
            CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END, CalendarContract.Instances.DESCRIPTION,
        )
        return runCatching {
            ctx.contentResolver.query(uri, cols, "${CalendarContract.Instances.TITLE} LIKE ?", arrayOf("Prep Bench%"), null)?.use { c ->
                buildList {
                    while (c.moveToNext()) add(PrepBenchImport.Event(c.getString(0) ?: "", c.getLong(1), c.getLong(2), c.getString(3)))
                }
            } ?: emptyList()
        }.getOrDefault(emptyList())
    }
}
