package app.fittrack.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.TextButton
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.shared.health.HealthImport
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.ageYears
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** What a band adds to the page of a workout it recorded: the KinAttic workout it belongs to, and a route still to be allowed. */
@Composable
fun bandWorkoutDetails(
    session: SessionRecord,
    linkedTo: SessionRecord?,
    /** Workouts recorded in KinAttic itself. */
    direct: List<SessionRecord>,
    onLink: (String?) -> Unit,
    onAllowRoute: (() -> Unit)?,
    /** Where it came from, in a sentence. */
    recordedBy: String,
    version: Any? = null,
): WorkoutDetails {
    val candidates = remember(session, direct) { linkCandidates(session, direct) }
    return WorkoutDetails(
        measured = listOf(recordedBy),
        notice = onAllowRoute?.let { allow -> {
            FitCard(padding = 16.dp) {
                Text(tr("This workout has a GPS route"), style = MaterialTheme.typography.titleSmall)
                Text(tr("Health Connect asks you to allow KinAttic to see it."), style = MaterialTheme.typography.bodySmall)
                Button(onClick = allow) { Text(tr("Show route")) }
            }
        } },
        cards = listOf { LinkCard(session, linkedTo, candidates, onLink) },
        version = version,
    )
}

/**
 * Which KinAttic workout this band workout belongs to. When it belongs to one, it doesn't count a
 * second time and its heart rate shows in that workout's charts. The person can pick another
 * workout, keep it on its own, or go back to matching by time.
 */
@Composable
private fun LinkCard(session: SessionRecord, linkedTo: SessionRecord?, candidates: List<SessionRecord>, onLink: (String?) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val link = session.tags[HealthImport.TAG_LINK]
    val fmt = DateTimeFormatter.ofPattern(tr("EEE d MMM, HH:mm"), I18n.locale)
    fun describe(s: SessionRecord) = "${trData(s.title)} · ${Instant.ofEpochMilli(s.startEpochMs).atZone(ZoneId.systemDefault()).format(fmt)} · ${s.activeSeconds / 60} min"
    FitCard(padding = 16.dp) {
        Text(tr("Workout in KinAttic"), style = MaterialTheme.typography.titleSmall)
        Text(
            when {
                linkedTo != null -> tr("Part of {0}. It counts once, and the band's heart rate shows in that workout's charts.", describe(linkedTo))
                link == HealthImport.LINK_NONE -> tr("Counted on its own, as you chose.")
                else -> tr("Counted on its own: no workout recorded in KinAttic ran at the same time.")
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        Text(
            if (link == null) tr("Matched by time.") else tr("Set by hand."),
            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
        )
        OutlinedButton(onClick = { picking = true }) { Text(tr("Choose workout")) }
    }
    if (picking) {
        AlertDialog(
            onDismissRequest = { picking = false },
            containerColor = FitColors.Card,
            title = { Text(tr("Attach to which workout?")) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    @Composable
                    fun option(label: String, selected: Boolean, value: String?) {
                        Row(
                            Modifier.fillMaxWidth().clickable { onLink(value); picking = false }.padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = selected, onClick = { onLink(value); picking = false })
                            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 8.dp))
                        }
                    }
                    option(tr("Match by time (automatic)"), link == null, null)
                    candidates.forEach { c -> option(describe(c), link == c.id, c.id) }
                    if (candidates.isEmpty()) Text(tr("No KinAttic workouts within 12 hours."), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 8.dp))
                    option(tr("Keep it on its own"), link == HealthImport.LINK_NONE, HealthImport.LINK_NONE)
                }
            },
            confirmButton = { TextButton(onClick = { picking = false }) { Text(tr("Cancel")) } },
        )
    }
}

/** KinAttic workouts within 12 hours of a band workout, nearest first: what it can be attached to. */
fun linkCandidates(band: SessionRecord, direct: List<SessionRecord>): List<SessionRecord> {
    val window = 12 * 3_600_000L
    fun gap(s: SessionRecord) = maxOf(0L, maxOf(s.startEpochMs, band.startEpochMs) - minOf(s.endEpochMs, band.endEpochMs))
    return direct.filter { gap(it) <= window }.sortedBy { gap(it) }.take(12)
}

/** 220 minus age from the body profile, or 190 when there is none. */
fun maxHeartRate(all: List<Record>): Int {
    val age = all.ageYears(LocalDate.now().year) ?: return 190
    return (220 - age).coerceIn(120, 220)
}
