package com.silverajat.lifttracker.garden

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PrepBenchImportTest {
    private val t0 = 1_798_000_000_000L
    private fun ev(title: String, min: Long, desc: String?) = PrepBenchImport.Event(title, t0, t0 + min * 60_000L, desc)
    // what Prep Bench writes (Google Calendar may turn the line breaks into <br>)
    private val desc = "Focused: 24 min\nEE2027: 20 min\nCS2040DE: 4 min\n\nLogged by Prep Bench for the Life app.\npb-id: pb-mxzt49v2bhgv"

    @Test fun readsABlock() {
        val s = PrepBenchImport.toSession(ev("Prep Bench · EE2027", 30, desc))!!
        assertEquals("pb-mxzt49v2bhgv", s.id)
        assertEquals(Area.STUDY, s.area)
        assertEquals("EE2027", s.label)
        assertEquals(24, s.minutes)          // 30 min on the clock, 24 focused
        assertEquals(6 * 60L, s.awayS)
    }

    @Test fun htmlDescriptionStillWorks() {
        val s = PrepBenchImport.toSession(ev("Prep Bench · CS2040DE", 10, desc.replace("\n", "<br>")))!!
        assertEquals("CS2040DE", s.label); assertEquals(10, s.minutes)
    }

    @Test fun ignoresOtherEvents() {
        assertNull(PrepBenchImport.toSession(ev("EE2027 lecture", 60, desc)))
        assertNull(PrepBenchImport.toSession(ev("Prep Bench · EE2027", 30, "no id here")))
        assertNull(PrepBenchImport.toSession(PrepBenchImport.Event("Prep Bench · EE2027", t0, t0, desc)))
    }

    @Test fun focusedNeverMoreThanTheBlock() {
        val s = PrepBenchImport.toSession(ev("Prep Bench · EE2026", 20, desc))!!   // says 24 focused, block is 20
        assertEquals(20, s.minutes); assertEquals(0L, s.awayS)
    }

    @Test fun addsOnlyNewOnes() {
        val a = ev("Prep Bench · EE2027", 30, desc)
        val b = ev("Prep Bench · EE2026", 30, desc.replace("pb-mxzt49v2bhgv", "pb-other1"))
        // the same block twice in the calendar (sent twice) counts once
        assertEquals(listOf("pb-mxzt49v2bhgv", "pb-other1"), PrepBenchImport.newOnes(listOf(a, a, b), emptySet(), emptySet()).map { it.id })
        // added before (even if since deleted in Life) or already in the list: skipped
        assertEquals(listOf("pb-other1"), PrepBenchImport.newOnes(listOf(a, b), setOf("pb-mxzt49v2bhgv"), emptySet()).map { it.id })
        assertEquals(emptyList<String>(), PrepBenchImport.newOnes(listOf(a, b), emptySet(), setOf("pb-mxzt49v2bhgv", "pb-other1")).map { it.id })
    }

    @Test fun seenIdsAreKept() {
        val dir = java.nio.file.Files.createTempDirectory("focus").toFile()
        val st = FocusStore(dir)
        st.saveSessions(listOf(FocusSession(id = "abc", area = Area.STUDY, label = "x", startMs = t0, endMs = t0 + 600_000)))
        st.addPbSeen(listOf("pb-1", "pb-2"))
        assertEquals(setOf("pb-1", "pb-2"), st.pbSeen())
        assertEquals(1, st.sessions().size)          // adding ids leaves the saved blocks alone
        st.saveSessions(st.sessions())
        assertEquals(setOf("pb-1", "pb-2"), st.pbSeen()) // and saving blocks leaves the ids alone
    }
}
