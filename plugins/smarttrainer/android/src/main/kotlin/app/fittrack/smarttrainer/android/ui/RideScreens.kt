package app.fittrack.smarttrainer.android.ui

import app.fittrack.ui.PickableWorkout
import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.DeleteWorkoutDialog
import app.fittrack.ui.DeleteRowButton
import app.fittrack.shared.formatDuration
import app.fittrack.smarttrainer.android.TargetProblem
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr
import app.fittrack.plugin.trData

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ButtonDefaults
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.ListRow
import app.fittrack.ui.LocalWorkoutCharts
import androidx.compose.foundation.layout.FlowRow
import app.fittrack.ui.LocalCoverScreen
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.Tag
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.smarttrainer.ride.RidePhase
import app.fittrack.smarttrainer.ride.RideState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

@Composable
fun RideScreen(
    state: RideState,
    useMiles: Boolean,
    trainerConnected: Boolean,
    targetProblem: TargetProblem?,
    onAdjust: (Boolean) -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    coverView: CoverRideView = CoverRideView.TARGET,
) {
    if (LocalCoverScreen.current) {
        CoverRideScreen(state, useMiles, trainerConnected, targetProblem, onAdjust, onTogglePause, onStop, coverView)
        return
    }
    var confirmStop by remember { mutableStateOf(false) }
    val paused = state.phase == RidePhase.PAUSED
    val current = state.upcoming.firstOrNull()
    val accent = current?.let { zoneColor(it.ftpRatio) } ?: FitColors.Cycling

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        Column(
            Modifier.safeDrawingPadding().padding(horizontal = 16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text((state.workoutName ?: tr("Trainer ride")).uppercase(), style = EyebrowStyle, color = FitColors.TextSecondary, maxLines = 1)
                    Text(formatDuration(state.elapsedS.toLong()), fontSize = 44.sp, fontWeight = FontWeight.Black)
                }
                Tag(
                    when { !trainerConnected -> tr("Reconnecting"); paused -> tr("Paused"); else -> formatDistance(state.distanceM, useMiles) },
                    when { !trainerConnected -> FitColors.Warning; paused -> FitColors.Warning; else -> FitColors.Nutrition },
                )
            }

            // Target power: the hero of the ride, coloured by the current zone.
            HeroCard(FitColors.glow(accent), Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RoundButton(FitIcons.Minus, tr("Lower target")) { onAdjust(false) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (current != null) zoneName(current.ftpRatio).uppercase() else tr("TARGET"), style = EyebrowStyle, color = Color.White.copy(alpha = 0.8f))
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text("${state.targetW}", fontSize = 64.sp, fontWeight = FontWeight.Black, color = Color.White)
                            Text(" W", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 12.dp))
                        }
                        if (state.workoutName != null) Text("FTP ${state.ftpW} W", style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.8f))
                    }
                    RoundButton(FitIcons.Plus, tr("Raise target")) { onAdjust(true) }
                }
                targetProblem?.let { Text(it.words(), style = MaterialTheme.typography.bodyMedium, color = Color.White) }
                state.secondsLeftInLevel()?.let { left ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Interval ends in"), color = Color.White.copy(alpha = 0.8f), modifier = Modifier.weight(1f))
                        Text(formatDuration(left.toLong()), style = MaterialTheme.typography.titleLarge, color = Color.White)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                MetricTile(tr("Power"), "${state.powerW}", "W", "${state.avgPowerW}", "${state.maxPowerW}", FitColors.Cycling, FitIcons.Bolt, Modifier.weight(1f))
                MetricTile(tr("Cadence"), state.cadenceText(state.cadenceRpm), "rpm", state.cadenceText(state.avgCadenceRpm), state.cadenceText(state.maxCadenceRpm), FitColors.Nutrition, FitIcons.Clock, Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val f = if (useMiles) 1 / 1.609344 else 1.0
                MetricTile(
                    tr("Speed"), "${(state.speedKmh * f).roundToInt()}", if (useMiles) "mph" else "km/h",
                    "${(state.avgSpeedKmh * f).roundToInt()}", "${(state.maxSpeedKmh * f).roundToInt()}", FitColors.Weight, FitIcons.Bike, Modifier.weight(1f),
                )
                if (state.heartRate != null || state.avgHeartRate != null) {
                    MetricTile(tr("Heart"), state.heartRate?.toString() ?: "–", "bpm", state.avgHeartRate?.toString(), state.maxHeartRate?.toString(), FitColors.Strength, FitIcons.Heart, Modifier.weight(1f))
                }
            }

            if (state.upcoming.size > 1 || state.workoutFinished) {
                FitCard {
                    if (state.workoutFinished) Text(tr("Workout complete. Keep riding or finish."), style = MaterialTheme.typography.titleMedium)
                    else Text(tr("Up next"), style = MaterialTheme.typography.titleMedium)
                    state.upcoming.drop(1).forEach { step ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(width = 4.dp, height = 32.dp).clip(CircleShape).background(zoneColor(step.ftpRatio)))
                            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                Text("${step.targetW} W · ${zoneName(step.ftpRatio)}", style = MaterialTheme.typography.titleSmall)
                                Text("${(step.ftpRatio * 100).roundToInt()}% FTP" + if (step.notes.isNotBlank()) " · ${step.notes}" else "", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(formatDuration(step.durationS.toLong()), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }

            FitCard {
                Text(tr("Power"), style = MaterialTheme.typography.titleMedium)
                PowerChart(state.targetHistory, state.powerHistory, Modifier.fillMaxWidth())
            }

            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = onTogglePause, modifier = Modifier.weight(1f).height(56.dp)) {
                    Text(if (paused) tr("Resume") else tr("Pause"))
                }
                Button(
                    onClick = { confirmStop = true }, modifier = Modifier.weight(1f).height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Strength),
                ) { Text(tr("Finish")) }
            }
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(tr("Finish the ride?")) },
            text = { Text(tr("The ride is saved and can be exported as TCX.")) },
            confirmButton = { TextButton(onClick = { confirmStop = false; onStop() }) { Text(tr("Finish")) } },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text(tr("Keep riding")) } },
        )
    }
}

/** A dash until something has measured cadence: many trainers can't. */
internal fun RideState.cadenceText(rpm: Int): String = if (maxCadenceRpm == 0) "–" else "$rpm"

/** What the rider can do about it. */
internal fun TargetProblem.words(): String = when (this) {
    TargetProblem.READ_ONLY -> tr("This trainer only reports its power. It doesn't let apps set a target.")
    TargetProblem.REFUSED -> tr("The trainer did not take this target. Close other apps connected to it, then tap + or − again.")
}

@Composable
fun HistoryScreen(
    version: Int,
    load: () -> List<Activity>,
    useMiles: Boolean,
    onShare: (Activity) -> Unit,
    toWorkout: RideToWorkoutActions,
    onDelete: (List<Activity>) -> Unit,
) {
    val activities by produceState(emptyList<Activity>(), version) { value = withContext(Dispatchers.IO) { load() } }
    var toDelete by remember { mutableStateOf<Activity?>(null) }
    var toSave by remember { mutableStateOf<Activity?>(null) }
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT, I18n.locale) }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        PickWorkouts(activities.map { it.id }, onDelete = { ids -> onDelete(activities.filter { it.id in ids }) }) {
            LazyColumn(Modifier.safeDrawingPadding().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                item { ScreenHeader(tr("Ride history"), eyebrow = tr("Indoor")) }
                if (activities.isEmpty()) item { Text(tr("No rides yet."), style = MaterialTheme.typography.bodySmall) }
                items(activities, key = { it.id }) { a ->
                    PickableWorkout(a.id, trData(a.name)) {
                        val open = LocalWorkoutCharts.current
                        FitCard(padding = 16.dp, onClick = open?.let { { it(a.id) } }) {
                            ListRow(FitIcons.Bike, FitColors.Cycling, trData(a.name), fmt.format(Date(a.startEpochMs)), trailing = formatDuration(a.activeSeconds), action = { DeleteRowButton { toDelete = a } })
                            StatRow(Modifier.fillMaxWidth()) {
                                Stat(tr("Distance"), formatDistance(a.distanceM, useMiles), valueSize = 18.sp)
                                Stat(tr("Avg power"), "${a.avgPowerW}", unit = "W", valueSize = 18.sp)
                                Stat(tr("Work"), "${a.energyKj.roundToInt()}", unit = "kJ", valueSize = 18.sp)
                            }
                            FlowRow {
                                TextButton(onClick = { onShare(a) }) { Text(tr("Export TCX")) }
                                if (a.maxPowerW > 0) TextButton(onClick = { toSave = a }) { Text(tr("Save as workout")) }
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(16.dp)) }
            }
        }
    }

    toSave?.let { a -> SaveAsWorkoutDialog(toWorkout, { a }) { toSave = null } }
    toDelete?.let { a -> DeleteWorkoutDialog(trData(a.name), onDelete = { onDelete(listOf(a)) }) { toDelete = null } }
}
