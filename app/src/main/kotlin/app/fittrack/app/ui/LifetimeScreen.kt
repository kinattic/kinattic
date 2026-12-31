package app.fittrack.app.ui

import app.fittrack.ui.ChipRows
import app.fittrack.ui.toggled
import app.fittrack.ui.PickableWorkout
import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.keepsSwipes
import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import app.fittrack.ui.nearestIndex
import androidx.compose.ui.text.font.FontWeight
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.FitAccents
import app.fittrack.ui.ColorPair
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.insights.BandHistory
import app.fittrack.insights.BodyHistory
import app.fittrack.insights.History
import app.fittrack.insights.NutritionHistory
import app.fittrack.insights.PeriodSummary
import app.fittrack.insights.PersonalBest
import app.fittrack.insights.SeriesPoint
import app.fittrack.insights.TimelineEntry
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysAtBottom
import app.fittrack.ui.staysInViewWithin
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import app.fittrack.plugin.dayOf

private val longDate = DateTimeFormatter.ofPattern(tr("d MMM yyyy"), I18n.locale)
private val shortDate = DateTimeFormatter.ofPattern(tr("d MMM"), I18n.locale)
private val monthFmt = DateTimeFormatter.ofPattern(tr("MMM yyyy"), I18n.locale)
private val monthShort = DateTimeFormatter.ofPattern(tr("MMM"), I18n.locale)
private val timeFmt = DateTimeFormatter.ofPattern(tr("EEE d MMM, HH:mm"), I18n.locale)
private fun localDate(ms: Long) = dayOf(ms)
private fun Double.int() = String.format(I18n.locale, "%,d", roundToInt())
private fun Double.one() = String.format(I18n.locale, "%.1f", this)
private fun Double.signed1() = String.format(I18n.locale, "%+.1f", this)
private fun hours(seconds: Long) = if (seconds >= 36_000) "${seconds / 3600}" else String.format(I18n.locale, "%.1f", seconds / 3600.0)
private fun hm(min: Double) = "${(min / 60).toInt()}h ${(min % 60).roundToInt()}m"

private enum class Grain(val label: String) { WEEKS(tr("Weeks")), MONTHS(tr("Months")) }

/** What the trend chart can plot per week or month. Bars for totals, lines for averages and readings. */
private enum class Trend(val label: String, val unit: String, private val colors: ColorPair, val bars: Boolean, val value: (PeriodSummary) -> Double?) {
    BURN(tr("Burnt"), "kcal", FitAccents.Energy, true, { it.activeKcal }),
    TIME(tr("Active time"), "min", FitAccents.Cycling, true, { it.activeSeconds / 60.0 }),
    WORKOUTS(tr("Workouts"), tr("sessions"), FitAccents.Strength, true, { it.workouts.toDouble() }),
    INTAKE(tr("Eaten"), tr("kcal/day"), FitAccents.Nutrition, true, { it.avgIntakeKcal }),
    BALANCE(tr("Balance"), tr("kcal/day"), FitAccents.Warning, true, { it.avgBalanceKcal }),
    WEIGHT(tr("Weight"), "kg", FitAccents.Weight, false, { it.avgWeightKg }),
    FAT(tr("Body fat"), "%", FitAccents.Weight, false, { it.avgBodyFatPct }),
    STEPS(tr("Steps"), tr("per day"), FitAccents.Vitals, true, { it.avgSteps }),
    SLEEP(tr("Sleep"), tr("h/night"), FitAccents.Vitals, false, { it.avgSleepMin?.div(60) }),
    RESTING(tr("Resting HR"), "bpm", FitAccents.Strength, false, { it.avgRestingHr });

    val color: Color get() = colors.current
}

private enum class Filter(val label: String, val kind: TimelineEntry.Kind?) {
    ALL(tr("All"), null), WORKOUTS(tr("Workouts"), TimelineEntry.Kind.WORKOUT), MEALS(tr("Meals"), TimelineEntry.Kind.MEAL),
    WEIGH_INS(tr("Weigh-ins"), TimelineEntry.Kind.WEIGH_IN), SLEEP(tr("Sleep"), TimelineEntry.Kind.SLEEP),
}

/**
 * The History tab: lifetime totals, week-by-week and month-by-month trends of every kind of data,
 * body composition over time, personal bests and the full timeline of entries.
 */
@Composable
fun LifetimeScreen(history: History, pluginNames: Map<String, String>, onOpenWorkout: (String) -> Unit = {}, onDeleteWorkouts: (Set<String>) -> Unit = {}) {
    var grain by rememberSaveable { mutableStateOf(Grain.WEEKS) }
    var trend by rememberSaveable { mutableStateOf(Trend.BURN) }
    // Several kinds can be on at once; none means all.
    var filters by rememberSaveable { mutableStateOf(emptySet<Filter>()) }
    var shown by rememberSaveable { mutableIntStateOf(PAGE) }
    val periods = if (grain == Grain.WEEKS) history.weekly else history.monthly
    // Only offer trends that have data somewhere in the history.
    val trends = remember(history) { Trend.entries.filter { t -> history.weekly.any { p -> t.value(p)?.let { it != 0.0 } == true } } }
    val activeTrend = if (trend in trends) trend else trends.firstOrNull()
    val entries = remember(history, filters) { val kinds = filters.mapNotNull { it.kind }.toSet(); history.timeline.filter { kinds.isEmpty() || it.kind in kinds } }

    PickWorkouts(entries.take(shown).mapNotNull { it.workoutId }, onDelete = onDeleteWorkouts) {
        ReorderableFeed(rememberFeedState("history"), Modifier.fillMaxSize()) {
            fixed {
                ScreenHeader(
                    tr("History"),
                    eyebrow = history.firstDate?.let { (if (history.trackedDays == 1) tr("Since {0} · {1} day", it.format(longDate), history.trackedDays) else tr("Since {0} · {1} days", it.format(longDate), history.trackedDays)) } ?: tr("All your data"),
                )
            }
            if (history.firstDate == null) {
                card("empty") {
                    FitCard {
                        Text(tr("Nothing recorded yet"), style = MaterialTheme.typography.titleMedium)
                        Text(tr("Rides, gym sessions, meals, weigh-ins and band data all collect here over time, with weekly and monthly trends."), style = MaterialTheme.typography.bodySmall)
                    }
                }
                return@ReorderableFeed
            }
            card("totals", tr("Lifetime totals")) { LifetimeHero(history) }

            if (activeTrend != null) {
                section("trends", tr("Trends")) {
                    item { SectionTitle(tr("Trends")) }
                    item { TrendCard(periods, grain, activeTrend, trends, onGrain = { grain = it }, onTrend = { trend = it }) }
                }
                card("periods", tr("Weekly and monthly")) { PeriodsCard(periods, grain) }
            }
            history.body?.let { b -> card("body", tr("Body")) { BodyCard(b) } }
            if (history.byActivity.isNotEmpty()) card("activities", tr("Activities")) { ActivitiesCard(history) }
            history.nutrition?.let { n -> card("nutrition", tr("Nutrition")) { NutritionCard(n) } }
            history.band?.let { b -> card("band", tr("Band")) { BandCard(b) } }
            if (history.bests.isNotEmpty()) card("bests", tr("Personal bests")) { BestsCard(history.bests) }

            section("timeline", tr("Timeline")) {
                item { SectionTitle(tr("Timeline")) }
                item {
                    FilterChipRow(Filter.entries.filter { it.kind != null }, filters, { it.label }, all = Filter.ALL.label) { filters = it; shown = PAGE }
                }
                val page = entries.take(shown)
                // One card per month.
                page.groupBy { YearMonth.from(localDate(it.epochMs)) }.forEach { (month, list) ->
                    item("c$month${filters.sorted()}") {
                        Text(month.format(monthFmt).uppercase(), style = MaterialTheme.typography.labelMedium, color = FitColors.TextSecondary, modifier = Modifier.padding(start = 4.dp, top = 6.dp))
                        Spacer(Modifier.height(8.dp))
                        FitCard {
                            list.forEach { e ->
                                val row = @Composable { TimelineRow(e, pluginNames, onOpenWorkout) }
                                e.workoutId?.let { PickableWorkout(it, e.title, inCard = true, row) } ?: row()
                            }
                        }
                    }
                }
                if (entries.isEmpty()) item { Text(tr("No entries of this kind yet."), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(4.dp)) }
                if (entries.size > shown) {
                    item {
                        TextButton(onClick = { shown += PAGE }, modifier = Modifier.fillMaxWidth()) {
                            Text(tr("Show more ({0} older)", entries.size - shown))
                        }
                    }
                }
            }
            card("sources", tr("Sources")) {
                Text(
                    tr("Sources: ") + history.sources.entries.sortedByDescending { it.value }
                        .joinToString { "${pluginNames[it.key] ?: it.key.substringAfterLast('.')} (${it.value})" },
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(horizontal = 4.dp),
                )
            }
        }
    }
}

private const val PAGE = 40

@Composable
private fun LifetimeHero(h: History) {
    val t = h.totals
    HeroCard(FitColors.HeroGradient, Modifier.fillMaxWidth(), deep = false) {
        Text(tr("ALL TIME"), style = MaterialTheme.typography.labelMedium, color = FitColors.TextSecondary)
        StatRow(columns = 3) {
            Stat(tr("Workouts"), t.workouts.toString(), color = FitColors.Strength)
            Stat(tr("Active"), hours(t.activeSeconds), unit = "h", color = FitColors.Cycling)
            Stat(tr("Burnt"), t.activeKcal.int(), unit = "kcal", color = FitColors.Energy, valueSize = 22.sp)
        }
        StatRow(columns = 3) {
            Stat(tr("Active days"), "${h.activeDays}", unit = tr("of {0}", h.trackedDays), valueSize = 20.sp)
            Stat(tr("Meals"), t.mealsLogged.toString(), valueSize = 20.sp, color = FitColors.Nutrition)
            if (t.distanceM > 0) Stat(tr("Distance"), (t.distanceM / 1000).one(), unit = "km", valueSize = 20.sp)
            else Stat(tr("Weigh-ins"), t.weighIns.toString(), valueSize = 20.sp, color = FitColors.Weight)
        }
        if (t.strengthVolumeKg > 0) {
            Text(tr("{0} kg lifted in total", t.strengthVolumeKg.int()), style = MaterialTheme.typography.bodySmall)
        }
    }
}

/** Chips to choose one of [options], on rows that wrap; [color] is that of an unchosen one. */
@Composable
internal fun <T> ChipRow(options: List<T>, selected: T?, label: (T) -> String, color: Color = FitColors.Card, onSelect: (T) -> Unit) {
    ChipRows {
        options.forEach { o -> RowChip(label(o), o == selected, color) { onSelect(o) } }
    }
}

/**
 * Filter chips of which several can be on at once, on rows that wrap. The [all] chip, when given,
 * is on while none of the others is, and tapping it takes them all off.
 */
@Composable
internal fun <T> FilterChipRow(options: List<T>, selected: Set<T>, label: (T) -> String, color: Color = FitColors.Card, all: String? = null, onChange: (Set<T>) -> Unit) {
    ChipRows {
        if (all != null) RowChip(all, selected.isEmpty(), color) { onChange(emptySet()) }
        options.forEach { o -> RowChip(label(o), o in selected, color) { onChange(selected.toggled(o)) } }
    }
}

@Composable
private fun RowChip(text: String, selected: Boolean, color: Color, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(text, maxLines = 1, softWrap = false) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = FitColors.Accent,
            selectedLabelColor = Color.White,
            containerColor = color,
            labelColor = FitColors.TextSecondary,
        ),
        border = null,
    )
}

private fun periodLabel(p: PeriodSummary, grain: Grain) =
    if (grain == Grain.WEEKS) p.start.format(shortDate) else p.start.format(if (p.start.monthValue == 1) monthFmt else monthShort)

@Composable
private fun TrendCard(
    all: List<PeriodSummary>, grain: Grain, trend: Trend, trends: List<Trend>,
    onGrain: (Grain) -> Unit, onTrend: (Trend) -> Unit,
) {
    val periods = all.takeLast(if (grain == Grain.WEEKS) 26 else 24)
    val values = periods.map { trend.value(it)?.takeIf { v -> trend != Trend.BALANCE || v != 0.0 } }
    val known = values.filterNotNull()
    // The week or month under a finger, read in place of the current one.
    var picked by remember(periods, trend) { mutableStateOf<Int?>(null) }
    FitCard {
        ChipRow(Grain.entries, grain, { it.label }, onSelect = onGrain)
        ChipRow(trends, trend, { it.label }, onSelect = onTrend)
        StatRow {
            val at = picked?.takeIf { it < periods.lastIndex }
            val current = if (at != null) values[at] else values.lastOrNull()
            val name = when {
                at != null && grain == Grain.WEEKS -> tr("Week of {0}", periods[at].start.format(shortDate))
                at != null -> periods[at].start.format(monthFmt)
                grain == Grain.WEEKS -> tr("This week")
                else -> tr("This month")
            }
            Stat(name, current?.let { fmt(trend, it) } ?: "–", unit = trend.unit, color = trend.color, valueSize = 22.sp)
            Stat(tr("Average"), known.takeIf { it.isNotEmpty() }?.average()?.let { fmt(trend, it) } ?: "–", unit = trend.unit, valueSize = 22.sp)
            val firstLast = known.firstOrNull()?.let { f -> known.last() - f }
            if (!trend.bars && firstLast != null && known.size > 1) Stat(tr("Change"), (if (firstLast > 0) "+" else "") + fmt(trend, firstLast), unit = trend.unit, valueSize = 22.sp)
            else Stat(tr("Best"), known.maxOrNull()?.let { fmt(trend, it) } ?: "–", unit = trend.unit, valueSize = 22.sp)
        }
        TrendChart(values, trend.color, trend.bars, picked) { picked = it }
        Row(Modifier.fillMaxWidth()) {
            periods.firstOrNull()?.let { Text(periodLabel(it, grain), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f)) }
            periods.lastOrNull()?.let { Text(periodLabel(it, grain), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End) }
        }
        if (all.size > periods.size) Text((if (grain == Grain.WEEKS) tr("Showing the last {0} weeks.", periods.size) else tr("Showing the last {0} months.", periods.size)), style = MaterialTheme.typography.bodySmall)
    }
}

private fun fmt(trend: Trend, v: Double) = when (trend) {
    Trend.WEIGHT, Trend.FAT, Trend.SLEEP -> v.one()
    else -> v.int()
}

/** Bars from a zero baseline (negative values go down) or a line through the known points. */
@Composable
private fun TrendChart(values: List<Double?>, color: Color, bars: Boolean, picked: Int?, onPick: (Int?) -> Unit) {
    val known = values.filterNotNull()
    if (known.isEmpty()) {
        Text(tr("No data in this range."), style = MaterialTheme.typography.bodySmall)
        return
    }
    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    // Only the weeks or months with a value can be picked.
    val withValue = values.indices.filter { values[it] != null && (!bars || values[it] != 0.0) }
    val places = withValue.map { (it + 0.5f) / values.size }
    Canvas(
        Modifier.fillMaxWidth().height(150.dp).reachesOut().readsByFinger(values, bars, start = CHART_REACH, end = CHART_REACH) { at -> onPick(nearestIndex(places, at)?.let { withValue[it] }) }.padding(horizontal = CHART_REACH),
    ) {
        val slot = size.width / values.size
        picked?.let { drawLine(axis.copy(alpha = 0.7f), Offset(slot * it + slot / 2, 0f), Offset(slot * it + slot / 2, size.height), 1.dp.toPx()) }
        if (bars) {
            val hi = max(known.max(), 0.0); val lo = min(known.min(), 0.0)
            val span = (hi - lo).takeIf { it > 0 } ?: 1.0
            fun y(v: Double) = size.height * (hi - v).toFloat() / span.toFloat()
            val zero = y(0.0)
            drawLine(axis.copy(alpha = 0.3f), Offset(0f, zero), Offset(size.width, zero), 1.dp.toPx())
            val w = min(slot * 0.62f, 22.dp.toPx())
            values.forEachIndexed { i, v ->
                if (v == null || v == 0.0) return@forEachIndexed
                val top = min(y(v), zero); val bottom = max(y(v), zero)
                val c = if (i == (picked ?: values.lastIndex)) color else color.copy(alpha = 0.6f)
                drawRoundRect(c, Offset(slot * i + (slot - w) / 2, top), Size(w, max(bottom - top, 2f)), CornerRadius(min(4.dp.toPx(), w / 2)))
            }
        } else {
            val pad = max((known.max() - known.min()) * 0.15, 0.5)
            val hi = known.max() + pad; val lo = known.min() - pad
            fun y(v: Double) = size.height * (hi - v).toFloat() / (hi - lo).toFloat()
            drawLine(axis.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            var prev: Offset? = null
            values.forEachIndexed { i, v ->
                if (v == null) return@forEachIndexed
                val pt = Offset(slot * i + slot / 2, y(v))
                prev?.let { drawLine(color, it, pt, 2.5.dp.toPx()) }
                drawCircle(color, 3.5.dp.toPx(), pt)
                prev = pt
            }
            picked?.let { i -> values.getOrNull(i)?.let { v -> drawCircle(color, 6.dp.toPx(), Offset(slot * i + slot / 2, y(v))) } }
        }
    }
}

/** One line per week or month, newest first: the history in numbers. */
@Composable
private fun PeriodsCard(periods: List<PeriodSummary>, grain: Grain) {
    var expanded by remember { mutableStateOf(false) }
    val list = periods.asReversed().let { if (expanded) it else it.take(6) }
    val inView = rememberInViewState()
    FitCard(Modifier.staysInViewWithin(inView)) {
        Text(if (grain == Grain.WEEKS) tr("Week by week") else tr("Month by month"), style = MaterialTheme.typography.titleMedium)
        list.forEach { p ->
            val title = if (grain == Grain.WEEKS) tr("Week of {0}", p.start.format(shortDate)) else p.start.format(monthFmt)
            val parts = listOfNotNull(
                if (p.workouts > 0) (if (p.workouts == 1) tr("{0} workout, {1}, {2} kcal burnt", p.workouts, formatMinutes(p.activeSeconds), p.activeKcal.int()) else tr("{0} workouts, {1}, {2} kcal burnt", p.workouts, formatMinutes(p.activeSeconds), p.activeKcal.int())) else tr("No workouts"),
                p.avgIntakeKcal?.let { (if (p.loggedFoodDays == 1) tr("{0} kcal/day eaten ({1} day logged)", it.int(), p.loggedFoodDays) else tr("{0} kcal/day eaten ({1} days logged)", it.int(), p.loggedFoodDays)) },
                p.avgBalanceKcal?.let { tr("{0} kcal/day {1}", abs(it).int(), if (it < 0) tr("deficit") else tr("surplus")) },
                p.lastWeightKg?.let { "${it.one()} kg" + (p.avgBodyFatPct?.let { f -> tr(", {0} % fat", f.one()) } ?: "") },
                p.avgSteps?.let { tr("{0} steps/day", it.int()) },
                p.avgSleepMin?.let { tr("{0} sleep", hm(it)) },
            )
            Column(Modifier.padding(vertical = 4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(parts.joinToString(" · "), style = MaterialTheme.typography.bodySmall)
            }
        }
        if (periods.size > 6) {
            TextButton(onClick = { if (expanded) inView.collapse { expanded = false } else expanded = true }, modifier = Modifier.staysAtBottom(inView, expanded)) { Text(if (expanded) tr("Show fewer") else tr("Show all {0}", periods.size)) }
        }
    }
}

private fun formatMinutes(seconds: Long) = if (seconds >= 3600) "${seconds / 3600} h ${(seconds % 3600) / 60} min" else "${seconds / 60} min"

@Composable
private fun CardTitle(icon: androidx.compose.ui.graphics.vector.ImageVector, color: Color, title: String, subtitle: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconBadge(icon, color)
        Column(Modifier.weight(1f).padding(start = 14.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            subtitle?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }
    }
}

@Composable
private fun BodyCard(b: BodyHistory) {
    FitCard {
        CardTitle(FitIcons.Scale, FitColors.Weight, tr("Body"), b.weight.firstOrNull()?.let { tr("{0} weigh-ins since {1}", b.weight.size, localDate(it.epochMs).format(longDate)) })
        if (b.currentKg != null) {
            StatRow(columns = 3) {
                Stat(tr("Start"), b.startKg!!.one(), unit = "kg")
                Stat(tr("Now"), b.currentKg!!.one(), unit = "kg", color = FitColors.Weight)
                Stat(tr("Change"), b.changeKg!!.signed1(), unit = "kg")
            }
            SeriesChart(b.weight, FitColors.Weight, "kg")
            Text(tr("Range {0}–{1} kg", b.lowestKg!!.one(), b.highestKg!!.one()), style = MaterialTheme.typography.bodySmall)
        }
        if (b.currentFatPct != null) {
            StatRow(columns = 3) {
                Stat(tr("Fat start"), b.startFatPct!!.one(), unit = "%")
                Stat(tr("Fat now"), b.currentFatPct!!.one(), unit = "%", color = FitColors.Warning)
                Stat(tr("Change"), b.changeFatPct!!.signed1(), unit = tr("pts"))
            }
            if (b.bodyFat.size > 1) SeriesChart(b.bodyFat, FitColors.Warning, "%")
            val fat = b.fatMassChangeKg; val lean = b.leanMassChangeKg
            if (fat != null && lean != null) {
                Text(tr("Fat mass {0} kg, lean mass {1} kg since the first reading.", fat.signed1(), lean.signed1()), style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/** Every point of a long series as a line over real time. */
@Composable
private fun SeriesChart(points: List<SeriesPoint>, color: Color, unit: String) {
    if (points.size < 2) return
    val t0 = points.first().epochMs; val t1 = max(points.last().epochMs, t0 + 1)
    val lo = points.minOf { it.value } - 0.5; val hi = points.maxOf { it.value } + 0.5
    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    // The reading under a finger, written in place of the dates below.
    var picked by remember(points) { mutableStateOf<Int?>(null) }
    val places = remember(points) { points.map { (it.epochMs - t0).toFloat() / (t1 - t0).toFloat() } }
    val card = FitColors.Card
    Canvas(Modifier.fillMaxWidth().height(120.dp).reachesOut().readsByFinger(points, start = CHART_REACH, end = CHART_REACH) { picked = nearestIndex(places, it) }.padding(horizontal = CHART_REACH)) {
        fun x(t: Long) = size.width * (t - t0).toFloat() / (t1 - t0).toFloat()
        fun y(v: Double) = size.height * (hi - v).toFloat() / (hi - lo).toFloat()
        drawLine(axis.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
        for (i in 1 until points.size) {
            drawLine(color, Offset(x(points[i - 1].epochMs), y(points[i - 1].value)), Offset(x(points[i].epochMs), y(points[i].value)), 2.dp.toPx())
        }
        if (points.size <= 90) points.forEach { drawCircle(color, 3.dp.toPx(), Offset(x(it.epochMs), y(it.value))) }
        picked?.let { points.getOrNull(it) }?.let { p ->
            val c = Offset(x(p.epochMs), y(p.value))
            drawLine(axis.copy(alpha = 0.7f), Offset(c.x, 0f), Offset(c.x, size.height), 1.dp.toPx())
            drawCircle(card, 7.dp.toPx(), c)
            drawCircle(color, 5.dp.toPx(), c)
        }
    }
    val shown = picked?.let { points.getOrNull(it) }
    if (shown != null) Text(
        "${localDate(shown.epochMs).format(longDate)} · ${shown.value.one()} $unit",
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = color,
        modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center,
    ) else Row(Modifier.fillMaxWidth()) {
        Text(localDate(t0).format(longDate), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        Text(localDate(t1).format(longDate), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), textAlign = TextAlign.End)
    }
}

@Composable
private fun ActivitiesCard(h: History) {
    FitCard {
        CardTitle(FitIcons.Flame, FitColors.Energy, tr("Activities"), tr("Every workout from every source"))
        h.byActivity.forEach {
            ListRow(
                it.activity.icon, it.activity.color, it.activity.label,
                (if (it.sessions == 1) tr("{0} session · {1}", it.sessions, formatMinutes(it.activeSeconds)) else tr("{0} sessions · {1}", it.sessions, formatMinutes(it.activeSeconds))),
                trailing = "${it.activeKcal.int()} kcal",
            )
        }
    }
}

@Composable
private fun NutritionCard(n: NutritionHistory) {
    FitCard {
        CardTitle(FitIcons.Food, FitColors.Nutrition, tr("Nutrition"), (if (n.loggedDays == 1) tr("{0} entries over {1} logged day", n.meals, n.loggedDays) else tr("{0} entries over {1} logged days", n.meals, n.loggedDays)))
        StatRow(Modifier.fillMaxWidth()) {
            Stat(tr("Avg per day"), n.avgKcal.int(), unit = "kcal", color = FitColors.Nutrition, valueSize = 22.sp)
            Stat(tr("Protein"), n.avgProteinG.int(), unit = "g", valueSize = 22.sp)
            Stat(tr("Carbs"), n.avgCarbsG.int(), unit = "g", valueSize = 22.sp)
            Stat(tr("Fat"), n.avgFatG.int(), unit = "g", valueSize = 22.sp)
        }
        n.daysWithinGoal?.let { Text(tr("Within your calorie goal on {0} of {1} logged days.", it, n.loggedDays), style = MaterialTheme.typography.bodyMedium) }
        n.cumulativeBalanceKcal?.let {
            Text(
                tr("Total {0} kcal {1} on logged days (about {2} kg).", abs(it).int(), if (it < 0) tr("deficit") else tr("surplus"), (abs(it) / app.fittrack.insights.Energy.KCAL_PER_KG).one()),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun BandCard(b: BandHistory) {
    FitCard {
        CardTitle(FitIcons.Watch, FitColors.Vitals, tr("Band and vitals"), null)
        StatRow(Modifier.fillMaxWidth()) {
            Stat(tr("Avg steps"), b.avgSteps?.int() ?: "–", color = FitColors.Vitals, valueSize = 22.sp)
            Stat(tr("Avg sleep"), b.avgSleepMin?.let { hm(it) } ?: "–", valueSize = 22.sp)
            Stat(tr("Resting HR"), b.restingLatest?.value?.int() ?: "–", unit = "bpm", valueSize = 22.sp)
        }
        if (b.daysWithSteps > 0) Text(tr("{0} steps over {1} days", b.totalSteps.int(), b.daysWithSteps) + (b.bestStepsDay?.let { tr(", best {0} on {1}", it.value.int(), localDate(it.epochMs).format(shortDate)) } ?: "") + ".", style = MaterialTheme.typography.bodySmall)
        if (b.nights > 0) Text((if (b.nights == 1) tr("{0} night of sleep recorded.", b.nights) else tr("{0} nights of sleep recorded.", b.nights)), style = MaterialTheme.typography.bodySmall)
        val f = b.restingFirst; val l = b.restingLatest
        if (f != null && l != null && l.epochMs > f.epochMs) {
            Text(tr("Resting heart rate {0} → {1} bpm since {2}.", f.value.int(), l.value.int(), localDate(f.epochMs).format(longDate)), style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun BestsCard(bests: List<PersonalBest>) {
    FitCard {
        CardTitle(FitIcons.Bolt, FitColors.Warning, tr("Personal bests"), null)
        bests.forEach { b ->
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(b.label, style = MaterialTheme.typography.titleSmall)
                    Text(listOfNotNull(b.detail, localDate(b.epochMs).format(longDate)).joinToString(" · "), style = MaterialTheme.typography.bodySmall, maxLines = 1)
                }
                Spacer(Modifier.width(8.dp))
                Text("${if (b.unit == "km") b.value.one() else b.value.int()} ${b.unit}", style = MaterialTheme.typography.titleSmall)
            }
        }
    }
}

/** Null for what is not a workout: meals, nights and weigh-ins are not picked here. */
private val TimelineEntry.workoutId get() = sessionId.takeIf { kind == TimelineEntry.Kind.WORKOUT }

@Composable
private fun TimelineRow(e: TimelineEntry, pluginNames: Map<String, String>, onOpenWorkout: (String) -> Unit) {
    val plugin = installedPlugins().firstOrNull { it.id == e.pluginId }
    val (icon, color) = when (e.kind) {
        TimelineEntry.Kind.WEIGH_IN -> FitIcons.Scale to FitColors.Weight
        else -> (plugin?.icon ?: e.activity?.icon ?: FitIcons.Flame) to (plugin?.color ?: e.activity?.color ?: FitColors.Energy)
    }
    val time = Instant.ofEpochMilli(e.epochMs).atZone(ZoneId.systemDefault()).format(timeFmt)
    val source = pluginNames[e.pluginId] ?: e.pluginId.substringAfterLast('.')
    ListRow(icon, color, e.title, listOf(time, e.detail, source).filter { it.isNotBlank() }.joinToString(" · "), trailing = e.value, onClick = e.sessionId?.let { id -> { onOpenWorkout(id) } })
}
