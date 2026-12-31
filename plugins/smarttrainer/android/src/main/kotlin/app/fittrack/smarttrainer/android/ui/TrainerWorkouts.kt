package app.fittrack.smarttrainer.android.ui

import app.fittrack.ui.ChipRows
import app.fittrack.ui.PickableWorkout
import app.fittrack.ui.SettingNote
import app.fittrack.ui.StepIconButton
import app.fittrack.ui.keepsSwipes
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.smarttrainer.workout.Workout
import app.fittrack.smarttrainer.ride.Activity
import app.fittrack.ui.ListRow
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.PlayButton
import app.fittrack.ui.ShareRowButton
import app.fittrack.ui.WorkoutActionsRow
import app.fittrack.ui.WorkoutCard
import app.fittrack.ui.WorkoutSheet
import app.fittrack.content.ContentPack
import java.text.DateFormat
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt
import app.fittrack.shared.formatDuration

@Composable
fun RideRow(a: Activity, useMiles: Boolean, onShare: () -> Unit, onClick: () -> Unit) {
    val date = remember(a.startEpochMs) { DateFormat.getDateInstance(DateFormat.MEDIUM, I18n.locale).format(Date(a.startEpochMs)) }
    PickableWorkout(a.id, trData(a.name)) {
        FitCard(padding = 16.dp, onClick = onClick) {
            ListRow(
                icon = FitIcons.Bike, color = FitColors.Cycling,
                title = trData(a.name),
                subtitle = tr("{0} · {1} · {2} W avg", date, formatDuration(a.activeSeconds), a.avgPowerW),
                trailing = formatDistance(a.distanceM, useMiles),
                action = { ShareRowButton(onShare) },
            )
        }
    }
}

@Composable
fun Chip(label: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, softWrap = false) },
        shape = CircleShape,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = FitColors.Card,
            labelColor = FitColors.TextSecondary,
            selectedContainerColor = color.copy(alpha = 0.22f),
            selectedLabelColor = FitColors.TextPrimary,
        ),
        border = null,
    )
}

private fun Workout.subtitle(): String? =
    description.takeIf { it.isNotBlank() && !it.startsWith(name, ignoreCase = true) && !name.startsWith(it, ignoreCase = true) }

private fun Workout.minutes() = "${(duration / 60.0).roundToInt()} min"

private fun Workout.ifText() = String.format(Locale.ROOT, "%.2f", intensityFactor())

@Composable
fun QuickWorkoutCard(w: Workout, kind: WorkoutKind, favorite: Boolean, onToggleFavorite: () -> Unit, onShare: () -> ContentPack, onStart: () -> Unit, onClick: () -> Unit) {
    HeroCard(Brush.linearGradient(kind.gradient), Modifier.width(220.dp).height(216.dp), onClick = onClick, padding = 18.dp) {
        WorkoutActionsRow(kind.label, kind.colors.dark, favorite, onToggleFavorite, onShare, tint = Color.White.copy(alpha = 0.85f))
        Text(w.name, style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        WorkoutProfile(w, Modifier.fillMaxWidth(), height = 36.dp)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("{0} · TSS {1}", w.minutes(), w.estimatedTss()), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = Color.White.copy(alpha = 0.85f))
            PlayButton(onStart, Color.White, contentColor = Color.Black, size = 40.dp)
        }
    }
}

@Composable
fun RideWorkoutCard(w: Workout, kind: WorkoutKind, favorite: Boolean, onToggleFavorite: () -> Unit, onShare: () -> ContentPack, onStart: () -> Unit, onClick: () -> Unit) =
    WorkoutCard(
        kind.label, kind.color, w.name, favorite, onToggleFavorite, onShare, onClick,
        facts = "${w.minutes()} · TSS ${w.estimatedTss()}", subtitle = w.subtitle(), onStart = onStart,
    ) { WorkoutProfile(w, Modifier.fillMaxWidth(), height = 44.dp) }

/** Times offered with one tap; the buttons beside the time reach every minute from [MIN_MINUTES] to [MAX_MINUTES]. */
private val TIME_CHOICES = listOf(20, 30, 45, 60, 75, 90, 120)
private const val MIN_MINUTES = 5
private const val MAX_MINUTES = 240

/** Picks how long to ride [original]: [minutes] is null for the time it was written for. */
@Composable
private fun WorkoutTimeChoice(original: Workout, minutes: Int?, onChange: (Int?) -> Unit) {
    val own = (original.duration / 60.0).roundToInt()
    val shown = minutes ?: own
    val range = minOf(MIN_MINUTES, own)..maxOf(MAX_MINUTES, own)
    val pick = { m: Int -> m.coerceIn(range).let { onChange(if (it == own) null else it) } }
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Time to ride"), Modifier.weight(1f), style = MaterialTheme.typography.titleSmall)
            StepIconButton(FitIcons.Minus, tr("One minute less"), enabled = shown > range.first) { pick(shown - 1) }
            Text("$shown min", style = MaterialTheme.typography.titleMedium, maxLines = 1)
            StepIconButton(FitIcons.Plus, tr("One minute more"), enabled = shown < range.last) { pick(shown + 1) }
        }
        ChipRows {
            TimeChip(tr("Original"), minutes == null) { onChange(null) }
            TIME_CHOICES.filter { it != own }.forEach { m -> TimeChip("$m min", minutes == m) { pick(m) } }
        }
        if (minutes != null) {
            val factor = DecimalFormat("0.##", DecimalFormatSymbols.getInstance(I18n.locale)).format(minutes * 60.0 / original.duration)
            Text(tr("Every interval lasts {0} times as long, at the same power. The saved workout stays as it is.", factor), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun TimeChip(label: String, selected: Boolean, onClick: () -> Unit) = FilterChip(
    selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, softWrap = false) },
    shape = CircleShape,
    colors = FilterChipDefaults.filterChipColors(
        containerColor = FitColors.CardRaised, labelColor = FitColors.TextSecondary,
        selectedContainerColor = FitColors.Accent.copy(alpha = 0.22f), selectedLabelColor = FitColors.TextPrimary,
    ),
    border = null,
)

/** Workout preview: shape, numbers and the interval list, for the time chosen here, with the start button. */
@Composable
fun RideWorkoutSheet(original: Workout, kind: WorkoutKind, ftpW: Int, ready: Boolean, favorite: Boolean, onToggleFavorite: () -> Unit, onShare: () -> ContentPack, onEdit: (() -> Unit)?, onDelete: (() -> Unit)?, onDismiss: () -> Unit, onStart: (Workout) -> Unit, onDevices: () -> Unit) {
    var minutes by remember(original) { mutableStateOf<Int?>(null) }
    val w = remember(original, minutes) { minutes?.let { original.scaledTo(it * 60) } ?: original }
    WorkoutSheet(
        kind.label, kind.color, w.name, favorite, onToggleFavorite, onShare, onDismiss, subtitle = w.subtitle(),
        onDelete = onDelete, deleteText = tr("It leaves your workout list for good. Rides you already recorded with it stay."),
        start = {
            Button(onClick = { if (ready) onStart(w) else onDevices() }, modifier = Modifier.weight(1f).height(52.dp)) {
                Icon(if (ready) FitIcons.Play else FitIcons.Bluetooth, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(if (ready) tr("Start workout") else tr("Pair a trainer to start"))
            }
        },
    ) {
        StatRow(Modifier.fillMaxWidth()) {
            Stat(tr("Duration"), w.minutes(), valueSize = 22.sp)
            Stat("TSS", "${w.estimatedTss()}", valueSize = 22.sp)
            Stat("IF", w.ifText(), valueSize = 22.sp)
        }
        WorkoutTimeChoice(original, minutes) { minutes = it }
        ReadableProfile(w, ftpW, Modifier.fillMaxWidth())
        Text(tr("Time in zones"), style = MaterialTheme.typography.titleSmall)
        val byZone = w.phases.indices.groupBy { zoneName(w.phases[it].ftpRatio) to zoneColor(w.phases[it].ftpRatio) }
            .mapValues { (_, idx) -> idx.sumOf { w.phaseEnd(it) - w.phases[it].start } }
            .entries.sortedByDescending { it.value }
        byZone.forEach { (zone, secs) ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(zone.second))
                Text(zone.first, Modifier.weight(1f).padding(start = 10.dp))
                Text(formatDuration(secs.toLong()), style = MaterialTheme.typography.titleSmall)
            }
        }
        Text(tr("Targets use your FTP of {0} W.", ftpW), style = MaterialTheme.typography.bodySmall)
        SettingNote(tr("FTP is the power you can hold for about an hour. TSS says how hard the whole ride is: one hour at your FTP counts 100."))
        onEdit?.let { OutlinedButton(onClick = it, modifier = Modifier.fillMaxWidth().height(48.dp)) { Text(tr("Edit ride")) } }
    }
}
