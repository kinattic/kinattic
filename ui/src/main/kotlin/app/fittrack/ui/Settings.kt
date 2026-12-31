package app.fittrack.ui

import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * The settings of an activity tab: a sheet from the bottom with sliders first, then switches,
 * then a note. Changes apply right away, so there is no Save button; swipe down or go back to close.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsSheet(
    title: String,
    onDismiss: () -> Unit,
    /** Opened from other settings, so closing it only leads back to those. */
    inner: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    // Opened from the settings page, closing it returns there.
    val finder = LocalSettingFinder.current
    val wayBack = remember { if (inner) null else finder.takeWayBack() }
    FitSheet(onDismissRequest = { onDismiss(); wayBack?.invoke() }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge)
            content()
        }
    }
}

/** A big number with a slider under it. [onChange] follows the finger; save in [onDone], when it lets go. */
@Composable
fun SettingSlider(
    label: String,
    text: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
    onDone: () -> Unit,
    unit: String? = null,
    steps: Int = 0,
    color: Color = FitColors.TextPrimary,
) {
    Stat(label, text, Modifier.findable(label), unit = unit, color = color)
    Slider(
        value = value.coerceIn(range), onValueChange = onChange, valueRange = range, steps = steps, onValueChangeFinished = onDone,
        modifier = Modifier.keepsSwipes().semantics { contentDescription = label },
    )
}

@Composable
fun SettingToggle(label: String, checked: Boolean, detail: String? = null, onChange: (Boolean) -> Unit) {
    Row(Modifier.findable(label), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall)
            detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
        Switch(checked = checked, onCheckedChange = onChange, modifier = Modifier.semantics { contentDescription = label })
    }
}

/** A setting with a page or list of its own: [label], what is in it, and [action] in [color] at the right. */
@Composable
fun SettingLink(label: String, detail: String, action: String, color: Color, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onOpen).padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, style = MaterialTheme.typography.titleSmall, modifier = Modifier.findable(label))
            Text(detail, style = MaterialTheme.typography.bodySmall)
        }
        Text(action, style = MaterialTheme.typography.labelLarge, color = color)
    }
}

/** One of a few options, as chips under the name of the setting. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun <T> SettingChoice(label: String, options: List<T>, chosen: T, name: (T) -> String, detail: String? = null, onChange: (T) -> Unit) {
    Column(Modifier.findable(label)) {
        Text(label, style = MaterialTheme.typography.titleSmall)
        detail?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { o ->
                FilterChip(selected = o == chosen, onClick = { onChange(o) }, label = { Text(name(o), maxLines = 1, softWrap = false) })
            }
        }
    }
}

/** Title of a group of settings inside the sheet. */
@Composable
fun SettingHeading(text: String) = Text(text, style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp).findable(text))

@Composable
fun SettingNote(text: String) = Text(text, style = MaterialTheme.typography.bodySmall)

/**
 * Whether a weigh-in was done with clothes on, and how heavy they were. [measuredKg] is what the scale
 * showed. [onChange] gets the kilograms to take off, 0 for none; [suggestedKg] is what the switch starts with.
 */
@Composable
fun ClothesSetting(measuredKg: Double, clothesKg: Double, suggestedKg: Double, color: Color, onChange: (kg: Double) -> Unit) {
    var kg by remember(clothesKg) { mutableStateOf(clothesKg) }
    fun one(v: Double) = String.format(I18n.locale, "%.1f", v)
    SettingToggle(
        tr("Weighed with clothes on"), kg > 0,
        detail = if (kg > 0) tr("The scale showed {0} kg. The app counts {1} kg.", one(measuredKg), one(measuredKg - kg))
        else tr("Turn it on to take the clothes off this weigh-in."),
    ) { on -> kg = if (on) suggestedKg else 0.0; onChange(kg) }
    if (kg > 0) SettingSlider(
        tr("Weight of the clothes"), one(kg), kg.toFloat(), 0.1f..4f, unit = "kg", color = color,
        onChange = { kg = (it * 10).roundToInt().coerceAtLeast(1) / 10.0 }, onDone = { onChange(kg) },
    )
}

/**
 * Body weight, from the newest weigh-in. Moving the slider changes nothing by itself: a weigh-in
 * counts everywhere in the app, so logging one takes a tap on the button that appears.
 */
@Composable
fun BodyWeightSetting(latestKg: Double, unit: String, perKg: Double, color: Color, onLog: (kg: Double) -> Unit) {
    var current by remember(latestKg) { mutableStateOf(latestKg) }
    var kg by remember(current) { mutableStateOf(current) }
    val shown = String.format(I18n.locale, "%.1f", kg * perKg)
    SettingSlider(
        tr("Body weight"), shown, kg.toFloat(), (current - 40).coerceAtLeast(25.0).toFloat()..(current + 40).coerceAtMost(300.0).toFloat(), unit = unit,
        onChange = { kg = (it * perKg * 10).roundToInt() / 10.0 / perKg }, onDone = {},
    )
    if (abs(kg - current) > 0.04) Button(
        onClick = { onLog(kg); current = kg },
        colors = ButtonDefaults.buttonColors(containerColor = color, contentColor = Color.White),
        modifier = Modifier.fillMaxWidth(),
    ) { Text(tr("Log {0} as a weigh-in", "$shown $unit"), maxLines = 1, softWrap = false) }
    else SettingNote(tr("Follows your weigh-ins. Move it to log a new one."))
}
