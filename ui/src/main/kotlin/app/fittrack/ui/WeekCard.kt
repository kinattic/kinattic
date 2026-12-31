package app.fittrack.ui

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.plugin.tr
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters

/** One number on [ThisWeekCard]. */
class WeekStat(val label: String, val value: String, val unit: String? = null)

/** The week the cards count, Monday to Sunday, in the phone's time zone. */
object Week {
    private val zone get() = ZoneId.systemDefault()

    fun monday(): LocalDate = LocalDate.now(zone).with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** 0 for Monday of this week up to 6 for Sunday; null outside this week. */
    fun dayOf(epochMs: Long): Int? {
        val d = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
        val i = monday().until(d).days
        return i.takeIf { d >= monday() && it in 0..6 }
    }

    /** What each day of this week adds up to: [items] are (start, amount). */
    fun bars(items: List<Pair<Long, Double>>): List<Double> {
        val days = DoubleArray(7)
        items.forEach { (at, v) -> dayOf(at)?.let { days[it] += v } }
        return days.toList()
    }

    /** "1:05" for an hour and five minutes. */
    fun time(seconds: Long): String = "%d:%02d".format(seconds / 3600, seconds / 60 % 60)
}

/**
 * The "This week" card every sport page shows. Plain numbers only (user, Dec 30: no ring, no bars): how many
 * workouts, how much work, how long and how much energy, in one row across the card, and an optional [note] line.
 */
@Composable
fun ThisWeekCard(stats: List<WeekStat>, note: String? = null) {
    FitCard {
        Text(tr("THIS WEEK"), style = EyebrowStyle, color = FitColors.TextSecondary)
        StatRow(Modifier.padding(top = 8.dp)) {
            stats.forEach { Stat(it.label, it.value, unit = it.unit, valueSize = 22.sp) }
        }
        note?.let { Text(it, Modifier.padding(top = 8.dp), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary) }
    }
}
