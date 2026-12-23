package com.silverajat.lifttracker.garden

/**
 * Study blocks from Prep Bench (my study app). Prep Bench writes each block to Google Calendar as
 * "Prep Bench · EE2027" with "Focused: 42 min" and "pb-id: pb-…" in the description; this reads them
 * from the phone's calendar and adds them to the Study plant as focus blocks.
 *
 * Opt-in (Settings → Focus timer). It only ever ADDS blocks: it never edits or removes one, and an id it
 * has added once is never added again, so deleting an imported block in Life sticks.
 */
object PrepBenchImport {
    const val PREF = "prep_bench_import"
    private const val PREFIX = "Prep Bench"
    private val ID = Regex("""pb-id:\s*(pb-[A-Za-z0-9]+)""")
    private val FOCUSED = Regex("""Focused:\s*(\d+)\s*min""")

    /** One calendar event, as read from the phone. */
    data class Event(val title: String, val startMs: Long, val endMs: Long, val description: String?)

    /** An event as a study block, or null when it isn't one of Prep Bench's. */
    fun toSession(e: Event): FocusSession? {
        if (!e.title.startsWith(PREFIX) || e.endMs <= e.startMs) return null
        val desc = e.description.orEmpty()
        val id = ID.find(desc)?.groupValues?.get(1) ?: return null
        val spanS = (e.endMs - e.startMs) / 1000
        val focusedS = FOCUSED.find(desc)?.groupValues?.get(1)?.toLongOrNull()?.times(60)?.coerceIn(0, spanS) ?: spanS
        val label = e.title.removePrefix(PREFIX).trimStart(' ', '·', '-', ':', '|').trim().ifBlank { PREFIX }
        return FocusSession(id = id, area = Area.STUDY, label = label, startMs = e.startMs, endMs = e.endMs, awayS = spanS - focusedS)
    }

    /** The blocks to add: Prep Bench's, not added before ([seen]) and not already in the list ([have]). */
    fun newOnes(events: List<Event>, seen: Set<String>, have: Set<String>): List<FocusSession> =
        events.mapNotNull(::toSession).distinctBy { it.id }.filter { it.id !in seen && it.id !in have && it.minutes >= 1 }
}
