package app.fittrack.smarttrainer.android.ui

import app.fittrack.shared.formatDuration
import app.fittrack.smarttrainer.android.TargetProblem
import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.smarttrainer.ride.RidePhase
import app.fittrack.smarttrainer.ride.RideState
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.Tag
import kotlin.math.roundToInt

/** What the ride screen puts first on a cover screen; chosen in the Ride settings. */
enum class CoverRideView(val label: String) {
    /** The target in big digits and the time until the next level. */
    TARGET(tr("Power and next level")),
    /** The levels of the whole workout with a marker at the current time, the target small in the top right corner. */
    LEVELS(tr("Training levels")),
}

/**
 * The ride screen for the Flip cover screen: one glance shows the clock, the
 * target with its +/- controls, and the three live numbers that matter, with
 * Pause and Finish always on screen. No scrolling needed on a Flip 6.
 * [view] says whether the target or the levels of the workout get the most room.
 */
@Composable
fun CoverRideScreen(
    state: RideState,
    useMiles: Boolean,
    trainerConnected: Boolean,
    targetProblem: TargetProblem?,
    onAdjust: (Boolean) -> Unit,
    onTogglePause: () -> Unit,
    onStop: () -> Unit,
    view: CoverRideView = CoverRideView.TARGET,
) {
    var confirmStop by remember { mutableStateOf(false) }
    val paused = state.phase == RidePhase.PAUSED
    val current = state.upcoming.firstOrNull()
    // A free ride has no levels to show.
    val levels = state.workout?.takeIf { view == CoverRideView.LEVELS }
    val accent = current?.let { zoneColor(it.ftpRatio) } ?: FitColors.Cycling

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        BoxWithConstraints(Modifier.safeDrawingPadding()) {
            // The levels take the height that is left; where there is too little, the page scrolls.
            val room = if (levels != null) Modifier.heightIn(min = maxHeight).height(IntrinsicSize.Min) else Modifier
            Column(
                Modifier.verticalScroll(rememberScrollState()).then(room).padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(formatDuration(state.elapsedS.toLong()), fontSize = 30.sp, fontWeight = FontWeight.Black, modifier = Modifier.weight(1f))
                    Tag(
                        when { !trainerConnected -> tr("Reconnecting"); paused -> tr("Paused"); else -> formatDistance(state.distanceM, useMiles) },
                        if (!trainerConnected || paused) FitColors.Warning else FitColors.Nutrition,
                        fontSize = 16.sp,
                    )
                    if (levels != null) {
                        Text("${state.targetW}", fontSize = 30.sp, fontWeight = FontWeight.Black, color = accent, maxLines = 1, modifier = Modifier.padding(start = 12.dp))
                        Text(" W", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = accent, maxLines = 1, modifier = Modifier.padding(top = 8.dp))
                    }
                }

                HeroCard(FitColors.glow(accent), Modifier.fillMaxWidth().then(if (levels != null) Modifier.weight(1f) else Modifier), padding = 12.dp) {
                    levels?.let {
                        WorkoutProfile(it, Modifier.fillMaxWidth().weight(1f).semantics { contentDescription = CoverRideView.LEVELS.label }, progressS = state.elapsedS, height = 56.dp)
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        RoundButton(FitIcons.Minus, tr("Lower target")) { onAdjust(false) }
                        Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                if (current != null) zoneName(current.ftpRatio).uppercase() else tr("TARGET"),
                                style = EyebrowStyle.copy(fontSize = 16.sp), color = Color.White.copy(alpha = 0.8f), maxLines = 1,
                            )
                            if (levels == null) Row(verticalAlignment = Alignment.Bottom) {
                                Text("${state.targetW}", fontSize = 48.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1)
                                Text(" W", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.8f), modifier = Modifier.padding(bottom = 9.dp))
                            }
                            state.secondsLeftInLevel()?.let { left ->
                                // The last level has no next one: it counts down to the end of the workout.
                                val words = if (state.secondsToNextPhase != null) tr("next in {0}", formatDuration(left.toLong())) else tr("ends in {0}", formatDuration(left.toLong()))
                                // Big, but on one line also in longer languages.
                                BasicText(
                                    words, maxLines = 1, autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 22.sp),
                                    style = TextStyle(fontWeight = FontWeight.Bold, color = Color.White),
                                )
                            }
                        }
                        RoundButton(FitIcons.Plus, tr("Raise target")) { onAdjust(true) }
                    }
                    targetProblem?.let { Text(it.words(), fontSize = 12.sp, color = Color.White) }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CoverMetric(FitIcons.Bolt, FitColors.Cycling, "${state.powerW}", "W", Modifier.weight(1f))
                    CoverMetric(FitIcons.Clock, FitColors.Nutrition, state.cadenceText(state.cadenceRpm), "rpm", Modifier.weight(1f))
                    if (state.heartRate != null || state.avgHeartRate != null) {
                        CoverMetric(FitIcons.Heart, FitColors.Strength, state.heartRate?.toString() ?: "–", "bpm", Modifier.weight(1f))
                    } else {
                        val f = if (useMiles) 1 / 1.609344 else 1.0
                        CoverMetric(FitIcons.Bike, FitColors.Weight, "${(state.speedKmh * f).roundToInt()}", if (useMiles) "mph" else "km/h", Modifier.weight(1f))
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onTogglePause, modifier = Modifier.weight(1f).height(52.dp)) {
                        Text(if (paused) tr("Resume") else tr("Pause"), fontSize = 16.sp)
                    }
                    Button(
                        onClick = { confirmStop = true }, modifier = Modifier.weight(1f).height(52.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = FitColors.Strength),
                    ) { Text(tr("Finish"), fontSize = 16.sp) }
                }
            }
        }
    }

    if (confirmStop) {
        AlertDialog(
            onDismissRequest = { confirmStop = false },
            title = { Text(tr("Finish the ride?")) },
            confirmButton = { TextButton(onClick = { confirmStop = false; onStop() }) { Text(tr("Finish")) } },
            dismissButton = { TextButton(onClick = { confirmStop = false }) { Text(tr("Keep riding")) } },
        )
    }
}

/** A live number with its icon, small enough that three fit side by side. */
@Composable
private fun CoverMetric(icon: ImageVector, color: Color, value: String, unit: String, modifier: Modifier = Modifier) {
    FitCard(modifier, padding = 8.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
            Text(unit, fontSize = 11.sp, color = FitColors.TextSecondary, modifier = Modifier.padding(start = 4.dp), maxLines = 1)
        }
        Text(value, fontSize = 28.sp, fontWeight = FontWeight.Black, maxLines = 1)
    }
}

/** Seconds until the level changes, or until the workout ends in its last level; null on a free ride. */
internal fun RideState.secondsLeftInLevel(): Int? =
    secondsToNextPhase ?: workout?.let { (it.duration - elapsedS).coerceAtLeast(0) }
