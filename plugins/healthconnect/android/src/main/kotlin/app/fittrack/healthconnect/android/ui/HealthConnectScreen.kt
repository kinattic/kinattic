package app.fittrack.healthconnect.android.ui

import app.fittrack.ui.LocalDeleteWorkout
import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.findable
import app.fittrack.ui.ScrollToWanted
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.FitAccents
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import app.fittrack.shared.health.HealthImport
import app.fittrack.insights.Records
import app.fittrack.shared.health.WorkoutTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.healthconnect.android.HcState
import app.fittrack.healthconnect.android.HealthConnectController
import app.fittrack.healthconnect.android.HealthConnectPlugin
import app.fittrack.healthconnect.android.HealthConnectReader
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.ui.BandDaysCard
import app.fittrack.ui.BandWorkoutsCard
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.WorkoutDetails
import app.fittrack.ui.WorkoutPage
import app.fittrack.ui.bandWorkoutDetails
import app.fittrack.ui.recentBandDays
import app.fittrack.ui.recentBandWorkouts
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val whenFmt = DateTimeFormatter.ofPattern(tr("EEE d MMM, HH:mm"), I18n.locale)
private fun zone() = ZoneId.systemDefault()
private fun fmtWhen(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone()).format(whenFmt)

/** A band KinAttic can talk to itself, by the name of its plugin. */
class DirectBand(val name: String, val onOpen: () -> Unit)

/**
 * Health Connect: connection state, Gadgetbridge setup for a Huawei band, and what came in. With [on] false the
 * person disconnected it: then it shows what came in before, and [onConnect] turns it on again.
 */
@Composable
fun HealthConnectScreen(controller: HealthConnectController, records: StateFlow<List<Record>>, directBands: List<DirectBand>, on: Boolean, onConnect: () -> Unit, onDisconnect: () -> Unit) {
    val context = LocalContext.current
    val actual by controller.state.collectAsStateWithLifecycle()
    // Android still allows what it did before, but to the person it is not connected.
    val state = if (on) actual else actual.copy(granted = emptySet(), syncing = false, error = null)
    val all by records.collectAsStateWithLifecycle()
    val days = remember(all) { recentBandDays(all, HealthConnectPlugin.ID) }
    val workouts = remember(all) { recentBandWorkouts(all, HealthConnectPlugin.ID) }
    // Workouts recorded in KinAttic itself, which a band workout can belong to.
    val direct = remember(all) { Records.directWorkouts(all) }
    val permissions = rememberLauncherForActivityResult(controller.permissionContract) { controller.onPermissionsResult() }
    // "Allow more": Health Connect stops showing its permission screen after two refusals and
    // never grants routes from it, so whatever is still off is switched on in its KinAttic page.
    val allowMore = rememberLauncherForActivityResult(controller.permissionContract) { granted ->
        controller.onPermissionsResult()
        if (!granted.containsAll(HealthConnectReader.PERMISSIONS) || HealthConnectReader.READ_EXERCISE_ROUTES in HealthConnectReader.ALL_PERMISSIONS - granted - state.granted) {
            context.open(controller.managePermissionsIntent(), *controller.settingsFallbacks().toTypedArray())
        }
    }
    val live by controller.bandLive.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { controller.onForeground() }

    // A workout opened from the list, on the page the app has for every workout.
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    openId?.let { id ->
        BackHandler { openId = null }
        WorkoutPage(id) { openId = null }
        return
    }

    val feed = rememberFeedState("healthconnect")
    ScrollToWanted(HealthConnectPlugin.ID, feed.list)
    val delete = LocalDeleteWorkout.current
    PickWorkouts(workouts.map { it.id }, onDelete = { ids -> workouts.filter { it.id in ids }.forEach { delete?.invoke(it) } }) {
        ReorderableFeed(feed, Modifier.fillMaxSize()) {
            fixed { ScreenHeader(tr("Band & watch"), eyebrow = tr("HEALTH CONNECT")) }
            card("status") {
                StatusCard(
                    state,
                    disconnected = !on && actual.connected,
                    onConnect = {
                        onConnect()
                        if (actual.connected) controller.onPermissionsResult()
                        else runCatching { permissions.launch(HealthConnectReader.PERMISSIONS) }.onFailure { context.open(controller.settingsIntent(), *controller.settingsFallbacks().toTypedArray()) }
                    },
                    onDisconnect = onDisconnect,
                    onSync = controller::syncNow,
                    onInstall = { context.open(controller.installIntent()) },
                    onSettings = { context.open(controller.settingsIntent(), *controller.settingsFallbacks().toTypedArray()) },
                )
            }
            if (state.connected && state.missing.isNotEmpty()) card("missing") {
                FitCard(color = FitColors.CardRaised) {
                    Text(tr("Some data is switched off"), style = MaterialTheme.typography.titleMedium)
                    Text(tr("KinAttic can't read: {0}.", state.missing.joinToString { permissionLabel(it) }), style = MaterialTheme.typography.bodySmall)
                    if (state.routesMissing) Text(
                        tr("Android only lets you turn on workout routes by hand: in Health Connect, open App permissions › KinAttic › Exercise routes and choose Allow all."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = {
                        if (state.missingRequestable.isNotEmpty()) runCatching { allowMore.launch(HealthConnectReader.PERMISSIONS) }.onFailure { context.open(controller.managePermissionsIntent(), *controller.settingsFallbacks().toTypedArray()) }
                        else context.open(controller.managePermissionsIntent(), *controller.settingsFallbacks().toTypedArray())
                    }) { Text(tr("Allow more")) }
                }
            }
            live?.let { b -> card("live") { BandLiveCard(b) } }
            val hrAllowed = HealthConnectReader.kindPermission(app.fittrack.shared.health.HealthKind.HEART_RATE) in state.granted
            if (state.connected && hrAllowed && live != null && live?.heartRate == null) card("noHeartRate") { NoHeartRateCard(onOpenHealthConnect = { context.open(controller.settingsIntent(), *controller.settingsFallbacks().toTypedArray()) }) }
            directBands.forEach { band ->
                card("direct.${band.name}") {
                    FitCard(onClick = band.onOpen) {
                        Text(band.name, style = MaterialTheme.typography.titleMedium)
                        Text(tr("If this is what you wear: KinAttic can talk to it itself, with live heart rate during workouts. Tap to set it up."), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
            if (days.isNotEmpty()) section("days", tr("Days")) {
                item { SectionTitle(tr("Last 7 days")) }
                item { BandDaysCard(days) }
            }
            if (workouts.isNotEmpty()) section("workouts", tr("Workouts")) {
                item { SectionTitle(tr("Workouts from Health Connect")) }
                item { BandWorkoutsCard(workouts, partOf = { Records.linkedTo(it, direct) }, onOpen = { openId = it.id }) }
            }
            if (on) card("note", tr("Note")) {
                Text(
                    tr("KinAttic only reads from Health Connect and keeps the copy on this phone. It checks for new data each time you open the app."),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

/** Shown when Health Connect holds no heart rate from the last day: what to check, in order. */
@Composable
private fun NoHeartRateCard(onOpenHealthConnect: () -> Unit) {
    FitCard(color = FitColors.CardRaised) {
        Text(tr("No heart rate from the band yet"), style = MaterialTheme.typography.titleMedium)
        Text(tr("Health Connect has no heart rate from the last 24 hours. Steps can sync without it. Check these, then tap Sync now:"), style = MaterialTheme.typography.bodySmall)
        val checks = listOf(
            tr("The band measures it: turn on all-day heart rate measuring in your band's app."),
            tr("The app may write it: in Health Connect, open App permissions, choose your band's app and allow Heart rate (and Resting heart rate)."),
            tr("Wear the band for a while and let it sync. Measurements from before measuring was on can't be recovered."),
        )
        checks.forEachIndexed { i, c -> Text("${i + 1}.  $c", style = MaterialTheme.typography.bodyMedium) }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onOpenHealthConnect) { Text(tr("Open Health Connect")) }
        }
    }
}

@Composable
private fun BandLiveCard(b: app.fittrack.healthconnect.android.BandLive) {
    FitCard {
        Text(tr("Latest from the band"), style = MaterialTheme.typography.titleMedium)
        app.fittrack.ui.StatRow {
            app.fittrack.ui.Stat(tr("Heart rate"), b.heartRate?.roundToInt()?.toString() ?: "–", unit = "bpm", color = FitColors.Strength)
            app.fittrack.ui.Stat(tr("Blood oxygen"), b.oxygenPct?.roundToInt()?.toString() ?: "–", unit = "%", color = FitColors.Vitals)
        }
        val times = listOfNotNull(
            b.heartRateEpochMs?.let { tr("heart rate {0}", fmtWhen(it).substringAfter(", ")) },
            b.oxygenEpochMs?.let { tr("blood oxygen {0}", fmtWhen(it).substringAfter(", ")) },
        )
        if (times.isNotEmpty()) Text(tr("Measured at: {0}", times.joinToString(" · ")), style = MaterialTheme.typography.bodySmall)
        Text(
            tr("The band hands over its data when it syncs, so this lags behind."),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun StatusCard(state: HcState, disconnected: Boolean, onConnect: () -> Unit, onDisconnect: () -> Unit, onSync: () -> Unit, onInstall: () -> Unit, onSettings: () -> Unit) {
    HeroCard(FitColors.VitalsGradient, Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Watch, Color.White, filled = true)
            Spacer(Modifier.width(12.dp))
            Text(
                when {
                    state.syncing -> tr("SYNCING")
                    state.connected -> tr("CONNECTED")
                    state.availability == HcState.Availability.CHECKING -> tr("CHECKING")
                    else -> tr("NOT CONNECTED")
                },
                style = EyebrowStyle, color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.weight(1f))
            if (state.syncing) CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.width(22.dp).height(22.dp))
        }
        val (title, body) = when (state.availability) {
            HcState.Availability.CHECKING -> tr("Health Connect") to tr("Checking…")
            HcState.Availability.UNSUPPORTED -> tr("Not available") to tr("This phone doesn't support Health Connect (it needs Android 9 or newer).")
            HcState.Availability.NOT_INSTALLED -> tr("Install Health Connect") to tr("On Android 13 and older Health Connect is a free app from Google Play.")
            HcState.Availability.UPDATE_REQUIRED -> tr("Update Health Connect") to tr("Your Health Connect app is too old for KinAttic.")
            HcState.Availability.AVAILABLE -> if (state.connected) {
                tr("Health Connect") to (state.lastSyncEpochMs?.let { tr("Last synced {0}", fmtWhen(it)) + (state.lastResult?.let { r -> " · $r" } ?: "") } ?: tr("Not synced yet"))
            } else if (disconnected) {
                tr("Health Connect") to tr("Disconnected, so nothing new comes in. What it brought in before stays in your history.")
            } else {
                tr("Connect Health Connect") to tr("Allow KinAttic to read steps, heart rate, sleep, workouts and weight that your band or other apps saved.")
            }
        }
        Text(title, fontSize = 26.sp, fontWeight = FontWeight.Black, color = Color.White)
        Text(body, style = MaterialTheme.typography.bodyMedium, color = Color.White)
        state.error?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitAccents.Warning.dark) }
        val white = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (state.availability) {
                HcState.Availability.NOT_INSTALLED, HcState.Availability.UPDATE_REQUIRED ->
                    Button(onClick = onInstall, colors = white) { Text(if (state.availability == HcState.Availability.NOT_INSTALLED) tr("Install") else tr("Update")) }
                HcState.Availability.AVAILABLE -> {
                    if (state.connected) Button(onClick = onSync, enabled = !state.syncing, colors = white) { Text(tr("Sync now")) }
                    else Button(onClick = onConnect, colors = white) { Text(tr("Connect")) }
                    TextButton(onClick = onSettings) { Text(tr("Health Connect settings"), color = Color.White, modifier = Modifier.findable(tr("Health Connect settings"))) }
                    if (state.connected) TextButton(onClick = onDisconnect) { Text(tr("Disconnect"), color = Color.White, modifier = Modifier.findable(tr("Disconnect"))) }
                }
                else -> {}
            }
        }
    }
}

/** What the page of a workout from Health Connect says beyond its numbers. */
@Composable
fun healthConnectDetails(controller: HealthConnectController, session: SessionRecord, all: List<Record>): WorkoutDetails {
    val direct = remember(all) { Records.directWorkouts(all) }
    var trackVersion by remember { mutableIntStateOf(0) }
    val hcId = HealthImport.exerciseId(session.id)
    val routeAsk = rememberLauncherForActivityResult(controller.routeContract) { route ->
        if (hcId != null) controller.onRouteResult(hcId, route)
        trackVersion++
    }
    // Read again after the route was allowed (the file is written in the background).
    val track by produceState<WorkoutTrack?>(null, hcId, trackVersion, all) {
        value = withContext(Dispatchers.IO) { hcId?.let { controller.tracks.load(it) } }
    }
    val needsConsent = session.tags[HealthImport.TAG_TRACK] == HealthImport.TRACK_CONSENT && track?.hasRoute != true
    return bandWorkoutDetails(
        session, Records.linkedTo(session, direct), direct,
        onLink = { target -> controller.linkWorkout(session.id, target) },
        onAllowRoute = if (needsConsent && hcId != null) ({ runCatching { routeAsk.launch(hcId) } }) else null,
        recordedBy = tr("Recorded by {0} and synced through Health Connect.", sourceName(session.tags[HealthImport.TAG_SOURCE])),
        version = track,
    )
}

private fun sourceName(pkg: String?): String = when (pkg) {
    "nodomain.freeyourgadget.gadgetbridge", "nodomain.freeyourgadget.gadgetbridge.nightly" -> "Gadgetbridge"
    null, "" -> tr("another app")
    else -> pkg
}

private fun permissionLabel(p: String): String = when (p.substringAfterLast("READ_")) {
    "STEPS" -> tr("steps")
    "DISTANCE" -> tr("distance")
    "HEART_RATE" -> tr("heart rate")
    "RESTING_HEART_RATE" -> tr("resting heart rate")
    "OXYGEN_SATURATION" -> tr("blood oxygen")
    "SLEEP" -> tr("sleep")
    "EXERCISE" -> tr("workouts")
    "EXERCISE_ROUTES" -> tr("workout routes")
    "ACTIVE_CALORIES_BURNED" -> tr("active calories")
    "WEIGHT" -> tr("weight")
    "BODY_FAT" -> tr("body fat")
    else -> p.substringAfterLast('.').lowercase()
}

private fun Context.open(intent: Intent, vararg fallbacks: Intent) {
    // Any refusal (no such screen, or a SecurityException from a protected one) moves on to the
    // next screen instead of crashing the app.
    for (i in listOf(intent) + fallbacks) {
        val ok = runCatching { startActivity(Intent(i).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
        if (ok) return
    }
    if (intent.data?.scheme == "market") {
        val web = Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://play.google.com/store/apps/details?id=${HealthConnectController.PROVIDER}"))
        if (runCatching { startActivity(web.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess) return
    }
    Toast.makeText(this, tr("Couldn't open that screen on this phone"), Toast.LENGTH_SHORT).show()
}
