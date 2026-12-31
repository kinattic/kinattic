package app.fittrack.app.ui

import androidx.compose.runtime.Composable
import app.fittrack.plugin.Metric
import app.fittrack.plugin.SessionRecord
import app.fittrack.plugin.tr
import app.fittrack.ui.ThisWeekCard
import app.fittrack.ui.Week
import app.fittrack.ui.WeekStat
import kotlin.math.roundToInt

/** The "This week" card of a sport from its saved sessions: how many, how long, how much energy. */
@Composable
internal fun SessionsWeekCard(sessions: List<SessionRecord>, countLabel: String) {
    val week = sessions.filter { Week.dayOf(it.startEpochMs) != null }
    ThisWeekCard(
        stats = listOf(
            WeekStat(countLabel, "${week.size}"),
            WeekStat(tr("Time"), Week.time(week.sumOf { it.activeSeconds })),
            WeekStat(tr("Burnt"), "${week.sumOf { it.summary[Metric.ACTIVE_ENERGY_BURNED] ?: 0.0 }.roundToInt()}", "kcal"),
        ),
    )
}
