package com.silverajat.lifttracker

import android.app.Application
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import com.silverajat.lifttracker.chat.ChatContext
import com.silverajat.lifttracker.chat.ChatMessage
import com.silverajat.lifttracker.chat.ChatStore
import com.silverajat.lifttracker.chat.Gpt
import com.silverajat.lifttracker.data.SessionStore
import com.silverajat.lifttracker.health.HealthDay
import com.silverajat.lifttracker.health.HealthRepo
import com.silverajat.lifttracker.health.Analysis
import com.silverajat.lifttracker.health.Scores
import com.silverajat.lifttracker.insights.Insight
import com.silverajat.lifttracker.insights.InsightEngine
import com.silverajat.lifttracker.insights.InsightStore
import com.silverajat.lifttracker.meals.Food
import com.silverajat.lifttracker.meals.Foods
import com.silverajat.lifttracker.meals.Macros
import com.silverajat.lifttracker.meals.MealEntry
import com.silverajat.lifttracker.meals.MealStore
import com.silverajat.lifttracker.meals.Slot
import com.silverajat.lifttracker.meals.WeightEntry
import com.silverajat.lifttracker.reps.RepModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

enum class HealthState { UNAVAILABLE, NEEDS_PERMISSION, LOADING, OK }

/** Fitbit sync: everything the first time, then the last few days every 30 minutes (background and on open). */
const val FIRST_DAYS = 90
const val SYNC_EVERY_MS = 30 * 60_000L

/** Today, Meals, Insights and the brainstorm chat: Fitbit data, the food log, weights and GPT. */
class HubViewModel(app: Application) : AndroidViewModel(app) {
    private val zone: ZoneId get() = ZoneId.systemDefault()
    val health = HealthRepo(app)
    private val meals = MealStore(app.filesDir)
    private val chatStore = ChatStore(app.filesDir)
    private val sessions = SessionStore(app)
    private val prefs = app.getSharedPreferences("hub", Context.MODE_PRIVATE)
    private val _planHome = MutableStateFlow(prefs.getBoolean("plan_home", false).also {
        com.silverajat.lifttracker.meals.MealPlan.home = it
        com.silverajat.lifttracker.meals.MealPlan.loadPlaces(prefs.getString("plan_places", null), it)
        com.silverajat.lifttracker.data.Place.gym = if (it) "home" else "sg"
    })
    /** Meal plan: at home in Indonesia (vegetarian) instead of Singapore. */
    val planHome: StateFlow<Boolean> = _planHome
    fun setPlanHome(on: Boolean) {
        val mp = com.silverajat.lifttracker.meals.MealPlan
        mp.switchTo(on, LocalDate.now(zone))
        com.silverajat.lifttracker.data.Place.gym = if (on) "home" else "sg"
        prefs.edit().putBoolean("plan_home", on).putString("plan_places", mp.savePlaces()).apply()
        _planHome.value = on
        refreshAnalysis()   // the logged-day threshold and today's numbers follow the plan
    }
    private val files = app.filesDir

    /** The week starting on [monday] (Monday to Sunday, or to today), next to the week before. */
    fun weekly(monday: LocalDate): com.silverajat.lifttracker.insights.Weekly.Report? {
        val a = _analysis.value ?: return null
        val today = LocalDate.now(zone)
        return runCatching {
            com.silverajat.lifttracker.insights.Weekly.build(a, _days.value, sessions.all(), meals.days(monday.minusDays(7), minOf(monday.plusDays(6), today)),
                com.silverajat.lifttracker.garden.FocusStore(files).sessions(), com.silverajat.lifttracker.journal.ReadingStore(files).sessions(),
                monday, today, zone)
        }.getOrNull()
    }

    // ---- settings ---------------------------------------------------------------
    private val _apiKey = MutableStateFlow(prefs.getString("openai_key", "") ?: "")
    val apiKey: StateFlow<String> = _apiKey
    private val _model = MutableStateFlow(prefs.getString("openai_model", Gpt.DEFAULT_MODEL) ?: Gpt.DEFAULT_MODEL)
    val model: StateFlow<String> = _model
    private val _hrMax = MutableStateFlow(prefs.getInt("hr_max", Scores.DEFAULT_HR_MAX))
    val hrMax: StateFlow<Int> = _hrMax

    fun setApiKey(k: String) { _apiKey.value = k.trim(); prefs.edit().putString("openai_key", k.trim()).apply() }
    fun setModel(m: String) { _model.value = m; prefs.edit().putString("openai_model", m).apply() }

    /** Models your key can use (filled when you open brainstorm settings). */
    private val _models = MutableStateFlow<List<String>>(emptyList())
    val models: StateFlow<List<String>> = _models
    private val _modelsError = MutableStateFlow<String?>(null)
    val modelsError: StateFlow<String?> = _modelsError

    fun loadModels(key: String = _apiKey.value) {
        if (key.isBlank()) return
        safeScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { Gpt.models(key) } }
            r.onSuccess { _models.value = it; _modelsError.value = null }.onFailure { _modelsError.value = it.message }
        }
    }
    /** Weekly weight goal (kg/week): sets the net-calorie goal. */
    // maintenance for a muscle recomp: net 0 is the target
    private val _goal = MutableStateFlow(0.0)
    val goal: StateFlow<Double> = _goal

    fun setHrMax(v: Int) { _hrMax.value = v.coerceIn(150, 230); prefs.edit().putInt("hr_max", _hrMax.value).putBoolean("hr_max_manual", true).apply(); refreshHealth(full = true) }

    /**
     * Max heart rate learns upwards (unless you set it yourself): once two different
     * activities in the last 4 months peak above it, the second-highest peak becomes
     * the new max. Two, so one bad optical reading can't do it.
     */
    private fun learnHrMax(items: List<com.silverajat.lifttracker.activity.ActivityItem>) {
        if (prefs.getBoolean("hr_max_manual", false)) return
        val since = Instant.now().minusSeconds(120L * 86_400)
        val second = items.filter { it.start > since }.mapNotNull { it.maxHr }.filter { it <= 225 }.sortedDescending().getOrNull(1) ?: return
        if (second > _hrMax.value) {
            _hrMax.value = second
            prefs.edit().putInt("hr_max", second).apply()
            refreshHealth(full = true)
        }
    }

    // ---- Health Connect -----------------------------------------------------------
    /** Last Fitbit days, saved on the phone so the app opens with data instead of an empty screen. */
    private val cache = com.silverajat.lifttracker.health.HealthCache(app.filesDir)
    private val cached = cache.load()
    private val _healthState = MutableStateFlow(
        if (!health.available()) HealthState.UNAVAILABLE else if (cached != null) HealthState.OK else HealthState.LOADING)
    val healthState: StateFlow<HealthState> = _healthState
    // ---- Google Health API: extra Fitbit data on top of Health Connect (see GoogleHealth) ----
    private val ghStore = com.silverajat.lifttracker.health.GoogleHealth.Store(app.filesDir)
    private var gh = ghStore.load()
    private var rawDays: List<HealthDay> = cached?.days.orEmpty()

    data class GhState(
        val connected: Boolean, val needsApproval: Boolean, val syncing: Boolean, val syncedMs: Long, val nights: Int,
        val spo2Nights: Int, val vo2: Double?, val hrvNights: Int, val errors: List<String>,
        val device: com.silverajat.lifttracker.health.GoogleHealth.Device? = null,
    )
    @Volatile private var ghDevice: com.silverajat.lifttracker.health.GoogleHealth.Device? = null
    private val _ghConsent = MutableStateFlow<android.app.PendingIntent?>(null)
    /** Google wants you to approve (first time, or again after a week in testing mode): the screen launches this. */
    val ghConsent: StateFlow<android.app.PendingIntent?> = _ghConsent
    private val _gh = MutableStateFlow(ghState())
    val googleHealth: StateFlow<GhState> = _gh

    private fun ghState(syncing: Boolean = false) = GhState(gh.connected, _ghConsent.value != null && gh.connected, syncing, gh.syncedMs,
        gh.nights.size, gh.nights.values.count { it.spo2 != null }, gh.nights.values.filter { it.vo2max != null }.maxByOrNull { it.date }?.vo2max,
        gh.nights.values.count { it.hrvAll != null }, gh.errors, ghDevice)

    /** Health Connect's days with the Google Health extras: blood oxygen, VO2 max, and the night's HRV from every reading (withHrv). */
    private fun ghOverlay(days: List<HealthDay>): List<HealthDay> {
        val marked = com.silverajat.lifttracker.health.MisreadNights.load(prefs)
        // calories you entered for logged activities (read straight from the file: this runs before activityStore exists)
        fun manual(d: List<HealthDay>) = com.silverajat.lifttracker.health.ManualBurn.apply(d,
            com.silverajat.lifttracker.activity.ActivityStore(getApplication<Application>().filesDir).all(), zone)
        if (gh.nights.isEmpty()) return manual(com.silverajat.lifttracker.health.MisreadNights.apply(days, marked))
        return manual(com.silverajat.lifttracker.health.MisreadNights.apply(com.silverajat.lifttracker.health.GoogleHealth.withHrv(days, gh.nights).map { d ->
            val n = gh.nights[d.date] ?: return@map d
            d.copy(spo2 = n.spo2 ?: d.spo2, vo2max = n.vo2max ?: d.vo2max)
        }, marked))
    }

    /** Nights marked as misread by the watch (see MisreadNights). */
    private val _misread = MutableStateFlow(com.silverajat.lifttracker.health.MisreadNights.load(prefs))
    val misread: StateFlow<Set<LocalDate>> = _misread

    fun markMisread(date: LocalDate, misread: Boolean) {
        com.silverajat.lifttracker.health.MisreadNights.set(prefs, date, misread)
        _misread.value = com.silverajat.lifttracker.health.MisreadNights.load(prefs)
        _days.value = ghOverlay(rawDays)
        refreshAnalysis()
    }

    /** Days marked "That's all I ate" (see FullDays). */
    private val _fullDays = MutableStateFlow(com.silverajat.lifttracker.health.FullDays.load(prefs))
    val fullDays: StateFlow<Set<LocalDate>> = _fullDays

    fun markFullDay(date: LocalDate, full: Boolean) {
        com.silverajat.lifttracker.health.FullDays.set(prefs, date, full)
        _fullDays.value = com.silverajat.lifttracker.health.FullDays.load(prefs)
        refreshAnalysis()
    }

    private suspend fun ghToken(): Pair<String?, android.app.PendingIntent?> = kotlinx.coroutines.suspendCancellableCoroutine { k ->
        val req = com.google.android.gms.auth.api.identity.AuthorizationRequest.builder()
            .setRequestedScopes(com.silverajat.lifttracker.health.GoogleHealth.SCOPES.map { com.google.android.gms.common.api.Scope(it) })
            .build()
        com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(getApplication<Application>()).authorize(req)
            .addOnSuccessListener { res ->
                k.resumeWith(Result.success(if (res.hasResolution()) null to res.pendingIntent else res.accessToken to null))
            }
            .addOnFailureListener { e ->
                gh = gh.copy(errors = listOf("Sign-in: ${e.message?.take(200)}"))
                k.resumeWith(Result.success(null to null))
            }
    }

    /** "Connect Google Health" (or the weekly reconnect): asks Google; the screen shows its approval if it needs one. */
    fun connectGoogleHealth() {
        safeScope.launch {
            val (token, consent) = ghToken()
            _ghConsent.value = consent
            if (token != null) syncGoogleHealth(token) else _gh.value = ghState()
        }
    }

    /** Back from Google's approval screen. */
    fun googleHealthApproved(data: android.content.Intent?) {
        _ghConsent.value = null
        val res = runCatching {
            com.google.android.gms.auth.api.identity.Identity.getAuthorizationClient(getApplication<Application>()).getAuthorizationResultFromIntent(data)
        }.getOrNull()
        val token = res?.accessToken
        if (token == null) { gh = gh.copy(errors = listOf("Not approved")); _gh.value = ghState(); return }
        safeScope.launch { syncGoogleHealth(token) }
    }

    fun disconnectGoogleHealth() {
        gh = gh.copy(connected = false, nights = emptyMap(), errors = emptyList())
        ghStore.save(gh)
        _ghConsent.value = null
        _days.value = ghOverlay(rawDays)
        _gh.value = ghState()
        refreshAnalysis()
    }

    /** The last 10 nights' HRV readings as text (HrvReport). */
    suspend fun hrvReport(): String {
        val sleeps = rawDays.takeLast(10).mapNotNull { d -> d.sleep?.let { d.date to (it.start to it.end) } }.toMap()
        if (sleeps.isEmpty()) return "No nights"
        val from = sleeps.values.minOf { it.first }
        val now = Instant.now()
        val notes = ArrayList<String>()
        val hc = withContext(Dispatchers.IO) { runCatching { health.hrvReadings(from, now) }.onFailure { notes += "Health Connect: ${it.message?.take(160)}" }.getOrDefault(emptyList()) }
        val token = if (gh.connected) ghToken().first else null
        if (token == null) notes += "Google Health: not connected or needs approving again"
        val raw = if (token == null) emptyList() else withContext(Dispatchers.IO) {
            runCatching { com.silverajat.lifttracker.health.GoogleHealth.hrvRaw(token, from, now) }.onFailure { notes += "Google Health: ${it.message?.take(160)}" }.getOrDefault(emptyList())
        }
        return com.silverajat.lifttracker.health.HrvReport.text(sleeps, hc, raw, gh.nights, zone, notes.joinToString("\n").ifEmpty { null })
    }

    private var ghJob: Job? = null
    private suspend fun syncGoogleHealth(token: String) {
        _gh.value = ghState(syncing = true)
        val today = LocalDate.now(zone)
        // first time: 40 days (enough for the 30-night baselines); after that the last 4 nights again
        // (and once more for the older nights' every-reading HRV, 1 Jan)
        val again = !prefs.getBoolean("gh_hrv_all", false)
        val from = if (gh.nights.size < 20 || again) today.minusDays(40) else today.minusDays(4)
        val sleeps = rawDays.mapNotNull { d -> d.sleep?.let { d.date to (it.start to it.end) } }.toMap()
        val errors = ArrayList<String>()
        // the watch's battery (the Fitbit app's last reading)
        withContext(Dispatchers.IO) {
            runCatching { com.silverajat.lifttracker.health.GoogleHealth.devices(token).maxByOrNull { it.lastSync ?: Instant.EPOCH } }
                .onSuccess { ghDevice = it }.onFailure { errors += "Battery: ${it.message?.take(160)}" }
        }
        val fresh = withContext(Dispatchers.IO) {
            runCatching { com.silverajat.lifttracker.health.GoogleHealth.nights(token, from, today, sleeps, zone, errors) }
                .onFailure { errors += it.message.orEmpty().take(200) }.getOrDefault(emptyMap())
        }
        if (again && fresh.values.count { it.hrvAll != null } >= com.silverajat.lifttracker.health.GoogleHealth.ALL_MIN_NIGHTS)
            prefs.edit().putBoolean("gh_hrv_all", true).apply()
        gh = gh.copy(connected = true, nights = gh.nights + fresh, syncedMs = System.currentTimeMillis(), errors = errors)
        withContext(Dispatchers.IO) { ghStore.save(gh) }
        _days.value = ghOverlay(rawDays)
        _gh.value = ghState()
        refreshAnalysis()
        // activities whose heart rate Health Connect doesn't cover yet
        refreshActivities()
    }

    /** On each Health Connect sync: quietly refresh the extras too (no screen; if Google wants approval, it shows in the data check). */
    private fun syncGoogleHealthQuietly() {
        if (!gh.connected || ghJob?.isActive == true) return
        ghJob = safeScope.launch {
            val (token, consent) = ghToken()
            _ghConsent.value = consent
            if (token != null) syncGoogleHealth(token) else _gh.value = ghState()
        }
    }

    private val _days = MutableStateFlow(ghOverlay(cached?.days.orEmpty()))
    val days: StateFlow<List<HealthDay>> = _days
    private val _analysis = MutableStateFlow<Analysis.Result?>(null)
    val analysis: StateFlow<Analysis.Result?> = _analysis
    private val _syncedAt = MutableStateFlow<Long?>(cached?.savedMs)
    val syncedAt: StateFlow<Long?> = _syncedAt
    private var healthJob: Job? = null
    private var scaleWeights: List<WeightEntry> = emptyList()

    /** Your logged morning weights, plus smart-scale ones for days you didn't log (yours win). */
    private fun allWeights(): List<WeightEntry> {
        val mine = meals.weights()
        val have = mine.map { it.date }.toSet()
        return (mine + scaleWeights.filter { it.date !in have }).sortedBy { it.date }
    }

    /**
     * Sync from Health Connect. The first time ever: a full read (90 days).
     * After that: the last 3 days on top of the saved copy, every time the app
     * opens (the saved data stays on screen meanwhile). [force] restarts a running sync;
     * [full] re-reads everything (after changing max heart rate).
     */
    fun refreshHealth(force: Boolean = false, full: Boolean = false) {
        if (!health.available()) { _healthState.value = HealthState.UNAVAILABLE; return }
        // a sync already running (opening the app fires this from two places): let it finish
        if (healthJob?.isActive == true && !force && !full) return
        healthJob?.cancel()
        healthJob = safeScope.launch {
            val granted = health.granted()
            if (granted.isEmpty()) { _healthState.value = HealthState.NEEDS_PERMISSION; return@launch }
            if (_days.value.isEmpty()) _healthState.value = HealthState.LOADING
            // quick: re-read only the last 3 days (late sleep and workouts sync in), keep older days from the saved copy.
            // full 31 days at most once a day, or when there's no saved copy yet.
            val saved = cache.load()
            // and a full re-read once a day, so a day cached part-way through gets its final numbers
            val all = full || saved == null || saved.days.size < 20 || System.currentTimeMillis() - saved.fullMs > 24 * 3600_000L ||
                com.silverajat.lifttracker.health.HealthCache.needsHours(saved.days, saved.fullMs)
            val fresh = withContext(Dispatchers.IO) { runCatching { health.days(if (all) com.silverajat.lifttracker.health.HealthCache.span(saved, full) else 3, _hrMax.value) }.getOrDefault(emptyList()) }
            if (fresh.isEmpty() && _days.value.isNotEmpty()) { _healthState.value = HealthState.OK; return@launch }
            // merged into the saved copy even on a full read, so a kind of data that failed to read keeps its history
            val d = if (saved == null) fresh else cache.merge(saved.days, fresh)
            rawDays = d
            _days.value = ghOverlay(d)
            // a full read only counts as done when calories came back
            withContext(Dispatchers.IO) { cache.save(d, all && fresh.any { it.kcalTotal != null }) }
            // weigh-ins from a smart scale (via Google Health), one per day
            scaleWeights = withContext(Dispatchers.IO) { health.weightsUpTo120() }
                .groupBy { it.first.atZone(zone).toLocalDate() }.map { (day, v) -> WeightEntry(day, v.minBy { it.first }.second, 0) }
            _weights.value = allWeights()
            refreshAnalysis()
            _syncedAt.value = System.currentTimeMillis()
            _healthState.value = HealthState.OK
            refreshWalks()
            refreshActivities()
            syncGoogleHealthQuietly()
            checkInsights()
        }
    }

    // ---- insights (notifications) -------------------------------------------------------
    private val insightStore = InsightStore(app.filesDir)
    private val _insights = MutableStateFlow(insightStore.all())
    val insights: StateFlow<List<Insight>> = _insights
    private val _notifyOn = MutableStateFlow(prefs.getBoolean(InsightEngine.NOTIFY_ON, true))
    val notifyOn: StateFlow<Boolean> = _notifyOn
    private val _checking = MutableStateFlow(false)
    val checking: StateFlow<Boolean> = _checking

    fun setNotifyOn(on: Boolean) { _notifyOn.value = on; prefs.edit().putBoolean(InsightEngine.NOTIFY_ON, on).apply() }

    fun reloadInsights() { _insights.value = insightStore.all(); _unread.value = countUnread() }

    /** Notifications since you last opened the list (the dot on the bell). */
    private fun countUnread() = insightStore.all().count { it.timeMs > prefs.getLong("insights_seen", 0L) }
    private val _unread = MutableStateFlow(0)
    val unread: StateFlow<Int> = _unread
    fun markInsightsSeen() { prefs.edit().putLong("insights_seen", System.currentTimeMillis()).apply(); _unread.value = 0 }

    /** Send anything that's due (the app opening counts as a check). [force]: a fresh morning summary now. */
    fun checkInsights(force: Boolean = false) {
        if (_checking.value) return
        _checking.value = true
        safeScope.launch {
            withContext(Dispatchers.IO) { runCatching { InsightEngine.run(getApplication(), force) } }
            reloadInsights()
            _checking.value = false
        }
    }

    // ---- meals ---------------------------------------------------------------------
    private val _date = MutableStateFlow(LocalDate.now(zone))
    val date: StateFlow<LocalDate> = _date
    private val _entries = MutableStateFlow(meals.day(_date.value))
    val entries: StateFlow<List<MealEntry>> = _entries
    private val _todayEntries = MutableStateFlow(meals.day(LocalDate.now(zone)))
    val todayEntries: StateFlow<List<MealEntry>> = _todayEntries
    private val _weights = MutableStateFlow(meals.weights())
    val weights: StateFlow<List<WeightEntry>> = _weights
    /** Steps in the 45 min after each main meal (entry id -> steps), from Health Connect. */
    private val _walks = MutableStateFlow<Map<String, Long>>(emptyMap())
    val walks: StateFlow<Map<String, Long>> = _walks

    fun setDate(d: LocalDate) {
        _date.value = d
        reloadMeals()
    }

    private fun reloadMeals() {
        _entries.value = meals.day(_date.value)
        _todayEntries.value = meals.day(LocalDate.now(zone))
        refreshWalks()
        refreshAnalysis()
    }

    private val _fuel = MutableStateFlow(0)
    /** Changes when the activity-matched plan does (see MealPlan.adjust). */
    val fuel: StateFlow<Int> = _fuel

    /**
     * Today's aim again with the time now (cheap: no new data read). Today's aim includes a projection of today's burn,
     * and the Net tab judges against the projection at the time it's shown; worked out at different times the two
     * disagreed (12 Dec: "156 carries" when nothing did).
     */
    fun refreshFuel() {
        // past midnight with the app open: a new day needs its own analysis and food log, not yesterday's
        if (LocalDate.now(zone) != analysisDate) {
            if (_date.value == analysisDate) _date.value = LocalDate.now(zone)   // the Food tab follows "today"
            analysisDate = LocalDate.now(zone)
            reloadMeals()   // re-reads today's log and re-runs the analysis
            return
        }
        _analysis.value?.let { setFuel(it.energy, analysisDate) }
    }
    private var analysisDate: LocalDate = LocalDate.now()

    /** The weight trend each day, with jumps read as water taken out (WaterSteps), for the plan's weight range. */
    private fun trendByDay(w: List<WeightEntry>, today: LocalDate, water: List<com.silverajat.lifttracker.health.WaterSteps.Step>): Map<LocalDate, Double> =
        com.silverajat.lifttracker.health.WeightTrend.points(com.silverajat.lifttracker.health.WaterSteps.apply(w.sortedBy { it.date }, water), today).associate { it.date to it.trend }

    private fun setFuel(e: com.silverajat.lifttracker.health.Energy.Result, today: LocalDate) {
        com.silverajat.lifttracker.health.WaterSteps.current = e.water
        val en = com.silverajat.lifttracker.health.Energy
        val served = en.parseServed(prefs.getString("served_aims", null))
        val (nowMin, stillToday) = en.clockFor(today)
        com.silverajat.lifttracker.meals.ActivityFuel.set(
            en.planGaps(e, today, nowMin = nowMin, planRange = { com.silverajat.lifttracker.meals.MealPlan.range(it) },
                trendOf = trendByDay(allWeights(), today, e.water)::get, served = served))
        // what today's plan asks, as shown: past days are judged against it later
        if (stillToday) prefs.edit().putString("served_aims", en.saveServed(served, today, en.aimNet(e, today, nowMin, today))).apply()
        _fuel.value = com.silverajat.lifttracker.meals.ActivityFuel.version()
    }

    /**
     * Re-run the analysis (Fitbit days + gym log + food + weight). Cheap:
     * call it whenever the Today tab is shown or data changes.
     */
    fun refreshAnalysis() {
        safeScope.launch {
            val today = LocalDate.now(zone)
            // past midnight: the Food tab and today's log move to the new day here too, since this runs first on resume
            // (13 Dec review: only refreshFuel checked, and this had already moved analysisDate on, so food logged
            // after midnight went into yesterday)
            if (today != analysisDate) {
                if (_date.value == analysisDate) _date.value = today
                _entries.value = meals.day(_date.value)
                _todayEntries.value = meals.day(today)
            }
            analysisDate = today
            CrashLog.note("analysis")
            _analysis.value = withContext(Dispatchers.Default) {
                runCatching {
                    Analysis.run(_days.value, sessions.all(), meals.days(today.minusDays(110), today), allWeights(), today, zone, _goal.value)
                }.getOrNull()
            }
            _analysis.value?.let { a -> setFuel(a.energy, today) }
            if (_analysis.value != null && _healthState.value != HealthState.LOADING) refreshTake()
            // keep the home-screen widget in step (only once Fitbit data has loaded, so it never shows blanks)
            _analysis.value?.takeIf { _healthState.value == HealthState.OK || _days.value.isNotEmpty() }?.let { a ->
                withContext(Dispatchers.IO) {
                    com.silverajat.lifttracker.widget.WidgetData.publish(getApplication(),
                        com.silverajat.lifttracker.widget.WidgetData.from(a, meals.day(today), today, java.time.LocalTime.now(zone), _days.value))
                }
            }
        }
    }

    /** Log a food at a time (default: now, or noon on another day). */
    /** Dinner, the bowl or supplements logged on "today" before 4 AM belong to the day before (13 Dec review). */
    private fun dayFor(slot: Slot, d: LocalDate): LocalDate =
        if (d == LocalDate.now(zone) && java.time.LocalTime.now(zone).hour < 4 && slot in setOf(Slot.DINNER, Slot.YOGHURT, Slot.SUPPLEMENTS))
            d.minusDays(1) else d

    fun log(slot: Slot, food: Food, timeMs: Long? = null) {
        val d = if (timeMs == null) dayFor(slot, _date.value) else _date.value
        val t = timeMs ?: if (_date.value == LocalDate.now(zone)) System.currentTimeMillis()
            else d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        meals.add(MealEntry(MealStore.newId(), d, slot, food.id, food.name, food.macros, t, amounts = food.amounts))
        reloadMeals()
    }

    /** Change the grams/ml of a logged food; [usual] also makes them the default from now on. */
    fun setAmounts(e: MealEntry, amounts: Map<String, Double>, usual: Boolean) {
        val base = e.foodId?.let { Foods.base(it) } ?: return
        val f = Foods.withAmounts(base, amounts)
        meals.update(e.copy(name = f.name, macros = f.macros * e.portion, amounts = f.amounts))
        if (usual) meals.setUsual(base.id, f.amounts)
        reloadMeals()
    }

    private val photoFixes = com.silverajat.lifttracker.meals.PhotoMeal.Corrections(app.filesDir)
    private val photoLog = com.silverajat.lifttracker.meals.PhotoMeal.Log(app.filesDir)
    private val photoRefs: List<Pair<ByteArray, String>> by lazy {
        com.silverajat.lifttracker.meals.PhotoMeal.BUNDLED.mapNotNull { (f, t) ->
            runCatching { app.assets.open("meal_refs/$f").use { it.readBytes() } to t }.getOrNull()
        }
    }

    /**
     * A meal from a photo: 3 runs at once, the middle one kept (see PhotoMeal). [answers] are your replies to its
     * questions, for a second go. Calls back with the estimate, or an error message.
     */
    fun estimatePhoto(jpeg: ByteArray, answers: List<String>, description: String = "", onDone: (com.silverajat.lifttracker.meals.PhotoMeal.Estimate?, String?) -> Unit) {
        val key = _apiKey.value
        if (key.isBlank()) { onDone(null, "Add your OpenAI key in the chat settings first."); return }
        safeScope.launch {
            val instr = com.silverajat.lifttracker.meals.PhotoMeal.instructions(photoFixes.all(), home = com.silverajat.lifttracker.meals.MealPlan.homeOn(LocalDate.now()))
            val examples = withContext(Dispatchers.IO) { photoRefs + photoLog.newest(4).map { it.jpeg to it.text } }
            val said = description.trim().takeIf { it.isNotEmpty() }?.let {
                " His description and context: \"$it\". Use it: where it's from sets the usual recipe and portion (an airline meal, " +
                    "home cooking, a restaurant, a hawker stall), and trust what he says over the photo where they differ " +
                    "(what it is, how much, how it was cooked, what's hidden or left out)."
            } ?: ""
            val ask = if (answers.isEmpty()) "Now the meal to estimate. What's on this plate?$said" else "What's on this plate?$said Answers to your questions: " + answers.joinToString("; ") +
                ". Don't ask anything else."
            var error: String? = null
            val runs = withContext(Dispatchers.IO) {
                (1..3).map {
                    async {
                        runCatching { com.silverajat.lifttracker.meals.PhotoMeal.parse(Gpt.sendImage(key, _model.value, instr, ask, jpeg, examples = examples)) }
                            .onFailure { e -> error = e.message }.getOrNull()
                    }
                }.awaitAll().filterNotNull()
            }
            val est = com.silverajat.lifttracker.meals.PhotoMeal.middle(runs)?.let { if (answers.isNotEmpty()) it.copy(questions = emptyList()) else it }
            onDone(est, if (est == null) (error ?: "Couldn't read the answer. Try again.") else null)
        }
    }

    /** Save a photo meal at your [grams] per part (null: not there); portions you changed are remembered for the next photos. */
    fun logPhoto(slot: Slot, est: com.silverajat.lifttracker.meals.PhotoMeal.Estimate, grams: List<Double?>, jpeg: ByteArray? = null) {
        val now = System.currentTimeMillis()
        val fixes = est.items.mapIndexedNotNull { i, it ->
            val g = grams.getOrNull(i) ?: 0.0
            if (it.grams > 0 && kotlin.math.abs(g / it.grams - 1) >= 0.1) com.silverajat.lifttracker.meals.PhotoMeal.Correction(it.name, it.grams, g, now) else null
        }
        photoFixes.add(fixes)
        val items = est.items.mapIndexedNotNull { i, it -> grams.getOrNull(i)?.let { g -> it.at(g) } }
        if (jpeg != null) safeScope.launch(Dispatchers.IO) { photoLog.save(jpeg, est.name, items) }
        logCustom(slot, "📷 " + est.name, items.fold(Macros.ZERO) { a, x -> a + x.macros })
    }

    /**
     * Eating out: GPT's estimate of a dish's calories and macros (Singapore portions), as
     * kcal, protein, carbs, fat, fibre. Null when there's no key or it couldn't read the answer.
     */
    fun estimateFood(what: String, onDone: (Macros?) -> Unit) {
        val key = _apiKey.value
        if (key.isBlank() || what.isBlank()) { onDone(null); return }
        safeScope.launch {
            val m = runCatching {
                val text = withContext(Dispatchers.IO) {
                    Gpt.send(key, _model.value,
                        "You estimate nutrition for food eaten in Singapore. Use Singapore HPB values for hawker dishes and typical " +
                            "portions. Reply with ONLY a JSON object: {\"kcal\":n,\"protein\":g,\"carbs\":g,\"fat\":g,\"fibre\":g}.",
                        listOf(com.silverajat.lifttracker.chat.ChatMessage("user", what, System.currentTimeMillis())), maxTokens = 300)
                }
                val o = org.json.JSONObject(text.substring(text.indexOf('{'), text.lastIndexOf('}') + 1))
                Macros(o.getDouble("kcal"), o.optDouble("protein", 0.0), o.optDouble("carbs", 0.0), o.optDouble("fat", 0.0), o.optDouble("fibre", 0.0))
            }.getOrNull()
            onDone(m)
        }
    }

    fun logCustom(slot: Slot, name: String, macros: Macros) {
        val d = dayFor(slot, _date.value)
        val t = if (_date.value == LocalDate.now(zone)) System.currentTimeMillis() else d.atTime(12, 0).atZone(zone).toInstant().toEpochMilli()
        meals.add(MealEntry(MealStore.newId(), d, slot, null, name, macros, t))
        reloadMeals()
    }

    fun remove(e: MealEntry) { meals.remove(e); reloadMeals() }

    fun setTime(e: MealEntry, hour: Int, minute: Int) {
        val t = e.date.atTime(hour.coerceIn(0, 23), minute.coerceIn(0, 59)).atZone(zone).toInstant().toEpochMilli()
        meals.update(e.copy(timeMs = t))
        reloadMeals()
    }

    fun setPortion(e: MealEntry, portion: Double) {
        val base = e.macros * (1.0 / e.portion)
        meals.update(e.copy(portion = portion, macros = base * portion))
        reloadMeals()
    }

    fun setWeight(kg: Double, d: LocalDate = LocalDate.now(zone)) {
        meals.setWeight(WeightEntry(d, kg, System.currentTimeMillis()))
        _weights.value = allWeights()
        refreshAnalysis()
    }

    fun deleteWeight(d: LocalDate) { meals.deleteWeight(d); _weights.value = allWeights(); refreshAnalysis() }

    private val mains = setOf("salad_egg", "salad_carrot", "chicken_rice", "chicken_rice_plain", "mixed_rice", "mixed_rice_red")

    private fun refreshWalks() {
        val list = _entries.value.filter { it.foodId in mains }
        if (list.isEmpty()) return
        safeScope.launch {
            val out = HashMap(_walks.value)
            for (e in list) {
                val from = Instant.ofEpochMilli(e.timeMs)
                if (from.isAfter(Instant.now())) continue
                val s = withContext(Dispatchers.IO) { health.steps(from, from.plus(Duration.ofMinutes(45))) } ?: continue
                out[e.id] = s
            }
            _walks.value = out
        }
    }

    // ---- activities (runs, football, badminton, gym, Fitbit workouts) -------------------
    private val activityStore = com.silverajat.lifttracker.activity.ActivityStore(app.filesDir)
    private val _activities = MutableStateFlow(activityStore.all())
    val activities: StateFlow<List<com.silverajat.lifttracker.activity.Activity>> = _activities
    private val manualHr = HashMap<String, com.silverajat.lifttracker.health.Workout>()
    private val overrides = com.silverajat.lifttracker.activity.ActivityOverrides(app.filesDir)
    private val _items = MutableStateFlow<List<com.silverajat.lifttracker.activity.ActivityItem>>(emptyList())
    private val _sportDays = MutableStateFlow<Set<LocalDate>>(emptySet())
    /** Days with sport: the meal plan swaps mixed rice for chicken rice on them. */
    val sportDays: StateFlow<Set<LocalDate>> = _sportDays
    /** Everything you did, newest first (the Strain page and the Sports tab). */
    val items: StateFlow<List<com.silverajat.lifttracker.activity.ActivityItem>> = _items

    private var actJob: Job? = null
    /** When Google was last asked for an activity's heart rate (id -> time). */
    private val ghTried = java.util.concurrent.ConcurrentHashMap<String, Long>()

    fun refreshActivities() {
        _activities.value = activityStore.all()
        actJob?.cancel()   // one at a time: opening the app calls this several times
        actJob = safeScope.launch {
            var list = _activities.value
            // what the watch logged over activities you entered calories for (last 3 days: it can sync late), so only
            // the part on top of that is added (ManualBurn)
            if (_healthState.value == HealthState.OK) {
                var changed = false
                for (a in list.filter { it.kcal != null && System.currentTimeMillis() - it.endMs < 3 * 86_400_000L && it.endMs < System.currentTimeMillis() }) {
                    val rec = withContext(Dispatchers.IO) {
                        runCatching { health.activityStats(Instant.ofEpochMilli(a.startMs), Instant.ofEpochMilli(a.endMs)).kcal }.getOrNull()
                    } ?: continue
                    if (a.recordedKcal == null || kotlin.math.abs(a.recordedKcal - rec) >= 5) {
                        withContext(Dispatchers.IO) { activityStore.add(a.copy(recordedKcal = rec)) }
                        changed = true
                    }
                }
                if (changed) {
                    list = activityStore.all(); _activities.value = list
                    burnChanged()
                }
            }
            // heart rate for things you logged or tracked (once each), from the Fitbit
            if (_healthState.value == HealthState.OK) for (a in list.filter { it.id !in manualHr }.takeLast(30)) {
                val rest = _days.value.lastOrNull { it.restingHr != null }?.restingHr
                withContext(Dispatchers.IO) {
                    health.windowStats(Instant.ofEpochMilli(a.startMs), Instant.ofEpochMilli(a.endMs), rest, _hrMax.value)
                        ?: if (com.silverajat.lifttracker.health.GoogleHealth.worthAsking(a, ghTried[a.id], System.currentTimeMillis())) {
                            ghTried[a.id] = System.currentTimeMillis()
                            ghWindow(Instant.ofEpochMilli(a.startMs), Instant.ofEpochMilli(a.endMs), rest)
                        } else null
                }?.let { manualHr[a.id] = it }
            }
            _items.value = withContext(Dispatchers.Default) {
                com.silverajat.lifttracker.activity.ActivityLog.merge(_days.value, list, manualHr, sessions.all(), overrides.all(), _hrMax.value)
            }
            // sport days get chicken rice in the meal plan
            val sport = _items.value.filter { it.sport.label in com.silverajat.lifttracker.meals.SportDays.SPORTS && it.minutes >= com.silverajat.lifttracker.meals.SportDays.MIN_MINUTES }
                .map { it.start.atZone(zone).toLocalDate() }.toSet()
            com.silverajat.lifttracker.meals.SportDays.set(sport)
            _sportDays.value = sport
            learnHrMax(_items.value)
        }
    }

    /** An activity's heart rate from Google Health (second by second), if connected and it covers the activity. */
    private var ghTokenCache: Pair<String, Long>? = null
    private suspend fun ghWindow(from: Instant, to: Instant, rest: Int?): com.silverajat.lifttracker.health.Workout? {
        if (!gh.connected) return null
        val token = ghTokenCache?.takeIf { System.currentTimeMillis() - it.second < 30 * 60_000 }?.first
            ?: withContext(Dispatchers.Main) { ghToken() }.first?.also { ghTokenCache = it to System.currentTimeMillis() } ?: return null
        val s = runCatching { com.silverajat.lifttracker.health.GoogleHealth.heartRate(token, from, to) }.getOrDefault(emptyList())
            .filter { it.time >= from && it.time <= to }
        if (s.size < 10 || com.silverajat.lifttracker.activity.RunEffort.coverage(s.map { it.time.toEpochMilli() }, from.toEpochMilli(), to.toEpochMilli()) < 0.8) return null
        return com.silverajat.lifttracker.health.Workout(from, to, "", null, avgHr = s.map { it.bpm }.average().toInt(), maxHr = s.maxOf { it.bpm },
            trimp = com.silverajat.lifttracker.health.Scores.load(s, rest, _hrMax.value)?.trimp)
    }

    fun addActivity(sport: com.silverajat.lifttracker.activity.Sport, startMs: Long, minutes: Int, km: Double?, note: String, kcal: Int? = null) {
        activityStore.add(com.silverajat.lifttracker.activity.Activity("a$startMs", sport, startMs, minutes * 60, km, note, kcal = kcal))
        refreshActivities()
        if (kcal != null) burnChanged()
    }

    /** Logged calories changed: the day's burn and the food aim follow. */
    private fun burnChanged() {
        _days.value = ghOverlay(rawDays)
        refreshAnalysis()
    }

    /** Fix what an activity was (the Fitbit called a walk "soccer"); null hides a Fitbit one that wasn't an activity. */
    fun changeType(item: com.silverajat.lifttracker.activity.ActivityItem, sport: com.silverajat.lifttracker.activity.Sport?) {
        val manual = item.manualId?.let { id -> activityStore.all().firstOrNull { it.id == id } }
        when {
            manual != null -> if (sport == null) activityStore.delete(manual.id) else activityStore.add(manual.copy(sport = sport))
            item.key.startsWith("f-") -> {
                overrides.set(item.start.toEpochMilli(), sport)
                // rewrite its summary in the Insights feed too (no new notification), or remove it if hidden
                val key = "act-${item.start.toEpochMilli()}"
                val old = insightStore.all().firstOrNull { it.key == key }
                if (old != null) safeScope.launch {
                    val w = _days.value.flatMap { it.workouts }.firstOrNull { it.start == item.start }?.let { overrides.fix(it) }
                    val updated = if (w == null) null else {
                        val st = withContext(Dispatchers.IO) { health.activityStats(w.start, w.end) }
                        com.silverajat.lifttracker.insights.Insights.activity(w, st, meals.day(w.start.atZone(zone).toLocalDate()), old.timeMs)
                    }
                    withContext(Dispatchers.IO) { insightStore.replace(key, updated) }
                    reloadInsights()
                }
            }
        }
        refreshActivities()
    }

    fun deleteActivity(id: String) {
        val had = activityStore.all().any { it.id == id && it.kcal != null }
        activityStore.delete(id); manualHr.remove(id); refreshActivities()
        if (had) burnChanged()
    }

    /** The heart-rate curve and breakdown for one activity's page (null until the Fitbit has synced it). */
    suspend fun analyzeActivity(item: com.silverajat.lifttracker.activity.ActivityItem): com.silverajat.lifttracker.activity.SportAnalysis.Result? {
        if (_healthState.value != HealthState.OK) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                // live heart rate saved with the run beats the Fitbit's synced samples; the minutes after still come from the Fitbit
                val own = item.manualId?.let { id -> activityStore.all().firstOrNull { it.id == id } }?.hr.orEmpty()
                val synced = health.hrSamples(item.start.minusSeconds(60), item.end.plusSeconds(240))
                val samples = if (own.size >= 10) own.map { com.silverajat.lifttracker.health.HrSample(Instant.ofEpochMilli(it.t), it.bpm) } +
                    synced.filter { it.time > Instant.ofEpochMilli(own.last().t) } else synced
                val st = health.activityStats(item.start, item.end)
                val rest = _days.value.lastOrNull { it.restingHr != null }?.restingHr
                // the heart rate has synced since the list was made: use it for the run's numbers everywhere now
                item.manualId?.takeIf { it !in manualHr }?.let { id ->
                    val inside = samples.filter { it.time >= item.start && it.time <= item.end }
                    val cov = com.silverajat.lifttracker.activity.RunEffort.coverage(inside.map { it.time.toEpochMilli() }, item.start.toEpochMilli(), item.end.toEpochMilli())
                    if (cov >= 0.8 && inside.size >= 10) {
                        manualHr[id] = com.silverajat.lifttracker.health.Workout(item.start, item.end, "", null,
                            avgHr = inside.map { it.bpm }.average().toInt(), maxHr = inside.maxOf { it.bpm },
                            trimp = com.silverajat.lifttracker.health.Scores.load(inside, rest, _hrMax.value)?.trimp)
                        val merged = com.silverajat.lifttracker.activity.ActivityLog.merge(_days.value, _activities.value, manualHr, sessions.all(), overrides.all(), _hrMax.value)
                        _items.value = merged
                    }
                }
                val fresh = _items.value.firstOrNull { it.key == item.key } ?: item
                com.silverajat.lifttracker.activity.SportAnalysis.analyze(item.sport, item.start, item.end, samples, rest, _hrMax.value,
                    st.steps, st.kcal, fresh.strain, _items.value.filter { it.key != item.key })
            }.getOrNull()
        }
    }

    // ---- GPT's daily take ------------------------------------------------------------------
    private val _take = MutableStateFlow(com.silverajat.lifttracker.chat.Coach.load(app.filesDir))
    val take: StateFlow<com.silverajat.lifttracker.chat.Coach.Take?> = _take
    private val _taking = MutableStateFlow(false)
    val taking: StateFlow<Boolean> = _taking
    private val _takeError = MutableStateFlow<String?>(null)
    val takeError: StateFlow<String?> = _takeError

    /** Ask GPT for today's analysis: once a day by itself, or now with [force]. */
    /**
     * The coach's take is redone on its own: on a new day, every 3 hours, and
     * straight after a workout or activity that finished since it was written.
     */
    private fun takeStale(today: LocalDate): Boolean {
        val t = _take.value ?: return true
        if (t.date != today) return true
        val now = System.currentTimeMillis()
        if (now - t.atMs > 3 * 3600_000L) return true
        val lastGym = sessions.all().mapNotNull { it.endMs }.maxOrNull() ?: 0L
        val lastActivity = _items.value.maxOfOrNull { it.end.toEpochMilli() } ?: 0L
        // something new finished after the take (give the Fitbit 10 min to sync it in)
        return maxOf(lastGym, lastActivity).let { it > t.atMs && now - it > 10 * 60_000L }
    }

    fun refreshTake(force: Boolean = false) {
        val key = _apiKey.value
        if (key.isEmpty() || _taking.value) return
        val today = LocalDate.now(zone)
        if (!force && !takeStale(today)) return
        if (!force && _healthState.value == HealthState.LOADING) return
        _taking.value = true
        _takeError.value = null
        safeScope.launch {
            val r = runCatching {
                val ctx = contextText()
                withContext(Dispatchers.IO) { com.silverajat.lifttracker.chat.Coach.ask(key, _model.value, ctx, com.silverajat.lifttracker.chat.Coach.DAILY) }
            }
            r.onSuccess { text ->
                val t = com.silverajat.lifttracker.chat.Coach.Take(today, text, System.currentTimeMillis())
                com.silverajat.lifttracker.chat.Coach.save(getApplication<Application>().filesDir, t)
                _take.value = t
            }.onFailure { _takeError.value = it.message }
            _taking.value = false
        }
    }

    // ---- chat --------------------------------------------------------------------------
    private val _chat = MutableStateFlow(chatStore.load())
    val chat: StateFlow<List<ChatMessage>> = _chat
    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending
    private val _chatError = MutableStateFlow<String?>(null)
    val chatError: StateFlow<String?> = _chatError

    fun clearChat() { chatStore.clear(); _chat.value = emptyList(); _chatError.value = null }

    /** The text GPT gets about you (also viewable in Chat settings). */
    suspend fun contextText(): String = withContext(Dispatchers.IO) {
        val today = LocalDate.now(zone)
        val modelFile = File(getApplication<Application>().filesDir, "rep_model.json")
        ChatContext.build(
            now = Instant.now(), zone = zone,
            sessions = sessions.all(),
            model = RepModel.Model.fromJson(runCatching { modelFile.readText() }.getOrNull()),
            health = overrides.apply(_days.value.takeLast(14)),
            analysis = _analysis.value,
            meals = meals.days(today.minusDays(13), today),
            weights = allWeights(),
            hrMax = _hrMax.value,
            healthNote = when (_healthState.value) {
                HealthState.OK -> "synced this session"
                HealthState.NEEDS_PERMISSION -> "not connected yet"
                HealthState.UNAVAILABLE -> "Health Connect not available"
                HealthState.LOADING -> "loading"
            },
        )
    }

    fun send(text: String) {
        val key = _apiKey.value
        if (text.isBlank() || _sending.value) return
        if (key.isEmpty()) { _chatError.value = "Add your OpenAI API key in brainstorm settings first (gear icon)."; return }
        val history = _chat.value + ChatMessage("user", text.trim(), System.currentTimeMillis())
        _chat.value = history
        chatStore.save(history)
        _sending.value = true
        _chatError.value = null
        safeScope.launch {
            val result = runCatching {
                val system = contextText()
                withContext(Dispatchers.IO) { Gpt.send(key, _model.value, system, history.takeLast(30)) }
            }
            result.onSuccess { reply ->
                val updated = _chat.value + ChatMessage("assistant", reply, System.currentTimeMillis())
                _chat.value = updated
                chatStore.save(updated)
            }.onFailure { _chatError.value = it.message ?: "Couldn't reach OpenAI" }
            _sending.value = false
        }
    }

    init {
        safeScope.launch { com.silverajat.lifttracker.activity.RunTracker.saved.collect { if (it != null) refreshActivities() } }
        refreshActivities()
        refreshHealth()
        refreshAnalysis()
    }
}
