package app.fittrack.phone.android.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.health.connect.client.PermissionController
import app.fittrack.insights.Records
import app.fittrack.phone.android.HealthConnectSteps
import app.fittrack.phone.android.PhonePlugin
import app.fittrack.phone.android.PhoneState
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Metric
import app.fittrack.plugin.Record
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.tr
import app.fittrack.shared.android.StepSource
import app.fittrack.ui.BandWorkoutsCard
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.ListRow
import app.fittrack.ui.LocalDeleteWorkout
import app.fittrack.ui.LocalWorkoutCharts
import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.ScrollToWanted
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.recentBandWorkouts
import app.fittrack.ui.rememberFeedState
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val dayFmt = DateTimeFormatter.ofPattern(tr("EEE d MMM"), I18n.locale)
private fun Number.thousands() = String.format(I18n.locale, "%,d", toLong())

/** The phone as a step counter: what it counted, the walks it found, and its switch ([hostSettings]). */
@Composable
fun PhoneScreen(plugin: PhonePlugin, records: StateFlow<List<Record>>, hostSettings: @Composable () -> Unit) {
    val context = LocalContext.current
    val state by plugin.controller.state.collectAsStateWithLifecycle()
    val all by records.collectAsStateWithLifecycle()
    val days = remember(all) { recentDays(all) }
    val walks = remember(all) { recentBandWorkouts(all, PhonePlugin.ID) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        plugin.permissionAnswered()
        // After two refusals Android no longer asks: then only the app's page in its settings is left.
        if (!granted) runCatching { context.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val askHealthConnect = rememberLauncherForActivityResult(remember { PermissionController.createRequestPermissionResultContract() }) { granted ->
        plugin.permissionAnswered()
        // Here too it stops asking after two refusals.
        if (granted.isEmpty()) runCatching { context.startActivity(Intent("android.health.connect.action.HEALTH_HOME_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    val openWalk = LocalWorkoutCharts.current
    val delete = LocalDeleteWorkout.current
    val feed = rememberFeedState("phone")
    ScrollToWanted(PhonePlugin.ID, feed.list)
    PickWorkouts(walks.map { it.id }, onDelete = { ids -> walks.filter { it.id in ids }.forEach { delete?.invoke(it) } }) {
        ReorderableFeed(feed, Modifier.fillMaxSize()) {
            fixed { ScreenHeader(tr("Phone steps and walks"), eyebrow = tr("PHONE")) }
            card("status") { StatusCard(state) { if (state.canRecord) askHealthConnect.launch(setOf(HealthConnectSteps.PERMISSION)) else StepSource.permission?.let(ask::launch) } }
            card("switch") { FitCard(padding = 16.dp) { hostSettings() } }
            card("how", tr("How it works")) {
                FitCard {
                    Text(tr("With and without your watch"), style = MaterialTheme.typography.titleMedium)
                    Text(tr("Walks of ten minutes or more are found by themselves. Distance and calories are worked out from your steps, height and weight."), style = MaterialTheme.typography.bodySmall)
                    Text(tr("Nothing counts twice: when your watch, or a workout you started here, covers the same time, that one counts and the phone's walk does not. If the watch syncs later, it takes over then."), style = MaterialTheme.typography.bodySmall)
                    Text(tr("No GPS is used. For a walk with a route, start Walk on the Run tab."), style = MaterialTheme.typography.bodySmall)
                }
            }
            if (days.isNotEmpty()) section("days", tr("Days")) {
                item { SectionTitle(tr("Last 7 days")) }
                item {
                    FitCard {
                        days.forEach { d ->
                            ListRow(
                                FitIcons.Steps, FitColors.Vitals, d.date.format(dayFmt),
                                d.together?.let { tr("{0} together with your watch", it.thousands()) } ?: String.format(I18n.locale, "%.1f km", d.km),
                                trailing = tr("{0} steps", d.steps.thousands()),
                            )
                        }
                    }
                }
            }
            if (walks.isNotEmpty()) section("walks", tr("Walks")) {
                item { SectionTitle(tr("Walks the phone found")) }
                item { BandWorkoutsCard(walks, partOf = { Records.countedInstead(it, all) }, onOpen = { openWalk?.invoke(it.id) }) }
            }
        }
    }
}

@Composable
private fun StatusCard(state: PhoneState, onAllow: () -> Unit) = HeroCard(FitColors.gradient(FitColors.Vitals)) {
    val (title, body) = when {
        !state.hasCounter -> tr("No step counter") to tr("This phone has no step counter, so it can't notice your walks.")
        state.on && !state.allowed -> tr("Count steps with this phone") to
            if (state.canRecord) tr("Allow KinAttic to read your steps in Health Connect. Then the phone counts for you, also with the app closed.")
            else tr("Android asks once whether KinAttic may see your physical activity. This phone can't write its steps down by itself, so KinAttic looks at the step counter about every 15 minutes.")
        state.counting -> tr("{0} steps today", state.stepsToday.thousands()) to when {
            state.records -> tr("The phone counts in the background and keeps the steps in Health Connect, also with the app closed. They come in when you open KinAttic.")
            state.canRecord -> tr("KinAttic looks at the step counter about every 15 minutes, so walks are less exact. Allow steps in Health Connect and the phone counts all the time.")
            else -> tr("KinAttic looks at the step counter about every 15 minutes, so walks are less exact. Counting all the time needs Android 14 or newer with its latest updates.")
        }
        else -> tr("Turned off") to tr("The phone is not counting. What it counted before stays.")
    }
    Text(title, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
    Text(body, style = MaterialTheme.typography.bodyMedium, color = Color.White)
    if (state.hasCounter && state.on && (!state.allowed || state.canRecord && !state.records)) Button(onClick = onAllow, colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black), modifier = Modifier.padding(top = 4.dp)) { Text(tr("Allow")) }
}

private class PhoneDay(val date: LocalDate, val steps: Double, val km: Double, val together: Double?)

private fun recentDays(all: List<Record>): List<PhoneDay> {
    val mine = all.filterIsInstance<SampleRecord>().filter { it.provenance.pluginId == PhonePlugin.ID }
        .groupBy { Instant.ofEpochMilli(it.timeEpochMs).atZone(ZoneId.systemDefault()).toLocalDate() }
    val today = LocalDate.now(ZoneId.systemDefault())
    return (0L until 7L).map { today.minusDays(it) }.mapNotNull { d ->
        val by = mine[d].orEmpty().associate { it.metric to it.value }
        by[Metric.STEPS]?.let { PhoneDay(d, it, (by[Metric.DISTANCE] ?: 0.0) / 1000, by[Metric.STEPS_TOGETHER]) }
    }
}
