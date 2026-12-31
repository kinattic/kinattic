package app.fittrack.bikeride.android.ui

import app.fittrack.ui.PickableWorkout
import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.WorkoutDetails
import app.fittrack.ui.WorkoutPage
import app.fittrack.plugin.SessionRecord
import app.fittrack.ui.ForgetOutdoorWhenLeft
import app.fittrack.ui.ColorPair
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.bikeride.BikeRides
import app.fittrack.bikeride.BikeSnapshot
import app.fittrack.bikeride.BikeStatus
import app.fittrack.bikeride.CompletedBikeRide
import app.fittrack.bikeride.DistanceSource
import app.fittrack.bikeride.RideGoal
import app.fittrack.bikeride.android.BikeRideController
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import app.fittrack.ui.RouteTrace
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.BandHeartRateCard
import app.fittrack.ui.BandLiveNote
import app.fittrack.ui.BandMessage
import app.fittrack.ui.FeedSpacing
import app.fittrack.ui.FitCard
import app.fittrack.ui.ShareRouteDialog
import app.fittrack.ui.ShareRowButton
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.ListRow
import app.fittrack.ui.LocalCoverScreen
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.SettingHeading
import app.fittrack.ui.SettingNote
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.Tag
import java.text.DateFormat
import java.util.Date

/** Road green into the cycling blue, so outdoor rides read apart from trainer rides. */
/** Used by the Ride tab start card in outdoor mode. */
val OutdoorRideGradient: Brush = Brush.linearGradient(listOf(Color(0xFF00785F), Color(0xFF1B64C8)))
private val OutdoorGradient = Brush.linearGradient(listOf(Color(0xFF00785F), Color(0xFF1B64C8)))
private val OutdoorPair = ColorPair(light = Color(0xFF00735B), dark = Color(0xFF19C39C))
private val Outdoor: Color get() = OutdoorPair.current

/** How many finished rides the Ride tab shows. */
private const val RECENT = 3

private sealed interface OutdoorRoute {
    data object Home : OutdoorRoute
    data object Live : OutdoorRoute
    data object History : OutdoorRoute
    data class Detail(val id: String) : OutdoorRoute
}

private fun DistanceUnit.speedUnit() = if (this == DistanceUnit.KM) "km/h" else "mph"
private fun speed(kmh: Double?, unit: DistanceUnit): String =
    kmh?.let { "%.1f".format(I18n.locale, it / (unit.meters / 1000)) } ?: "–"

/**
 * What the Ride tab's start card needs from outdoor riding: live state, GPS, start actions, and the
 * pieces it places in its own layout (recent outdoor rides, outdoor settings).
 */
class OutdoorControls(
    val live: BikeSnapshot?,
    val gpsAccuracy: Float?,
    /** False when location is not allowed or turned off on the phone. */
    val canUseGps: Boolean,
    val unit: DistanceUnit,
    /** Outdoor on the start card: picked, or how the last ride was started. */
    val chosen: Boolean,
    /** Outdoor was picked by hand just now, which turns the GPS on. A remembered choice never does. */
    val gpsOn: Boolean,
    val choose: (outdoor: Boolean) -> Unit,
    val start: (RideGoal) -> Unit,
    /** To call when a ride is started on the trainer instead. */
    val startedIndoors: () -> Unit,
    val openLive: () -> Unit,
    /** Ids of the rides in [recent]. */
    val recentIds: List<String>,
    val delete: (id: String) -> Unit,
    /** Recent outdoor rides with a link to all of them. */
    val recent: @Composable () -> Unit,
    /** Outdoor toggles for the Ride settings sheet. */
    val settings: @Composable () -> Unit,
)

/**
 * Wraps the Ride tab: shows the outdoor ride in progress, its summary, the outdoor ride history,
 * or else [home] (the tab's own content), which gets [OutdoorControls] for its start card.
 */
@Composable
fun OutdoorRideHost(
    plugin: BikeRidePlugin,
    useMiles: Boolean,
    onShareGpx: (CompletedBikeRide) -> Unit,
    home: @Composable (outdoor: OutdoorControls) -> Unit,
) {
    val c = plugin.controller
    val active by c.active.collectAsStateWithLifecycle()
    val finished by c.lastFinished.collectAsStateWithLifecycle()
    val history by c.history.collectAsStateWithLifecycle()
    val devices by c.sensorDevices.collectAsStateWithLifecycle()
    val gps by c.gpsAccuracy.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()
    val unit = if (useMiles) DistanceUnit.MILE else DistanceUnit.KM
    var route by remember { mutableStateOf<OutdoorRoute>(if (active != null) OutdoorRoute.Live else OutdoorRoute.Home) }

    /** The ride whose route is about to be shared. */
    var sharing by remember { mutableStateOf<CompletedBikeRide?>(null) }
    sharing?.let { r -> ShareRouteDialog(trData(r.name), onShare = { onShareGpx(r) }, onDismiss = { sharing = null }) }

    var chosen by remember { mutableStateOf(c.lastOutdoor) }
    var picked by remember { mutableStateOf(false) }
    val forget = { chosen = c.lastOutdoor; picked = false }
    ForgetOutdoorWhenLeft(forget)

    var pendingGoal by remember { mutableStateOf<RideGoal?>(null) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pendingGoal?.let { c.start(unit, it); route = OutdoorRoute.Live; forget() }
        pendingGoal = null
    }
    val start = { goal: RideGoal ->
        pendingGoal = goal
        permissions.launch(
            buildList {
                add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
            }.toTypedArray(),
        )
    }

    // GPS drains the battery: it comes on once Outdoor is picked, so a fix is ready at the start.
    val warmUp = picked && chosen && route == OutdoorRoute.Home && active == null
    LifecycleStartEffect(warmUp) {
        c.warmUpGps(warmUp)
        onStopOrDispose { c.warmUpGps(false) }
    }

    val done = finished
    val live = active
    when {
        done != null -> Screen {
            BackHandler { c.clearSummary(); route = OutdoorRoute.Home }
            WorkoutPage(done.recordId, finished = true) { c.clearSummary(); route = OutdoorRoute.Home }
        }
        live != null && route == OutdoorRoute.Live -> Screen {
            BackHandler { route = OutdoorRoute.Home }
            LaunchedEffect(Unit) { c.ensureService() }
            if (settings.keepScreenOn) KeepScreenOn()
            LiveRideScreen(c, live, devices, onMinimize = { route = OutdoorRoute.Home })
        }
        route == OutdoorRoute.History -> Screen {
            BackHandler { route = OutdoorRoute.Home }
            PickWorkouts(history.map { it.id }, onDelete = { it.forEach(c::deleteRide) }) {
                LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(FeedSpacing)) {
                    item { ScreenHeader(tr("Outdoor rides"), eyebrow = tr("{0} rides", history.size)) }
                    items(history, key = { it.id }) { r -> OutdoorRideRow(r, unit, onShare = { sharing = r }) { route = OutdoorRoute.Detail(r.id) } }
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
        route is OutdoorRoute.Detail -> Screen {
            val r = history.firstOrNull { it.id == (route as OutdoorRoute.Detail).id }
            BackHandler { c.clearSummary(); route = OutdoorRoute.History }
            if (r == null) LaunchedEffect(Unit) { route = OutdoorRoute.Home }
            else WorkoutPage(r.recordId) { c.clearSummary(); route = OutdoorRoute.History }
        }
        else -> home(
            OutdoorControls(
                live = live, gpsAccuracy = gps, canUseGps = c.canUseGps(), unit = unit,
                chosen = chosen, gpsOn = picked && chosen, choose = { chosen = it; picked = true },
                start = start,
                startedIndoors = { c.lastOutdoor = false },
                openLive = { route = OutdoorRoute.Live },
                recentIds = history.take(RECENT).map { it.id },
                delete = c::deleteRide,
                recent = {
                    Column(verticalArrangement = Arrangement.spacedBy(FeedSpacing)) {
                        SectionTitle(tr("Recent outdoor rides"), action = tr("All ({0})", history.size), onAction = { route = OutdoorRoute.History })
                        history.take(RECENT).forEach { r -> OutdoorRideRow(r, unit, onShare = { sharing = r }) { route = OutdoorRoute.Detail(r.id) } }
                    }
                },
                settings = { OutdoorSettings(c) },
            ),
        )
    }
}

@Composable
private fun Screen(content: @Composable () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = FitColors.Background) { Column { content() } }
}

@Composable
private fun KeepScreenOn() {
    val view = LocalView.current
    LifecycleStartEffect(view) {
        view.keepScreenOn = true
        onStopOrDispose { view.keepScreenOn = false }
    }
}

@Composable
private fun OutdoorRideRow(r: CompletedBikeRide, unit: DistanceUnit, onShare: () -> Unit, onClick: () -> Unit) {
    val date = remember(r.startMs) { DateFormat.getDateInstance(DateFormat.MEDIUM, I18n.locale).format(Date(r.startMs)) }
    PickableWorkout(r.id, trData(r.name)) {
        FitCard(padding = 16.dp, onClick = onClick) {
            ListRow(
                icon = FitIcons.Route, color = Outdoor,
                title = trData(r.name),
                subtitleLines = 2,
                subtitle = "$date\n${Format.clock(r.movingS)} · ${speed(r.avgSpeedKmh, unit)} ${unit.speedUnit()}",
                trailing = "${Format.distance(r.distanceM, unit)} ${unit.short}",
                action = if (r.track.isNotEmpty()) ({ ShareRowButton(onShare) }) else null,
            )
        }
    }
}

/** The ride in progress: big speed, distance and time, live sensors, route and controls. */
@Composable
private fun LiveRideScreen(c: BikeRideController, s: BikeSnapshot, devices: List<SensorDevice>, onMinimize: () -> Unit) {
    val unit = s.unit
    val route by c.route.collectAsStateWithLifecycle()
    var confirmEnd by remember { mutableStateOf(false) }
    var tooShort by remember { mutableStateOf(false) }
    val cover = LocalCoverScreen.current

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (cover) 10.dp else 16.dp),
        verticalArrangement = Arrangement.spacedBy(if (cover) 6.dp else 12.dp),
    ) {
        Row(Modifier.padding(top = if (cover) 4.dp else 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            StatusTag(s, c.canUseGps())
        }

        // Speed is what a rider glances at: biggest number on the screen.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(speed(s.speedKmh, unit), fontSize = if (cover) 64.sp else 92.sp, fontWeight = FontWeight.Black, color = FitColors.TextPrimary, lineHeight = if (cover) 66.sp else 94.sp)
            Text(unit.speedUnit().uppercase(), style = EyebrowStyle, color = FitColors.TextSecondary)
        }

        FitCard(padding = if (cover) 12.dp else 16.dp) {
            StatRow {
                Stat(tr("Distance"), Format.distance(s.distanceM, unit), unit = unit.short, valueSize = if (cover) 22.sp else 28.sp)
                Stat(tr("Time"), Format.clock(s.movingS), valueSize = if (cover) 22.sp else 28.sp)
            }
            StatRow {
                Stat(tr("Heart rate"), s.heartRate?.toString() ?: "–", unit = "bpm", valueSize = 20.sp, color = if (s.heartRate != null) FitColors.Strength else FitColors.TextPrimary)
                Stat(tr("Power"), s.powerW?.toString() ?: "–", unit = "W", valueSize = 20.sp, color = if (s.powerW != null) FitColors.Cycling else FitColors.TextPrimary)
                Stat(tr("Cadence"), s.cadence?.toString() ?: "–", unit = "rpm", valueSize = 20.sp)
            }
            if (!cover) {
                StatRow {
                    Stat(tr("Avg speed"), speed(s.avgSpeedKmh, unit), unit = unit.speedUnit(), valueSize = 20.sp)
                    Stat(tr("Max speed"), speed(s.maxSpeedKmh, unit), unit = unit.speedUnit(), valueSize = 20.sp)
                    Stat(tr("Elev gain"), "${s.elevGainM.toInt()}", unit = "m", valueSize = 20.sp)
                }
                val off = devices.filter { !it.connected }
                val on = devices.filter { it.connected }
                when {
                    devices.none { SensorKind.HEART_RATE in it.kinds } -> Text(
                        tr("No heart rate strap paired. If your band synced to Health Connect, its heart rate is added when you finish."),
                        style = MaterialTheme.typography.bodySmall,
                    )
                    off.isNotEmpty() -> Text(tr("Connecting to {0}…", off.joinToString { it.name }), style = MaterialTheme.typography.bodySmall)
                }
                if (on.isNotEmpty()) Text(tr("Recording: {0}", on.joinToString { it.name }), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                BandLiveNote(devices, s.heartRate != null)
                if (s.onWheelSensor) Text(tr("No GPS: distance from your speed sensor."), style = MaterialTheme.typography.bodySmall, color = FitColors.Warning)
            }
        }

        s.goalProgress?.let { p ->
            FitCard(padding = if (cover) 10.dp else 16.dp) {
                Row {
                    Text(tr("Goal: {0}", app.fittrack.bikeride.describe(s.goal, unit) ?: ""), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = Outdoor)
                }
                app.fittrack.ui.BarProgress(p, Outdoor)
            }
        }

        if (!cover) RouteTrace(route, height = 180.dp, color = Outdoor)

        if (!cover && s.splits.isNotEmpty()) FitCard(padding = 16.dp) {
            Text(tr("Splits"), style = MaterialTheme.typography.titleMedium)
            s.splits.takeLast(4).forEach { SplitLine(it.index, it.distanceM, it.durationS, it.speedKmh, it.avgHr, unit) }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val h = if (cover) 48.dp else 56.dp
            if (s.status == BikeStatus.PAUSED) {
                Button(
                    onClick = { c.resume() }, modifier = Modifier.weight(1.4f).height(h),
                    colors = ButtonDefaults.buttonColors(containerColor = Outdoor, contentColor = FitColors.OnAccent),
                ) { Text(tr("Resume"), fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { confirmEnd = true }, modifier = Modifier.weight(1f).height(h),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Energy),
                ) { Text(tr("Finish"), fontWeight = FontWeight.Bold) }
            } else {
                Button(
                    onClick = { c.pause() }, modifier = Modifier.weight(1f).height(h),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.TextPrimary, contentColor = FitColors.Background),
                ) { Text(tr("Pause"), fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(if (cover) 8.dp else 24.dp))
    }

    if (confirmEnd) AlertDialog(
        onDismissRequest = { confirmEnd = false },
        containerColor = FitColors.Card,
        title = { Text(tr("Finish ride?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(tr("Save this ride with its route, splits and sensor data."), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = { confirmEnd = false; c.discard(); onMinimize() }) { Text(tr("Discard ride"), color = FitColors.Energy) }
            }
        },
        confirmButton = {
            Button(
                onClick = { confirmEnd = false; if (!c.finish()) tooShort = true },
                colors = ButtonDefaults.buttonColors(containerColor = Outdoor, contentColor = FitColors.OnAccent),
            ) { Text(tr("Save ride")) }
        },
        dismissButton = { TextButton(onClick = { confirmEnd = false }) { Text(tr("Keep going")) } },
    )
    if (tooShort) AlertDialog(
        onDismissRequest = { tooShort = false },
        containerColor = FitColors.Card,
        title = { Text(tr("Ride not saved")) },
        text = { Text(tr("It was shorter than 10 seconds.")) },
        confirmButton = { TextButton(onClick = { tooShort = false; onMinimize() }) { Text("OK") } },
    )
}

@Composable
private fun StatusTag(s: BikeSnapshot, canUseGps: Boolean) {
    when (s.status) {
        BikeStatus.PAUSED -> Tag(tr("Paused"), FitColors.Warning, filled = true)
        BikeStatus.AUTO_PAUSED -> Tag(tr("Auto-paused"), FitColors.Warning)
        BikeStatus.RIDING -> when {
            s.hasGpsFix -> Tag(tr("GPS {0} m", s.gpsAccuracyM?.toInt() ?: ""), Outdoor)
            s.onWheelSensor -> Tag(tr("Speed sensor"), Outdoor)
            !canUseGps -> Tag(tr("GPS off"), FitColors.Warning)
            else -> Tag(tr("Searching GPS"), FitColors.Warning)
        }
    }
}

@Composable
private fun SplitLine(index: Int, distanceM: Double, durationS: Double, speedKmh: Double, avgHr: Int?, unit: DistanceUnit) {
    Row {
        Text("${Format.distance(distanceM * index, unit).trimEnd('0').trimEnd('.', ',')} ${unit.short}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            "${Format.clock(durationS.toLong())} · ${speed(speedKmh, unit)} ${unit.speedUnit()}" + (avgHr?.let { " · ♥ $it" } ?: ""),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}

/** What outdoor riding adds to the page of a finished ride: where the distance is from, the splits and the band heart rate lookup. */
@Composable
fun outdoorRideDetails(c: BikeRideController, session: SessionRecord, useMiles: Boolean, onShare: (CompletedBikeRide) -> Unit, onOpenBand: () -> Unit): WorkoutDetails? {
    val history by c.history.collectAsStateWithLifecycle()
    val message = c.recordings?.message?.collectAsStateWithLifecycle()?.value
    val r = remember(history, session.id) { history.firstOrNull { it.recordId == session.id } } ?: return null
    val unit = if (useMiles) DistanceUnit.MILE else DistanceUnit.KM
    val bandMessage = message?.takeIf { it.workoutId == r.id }?.text
    return WorkoutDetails(
        measured = when (r.distanceSource) {
            DistanceSource.GPS -> emptyList()
            DistanceSource.WHEEL_SENSOR -> listOf(tr("Distance from speed sensor"))
            DistanceSource.GPS_AND_WHEEL -> listOf(tr("Distance from GPS and speed sensor"))
        },
        share = if (r.track.isNotEmpty()) ({ onShare(r) }) else null,
        notice = when {
            BikeRides.needsHeartRate(r) -> ({ BandHeartRateCard(bandMessage, Outdoor, onFetch = { c.recordings?.look(r.id) }, onOpenBand = onOpenBand) })
            bandMessage != null -> ({ BandMessage(bandMessage) })
            else -> null
        },
        cards = if (r.splits.isEmpty()) emptyList() else listOf {
            FitCard(padding = 16.dp) {
                Text(tr("Splits"), style = MaterialTheme.typography.titleSmall)
                r.splits.forEach { SplitLine(it.index, if (it.index == r.splits.size) r.distanceM / it.index else it.distanceM, it.durationS, it.speedKmh, it.avgHr, unit) }
            }
        },
    )
}

/** Outdoor ride toggles, shown in the Ride settings sheet. */
@Composable
private fun OutdoorSettings(c: BikeRideController) {
    val s by c.settings.collectAsStateWithLifecycle()
    SettingHeading(tr("Outdoor rides"))
    SettingToggle(tr("Auto-pause when you stop"), s.autoPause) { c.updateSettings(s.copy(autoPause = it)) }
    SettingToggle(tr("Voice cues every 5 km / 5 mi"), s.voice) { c.updateSettings(s.copy(voice = it)) }
    SettingToggle(tr("Keep the screen on while riding"), s.keepScreenOn) { c.updateSettings(s.copy(keepScreenOn = it)) }
    SettingNote(tr("Heart rate straps, power meters and speed/cadence sensors are paired once under Devices and record on every ride. A band that can broadcast heart rate over Bluetooth pairs there too; otherwise its heart rate comes from Health Connect after the ride."))
}
