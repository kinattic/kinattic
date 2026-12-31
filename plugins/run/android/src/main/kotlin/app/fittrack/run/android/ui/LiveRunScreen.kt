package app.fittrack.run.android.ui

import app.fittrack.ui.RouteTrace
import app.fittrack.plugin.tr

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.Metric
import app.fittrack.plugin.latest
import app.fittrack.shared.Format
import app.fittrack.run.stepLength
import app.fittrack.run.Paces
import app.fittrack.run.RunKind
import app.fittrack.run.RunSnapshot
import app.fittrack.run.RunStatus
import app.fittrack.run.StepKind
import app.fittrack.run.android.RunController
import app.fittrack.ui.BarProgress
import app.fittrack.ui.BandLiveNote
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.Tag

/** The run in progress: a big distance, pace and time, workout step, route and controls. */
@Composable
fun LiveRunScreen(c: RunController, s: RunSnapshot, devices: List<SensorDevice>, onMinimize: () -> Unit) {
    val unit = s.unit
    val route by c.route.collectAsStateWithLifecycle()
    val fiveK = remember { c.fiveKTimeS() }
    var confirmEnd by remember { mutableStateOf(false) }
    var tooShort by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            when (s.status) {
                RunStatus.PAUSED -> Tag(tr("Paused"), FitColors.Warning, filled = true)
                RunStatus.AUTO_PAUSED -> Tag(tr("Auto-paused"), FitColors.Warning)
                RunStatus.RUNNING -> if (s.kind.usesGps) {
                    when {
                        s.hasGpsFix -> Tag(tr("GPS {0} m", s.gpsAccuracyM?.toInt() ?: ""), FitColors.Running)
                        !c.canUseGps() -> Tag(tr("GPS off"), FitColors.Warning)
                        else -> Tag(tr("Searching GPS"), FitColors.Warning)
                    }
                } else Tag(tr("Treadmill"), FitColors.Running)
            }
        }

        // Big hero number: distance, like the main screen of the popular running apps.
        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(Format.distance(s.distanceM, unit), fontSize = 88.sp, fontWeight = FontWeight.Black, color = FitColors.TextPrimary, lineHeight = 90.sp)
            Text(if (unit.short == "km") "KILOMETRES" else "MILES", style = app.fittrack.ui.EyebrowStyle, color = FitColors.TextSecondary)
        }

        FitCard(padding = 16.dp) {
            StatRow {
                Stat(tr("Pace"), Format.pace(s.currentPaceSPerKm, unit), unit = unit.paceUnit, valueSize = 28.sp)
                Stat(tr("Time"), Format.clock(s.movingS), valueSize = 28.sp)
            }
            StatRow {
                Stat(tr("Avg pace"), Format.pace(s.avgPaceSPerKm, unit), valueSize = 20.sp)
                Stat(tr("Heart rate"), s.heartRate?.toString() ?: "–", unit = "bpm", valueSize = 20.sp, color = if (s.heartRate != null) FitColors.Strength else FitColors.TextPrimary)
                Stat(tr("Cadence"), s.cadence?.toString() ?: "–", unit = "spm", valueSize = 20.sp)
            }
            StatRow {
                Stat(tr("Elev gain"), "${s.elevGainM.toInt()}", unit = "m", valueSize = 20.sp)
                Stat(tr("Split"), "${Format.distance(s.splitDistanceM, unit)} · ${Format.clock(s.splitS.toLong())}", valueSize = 20.sp)
            }
            devices.latest(Metric.POWER)?.let { w ->
                Stat(tr("Power"), "${w.toInt()}", unit = "W", valueSize = 20.sp, color = FitColors.Cycling)
            }
            when {
                devices.none { SensorKind.HEART_RATE in it.kinds } -> Text(tr("No heart rate monitor paired: calories from pace and weight."), style = MaterialTheme.typography.bodySmall)
                else -> devices.filter { !it.connected }.takeIf { it.isNotEmpty() }?.let { off ->
                    Text(tr("Connecting to {0}…", off.joinToString { it.name }), style = MaterialTheme.typography.bodySmall)
                }
            }
            devices.filter { it.connected }.takeIf { it.isNotEmpty() }?.let { on ->
                Text(tr("Recording: {0}", on.joinToString { it.name }), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
            }
            BandLiveNote(devices, s.heartRate != null)
        }

        s.step?.let { st ->
            val color = stepColor(st.step.kind, st.step.effort)
            FitCard(padding = 16.dp) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(CircleShape).background(color))
                    Text(
                        "  ${if (st.step.kind == StepKind.RUN) st.step.effort.label else st.step.kind.label}",
                        style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f),
                    )
                    Text("${st.index + 1}/${st.total}", style = MaterialTheme.typography.titleMedium, color = FitColors.TextSecondary)
                }
                Text(
                    st.remainingS?.let { tr("{0} left", Format.clock(it.toLong())) } ?: st.remainingM?.let { tr("{0} m left", it.toInt()) } ?: "",
                    fontSize = 34.sp, fontWeight = FontWeight.ExtraBold,
                )
                Paces.target(st.step.effort, fiveK)?.let { Text(tr("Target {0} {1}", Format.pace(it, unit), unit.paceUnit), style = MaterialTheme.typography.bodyMedium, color = color) }
                BarProgress(s.goalProgress ?: 0f, color)
                st.next?.let { Text(tr("Next: {0} · {1} {2}", it.kind.label, Format.stepLength(it, unit), it.effort.label.lowercase()), style = MaterialTheme.typography.bodySmall) }
                TextButton(onClick = { c.skipStep() }) { Text(tr("Skip step")) }
            }
        } ?: s.goalProgress?.let { p ->
            FitCard(padding = 16.dp) {
                Row {
                    Text(tr("Goal"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text("${(p * 100).toInt()}%", style = MaterialTheme.typography.titleMedium, color = FitColors.Running)
                }
                BarProgress(p, FitColors.Running)
            }
        }

        if (s.kind.usesGps) RouteTrace(route, height = 180.dp)

        if (s.splits.isNotEmpty()) FitCard(padding = 16.dp) {
            Text(tr("Splits"), style = MaterialTheme.typography.titleMedium)
            SplitBars(s.splits.takeLast(5), unit)
        }
        if (s.lapCount > 0) Text(tr("Lap {0}: {1} {2} · {3}", s.lapCount + 1, Format.distance(s.lapDistanceM, unit), unit.short, Format.clock(s.lapS.toLong())), style = MaterialTheme.typography.bodyMedium)

        // Controls
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedButton(onClick = { c.lap() }, modifier = Modifier.weight(1f).height(56.dp)) { Text(tr("Lap")) }
            if (s.status == RunStatus.PAUSED) {
                Button(
                    onClick = { c.resume() }, modifier = Modifier.weight(1.4f).height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Running, contentColor = FitColors.OnAccent),
                ) { Text(tr("Resume"), fontWeight = FontWeight.Bold) }
                Button(
                    onClick = { confirmEnd = true }, modifier = Modifier.weight(1f).height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.Energy),
                ) { Text(tr("Finish"), fontWeight = FontWeight.Bold) }
            } else {
                Button(
                    onClick = { c.pause() }, modifier = Modifier.weight(2f).height(56.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = FitColors.TextPrimary, contentColor = FitColors.Background),
                ) { Text(tr("Pause"), fontWeight = FontWeight.Bold) }
            }
        }
        Spacer(Modifier.height(24.dp))
    }

    if (confirmEnd) FinishDialog(
        kind = s.kind, distanceM = s.distanceM, unit = s.unit,
        onFinish = { override -> confirmEnd = false; if (!c.finish(override)) tooShort = true },
        onDiscard = { confirmEnd = false; c.discard() },
        onDismiss = { confirmEnd = false },
    )
    if (tooShort) AlertDialog(
        onDismissRequest = { tooShort = false },
        containerColor = FitColors.Card,
        title = { Text(if (s.kind.isWalk) tr("Walk not saved") else tr("Run not saved")) },
        text = { Text(tr("It was shorter than 10 seconds.")) },
        confirmButton = { TextButton(onClick = { tooShort = false; onMinimize() }) { Text("OK") } },
    )
}

@Composable
private fun FinishDialog(kind: RunKind, distanceM: Double, unit: app.fittrack.shared.DistanceUnit, onFinish: (Double?) -> Unit, onDiscard: () -> Unit, onDismiss: () -> Unit) {
    val treadmill = kind == RunKind.TREADMILL
    var text by remember { mutableStateOf(Format.distance(distanceM, unit)) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text(if (kind.isWalk) tr("Finish walk?") else tr("Finish run?")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (treadmill) {
                    Text(tr("Enter the distance from the treadmill console to correct the run (this also calibrates your stride)."), style = MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(text, { text = it }, label = { Text(tr("Distance ({0})", unit.short)) }, singleLine = true)
                } else Text(if (kind.isWalk) tr("Save this walk with its route and splits.") else tr("Save this run with its route, splits and records."), style = MaterialTheme.typography.bodyMedium)
                TextButton(onClick = onDiscard) { Text(if (kind.isWalk) tr("Discard walk") else tr("Discard run"), color = FitColors.Energy) }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val entered = text.replace(',', '.').toDoubleOrNull()?.let { it * unit.meters }
                    onFinish(if (treadmill && entered != null && kotlin.math.abs(entered - distanceM) > 1) entered else null)
                },
                colors = ButtonDefaults.buttonColors(containerColor = FitColors.Running, contentColor = FitColors.OnAccent),
            ) { Text(if (kind.isWalk) tr("Save walk") else tr("Save run")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Keep going")) } },
    )
}
