package com.silverajat.lifttracker.garden

import android.app.Application
import android.content.Context
import android.content.SharedPreferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The focus timer and the saved study / work blocks. */
class GardenViewModel(app: Application) : AndroidViewModel(app) {
    private val store = FocusStore(app.filesDir)
    private val _sessions = MutableStateFlow(store.sessions())
    val sessions: StateFlow<List<FocusSession>> = _sessions
    private val _active = MutableStateFlow(store.active())
    val active: StateFlow<ActiveFocus?> = _active

    private fun setActive(a: ActiveFocus?) { store.setActive(a); _active.value = a }

    fun start(area: Area, label: String) {
        if (_active.value != null) return
        setActive(ActiveFocus(area, label.trim(), System.currentTimeMillis()))
    }

    /** Saves the block (if it ran at least a minute) and returns its minutes. */
    fun stop(): Int {
        val a = _active.value ?: return 0
        val now = System.currentTimeMillis()
        val awayS = a.awayS + (a.awaySince?.let { (now - it) / 1000 } ?: 0)
        val s = FocusSession(area = a.area, label = a.label, startMs = a.startMs, endMs = now, awayS = awayS)
        setActive(null)
        if (s.minutes >= 1) { _sessions.value = listOf(s) + _sessions.value; store.saveSessions(_sessions.value) }
        return s.minutes
    }

    fun discard() = setActive(null)

    /** Log a block after the fact, or fix one (same id replaces it). Newest first. */
    fun save(s: FocusSession) {
        _sessions.value = (_sessions.value.filter { it.id != s.id } + s).sortedByDescending { it.startMs }
        store.saveSessions(_sessions.value)
    }

    fun delete(id: String) { _sessions.value = _sessions.value.filter { it.id != id }; store.saveSessions(_sessions.value) }

    /** You switched to another app (not just locked the phone): growth pauses. */
    fun leftApp() {
        if (!getApplication<Application>().getSharedPreferences("hub", android.content.Context.MODE_PRIVATE).getBoolean(PAUSE_AWAY, true)) return
        _active.value?.takeIf { it.awaySince == null }?.let { setActive(it.copy(awaySince = System.currentTimeMillis())) }
    }

    companion object { const val PAUSE_AWAY = "focus_pause_away" }

    // ---- Prep Bench study blocks from the phone's calendar (Settings -> Focus timer; off by default) ----
    private val prefs: SharedPreferences = app.getSharedPreferences("hub", Context.MODE_PRIVATE)
    private val prefListener = SharedPreferences.OnSharedPreferenceChangeListener { _, k -> if (k == PrepBenchImport.PREF) importPrepBench() }
    init { prefs.registerOnSharedPreferenceChangeListener(prefListener) }
    override fun onCleared() { prefs.unregisterOnSharedPreferenceChangeListener(prefListener); super.onCleared() }

    /** Adds Prep Bench blocks from the last 30 days that aren't here yet. Never changes or removes existing blocks. */
    fun importPrepBench() {
        val app = getApplication<Application>()
        if (!prefs.getBoolean(PrepBenchImport.PREF, false) || !PrepBenchCalendar.canRead(app)) return
        viewModelScope.launch {
            val events = withContext(Dispatchers.IO) { PrepBenchCalendar.read(app, System.currentTimeMillis()) }
            val add = PrepBenchImport.newOnes(events, store.pbSeen(), _sessions.value.map { it.id }.toSet())
            if (add.isEmpty()) return@launch
            _sessions.value = (_sessions.value + add).sortedByDescending { it.startMs }
            store.saveSessions(_sessions.value)
            store.addPbSeen(add.map { it.id })
        }
    }

    /** Back in the app: the time away is set aside. */
    fun cameBack() {
        val a = _active.value ?: return
        val since = a.awaySince ?: return
        setActive(a.copy(awayS = a.awayS + (System.currentTimeMillis() - since) / 1000, awaySince = null))
    }
}
