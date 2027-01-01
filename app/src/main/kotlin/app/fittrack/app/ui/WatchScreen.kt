package app.fittrack.app.ui

import app.fittrack.ui.LocalDeleteWorkout
import app.fittrack.ui.PickWorkouts
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.NearbyWatch
import app.fittrack.app.plugins.PhoneNotifications
import app.fittrack.app.plugins.Watch
import app.fittrack.app.plugins.WatchState
import app.fittrack.insights.Records
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Measurements
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.PluginGuide
import app.fittrack.pluginkit.WatchSpec
import app.fittrack.pluginkit.number
import app.fittrack.shared.android.BlePermissions
import app.fittrack.shared.health.HealthImport
import app.fittrack.ui.BandDaysCard
import app.fittrack.ui.WorkoutDetails
import app.fittrack.ui.WorkoutPage
import app.fittrack.ui.bandWorkoutDetails
import app.fittrack.ui.BandWorkoutsCard
import app.fittrack.ui.BarProgress
import app.fittrack.ui.ChipRows
import app.fittrack.ui.SettingNote
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.ColorPair
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitAccents
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.ScrollToWanted
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.findable
import app.fittrack.ui.recentBandDays
import app.fittrack.ui.recentBandWorkouts
import app.fittrack.ui.rememberFeedState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private fun text(ms: Long, pattern: String) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(pattern, I18n.locale))
private fun whenText(ms: Long) = text(ms, tr("EEE d MMM, HH:mm"))

/** What the page of a workout from a band or watch installed from a file says beyond its numbers. */
@Composable
internal fun watchDetails(app: FitTrackApp, session: SessionRecord, all: List<Record>): WorkoutDetails? {
    val watch = app.watches[session.provenance.pluginId]?.watch ?: return null
    val direct = remember(all) { Records.directWorkouts(all) }
    return bandWorkoutDetails(
        session, Records.linkedTo(session, direct), direct,
        onLink = { target -> watch.linkWorkout(session.id, target) },
        onAllowRoute = null,
        recordedBy = tr("Recorded by your {0}.", session.tags[HealthImport.TAG_SOURCE] ?: session.provenance.device ?: tr("Band")),
    )
}

/** The page of a band or watch installed from a file: its connection, live heart rate, settings, and what came in. */
@Composable
internal fun WatchScreen(app: FitTrackApp, plugin: InstalledPlugin, watch: Watch, onOpenGuide: ((doc: String) -> Unit)?) {
    val context = LocalContext.current
    val state by watch.state.collectAsStateWithLifecycle()
    val found by watch.found.collectAsStateWithLifecycle()
    val searching by watch.searching.collectAsStateWithLifecycle()
    val searchNote by watch.searchNote.collectAsStateWithLifecycle()
    val all by app.records.live.collectAsStateWithLifecycle()
    val days = remember(all) { recentBandDays(all, plugin.id) }
    val workouts = remember(all) { recentBandWorkouts(all, plugin.id) }
    // Workouts recorded in KinAttic itself, which one from the watch can belong to.
    val direct = remember(all) { Records.directWorkouts(all) }
    val spec = plugin.device?.spec?.watch ?: return
    var confirmForget by remember { mutableStateOf(false) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (BlePermissions.hasBluetooth(context)) { if (state.paired == null) watch.startScan() else watch.retry() }
    }
    fun withBluetooth(then: () -> Unit) { if (BlePermissions.hasBluetooth(context)) then() else permissions.launch(BlePermissions.required) }

    DisposableEffect(watch) {
        watch.setScreenOpen(true)
        onDispose { watch.setScreenOpen(false); watch.stopScan() }
    }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        var openId by rememberSaveable { mutableStateOf<String?>(null) }
        openId?.let { id ->
            BackHandler { openId = null }
            WorkoutPage(id) { openId = null }
            return@Surface
        }

        val feed = rememberFeedState("plugin.${plugin.id}")
        ScrollToWanted(plugin.id, feed.list)
        val delete = LocalDeleteWorkout.current
        PickWorkouts(workouts.map { it.id }, onDelete = { ids -> workouts.filter { it.id in ids }.forEach { delete?.invoke(it) } }) {
            ReorderableFeed(feed, Modifier.safeDrawingPadding()) {
                fixed {
                    ScreenHeader(plugin.label, eyebrow = tr("DIRECT CONNECTION")) {
                        if (onOpenGuide != null && plugin.guide.isNotEmpty()) IconButton(onClick = { onOpenGuide(Docs.GUIDE + "#" + PluginGuide.anchor(plugin.pack.id)) }) { Icon(FitIcons.Help, contentDescription = tr("User guide")) }
                    }
                }
                if (state.paired == null) {
                    card("status") { PairCard(plugin, spec, searching, found, searchNote ?: state.error, onSearch = { withBluetooth(watch::startScan) }, onCancel = watch::stopScan, onPair = { watch.pair(it.device) }) }
                } else {
                    card("status") { StatusCard(state, onSync = watch::syncNow, onRetry = { withBluetooth(watch::retry) }) }
                    card("live", tr("Live")) { LiveCard(state) }
                    if (plugin.device?.notifications == true) card("notifications", tr("Phone notifications")) { NotificationsCard(watch) }
                    plugin.device?.spec?.code?.app?.let { app -> card("watchApp", tr("Watch app")) { WatchAppCard(state, app.name, app.version, watch::installApp) } }
                    card("settings", tr("Settings")) { SettingsCard(app, plugin) { confirmForget = true } }
                }
                if (days.isNotEmpty()) section("days", tr("Days")) {
                    item { SectionTitle(tr("Last 7 days")) }
                    item { BandDaysCard(days) }
                }
                if (workouts.isNotEmpty()) section("workouts", tr("Workouts")) {
                    item { SectionTitle(tr("Workouts from your {0}", plugin.label)) }
                    item { BandWorkoutsCard(workouts, partOf = { Records.linkedTo(it, direct) }, onOpen = { openId = it.id }) }
                }
                card("note", tr("Note")) {
                    Text(
                        listOf(tr("It talks to this phone only: nothing goes to its maker or anywhere else. It stays connected while KinAttic is open or a workout runs."), plugin.pack.text(spec.note)).filter { it.isNotBlank() }.joinToString("\n\n"),
                        style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }
                card("help", tr("Help")) { HelpCard(onCopy = { copyJournal(context, watch) }) }
            }
        }
    }

    state.question?.let { q -> DeviceQuestionDialog(q, onAnswer = watch::answer, onCancel = watch::forget) }
    if (confirmForget) AlertDialog(
        onDismissRequest = { confirmForget = false },
        containerColor = FitColors.Card,
        title = { Text(tr("Forget {0}?", state.paired?.name ?: plugin.label)) },
        text = { Text(tr("KinAttic stops connecting to it. Everything it recorded stays in your log. To use it with another app afterwards, you may have to pair it there again or reset it.")) },
        confirmButton = { TextButton(onClick = { watch.forget(); confirmForget = false }) { Text(tr("Forget")) } },
        dismissButton = { TextButton(onClick = { confirmForget = false }) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun StatusCard(state: WatchState, onSync: () -> Unit, onRetry: () -> Unit) {
    val up = state.link == WatchState.Link.CONNECTED
    HeroCard(FitColors.VitalsGradient, Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Watch, Color.White, filled = true)
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    state.refused -> tr("NOT CONNECTED")
                    state.syncing -> tr("SYNCING")
                    up -> tr("CONNECTED")
                    state.link == WatchState.Link.CONNECTING -> tr("CONNECTING")
                    else -> tr("NOT CONNECTED")
                },
                style = EyebrowStyle, color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.weight(1f))
            if (state.syncing || state.link == WatchState.Link.CONNECTING) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.width(22.dp).height(22.dp))
        }
        Text(state.paired?.name.orEmpty(), fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
        Text(
            listOfNotNull(
                state.batteryPct?.let { tr("Battery {0} %", it) },
                state.lastSyncEpochMs?.let { tr("Last synced {0}", whenText(it)) } ?: tr("Not synced yet"),
                state.lastResult,
            ).joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium, color = Color.White,
        )
        if (!up && !state.refused) Text(tr("Keep it near the phone. If it shows a question, confirm it there."), style = MaterialTheme.typography.bodySmall, color = Color.White)
        state.progress?.let { BarProgress(it.coerceIn(0f, 1f), Color.White) }
        state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = Color.White, fontWeight = FontWeight.Bold) }
        val white = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
        if (up) Button(onClick = onSync, enabled = !state.syncing, colors = white) { Text(tr("Sync now")) }
        else Button(onClick = onRetry, colors = white) { Text(tr("Try again")) }
    }
}

private class LatestValue(val metric: Metric, val colors: ColorPair, /** The label says it all, and there is no room. */ private val plain: Boolean = false) {
    private val kind = Measurements[metric]
    val label get() = kind.label
    val unit get() = if (plain) null else kind.shownUnit
    fun text(v: Double): String = String.format(I18n.locale, "%.${if (metric == Metric.OXYGEN_SATURATION) 0 else kind.decimals}f", v)
}

private val readings = listOf(
    LatestValue(Metric.HEART_RATE, FitAccents.Strength),
    LatestValue(Metric.OXYGEN_SATURATION, FitAccents.Vitals),
    LatestValue(Metric.STRESS, FitAccents.Energy, plain = true),
    LatestValue(Metric.BODY_BATTERY, FitAccents.Nutrition, plain = true),
    LatestValue(Metric.HEART_RATE_VARIABILITY, FitAccents.Cycling),
    LatestValue(Metric.RESPIRATORY_RATE, FitAccents.Weight),
    LatestValue(Metric.VO2_MAX, FitAccents.Running, plain = true),
)

/** The newest of everything it measures, and when that was. */
@Composable
private fun LiveCard(state: WatchState) {
    FitCard {
        Text(if (state.heartRate != null) tr("Live") else tr("Latest values"), style = MaterialTheme.typography.titleMedium)
        // Heart rate and blood oxygen have their place from the start, the rest once it was measured.
        readings.filterIndexed { i, r -> i < 2 || r.metric in state.latest }.chunked(2).forEach { row ->
            StatRow {
                row.forEach { r ->
                    val value = state.latest[r.metric]
                    Stat(r.label, value?.let { r.text(it.second) } ?: "–", unit = r.unit.takeIf { value != null }, color = r.colors.current)
                }
            }
        }
        val times = readings.filter { it.metric in state.latest && !(it.metric == Metric.HEART_RATE && state.heartRate != null) }.map { r -> "${r.label} ${momentText(state.latest.getValue(r.metric).first)}" }
        if (times.isNotEmpty()) Text(tr("Measured at: {0}", times.joinToString(" · ")), style = MaterialTheme.typography.bodySmall)
        if (state.heartRate == null && state.link == WatchState.Link.CONNECTED) {
            Text(tr("Waiting for live heart rate. Wear it snugly; the first value can take half a minute."), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** The time, or the day for a value that stands for one or is older. */
private fun momentText(ms: Long): String {
    val at = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    val wholeDay = at.toLocalTime() == java.time.LocalTime.MIDNIGHT
    return if (at.toLocalDate() == LocalDate.now()) { if (wholeDay) tr("today") else text(ms, tr("HH:mm")) } else text(ms, tr("d MMM"))
}

/** What the plugin's file lets the person choose, and the way out. */
@Composable
private fun SettingsCard(app: FitTrackApp, plugin: InstalledPlugin, onForget: () -> Unit) {
    val version by app.pluginAnswers.version.collectAsStateWithLifecycle()
    var typed by remember(version) { mutableStateOf(app.answersOf(plugin)) }
    FitCard {
        plugin.ui.settings.forEach { s ->
            PluginInput(plugin.pack, s, typed[s.key] ?: s.default) { answer ->
                typed = typed + (s.key to answer)
                if (s.number(answer) != null) app.pluginAnswers.set(plugin.id, s.key, answer)
            }
        }
        PluginSwitches(app, listOf(plugin.id))
        Text(tr("During a KinAttic workout, and while this page is open, it always measures continuously."), style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = onForget) { Text(tr("Forget this device"), color = FitColors.Warning, modifier = Modifier.findable(tr("Forget this device"))) }
    }
}

@Composable
private fun PairCard(plugin: InstalledPlugin, spec: WatchSpec, searching: Boolean, found: List<NearbyWatch>, error: String?, onSearch: () -> Unit, onCancel: () -> Unit, onPair: (NearbyWatch) -> Unit) {
    FitCard {
        Text(tr("Pair your {0}", plugin.label), style = MaterialTheme.typography.titleMedium)
        Text(plugin.pack.text(plugin.pack.description), style = MaterialTheme.typography.bodyMedium)
        spec.pairing.forEachIndexed { i, s -> Text("${i + 1}.  ${plugin.pack.text(s)}", style = MaterialTheme.typography.bodyMedium) }
        error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.Warning) }
        if (searching) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                CircularProgressIndicator(strokeWidth = 3.dp, modifier = Modifier.width(22.dp).height(22.dp))
                Text(tr("Searching…"), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = onCancel) { Text(tr("Stop")) }
            }
        } else Button(onClick = onSearch) { Text(tr("Search")) }
        found.forEach { w ->
            ListRow(
                FitIcons.Watch, plugin.color, w.name,
                if (w.held) tr("Another app on this phone holds it. Disconnect it there, then tap to pair.") else tr("Tap to pair"),
                onClick = { onPair(w) },
            )
        }
        plugin.device?.spec?.models?.takeIf { it.isNotEmpty() }?.let { models -> Text(tr("Made for: {0}", models.joinToString { plugin.pack.text(it) }), style = MaterialTheme.typography.bodySmall) }
    }
}

/** Whether it shows the phone's notifications, of which apps, and Android's permission for it. */
@Composable
private fun NotificationsCard(watch: Watch) {
    val context = LocalContext.current
    val n by watch.notify.collectAsStateWithLifecycle()
    // The person gives the access in Android's settings and comes back.
    var allowed by remember { mutableStateOf(PhoneNotifications.allowed(context)) }
    LifecycleResumeEffect(Unit) { allowed = PhoneNotifications.allowed(context); onPauseOrDispose { } }
    FitCard {
        Text(tr("Phone notifications"), style = MaterialTheme.typography.titleMedium)
        SettingToggle(
            tr("Show phone notifications"), n.on,
            detail = tr("Messages, e-mails and calls from the apps you choose appear on it. While this is on, it stays connected, also with KinAttic closed."),
        ) { watch.setNotify(it) }
        if (n.on && !allowed) {
            Text(tr("KinAttic needs Android's notification access for this."), style = MaterialTheme.typography.bodyMedium, color = FitColors.Warning)
            Button(onClick = { runCatching { context.startActivity(PhoneNotifications.settings(context)) } }) { Text(tr("Allow notification access")) }
            SettingNote(tr("If Android says this setting is restricted: open Android settings › Apps › KinAttic, tap ⋮ at the top right, choose Allow restricted settings, and try again."))
        }
        if (n.on) {
            Text(tr("Apps"), style = MaterialTheme.typography.titleSmall)
            if (n.apps.isEmpty()) SettingNote(tr("Apps show up here after their first notification. Until you pick some, all of them go to it."))
            else ChipRows {
                FilterChip(selected = n.chosen.isEmpty(), onClick = watch::notifyEveryApp, label = { Text(tr("All"), maxLines = 1) })
                n.apps.forEach { (app, name) -> FilterChip(selected = app in n.chosen, onClick = { watch.notifyToggle(app) }, label = { Text(name, maxLines = 1) }) }
            }
        }
    }
}

/** The app the plugin installs on the watch itself: which version it has, how far sending it is, and a button to send it again. */
@Composable
private fun WatchAppCard(state: WatchState, name: String, version: Int, onInstall: () -> Unit) {
    FitCard {
        Text(tr("Watch app"), style = MaterialTheme.typography.titleMedium)
        val part = state.appPart
        Text(
            when {
                part != null -> tr("Installing {0} on the watch: {1} %", name, (part * 100).toInt())
                state.appVersion == version -> tr("{0} is on the watch. Open it from the watch's app list during a workout.", name)
                state.appVersion != null -> tr("The watch has an older {0}. It gets the new one when it connects next.", name)
                else -> tr("{0} goes on the watch when it connects. Open it from the watch's app list during a workout.", name)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (part != null) LinearProgressIndicator(progress = { part }, modifier = Modifier.fillMaxWidth())
        state.appError?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = FitColors.Warning) }
        OutlinedButton(onClick = onInstall, enabled = part == null) { Text(tr("Install the watch app again")) }
    }
}

@Composable
private fun HelpCard(onCopy: () -> Unit) {
    FitCard(color = FitColors.CardRaised) {
        Text(tr("Something doesn't work?"), style = MaterialTheme.typography.titleMedium)
        Text(tr("Copy the connection log and send it to whoever helps you. It lists what the phone and the device said to each other lately, without your keys."), style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onCopy) { Text(tr("Copy connection log")) }
    }
}

private fun copyJournal(context: Context, watch: Watch) {
    context.getSystemService(ClipboardManager::class.java)
        .setPrimaryClip(ClipData.newPlainText("KinAttic", watch.journal.value.joinToString("\n").ifEmpty { "-" }))
}
