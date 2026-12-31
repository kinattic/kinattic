package app.fittrack.run.android.ui

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.run.CompletedRun
import app.fittrack.run.PersonalRecords
import app.fittrack.run.RunKind
import app.fittrack.run.RunRecords
import app.fittrack.run.android.RunController
import app.fittrack.shared.Format
import app.fittrack.ui.BandHeartRateCard
import app.fittrack.ui.BandMessage
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.Tag
import app.fittrack.ui.WorkoutDetails

/** What the Run tab adds to the page of a finished run or walk: records, splits, pace, best efforts and laps. */
@Composable
fun runDetails(c: RunController, session: SessionRecord, onShare: (CompletedRun) -> Unit, onOpenBand: () -> Unit): WorkoutDetails? {
    val history by c.history.collectAsStateWithLifecycle()
    val settings by c.settings.collectAsStateWithLifecycle()
    val message = c.recordings?.message?.collectAsStateWithLifecycle()?.value
    val run = remember(history, session.id) { history.firstOrNull { it.recordId == session.id } } ?: return null
    val unit = settings.unit
    val newPrs = remember(run.id, history.size) { PersonalRecords.newIn(run, history) }
    val bandMessage = message?.takeIf { it.workoutId == run.id }?.text
    return WorkoutDetails(
        place = if (run.kind == RunKind.TREADMILL) tr("Treadmill") else null,
        badges = newPrs.map { "PR $it" },
        share = if (run.track.isNotEmpty()) ({ onShare(run) }) else null,
        notice = when {
            RunRecords.needsHeartRate(run) -> ({ BandHeartRateCard(bandMessage, FitColors.Running, onFetch = { c.recordings?.look(run.id) }, onOpenBand = onOpenBand) })
            bandMessage != null -> ({ BandMessage(bandMessage) })
            else -> null
        },
        cards = buildList {
            if (run.splits.isNotEmpty()) add {
                FitCard(padding = 16.dp) {
                    Text(tr("Splits"), style = MaterialTheme.typography.titleSmall)
                    SplitBars(run.splits, unit)
                }
            }
            if (run.samples.size > 3) add {
                FitCard(padding = 16.dp) {
                    Text(tr("Pace"), style = MaterialTheme.typography.titleSmall)
                    PaceChart(run.samples, unit)
                }
            }
            if (run.bestEfforts.isNotEmpty()) add {
                FitCard(padding = 16.dp) {
                    Text(tr("Best efforts"), style = MaterialTheme.typography.titleSmall)
                    run.bestEfforts.forEach { e ->
                        Row {
                            Text(e.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            if (e.name in newPrs) Tag("PR", FitColors.Running, Modifier.padding(end = 8.dp))
                            Text(Format.clock(e.durationS.toLong()), style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
            if (run.laps.isNotEmpty()) add {
                FitCard(padding = 16.dp) {
                    Text(tr("Laps"), style = MaterialTheme.typography.titleSmall)
                    run.laps.forEach { l ->
                        Row {
                            Text(tr("Lap {0}", l.index), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            Text("${Format.distance(l.distanceM, unit)} ${unit.short} · ${Format.clock(l.durationS.toLong())} · ${Format.pace(l.paceSPerKm, unit)}", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        },
    )
}
