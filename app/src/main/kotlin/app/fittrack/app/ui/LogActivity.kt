package app.fittrack.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fittrack.insights.ManualActivity
import app.fittrack.insights.ManualActivity.Intensity
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.I18n
import app.fittrack.plugin.SessionRecord
import app.fittrack.pluginkit.SportPlugin
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.Effort
import app.fittrack.pluginkit.SportSession
import app.fittrack.pluginkit.number
import app.fittrack.ui.FitColors
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val dayFmt get() = DateTimeFormatter.ofPattern(tr("d MMM yyyy"), I18n.locale)
private val timeFmt get() = DateTimeFormatter.ofPattern("HH:mm", I18n.locale)

private val Intensity.label get() = when (this) {
    Intensity.LIGHT -> tr("Light")
    Intensity.MODERATE -> tr("Moderate")
    Intensity.HARD -> tr("Hard")
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun LogActivityDialog(weightKg: Double?, body: HeartRateEnergy.Body? = null, /** Id of the sport plugin to start on. */ startWith: String? = null, onSave: (SessionRecord) -> Unit, onDismiss: () -> Unit) {
    val presets = remember { ManualActivity.presets }
    var preset by remember { mutableStateOf(presets.firstOrNull { startWith != null && it.plugin?.id == startWith } ?: presets.first()) }
    var name by remember { mutableStateOf(preset.label) }
    var countsAs by remember { mutableStateOf(preset.countsAs) }
    var intensity by remember { mutableStateOf(Intensity.MODERATE) }
    var minutes by remember { mutableStateOf("60") }
    var kcalText by remember { mutableStateOf("") }
    var distance by remember { mutableStateOf("") }
    // Questions of an installed sport plugin, answered by input key.
    var answers by remember { mutableStateOf(emptyMap<String, String>()) }
    var heartRate by remember { mutableStateOf("") }
    val mins = minutes.trim().toIntOrNull()?.takeIf { it in 1..1440 }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var start by remember {
        mutableStateOf(LocalTime.now().minusMinutes((mins ?: 60).toLong()).withSecond(0).withNano(0))
    }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }

    val weight = weightKg ?: ManualActivity.DEFAULT_WEIGHT_KG
    val sport = preset.plugin as? SportPlugin
    val bpm = heartRate.trim().toDoubleOrNull()
    val bpmOk = heartRate.isBlank() || (bpm != null && bpm in 40.0..230.0)
    val session = mins?.let {
        val used = bpm.takeIf { bpmOk }
        SportSession(it, weight, Effort.valueOf(intensity.name), answers, used, SportSession.heartRateKcal(used, it, body), distanceKm = distance.trim().replace(',', '.').toDoubleOrNull()?.takeIf { d -> d > 0 && d < 1000 })
    }
    // Null for a plugin while one of its answers is missing or out of range.
    val estimate = if (sport != null) session?.let(sport::activeKcal) else mins?.let { ManualActivity.estimateKcal(preset.met, intensity, weight, it) }
    val answersOk = sport == null || (bpmOk && sport.spec.inputs.all { i -> i.number(answers[i.key] ?: i.default) != null })
    val kcal = kcalText.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..10_000.0 } ?: estimate
    val km = distance.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 && it < 1000 }
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text(tr("Log activity")) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(tr("Activity"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    presets.forEach { p ->
                        FilterChip(
                            selected = p == preset,
                            onClick = {
                                // Keep a name the user typed; otherwise follow the preset.
                                if (name.isBlank() || presets.any { it.label == name }) name = p.label
                                preset = p
                                countsAs = p.countsAs
                                answers = emptyMap()
                            },
                            label = { Text(p.label, maxLines = 1, softWrap = false) },
                        )
                    }
                }
                OutlinedTextField(
                    name, { name = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    label = { Text(tr("Name"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
                if (sport != null) sport.spec.inputs.filter { it.logged }.forEach { i -> PluginInput(sport.pack, i, answers[i.key] ?: i.default) { answers = answers + (i.key to it) } }
                else {
                    Text(tr("Counts as"), style = MaterialTheme.typography.labelLarge)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        ManualActivity.countsAsChoices.forEach { t ->
                            FilterChip(selected = t == countsAs, onClick = { countsAs = t }, label = { Text(t.label, maxLines = 1, softWrap = false) })
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(tr("Started {0}, {1}", date.format(dayFmt), start.format(timeFmt)), modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { pickDate = true }) { Text(tr("Change date")) }
                    TextButton(onClick = { pickTime = true }) { Text(tr("Change time")) }
                }
                OutlinedTextField(
                    minutes, { minutes = it.filter(Char::isDigit).take(4) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    label = { Text(tr("Duration (min)"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    isError = mins == null,
                )
                Text(tr("Effort"), style = MaterialTheme.typography.labelLarge)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Intensity.entries.forEach { i ->
                        FilterChip(selected = i == intensity, onClick = { intensity = i }, label = { Text(i.label, maxLines = 1, softWrap = false) })
                    }
                }
                if (sport?.usesHeartRate == true) {
                    OutlinedTextField(
                        heartRate, { heartRate = it.filter(Char::isDigit).take(3) }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number), isError = !bpmOk,
                        label = { Text(tr("Average heart rate (bpm, optional)"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        supportingText = if (body == null) ({ Text(tr("Add your body profile in Food to get calories from it.")) }) else null,
                    )
                }
                OutlinedTextField(
                    kcalText, { kcalText = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = num,
                    label = { Text(tr("Calories burnt (kcal)"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    placeholder = estimate?.let { { Text("≈ ${it.roundToInt()}") } },
                )
                Text(
                    (estimate?.let { tr("Leave empty to use the estimate: about {0} kcal for {1} at this effort, at {2} kg.", it.roundToInt(), preset.label, String.format(I18n.locale, "%.1f", weight)) }
                        ?: tr("Enter how long it lasted for an estimate.")) +
                        if (weightKg == null) " " + tr("Log a weigh-in for a better estimate.") else "",
                    style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
                )
                OutlinedTextField(
                    distance, { distance = it }, singleLine = true, modifier = Modifier.fillMaxWidth(), keyboardOptions = num,
                    label = { Text(tr("Distance (km, optional)"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                )
            }
        },
        confirmButton = {
            Button(
                enabled = mins != null && kcal != null && name.isNotBlank() && answersOk,
                onClick = {
                    val m = mins ?: return@Button
                    val startMs = LocalDateTime.of(date, start).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
                    // Store the English name for a preset so it translates later; typed names stay as typed.
                    val title = presets.firstOrNull { it.label == name.trim() }?.name ?: name.trim()
                    val id = "manual-" + System.currentTimeMillis().toString(36)
                    onSave(
                        if (sport != null && session != null) sport.record(id, title, startMs, session, kcal ?: 0.0, km)
                        else ManualActivity.record(
                            id = id,
                            title = title, countsAs = countsAs, startEpochMs = startMs, minutes = m,
                            kcal = kcal ?: 0.0, distanceKm = km, intensity = intensity,
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = FitColors.Energy, contentColor = FitColors.OnAccent),
            ) { Text(tr("Save")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )

    if (pickDate) {
        val state = rememberDatePickerState(initialSelectedDateMillis = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli())
        DatePickerDialog(
            onDismissRequest = { pickDate = false },
            confirmButton = {
                TextButton(onClick = {
                    state.selectedDateMillis?.let { date = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                    pickDate = false
                }) { Text("OK") }
            },
        ) { DatePicker(state) }
    }
    if (pickTime) {
        val state = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = true)
        AlertDialog(
            onDismissRequest = { pickTime = false },
            containerColor = FitColors.Card,
            title = { Text(tr("Start time")) },
            text = { TimePicker(state) },
            confirmButton = { TextButton(onClick = { start = LocalTime.of(state.hour, state.minute); pickTime = false }) { Text("OK") } },
            dismissButton = { TextButton(onClick = { pickTime = false }) { Text(tr("Cancel")) } },
        )
    }
}
