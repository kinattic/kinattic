package app.fittrack.app.ui

import app.fittrack.ui.SettingNote
import app.fittrack.smarttrainer.android.ui.intensityFactor
import app.fittrack.smarttrainer.android.ui.kind
import app.fittrack.smarttrainer.android.ui.Chip
import app.fittrack.smarttrainer.android.ui.RideRow
import app.fittrack.smarttrainer.android.ui.QuickWorkoutCard
import app.fittrack.smarttrainer.android.ui.RideWorkoutCard
import app.fittrack.smarttrainer.android.ui.MadeRidesSetting
import app.fittrack.smarttrainer.android.ui.WorkoutKind
import app.fittrack.smarttrainer.android.ui.RideWorkoutSheet
import app.fittrack.ui.GpsBadge
import app.fittrack.ui.keepsSwipes
import app.fittrack.bikeride.BikeStatus
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import app.fittrack.ui.OnSettingWanted
import app.fittrack.ui.ReorderableRow
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed

import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.ui.text.font.FontWeight
import app.fittrack.bikeride.RideGoal
import app.fittrack.bikeride.android.ui.OutdoorControls
import app.fittrack.bikeride.android.ui.OutdoorRideGradient
import app.fittrack.shared.DistanceUnit
import app.fittrack.shared.Format
import kotlinx.coroutines.launch
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.ble.PairedDevice
import app.fittrack.shared.ble.DeviceRole
import app.fittrack.smarttrainer.ride.RideSettings
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.BodyWeightSetting
import app.fittrack.ui.SettingSlider
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.SettingChoice
import app.fittrack.smarttrainer.android.ui.CoverRideView
import app.fittrack.content.SearchSources
import app.fittrack.ui.SearchSourcesSetting
import app.fittrack.ui.SettingsSheet
import app.fittrack.ui.Tag
import app.fittrack.ui.ChipRows
import app.fittrack.ui.toggled
import app.fittrack.ui.FavoritesHint
import app.fittrack.content.ContentPack
import kotlin.math.roundToInt

private enum class Length(val label: String, val range: IntRange) {
    ALL(tr("Any length"), 0..Int.MAX_VALUE),
    SHORT(tr("Under 30 min"), 0 until 1800),
    MEDIUM("30–60 min", 1800..3600),
    LONG(tr("Over 1 h"), 3601..Int.MAX_VALUE),
}

/** The cycling plugin's home: start a ride, pick a workout, manage devices. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HomeScreen(
    settings: RideSettings,
    /** Where the free search for rides looks; null without the trainer plugin. */
    searchSources: SearchSources? = null,
    /** Outdoor GPS riding (start, live ride, recent rides, settings), from the outdoor cycling plugin. */
    outdoor: OutdoorControls? = null,
    paired: Map<DeviceRole, PairedDevice>,
    links: Map<String, LinkStatus>,
    workouts: List<Workout>,
    useMiles: Boolean,
    onFtpChange: (Int) -> Unit,
    onPowerStepChange: (Int) -> Unit = {},
    onLogWeight: (kg: Double) -> Unit,
    onMilesChange: (Boolean) -> Unit,
    /** What a trainer ride shows on a cover screen. */
    coverView: CoverRideView = CoverRideView.TARGET,
    onCoverViewChange: (CoverRideView) -> Unit = {},
    onFreeRide: () -> Unit,
    onWorkout: (Workout) -> Unit,
    onImport: () -> Unit,
    onDevices: () -> Unit,
    onHistory: () -> Unit,
    /** The shared devices card, the same one every activity tab shows. */
    devicesCard: @Composable () -> Unit = {},
    /** The "This week" card, the same look on every sport page. */
    weekCard: (@Composable () -> Unit)? = null,
    /** The latest rides, newest first. */
    recentRides: List<Activity> = emptyList(),
    /** Opens the charts of one of [recentRides]. */
    onOpenRide: (Activity) -> Unit = {},
    onShareRide: (Activity) -> Unit = {},
    /** Ids of the workouts the rider starred; they get their own section at the top of the list. */
    favorites: Set<String> = emptySet(),
    onToggleFavorite: (Workout) -> Unit = {},
    onShare: (Workout) -> ContentPack,
    canDelete: (Workout) -> Boolean = { false },
    onDelete: (Workout) -> Unit = {},
    /** Rides made in the editor, listed in the ride settings. */
    madeRides: List<Workout> = emptyList(),
    /** Opens the ride editor on one of [madeRides], or on a new ride for null. */
    onEditRide: (Workout?) -> Unit = {},
    /** False when the smart trainer plugin is off: the tab is then all about outdoor rides. */
    trainerOn: Boolean = true,
    /** The end of the settings: the switches of the plugins on this tab. */
    hostSettings: @Composable () -> Unit = {},
) {
    var ftp by remember { mutableFloatStateOf(settings.ftpW.toFloat()) }
    var powerStep by remember(settings.stepW) { mutableFloatStateOf(settings.stepW.toFloat()) }
    var settingsOpen by remember { mutableStateOf(false) }
    var preview by remember { mutableStateOf<Workout?>(null) }
    // Several of each can be on at once; none means all.
    var kindFilter by remember { mutableStateOf(emptySet<WorkoutKind>()) }
    var length by remember { mutableStateOf(emptySet<Length>()) }
    var showAll by remember { mutableStateOf(false) }

    val trainer = paired[DeviceRole.TRAINER]
    val trainerState = trainer?.let { links[it.address]?.state }
    val ready = trainer != null
    val kinds = remember(workouts) { workouts.associate { it.id to it.kind() } }
    val shown = workouts.filter { (kindFilter.isEmpty() || kinds[it.id] in kindFilter) && (length.isEmpty() || length.any { l -> it.duration in l.range }) }
    val starred = workouts.filter { it.id in favorites }
    val quick = remember(workouts) { workouts.filter { it.duration <= 1800 }.sortedByDescending { it.intensityFactor() }.take(6) }

    // Opens on the last start, unless there is only outdoor riding or a ride is going on.
    val outdoorMode = outdoor != null && (!trainerOn || outdoor.live != null || outdoor.chosen)
    // Without a trainer there is nothing to ride on yet: the open workout says so and leads to pairing.
    val play = { w: Workout -> if (ready) onWorkout(w) else preview = w }
    val feed = rememberFeedState("ride")
    val scope = rememberCoroutineScope()

    ReorderableFeed(feed, Modifier.fillMaxSize()) {
        fixed {
            ScreenHeader(tr("Ride"), eyebrow = if (!trainerOn) tr("Outdoor") else if (outdoor == null) tr("Indoor") else tr("Indoor · Outdoor")) {
                if (trainerOn) IconButton(onClick = onHistory) { Icon(FitIcons.History, tr("Ride history")) }
                IconButton(onClick = { settingsOpen = true }) { Icon(FitIcons.Settings, tr("Ride settings")) }
            }
        }
        card("start", tr("Start a ride")) {
            RideStartCard(
                outdoor = outdoor,
                chooseMode = trainerOn,
                outdoorMode = outdoorMode,
                onMode = { outdoor?.choose?.invoke(it) },
                trainerTag = when {
                    trainer == null -> tr("No trainer")
                    trainerState == LinkStatus.State.CONNECTED -> tr("Trainer connected")
                    trainerState == LinkStatus.State.CONNECTING -> tr("Finding trainer…")
                    else -> tr("Trainer offline")
                },
                trainerOffline = trainer != null && trainerState != LinkStatus.State.CONNECTED && trainerState != LinkStatus.State.CONNECTING,
                ftpW = ftp.roundToInt(),
                trainerReady = ready,
                onFreeRide = onFreeRide,
                onDevices = onDevices,
                onChooseWorkout = { scope.launch { feed.scrollTo("workouts") } },
            )
        }
        card("devices", tr("Devices")) { devicesCard() }
        if (weekCard != null) card("week", tr("This week")) { weekCard() }
        if (trainerOn) {
            section("favorites", tr("Favorites")) {
                item { SectionTitle(tr("Favorites")) }
                if (starred.isEmpty()) item { FavoritesHint() }
                sortable("favorites", starred, key = { it.id }) { w ->
                    RideWorkoutCard(w, kinds.getValue(w.id), favorite = true, onToggleFavorite = { onToggleFavorite(w) }, onShare = { onShare(w) }, onStart = { play(w) }) { preview = w }
                }
            }

            if (quick.isNotEmpty()) section("quick", tr("Short and sharp")) {
                item { SectionTitle(tr("Short and sharp")) }
                item {
                    ReorderableRow("ride.quick", quick, key = { it.id }) { w ->
                        QuickWorkoutCard(w, kinds.getValue(w.id), favorite = w.id in favorites, onToggleFavorite = { onToggleFavorite(w) }, onShare = { onShare(w) }, onStart = { play(w) }) { preview = w }
                    }
                }
            }

            section("workouts", tr("All workouts")) {
                item { SectionTitle(tr("All workouts ({0})", workouts.size), action = tr("+ Add"), onAction = onImport) }
                item {
                    ChipRows {
                        Chip(tr("All"), kindFilter.isEmpty(), FitColors.Accent) { kindFilter = emptySet() }
                        WorkoutKind.entries.forEach { k -> Chip(k.label, k in kindFilter, k.color) { kindFilter = kindFilter.toggled(k) } }
                    }
                }
                item {
                    ChipRows {
                        Chip(Length.ALL.label, length.isEmpty(), FitColors.Accent) { length = emptySet() }
                        Length.entries.filter { it != Length.ALL }.forEach { l -> Chip(l.label, l in length, FitColors.Accent) { length = length.toggled(l) } }
                    }
                }
                if (shown.isEmpty()) item { Text(tr("No workouts match these filters."), style = MaterialTheme.typography.bodySmall) }
                sortable("workouts", workouts, key = { it.id }, limit = if (showAll) Int.MAX_VALUE else COLLAPSED_COUNT, filter = { it in shown }) { w ->
                    RideWorkoutCard(w, kinds.getValue(w.id), favorite = w.id in favorites, onToggleFavorite = { onToggleFavorite(w) }, onShare = { onShare(w) }, onStart = { play(w) }) { preview = w }
                }
                if (shown.size > COLLAPSED_COUNT) toggle(if (showAll) tr("Show fewer") else tr("Show all {0} workouts", shown.size), showAll) { showAll = !showAll }
            }
        }

        // What is done comes last: the workouts to choose from matter more here, and Home shows it too.
        if (outdoor != null && outdoor.recentIds.isNotEmpty()) card("recentOutdoor", tr("Recent outdoor rides")) { outdoor.recent() }
        if (trainerOn) section("recent", tr("Recent trainer rides")) {
            item { SectionTitle(tr("Recent trainer rides"), action = if (recentRides.isNotEmpty()) tr("All rides") else null, onAction = onHistory) }
            if (recentRides.isEmpty()) item {
                FitCard { Text(tr("Your rides show up here with power, distance and work."), style = MaterialTheme.typography.bodyMedium) }
            } else items(recentRides, key = { it.id }) { a -> RideRow(a, useMiles, onShare = { onShareRide(a) }) { onOpenRide(a) } }
        }
    }

    OnSettingWanted(SmartTrainerPlugin.ID, BikeRidePlugin.ID) { settingsOpen = true }
    if (settingsOpen) SettingsSheet(tr("Ride settings"), onDismiss = { settingsOpen = false }) {
        SettingSlider(
            "FTP", "${ftp.roundToInt()}", ftp, 80f..450f, unit = "W", steps = 73, color = FitColors.Cycling,
            onChange = { ftp = it }, onDone = { onFtpChange(ftp.roundToInt()) },
        )
        SettingNote(tr("FTP is the power you can hold for about an hour. Trainer workouts scale to it."))
        if (trainerOn) {
            SettingSlider(
                tr("Power step"), "${powerStep.roundToInt()}", powerStep, 1f..50f, unit = "W", steps = 48, color = FitColors.Cycling,
                onChange = { powerStep = it }, onDone = { onPowerStepChange(powerStep.roundToInt()) },
            )
            SettingNote(tr("How far Raise target and Lower target go, on the ride screen and from a controller. In a workout they move the FTP."))
        }
        BodyWeightSetting(settings.riderWeightKg, "kg", 1.0, FitColors.Cycling, onLogWeight)
        SettingToggle(tr("Show miles"), useMiles, onChange = onMilesChange)
        if (trainerOn) SettingChoice(
            tr("Trainer ride on the cover screen"), CoverRideView.entries, coverView, { it.label },
            detail = tr("For phones with a small outer screen. Rides without levels always show the power."), onChange = onCoverViewChange,
        )
        if (trainerOn) MadeRidesSetting(madeRides, onEditRide)
        if (trainerOn) searchSources?.let { SearchSourcesSetting(it, FitColors.Cycling) }
        outdoor?.settings?.invoke()
        hostSettings()
    }

    preview?.let { w ->
        RideWorkoutSheet(w, kinds.getValue(w.id), ftp.roundToInt(), ready, favorite = w.id in favorites, onToggleFavorite = { onToggleFavorite(w) }, onShare = { onShare(w) }, onEdit = if (madeRides.any { it.id == w.id }) ({ preview = null; onEditRide(w) }) else null, onDelete = if (canDelete(w)) ({ preview = null; onDelete(w) }) else null, onDismiss = { preview = null }, onStart = { preview = null; onWorkout(it) }, onDevices = { preview = null; onDevices() })
    }
}

/** How many workouts the list shows before "Show all". */
private const val COLLAPSED_COUNT = 5

private enum class RideGoalKind { FREE, DISTANCE, TIME, WORKOUT }

/**
 * One start card for every kind of ride, like the Run tab's: pick Trainer or Outdoor, then just ride,
 * a distance or a time (outdoor), or a structured workout (trainer).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun RideStartCard(
    outdoor: OutdoorControls?,
    chooseMode: Boolean,
    outdoorMode: Boolean,
    onMode: (Boolean) -> Unit,
    trainerTag: String,
    /** Paired, but it did not answer; the app keeps trying. */
    trainerOffline: Boolean,
    ftpW: Int,
    trainerReady: Boolean,
    onFreeRide: () -> Unit,
    onDevices: () -> Unit,
    onChooseWorkout: () -> Unit,
) {
    val live = outdoor?.live
    val unit = outdoor?.unit ?: DistanceUnit.KM
    var goal by remember { mutableStateOf(RideGoalKind.FREE) }
    var distance by remember(unit) { mutableStateOf(if (unit == DistanceUnit.KM) 40.0 else 25.0) }
    var minutes by remember { mutableStateOf(60) }
    val kinds = if (outdoorMode) listOf(RideGoalKind.FREE, RideGoalKind.DISTANCE, RideGoalKind.TIME) else listOf(RideGoalKind.FREE, RideGoalKind.WORKOUT)
    val g = if (goal in kinds) goal else RideGoalKind.FREE
    val white = Color.White
    val dim = Color.White.copy(alpha = 0.85f)

    HeroCard(if (outdoorMode) OutdoorRideGradient else FitColors.CyclingGradient, Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(tr("START A RIDE"), style = EyebrowStyle, color = Color.White.copy(alpha = 0.8f))
                Text(
                    when {
                        outdoorMode && live != null -> tr("Ride in progress")
                        g == RideGoalKind.DISTANCE -> "${Format.distance(distance * unit.meters, unit).trimEnd('0').trimEnd('.', ',')} ${unit.short}"
                        g == RideGoalKind.TIME -> tr("{0} minutes", minutes)
                        g == RideGoalKind.WORKOUT -> tr("Structured workout")
                        outdoorMode -> tr("Outdoor ride")
                        else -> tr("Trainer ride")
                    },
                    style = MaterialTheme.typography.headlineMedium, color = white, fontWeight = FontWeight.ExtraBold,
                )
            }
            when {
                !outdoorMode -> Tag(trainerTag, white)
                live?.status == BikeStatus.PAUSED -> Tag(tr("Paused"), white)
                live != null -> GpsBadge(live.gpsAccuracyM, outdoor.canUseGps)
                // Without a choice to make, the GPS waits for the start.
                outdoor?.gpsOn == true -> GpsBadge(outdoor.gpsAccuracy, outdoor.canUseGps)
            }
        }
        if (outdoor != null && live == null) {
            if (chooseMode) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                HeroChip(tr("Trainer"), !outdoorMode) { onMode(false) }
                HeroChip(tr("Outdoor"), outdoorMode) { onMode(true) }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                kinds.forEach { k ->
                    HeroChip(
                        when (k) {
                            RideGoalKind.FREE -> tr("Just ride")
                            RideGoalKind.DISTANCE -> tr("Distance")
                            RideGoalKind.TIME -> tr("Time")
                            RideGoalKind.WORKOUT -> tr("Workout")
                        },
                        g == k,
                    ) { goal = k }
                }
            }
            when (g) {
                RideGoalKind.DISTANCE -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val presets = if (unit == DistanceUnit.KM) listOf(20.0, 40.0, 60.0, 100.0) else listOf(10.0, 25.0, 40.0, 62.0)
                    presets.forEach { d -> HeroChip(d.toInt().toString(), distance == d) { distance = d } }
                }
                RideGoalKind.TIME -> FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(30, 60, 90, 120).forEach { m -> HeroChip("$m′", minutes == m) { minutes = m } }
                }
                else -> Unit
            }
        }
        Text(
            when {
                outdoorMode && live != null -> tr("{0} {1} · {2}", Format.distance(live.distanceM, unit), unit.short, Format.clock(live.movingS))
                outdoorMode -> tr("Track your route, speed, distance and climbing with GPS. Every paired sensor records too.")
                g == RideGoalKind.WORKOUT -> tr("Pick a workout from the list below. Targets use your FTP of {0} W.", ftpW)
                trainerOffline -> tr("Pedal to wake your trainer up. It connects by itself.")
                trainerReady -> tr("Hold a target power in ERG mode and adjust it on the fly.")
                else -> tr("Pair your smart trainer to start riding.")
            },
            style = MaterialTheme.typography.labelSmall,
            color = dim,
        )
        val (label, icon, action) = when {
            outdoorMode && live != null -> Triple(tr("Back to ride"), FitIcons.Route, outdoor.openLive)
            outdoorMode -> Triple(tr("Start"), FitIcons.Play) {
                outdoor?.start?.invoke(
                    when (g) {
                        RideGoalKind.DISTANCE -> RideGoal.Distance(distance * unit.meters)
                        RideGoalKind.TIME -> RideGoal.Time(minutes * 60)
                        else -> RideGoal.Free
                    },
                )
                Unit
            }
            g == RideGoalKind.WORKOUT -> Triple(tr("Choose a workout"), FitIcons.Play, onChooseWorkout)
            trainerReady -> Triple(tr("Start"), FitIcons.Play, onFreeRide)
            else -> Triple(tr("Pair trainer"), FitIcons.Bluetooth, onDevices)
        }
        Button(
            onClick = action,
            colors = ButtonDefaults.buttonColors(containerColor = white, contentColor = Color.Black),
            modifier = Modifier.fillMaxWidth().height(52.dp),
        ) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(label, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}

@Composable
private fun HeroChip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, softWrap = false) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = Color.White.copy(alpha = 0.14f), labelColor = Color.White,
            selectedContainerColor = Color.White, selectedLabelColor = Color.Black,
        ),
        border = null,
    )
}
