package com.silverajat.lifttracker.ui

import kotlinx.coroutines.launch
import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.silverajat.lifttracker.HubViewModel
import com.silverajat.lifttracker.garden.GardenViewModel
import com.silverajat.lifttracker.insights.InsightEngine
import com.silverajat.lifttracker.insights.Kind

/** The bell (with a dot for new notifications) and settings, shown at the right of each tab's header row. */
data class TopActions(val unread: Int, val panel: String?, val open: (String) -> Unit)

val LocalTopActions = androidx.compose.runtime.compositionLocalOf<TopActions?> { null }

@Composable
fun TopActionIcons() {
    val t = LocalTopActions.current ?: return
    Row(verticalAlignment = Alignment.CenterVertically) {
        Box {
            TopIcon(Icons.Filled.Notifications, "Notifications", t.panel == "notifications") { t.open("notifications") }
            if (t.unread > 0) Box(Modifier.align(Alignment.TopEnd).padding(top = 8.dp, end = 8.dp).size(9.dp).clip(CircleShape).background(C.Stop))
        }
        TopIcon(Icons.Filled.Settings, "Settings", t.panel == "settings") { t.open("settings") }
    }
}

@Composable
private fun TopIcon(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(42.dp)) { Icon(icon, label, tint = if (on) C.Text else C.Muted) }
}

/** Everything you can switch on and off. */
@Composable
fun SettingsScreen(hub: HubViewModel, vm: com.silverajat.lifttracker.AppViewModel? = null) {
    val ctx = LocalContext.current
    val prefs = remember { ctx.getSharedPreferences("hub", Context.MODE_PRIVATE) }
    val notifyOn by hub.notifyOn.collectAsStateWithLifecycle()
    val key by hub.apiKey.collectAsStateWithLifecycle()
    var aiDialog by remember { mutableStateOf(false) }
    if (aiDialog) SettingsDialog(hub) { aiDialog = false }

    LazyColumn(
        modifier = Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 12.dp, top = 12.dp, bottom = 40.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Settings", style = MaterialTheme.typography.headlineLarge, modifier = Modifier.weight(1f))
                TopActionIcons()
            }
        }
        item {
            Group("Notifications") {
                Toggle("Notifications", null, notifyOn) { hub.setNotifyOn(it) }
                if (notifyOn) {
                    Kind.entries.forEach { k -> PrefToggle(prefs, "notify_off_${k.name}", k.title, k.about, inverted = true) }
                    HorizontalDivider(color = C.Line)
                    PrefToggle(prefs, InsightEngine.GPT_VOICE, "Write them with GPT",
                        if (key.isEmpty()) "Needs your OpenAI key (below)" else "Fresh wording every time, same numbers")
                }
            }
        }
        item {
            val home by hub.planHome.collectAsStateWithLifecycle()
            Group("Where I am") {
                Toggle("At home in Indonesia", if (home) "Vegetarian meal plan, and the home gym's own lift history" else "Singapore meal plan and gym", home) { hub.setPlanHome(it) }
            }
        }
        item {
            Group("Focus timer") {
                PrefToggle(prefs, GardenViewModel.PAUSE_AWAY, "Pause while I'm in other apps", "Locking the phone doesn't pause it")
                PrepBenchToggle(prefs)
            }
        }
        if (vm != null) item {
            val fresh by vm.podSaved.collectAsStateWithLifecycle()
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            Group("Pod") {
                Column(Modifier.fillMaxWidth().clickable {
                    scope.launch {
                        val name = vm.exportPodRecordings()
                        android.widget.Toast.makeText(ctx, name?.let { "Saved to Downloads: $it" } ?: "Nothing to save yet", android.widget.Toast.LENGTH_SHORT).show()
                    }
                }.padding(vertical = 4.dp)) {
                    Text("Export pod recordings", style = MaterialTheme.typography.titleMedium)
                    Text(if (fresh > 0) "$fresh new since the last export" else "All saved sets as a zip in Downloads",
                        style = MaterialTheme.typography.bodySmall, color = C.Muted)
                }
                val seen by vm.podSeen.collectAsStateWithLifecycle()
                seen?.let { (st, at) ->
                    val up = st.uptimeS ?: return@let
                    val ago = if (up < 3600) "${up / 60} min" else "${up / 3600} h ${up % 3600 / 60} min"
                    val time = java.time.format.DateTimeFormatter.ofPattern("HH:mm")
                        .format(java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault()))
                    Text("At $time: running $ago · last start: ${st.resetLabel} · restarts since power-up: ${st.restarts}" +
                        (st.faultLabel?.let { " · before that: $it" } ?: ""),
                        style = MaterialTheme.typography.bodySmall, color = C.Muted, modifier = Modifier.padding(top = 8.dp))
                }
            }
        }
        item {
            Group("AI and body") {
                Column(Modifier.fillMaxWidth().clickable { aiDialog = true }.padding(vertical = 4.dp)) {
                    Text("OpenAI key, model and max heart rate", style = MaterialTheme.typography.titleMedium)
                    Text(if (key.isEmpty()) "No key yet: Brainstorm (Productivity, Notes), Coach's take and GPT notifications need one" else "Key saved",
                        style = MaterialTheme.typography.bodySmall, color = C.Muted)
                }
            }
        }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column {
        Text(title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.padding(start = 4.dp, bottom = 10.dp))
        Card(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(14.dp)) { content() } }
    }
}

/** Off by default. Turning it on asks to read the calendar; Prep Bench's study blocks then grow the Study plant. */
@Composable
private fun PrepBenchToggle(prefs: android.content.SharedPreferences) {
    val ctx = LocalContext.current
    val key = com.silverajat.lifttracker.garden.PrepBenchImport.PREF
    val canRead = { com.silverajat.lifttracker.garden.PrepBenchCalendar.canRead(ctx) }
    var on by remember { mutableStateOf(prefs.getBoolean(key, false) && canRead()) }
    val ask = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        on = granted; prefs.edit().putBoolean(key, granted).apply()
        if (!granted) android.widget.Toast.makeText(ctx, "Needs calendar access: allow it for Life in Android Settings → Apps", android.widget.Toast.LENGTH_LONG).show()
    }
    Toggle("Add study time from Prep Bench", "Reads \"Prep Bench\" study blocks from your phone's calendar", on) { v ->
        if (v && !canRead()) ask.launch(android.Manifest.permission.READ_CALENDAR)
        else { on = v; prefs.edit().putBoolean(key, v).apply() }
    }
}

/** A switch stored in the app's preferences. [inverted]: the stored flag means "off". */
@Composable
private fun PrefToggle(prefs: android.content.SharedPreferences, key: String, title: String, sub: String?, inverted: Boolean = false) {
    // stored default: "off" flags default to false, normal switches default to on
    var on by remember { mutableStateOf(prefs.getBoolean(key, !inverted) != inverted) }
    Toggle(title, sub, on) { v -> on = v; prefs.edit().putBoolean(key, v != inverted).apply() }
}

@Composable
private fun Toggle(title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().clickable { onChange(!on) }) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (sub != null) Text(sub, style = MaterialTheme.typography.bodySmall, color = C.Muted)
        }
        Switch(on, onChange, colors = SwitchDefaults.colors(checkedTrackColor = C.Accent, checkedThumbColor = C.Bg))
    }
}
