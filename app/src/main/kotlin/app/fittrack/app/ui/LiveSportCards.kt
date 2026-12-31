package app.fittrack.app.ui

import app.fittrack.shared.formatDuration
import android.Manifest
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.app.plugins.LiveSnapshot
import app.fittrack.app.plugins.LiveSports
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.Effort
import app.fittrack.pluginkit.LiveSpec
import app.fittrack.pluginkit.SportPlugin
import app.fittrack.pluginkit.StatSpec
import app.fittrack.pluginkit.groups
import app.fittrack.pluginkit.number
import app.fittrack.shared.android.StepSource
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.Stat

/** The data a sport accepts, as numbers on its live card; a dash while no connected device measures it. */
@Composable
private fun dataStats(accepts: List<String>): List<StatSpec> = buildList {
    add(StatSpec(tr("Calories"), "kcal", "kcal"))
    if (LiveSpec.HEART_RATE in accepts) { add(StatSpec(tr("Heart rate"), "heartRate", "bpm")); add(StatSpec(tr("Average"), "heartRateAvg", "bpm")) }
    if ("POWER" in accepts) add(StatSpec(tr("Power"), "power", "W"))
    if ("CADENCE" in accepts) add(StatSpec(tr("Cadence"), "cadence", "rpm"))
    if (LiveSpec.GPS in accepts || "SPEED" in accepts) { add(StatSpec(tr("Distance"), "distanceKm", "km", 2)); add(StatSpec(tr("Speed"), "speedKmh", "km/h", 1)) }
    if (LiveSpec.STEPS in accepts) add(StatSpec(tr("Steps"), "steps"))
}

/** The session in progress, on the sport's own page. */
@Composable
internal fun LiveSportCard(live: LiveSnapshot, sports: LiveSports) {
    val context = LocalContext.current
    val look = InstalledPlugin(live.plugin, null)
    var ending by remember { mutableStateOf(false) }
    var discarding by remember { mutableStateOf(false) }
    FitCard(padding = 16.dp) {
        Stat(if (live.paused) tr("Paused") else tr("In progress"), formatDuration(live.seconds), color = look.color, valueSize = 48.sp)
        val spec = live.plugin.spec.live ?: LiveSpec()
        PluginStats(live.plugin.pack, dataStats(spec.accepts), live.values, look.color)
        // The first group is the summary; the others follow below the buttons, which stay within reach.
        PluginStats(live.plugin.pack, spec.groups.values.firstOrNull().orEmpty().map { StatSpec(it.label, it.key, it.unit, it.decimals) } + spec.stats, live.values, look.color)
        if (live.phoneGps && !sports.hasLocation()) Text(tr("Location is not allowed, so distance is not measured."), style = MaterialTheme.typography.bodySmall)
        if (live.phoneSteps && !sports.hasSteps()) Text(tr("Physical activity is not allowed, so steps are not counted."), style = MaterialTheme.typography.bodySmall)
        if (live.fromBand) Text(tr("The phone's GPS is off. After the band has synced, this is updated with what it recorded."), style = MaterialTheme.typography.bodySmall)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = sports::togglePause, modifier = Modifier.weight(1f)) { Text(if (live.paused) tr("Resume") else tr("Pause"), maxLines = 1) }
            Button(
                onClick = { ending = true }, modifier = Modifier.weight(1f),
                colors = ButtonDefaults.buttonColors(containerColor = look.color, contentColor = look.onColor),
            ) { Text(tr("Finish"), maxLines = 1) }
        }
        TextButton(onClick = { discarding = true }) { Text(tr("Discard")) }
        PluginResults(live.plugin, live.values, look.color, spec.groups.entries.drop(1).associate { it.toPair() })
    }
    if (ending) AlertDialog(
        onDismissRequest = { ending = false }, containerColor = FitColors.Card,
        title = { Text(tr("Finish {0}?", look.label)) },
        text = { Text(tr("It is saved with its calories and counts in your day, week and history.")) },
        confirmButton = {
            TextButton(onClick = {
                ending = false
                if (!sports.finish()) Toast.makeText(context, tr("It was under a minute, so it was not saved."), Toast.LENGTH_LONG).show()
            }) { Text(tr("Finish")) }
        },
        dismissButton = { TextButton(onClick = { ending = false }) { Text(tr("Cancel")) } },
    )
    if (discarding) AlertDialog(
        onDismissRequest = { discarding = false }, containerColor = FitColors.Card,
        title = { Text(tr("Discard {0}?", look.label)) },
        text = { Text(tr("Nothing of this session is saved.")) },
        confirmButton = { TextButton(onClick = { discarding = false; sports.discard() }) { Text(tr("Discard")) } },
        dismissButton = { TextButton(onClick = { discarding = false }) { Text(tr("Cancel")) } },
    )
}

/** The plugin's questions and the effort, before the clock starts. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun StartSportDialog(sport: SportPlugin, hasBand: Boolean, onStart: (Effort, Map<String, String>) -> Unit, planned: LiveSports.Planned? = null, onDismiss: () -> Unit) {
    var answers by remember { mutableStateOf(planned?.inputs.orEmpty()) }
    var effort by remember { mutableStateOf(planned?.effort ?: Effort.MODERATE) }
    val inputs = sport.spec.inputs.associate { it.key to (answers[it.key] ?: it.default) }
    val go = { onStart(effort, inputs) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { go() }
    val context = LocalContext.current
    AlertDialog(
        onDismissRequest = onDismiss, containerColor = FitColors.Card,
        title = { Text(tr("Start {0}", sport.label)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                sport.spec.inputs.filter { it.live }.forEach { i -> PluginInput(sport.pack, i, answers[i.key] ?: i.default) { answers = answers + (i.key to it) } }
                if (sport.movesWithoutPhone(inputs)) Text(
                    if (hasBand) tr("Your band sends heart rate and steps while it is in reach. For distance, speed and sprints by GPS, also start an outdoor run on the band and stop it after playing. KinAttic updates this session once the band has synced.")
                    else tr("Without the phone, movement comes from a band. Connect one in Settings › Devices, or only time and heart rate count."),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(tr("Effort"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(Effort.LIGHT to tr("Light"), Effort.MODERATE to tr("Moderate"), Effort.HARD to tr("Hard")).forEach { (e, name) ->
                        FilterChip(selected = e == effort, onClick = { effort = e }, label = { Text(name, maxLines = 1, softWrap = false) })
                    }
                }
                Text(tr("Paired sensors that are connected are used by themselves, and combined when two measure the same."), style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton(
                enabled = sport.spec.inputs.all { it.number(answers[it.key] ?: it.default) != null },
                onClick = {
                    val ask = listOfNotNull(
                        Manifest.permission.ACCESS_FINE_LOCATION.takeIf { sport.usesPhoneGps(inputs) },
                        StepSource.permission.takeIf { sport.usesPhoneSteps(inputs) },
                        Manifest.permission.POST_NOTIFICATIONS.takeIf { android.os.Build.VERSION.SDK_INT >= 33 },
                    ).filter { context.checkSelfPermission(it) != android.content.pm.PackageManager.PERMISSION_GRANTED }
                        // Android 12 and newer ignore a request for the precise location without the approximate one.
                        .flatMap { if (it == Manifest.permission.ACCESS_FINE_LOCATION) listOf(it, Manifest.permission.ACCESS_COARSE_LOCATION) else listOf(it) }
                    if (ask.isEmpty()) go() else permission.launch(ask.toTypedArray())
                },
            ) { Text(tr("Start")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}
