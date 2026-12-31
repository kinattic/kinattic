package app.fittrack.homegym.android.ui

import app.fittrack.shared.Format
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.homegym.catalog.ExerciseKind
import app.fittrack.homegym.workout.SetEntry
import app.fittrack.homegym.workout.WeightUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

fun formatRest(s: Int): String = when {
    s == 0 -> tr("Off")
    s < 60 -> "${s}s"
    s % 60 == 0 -> "${s / 60} min"
    else -> String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
}

fun formatVolume(kg: Double, unit: WeightUnit): String {
    val v = unit.fromKg(kg)
    return if (v >= 10_000) String.format(Locale.ROOT, "%.1fk %s", v / 1000, unit.label) else "${v.roundToInt()} ${unit.label}"
}

/** "60 kg × 8", "× 15", "1:00" or "20 kg · 0:45". */
fun describeSet(s: SetEntry, kind: ExerciseKind, unit: WeightUnit): String {
    val w = s.weightKg?.takeIf { it > 0 }?.let { "${unit.format(it)} ${unit.label}" }
    return when (kind) {
        ExerciseKind.DURATION -> listOfNotNull(w, s.durationS?.let { Format.clock(it.toLong()) }).joinToString(" · ")
        else -> listOfNotNull(w, s.reps?.let { "× $it" }).joinToString(" ")
    }.ifBlank { "–" }
}

val REST_CHOICES = listOf(0, 30, 45, 60, 75, 90, 120, 150, 180, 240, 300)

/**
 * A small numeric field. Keeps the typed text while it parses to the same value,
 * so "62." or "0," can be typed without the field fighting back.
 */
@Composable
fun NumberField(
    value: Double?,
    onChange: (Double?) -> Unit,
    modifier: Modifier = Modifier,
    decimals: Boolean = true,
    placeholder: String = "",
) {
    fun fmt(v: Double?): String = when {
        v == null -> ""
        !decimals -> v.roundToInt().toString()
        else -> (Math.round(v * 10) / 10.0).let { if (it == Math.floor(it)) it.toLong().toString() else it.toString() }
    }
    fun parse(t: String): Double? = t.replace(',', '.').toDoubleOrNull()
    var text by remember { mutableStateOf(fmt(value)) }
    LaunchedEffect(value) {
        val p = parse(text)
        if ((p == null) != (value == null) || (p != null && value != null && abs(p - value) > 0.04)) text = fmt(value)
    }
    SetField(
        value = text,
        onValueChange = { t ->
            val clean = t.filter { it.isDigit() || (decimals && (it == '.' || it == ',')) }.take(7)
            text = clean
            onChange(parse(clean))
        },
        modifier = modifier,
        placeholder = placeholder,
        keyboard = if (decimals) KeyboardType.Decimal else KeyboardType.Number,
    )
}

/** Shows typed digits as m:ss: "45" as 0:45, "130" as 1:30. The number keyboard has no colon, so it is never typed. */
private object ClockDigits : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        if (text.isEmpty()) return TransformedText(text, OffsetMapping.Identity)
        val pad = (3 - text.length).coerceAtLeast(0)
        val digits = "0".repeat(pad) + text.text
        val colon = digits.length - 2
        return TransformedText(AnnotatedString(digits.take(colon) + ":" + digits.drop(colon)), object : OffsetMapping {
            override fun originalToTransformed(offset: Int) = (offset + pad).let { if (it <= colon) it else it + 1 }
            override fun transformedToOriginal(offset: Int) = ((if (offset <= colon) offset else offset - 1) - pad).coerceIn(0, text.length)
        })
    }
}

/**
 * A duration typed as digits only, the last two being the seconds. More than 59 seconds
 * may be typed ("90") and turn into minutes (1:30) when leaving the field.
 */
@Composable
fun DurationField(seconds: Int?, onChange: (Int?) -> Unit, modifier: Modifier = Modifier) {
    fun digits(s: Int?) = s?.let { (it / 60 * 100 + it % 60).toString() } ?: ""
    fun parse(t: String): Int? = t.toIntOrNull()?.let { it / 100 * 60 + it % 100 }
    var text by remember { mutableStateOf(digits(seconds)) }
    LaunchedEffect(seconds) { if (parse(text) != seconds) text = digits(seconds) }
    SetField(
        value = text,
        onValueChange = { t ->
            text = t.filter { it in '0'..'9' }.trimStart('0').take(5)
            onChange(parse(text))
        },
        modifier = modifier.onFocusChanged { if (!it.isFocused) text = digits(parse(text)) },
        placeholder = "0:00",
        keyboard = KeyboardType.Number,
        transformation = ClockDigits,
    )
}

/** The box of a set's weight, reps or time: one line, with little space at the sides so "12:30" fits a narrow column. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SetField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier,
    placeholder: String,
    keyboard: KeyboardType,
    transformation: VisualTransformation = VisualTransformation.None,
) {
    val interaction = remember { MutableInteractionSource() }
    val colors = MaterialTheme.colorScheme
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.defaultMinSize(minHeight = OutlinedTextFieldDefaults.MinHeight),
        singleLine = true,
        textStyle = TextStyle(textAlign = TextAlign.Center, fontSize = 16.sp, color = colors.onSurface),
        cursorBrush = SolidColor(colors.primary),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
        visualTransformation = transformation,
        interactionSource = interaction,
        decorationBox = { inner ->
            OutlinedTextFieldDefaults.DecorationBox(
                value = value,
                innerTextField = inner,
                enabled = true,
                singleLine = true,
                visualTransformation = transformation,
                interactionSource = interaction,
                placeholder = { Text(placeholder, Modifier.fillMaxWidth(), textAlign = TextAlign.Center, maxLines = 1, softWrap = false) },
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 16.dp),
            )
        },
    )
}

@Composable
fun RestPickerDialog(current: Int, onPick: (Int) -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Rest between sets")) },
        text = {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                REST_CHOICES.forEach { s ->
                    FilterChip(selected = s == current, onClick = { onPick(s) }, label = { Text(formatRest(s), maxLines = 1, softWrap = false) })
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier) {
    app.fittrack.ui.FitCard(modifier.padding(2.dp), padding = 12.dp) {
        app.fittrack.ui.Stat(label, value, valueSize = 20.sp)
    }
}

@Composable
fun GymTopBar(title: String, margin: Dp = 16.dp, actions: @Composable () -> Unit = {}) {
    app.fittrack.ui.ScreenHeader(title, Modifier.padding(horizontal = margin)) { actions() }
}

/** Live readings from every connected sensor during a workout, or a prompt to pair one. Tap opens the devices screen. */
@Composable
fun SensorStrip(devices: List<app.fittrack.plugin.SensorDevice>, hasProfile: Boolean, onOpenDevices: () -> Unit) {
    val live = devices.filter { it.connected && it.latest.isNotEmpty() }
    val hr = devices.any { app.fittrack.plugin.SensorKind.HEART_RATE in it.kinds }
    val text = when {
        devices.isEmpty() -> tr("No devices paired: calories are estimated from exercises. Tap to pair a heart rate strap or other sensors")
        live.isEmpty() -> tr("Connecting to {0}…", devices.joinToString { it.name })
        else -> live.joinToString(" · ") { d ->
            d.latest.entries.joinToString(" ") { (m, v) ->
                when (m) {
                    app.fittrack.plugin.Metric.HEART_RATE -> "♥ ${v.toInt()} bpm"
                    app.fittrack.plugin.Metric.POWER -> "${v.toInt()} W"
                    app.fittrack.plugin.Metric.CADENCE -> "${v.toInt()} rpm"
                    app.fittrack.plugin.Metric.SPEED -> "%.1f km/h".format(I18n.locale, v)
                    else -> ""
                }
            }
        } + when {
            !hr -> ""
            hasProfile -> tr(" · calories from heart rate")
            else -> tr(" · add your body profile in Food for heart rate calories")
        }
    }
    androidx.compose.material3.Text(
        text,
        style = androidx.compose.material3.MaterialTheme.typography.bodySmall,
        color = if (live.isNotEmpty()) app.fittrack.ui.FitColors.Strength else app.fittrack.ui.FitColors.TextSecondary,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onOpenDevices).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}
