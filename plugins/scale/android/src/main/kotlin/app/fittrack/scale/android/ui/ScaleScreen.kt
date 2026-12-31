package app.fittrack.scale.android.ui

import app.fittrack.ui.DeleteRowButton
import app.fittrack.ui.keepsLongPress
import app.fittrack.shared.android.BlePermissions
import app.fittrack.plugin.latestWeightKg
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.KeyboardActions
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.compose.rememberLauncherForActivityResult
import app.fittrack.ui.findable
import app.fittrack.ui.ScrollToWanted
import app.fittrack.scale.android.ScalePlugin
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.plugin.ProfileRecord
import app.fittrack.scale.ScaleProtocol
import app.fittrack.scale.ScaleRecords
import app.fittrack.scale.WeightUnit
import app.fittrack.scale.android.FoundScale
import app.fittrack.scale.android.PairedScale
import app.fittrack.scale.android.ScaleController
import app.fittrack.scale.android.ScaleState
import app.fittrack.insights.WeighInClothes
import app.fittrack.ui.ClothesSetting
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Tag
import app.fittrack.plugin.Record
import kotlinx.coroutines.flow.StateFlow
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val whenFmt = DateTimeFormatter.ofPattern(tr("EEE d MMM, HH:mm"), I18n.locale)
private fun fmt(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(whenFmt)
private fun Double.kg() = String.format(I18n.locale, "%.1f", this)

/** Weigh-in screen: live weight while you stand on the scale, pairing, and the scale's history. */
@Composable
fun ScaleScreen(controller: ScaleController, records: StateFlow<List<Record>>, hostSettings: (@Composable () -> Unit)? = null) {
    val state by controller.state.collectAsStateWithLifecycle()
    val paired by controller.paired.collectAsStateWithLifecycle()
    val found by controller.found.collectAsStateWithLifecycle()
    val unit by controller.unit.collectAsStateWithLifecycle()
    val all by records.collectAsStateWithLifecycle()
    val history = remember(all) { controller.history() }
    val hasProfile = remember(all) { all.any { it is ProfileRecord } }
    var pairingOpen by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf<ScaleRecords.WeighIn?>(null) }

    LifecycleStartEffect(pairingOpen) {
        if (pairingOpen) controller.startPairing()
        onStopOrDispose { if (pairingOpen) controller.stopPairing() }
    }

    // Bluetooth is asked for here, where it is clear what for, and not when the app opens.
    val context = LocalContext.current
    var onAllowed by remember { mutableStateOf<(() -> Unit)?>(null) }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (BlePermissions.hasBluetooth(context)) onAllowed?.invoke()
        onAllowed = null
    }
    fun withBluetooth(then: () -> Unit) {
        if (BlePermissions.hasBluetooth(context)) then() else { onAllowed = then; permissions.launch(BlePermissions.required) }
    }

    val feed = rememberFeedState("scale")
    ScrollToWanted(ScalePlugin.ID, feed.list)
    ReorderableFeed(feed, Modifier.fillMaxSize()) {
        fixed { ScreenHeader(tr("Weigh in"), eyebrow = tr("SMART SCALE")) }
        card("live") { LiveCard(state, paired, onMeasureAgain = { withBluetooth(controller::measureAgain) }) }
        card("typed", tr("Type a weight")) { TypeWeightCard(remember(all) { all.latestWeightKg() }, controller::logTyped) }
        if (paired == null || pairingOpen) {
            card("scale") { PairCard(pairingOpen, found, onSearch = { withBluetooth { pairingOpen = true } }, onCancel = { pairingOpen = false }, onPair = { controller.pair(it); pairingOpen = false }) }
        } else {
            card("scale") { ScaleCard(paired!!, unit, controller::setUnit, onChange = { withBluetooth { pairingOpen = true } }, onForget = controller::forget) }
        }
        if (!hasProfile) card("profile", tr("Profile")) {
            FitCard(color = FitColors.CardRaised) {
                Text(tr("Want body fat too?"), style = MaterialTheme.typography.titleMedium)
                Text(
                    tr("Add your body profile (sex, birth year, height) under Food › Goals & body. The scale then estimates body fat from its electrode reading when you weigh in barefoot."),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        if (history.isNotEmpty()) section("history", tr("History")) {
            item { SectionTitle(tr("Your weigh-ins")) }
            item {
                FitCard {
                    history.take(30).forEachIndexed { i, w ->
                        ListRow(
                            FitIcons.Scale, FitColors.Weight,
                            "${w.weightKg.kg()} kg" + (w.bodyFatPct?.let { tr(" · {0} % fat", it.kg()) } ?: ""),
                            fmt(w.timeEpochMs) + if (w.clothesKg > 0) tr(" · clothes taken off") else "",
                            action = { DeleteRowButton { confirmDelete = w } },
                        )
                        // The newest one right here, older ones in the weight history on Home.
                        if (i == 0) ClothesSetting(w.weightKg + w.clothesKg, w.clothesKg, WeighInClothes.suggestedKg(all), FitColors.Weight) { controller.setClothes(w, it) }
                    }
                }
            }
        }
        hostSettings?.let { card("host") { FitCard(padding = 16.dp) { it() } } }
    }

    confirmDelete?.let { w ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(tr("Delete weigh-in?")) },
            text = { Text(tr("{0} kg on {1} will be removed from your log.", w.weightKg.kg(), fmt(w.timeEpochMs))) },
            confirmButton = { TextButton(onClick = { controller.delete(w); confirmDelete = null }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text(tr("Cancel")) } },
        )
    }
}

/** For any scale, also one without Bluetooth. */
@Composable
private fun TypeWeightCard(lastKg: Double?, onLog: (kg: Double) -> Unit) {
    var text by rememberSaveable { mutableStateOf("") }
    val kg = text.replace(',', '.').trim().toDoubleOrNull()?.takeIf { it in 20.0..400.0 }
    val focus = LocalFocusManager.current
    val log = { kg?.let { onLog(it); text = ""; focus.clearFocus() }; Unit }
    FitCard {
        Text(tr("Type your weight"), style = MaterialTheme.typography.titleMedium)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                text, { text = it }, singleLine = true, modifier = Modifier.keepsLongPress().weight(1f),
                label = { Text(tr("Weight (kg)"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                supportingText = lastKg?.let { { Text(tr("Last weight: {0} kg", it.kg())) } },
                isError = text.isNotBlank() && kg == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { log() }),
            )
            Button(onClick = log, enabled = kg != null, colors = ButtonDefaults.buttonColors(containerColor = FitColors.Weight, contentColor = FitColors.OnAccent)) { Text(tr("Log"), maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun LiveCard(state: ScaleState, paired: PairedScale?, onMeasureAgain: () -> Unit) {
    // Always a way out: retry after a Bluetooth problem, repeat a weigh-in, or drop a stuck connection.
    val action = when {
        paired == null -> null
        state is ScaleState.Saved -> tr("Measure again")
        state is ScaleState.Error -> tr("Try again")
        state is ScaleState.Connecting || state is ScaleState.Measuring -> tr("Cancel and restart")
        state is ScaleState.Idle -> tr("Start measuring")
        // Ready but nothing happens (scale not found, Bluetooth hiccup): restart the search.
        state is ScaleState.Waiting -> tr("Restart search")
        else -> null
    }
    HeroCard(FitColors.WeightGradient, Modifier.fillMaxWidth().height(if (action != null) 284.dp else 220.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Scale, Color.White, filled = true)
            Spacer(Modifier.width(12.dp))
            Text(
                when (state) {
                    is ScaleState.Waiting -> tr("READY")
                    is ScaleState.Connecting -> tr("CONNECTING")
                    is ScaleState.Measuring -> tr("MEASURING")
                    is ScaleState.Saved -> if (state.duplicate) tr("ALREADY SAVED") else tr("SAVED")
                    is ScaleState.Error -> tr("PROBLEM")
                    is ScaleState.Idle -> tr("SCALE")
                },
                style = EyebrowStyle, color = Color.White.copy(alpha = 0.85f),
            )
            Spacer(Modifier.weight(1f))
            if (state is ScaleState.Connecting || state is ScaleState.Measuring) {
                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.width(22.dp).height(22.dp))
            }
        }
        Spacer(Modifier.weight(1f))
        val weight = when (state) {
            is ScaleState.Measuring -> state.weightKg
            is ScaleState.Saved -> state.reading.weightKg
            else -> null
        }
        if (weight != null) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(weight.kg(), fontSize = 64.sp, fontWeight = FontWeight.Black, color = Color.White)
                Text(" kg", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = 0.85f), modifier = Modifier.padding(bottom = 12.dp))
            }
        }
        Text(
            when (state) {
                is ScaleState.Waiting -> tr("Step on your {0}. Barefoot for body fat.", paired?.name ?: tr("scale"))
                is ScaleState.Connecting -> tr("Found the scale, connecting…")
                is ScaleState.Measuring -> if (weight == null) tr("Stand still…") else tr("Stand still while it settles…")
                is ScaleState.Saved -> buildString {
                    state.reading.bodyFatPct?.let { append(tr("Body fat {0} %  ·  ", it.kg())) }
                    append(if (state.duplicate) tr("Same as your last weigh-in") else tr("Saved at {0}", fmt(state.timeEpochMs).substringAfter(", ")))
                }
                is ScaleState.Error -> state.message
                is ScaleState.Idle -> state.reason
            },
            style = MaterialTheme.typography.bodyMedium, color = Color.White,
        )
        if (action != null) {
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onMeasureAgain,
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            ) { Text(action, maxLines = 1, softWrap = false) }
        }
    }
}

@Composable
private fun PairCard(searching: Boolean, found: List<FoundScale>, onSearch: () -> Unit, onCancel: () -> Unit, onPair: (FoundScale) -> Unit) {
    FitCard {
        Text(tr("Pair your Renpho scale"), style = MaterialTheme.typography.titleMedium)
        Text(
            if (searching) tr("Step on the scale to wake it up. It shows up below in a few seconds.")
            else tr("Works with the ES-CS20M family (sold as ES-20M, ES-26M, ES-30M, ES-32MD, Elis 1) and Renpho scales that share its Bluetooth protocol."),
            style = MaterialTheme.typography.bodySmall,
        )
        if (searching) {
            if (found.isEmpty()) Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.width(18.dp).height(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(tr("Searching…"), style = MaterialTheme.typography.bodyMedium)
            }
            found.forEach { s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(s.name, style = MaterialTheme.typography.titleSmall)
                        Text("${s.address} · ${protocolLabel(s.protocol, s.extended)}", style = MaterialTheme.typography.bodySmall)
                    }
                    Button(onClick = { onPair(s) }) { Text(tr("Pair")) }
                }
            }
            OutlinedButton(onClick = onCancel) { Text(tr("Cancel")) }
        } else {
            Button(onClick = onSearch) { Text(tr("Search for scale")) }
        }
    }
}

@Composable
private fun ScaleCard(scale: PairedScale, unit: WeightUnit, onUnit: (WeightUnit) -> Unit, onChange: () -> Unit, onForget: () -> Unit) {
    FitCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Bluetooth, FitColors.Weight)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(scale.name, style = MaterialTheme.typography.titleMedium)
                Text(scale.address, style = MaterialTheme.typography.bodySmall)
            }
            Tag(protocolLabel(scale.protocol, scale.extended), FitColors.Weight)
        }
        if (scale.protocol != ScaleProtocol.AABB) {
            Text(tr("Scale display"), style = EyebrowStyle.copy(fontSize = 10.sp), color = FitColors.TextSecondary, modifier = Modifier.findable(tr("Scale display")))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(selected = unit == WeightUnit.KG, onClick = { onUnit(WeightUnit.KG) }, label = { Text("kg", maxLines = 1, softWrap = false) })
                FilterChip(selected = unit == WeightUnit.LB, onClick = { onUnit(WeightUnit.LB) }, label = { Text("lb", maxLines = 1, softWrap = false) })
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onChange) { Text(tr("Pair another")) }
            TextButton(onClick = onForget) { Text(tr("Forget scale")) }
        }
    }
}

private fun protocolLabel(p: ScaleProtocol, extended: Boolean) = when (p) {
    ScaleProtocol.QN -> "QN"
    ScaleProtocol.X55AA -> if (extended) tr("55AA+") else "55AA"
    ScaleProtocol.AABB -> tr("Broadcast")
}

