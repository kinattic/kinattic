package app.fittrack.app.ui

import kotlinx.coroutines.flow.onStart
import app.fittrack.app.plugins.guarded
import app.fittrack.ui.toggled
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.FormerPlugins
import app.fittrack.insights.CollectedData
import app.fittrack.insights.DataDay
import app.fittrack.insights.DataEntry
import app.fittrack.insights.DataKind
import app.fittrack.insights.DataSource
import app.fittrack.insights.LatestValue
import app.fittrack.insights.TimelineTrace
import app.fittrack.plugin.I18n
import app.fittrack.plugin.SeriesRecord
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Tag
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysAtBottom
import app.fittrack.ui.staysInViewWithin
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

/** One day of one kind of value: of one source, or with an empty [source] of all of them. */
data class DataPlace(val source: String, val kind: String, val day: LocalDate) {
    fun encode() = "$source|$kind|$day"

    companion object {
        fun decode(text: String): DataPlace? = text.split('|').takeIf { it.size == 3 }
            ?.let { (s, k, d) -> runCatching { DataPlace(s, k, LocalDate.parse(d)) }.getOrNull() }
    }
}

private val zone get() = ZoneId.systemDefault()
private fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone)
private fun format(pattern: String) = DateTimeFormatter.ofPattern(pattern, I18n.locale)
private fun dayText(d: LocalDate): String = when (d) {
    LocalDate.now(zone) -> tr("Today")
    else -> d.format(format(if (d.year == LocalDate.now(zone).year) tr("EEE d MMM") else tr("d MMM yyyy")))
}
private fun timeText(ms: Long) = at(ms).format(format(tr("HH:mm")))
private fun whenText(ms: Long) = "${dayText(at(ms).toLocalDate())}, ${timeText(ms)}"
private fun spanText(fromMs: Long, toMs: Long) = if (timeText(fromMs) == timeText(toMs)) timeText(fromMs) else "${timeText(fromMs)}–${timeText(toMs)}"

private fun DataKind.number(v: Double) = String.format(I18n.locale, "%,.${decimals}f", v)
private fun DataKind.show(v: Double) = if (unit.isEmpty()) number(v) else "${number(v)} $unit"
private fun DataKind.range(low: Double?, high: Double?): String? = when {
    low != null && high != null && number(low) != number(high) -> "${number(low)}–${number(high)}"
    low == null && high != null -> tr("max {0}", number(high))
    else -> null
}
private fun readingsText(n: Int) = if (n == 1) tr("{0} reading", n) else tr("{0} readings", String.format(I18n.locale, "%,d", n))

/** A plugin as its own card shows it; one that was deleted goes by the end of its id. */
private class Look(val name: String, val icon: ImageVector, val color: Color)

private fun look(id: String): Look =
    BuiltInPlugin[id]?.let { Look(it.name, it.icon, it.color) }
        ?: InstalledPlugin.list(all = true).firstOrNull { it.id == id }?.let { Look(it.label, it.icon, it.color) }
        ?: FormerPlugins[id]?.let { Look(it.name, FitIcons.Watch, FitColors.Vitals) }
        ?: Look(id.substringAfterLast('.'), FitIcons.Bolt, FitColors.TextSecondary)

private fun DataSource.label() = device ?: look(pluginId).name

/** What each source of a kind is drawn in. The colour stays with it when others are hidden. */
private fun colors(sources: List<DataSource>, page: String): Map<DataSource, Color> =
    if (sources.size == 1) mapOf(sources[0] to look(page.ifEmpty { sources[0].pluginId }).color)
    else sources.mapIndexed { i, s -> s to sourceColor(i) }.toMap()

private enum class DataRange(val label: String, val days: Long?) { WEEK(tr("Week"), 7), MONTH(tr("Month"), 31), YEAR(tr("Year"), 365), ALL(tr("All"), null) }

@Composable
private fun DataPage(content: LazyListScope.() -> Unit) = Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
    LazyColumn(
        Modifier.safeDrawingPadding(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

private fun LazyListScope.loading() = item { Box(Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }

/**
 * What one source collected, or with an empty [sourceId] all of them side by side: the newest values, and for
 * each kind of value a chart and every day back to the first reading. Works for any plugin, also one that is off.
 */
@Composable
fun CollectedDataScreen(app: FitTrackApp, sourceId: String, onOpenSource: (String) -> Unit, onOpenData: (String) -> Unit, onOpenDay: (DataPlace) -> Unit) {
    val all by app.collected.collectAsStateWithLifecycle()
    val stored = remember(all, sourceId) { all?.let { if (sourceId.isEmpty()) it else it.of(sourceId) } }
    // The newest values also come from what a band keeps by the minute.
    val data by produceState(stored, stored) {
        value = stored
        val now = System.currentTimeMillis()
        if (stored != null) value = withContext(Dispatchers.Default) { app.withReadings(stored, sourceId.ifEmpty { null }, now - 86_400_000L, now) }
    }
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    // Several kinds can be on at once, each with its own chart; none picked means the first.
    var picked by rememberSaveable { mutableStateOf(emptySet<String>()) }
    var rangeName by rememberSaveable { mutableStateOf("") }
    var hidden by remember { mutableStateOf(emptyMap<String, Set<DataSource>>()) }

    val shown = data
    val chosen = shown?.kinds?.let { kinds -> kinds.filter { it.key in picked }.ifEmpty { kinds.take(1) } }.orEmpty()
    val charts = remember(stored, chosen) {
        chosen.map { k -> KindChart(k, stored?.days(k).orEmpty(), stored?.sources(k).orEmpty()) }
    }
    fun visible(c: KindChart) = hidden[c.kind.key].orEmpty().let { off -> c.days.filter { it.source !in off } }

    DataPage {
        item { if (sourceId.isEmpty()) ScreenHeader(tr("All data"), eyebrow = tr("Settings")) else ScreenHeader(look(sourceId).name, eyebrow = tr("Collected data")) }
        if (shown == null) { loading(); return@DataPage }
        item(key = "about") { AboutCard(app, sourceId, stored ?: shown, shown.last, sourceId in off, onOpenSource) }
        if (chosen.isEmpty()) return@DataPage
        if (sourceId.isEmpty()) item(key = "sources") {
            SectionTitle(tr("By source"))
            // Also the ones that are off or deleted, which the settings no longer list.
            val named = remember(shown, off) { shown.pluginIds.map { it to look(it).name + if (it in off) " (${tr("turned off")})" else "" }.sortedBy { it.second.lowercase() } }
            ChipRow(named, null, { it.second }, FitColors.CardRaised) { onOpenData(it.first) }
        }
        item(key = "latestTitle") { SectionTitle(tr("Latest values")) }
        item(key = "latest") { LatestCard(shown, sourceId) { picked = setOf(it.key); hidden = emptyMap() } }
        item(key = "kinds") {
            SectionTitle(tr("By type of data"))
            FilterChipRow(shown.kinds, chosen.toSet(), { it.label }, FitColors.CardRaised) { now ->
                // The last one stays on: there is always a chart.
                if (now.isNotEmpty()) picked = now.map { it.key }.toSet()
            }
        }
        charts.forEach { c ->
            item(key = "chart ${c.kind.key}") {
                // A month, unless the newest value is older than that.
                val range = DataRange.entries.firstOrNull { it.name == rangeName }
                    ?: if (c.days.firstOrNull()?.date?.isBefore(LocalDate.now(zone).minusDays(30)) == true) DataRange.ALL else DataRange.MONTH
                val off = hidden[c.kind.key].orEmpty()
                FitCard(padding = 16.dp) {
                    Text(c.kind.label, style = MaterialTheme.typography.titleMedium)
                    ChipRow(DataRange.entries, range, { it.label }, FitColors.CardRaised) { rangeName = it.name }
                    DaysChart(c.kind, visible(c), range, c.sources, colors(c.sources, sourceId), off) { s -> hidden = hidden + (c.kind.key to off.toggled(s)) }
                }
            }
        }
        item(key = "daysTitle") { SectionTitle(tr("Day by day")) }
        val several = charts.size > 1
        charts.flatMap { c -> visible(c).map { c to it } }.groupBy { it.second.date }.toSortedMap(reverseOrder()).forEach { (date, list) ->
            item(key = "day $date") {
                val kinds = list.groupBy({ it.first }, { it.second })
                if (!several) {
                    val (c, days) = kinds.entries.first()
                    FitCard(padding = 14.dp, onClick = { onOpenDay(DataPlace(sourceId, c.kind.key, date)) }) { DayRows(c, dayText(date), days, sourceId) }
                } else FitCard(padding = 14.dp) {
                    Text(dayText(date), style = MaterialTheme.typography.titleSmall)
                    // Each kind opens its own day.
                    kinds.forEach { (c, days) ->
                        Column(Modifier.fillMaxWidth().clickable { onOpenDay(DataPlace(sourceId, c.kind.key, date)) }.padding(vertical = 2.dp)) {
                            DayRows(c, c.kind.label, days, sourceId, kindTitle = true)
                        }
                    }
                }
            }
        }
    }
}

/** One kind of data on the page: its days from every source and the sources that have it. */
private class KindChart(val kind: DataKind, val days: List<DataDay>, val sources: List<DataSource>)

/** A day of one kind: a single row, or one per source under [title]. */
@Composable
private fun DayRows(c: KindChart, title: String, days: List<DataDay>, page: String, kindTitle: Boolean = false) {
    if (days.size == 1 && c.sources.size == 1) DayRow(c.kind, title, days[0], null)
    else {
        val palette = colors(c.sources, page)
        Text(title, style = if (kindTitle) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleSmall, color = if (kindTitle) FitColors.TextSecondary else Color.Unspecified)
        days.forEach { DayRow(c.kind, it.source.label(), it, palette[it.source]) }
    }
}

/** When something last came in, how much there is, and the way to the source's own page. */
@Composable
private fun AboutCard(app: FitTrackApp, id: String, data: CollectedData, last: DataEntry?, off: Boolean, onOpenSource: (String) -> Unit) {
    val synced by remember(id) { app.plugin(id)?.takeIf { id !in app.failedPlugins }?.let { p -> p.guarded("changes", flowOf<Any?>(null)) { changes }.onStart { emit(null) }.map { p.guarded("lastSync", null) { lastSyncEpochMs() } } } ?: flowOf(null) }.collectAsStateWithLifecycle(null)
    FitCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val l = if (id.isEmpty()) null else look(id)
            IconBadge(l?.icon ?: FitIcons.Chart, l?.color ?: FitColors.Accent)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(
                    synced?.let { tr("Last synced {0}", whenText(it)) } ?: last?.let { tr("Last reading {0}", if (it.wholeDay) dayText(data.dateOf(it)) else whenText(it.lastMs)) } ?: tr("No data yet"),
                    style = MaterialTheme.typography.titleSmall,
                )
                data.firstMs?.let { Text(tr("{0} since {1}", readingsText(data.readings), at(it).format(format(tr("d MMM yyyy")))), style = MaterialTheme.typography.bodySmall) }
            }
            if (off) Tag(tr("Off"), FitColors.TextSecondary)
        }
        if (off) {
            Text(tr("This plugin is turned off, so nothing new comes in. What it collected stays here."), style = MaterialTheme.typography.bodySmall)
            if (id !in app.failedPlugins) OutlinedButton(onClick = { app.setPluginOn(id, true) }) { Text(tr("Turn on again"), maxLines = 1, softWrap = false) }
        } else if (id.isNotEmpty() && (BuiltInPlugin[id]?.collects != null || InstalledPlugin.list().any { it.id == id })) {
            OutlinedButton(onClick = { onOpenSource(id) }) { Text(tr("Open {0}", look(id).name), maxLines = 1, overflow = TextOverflow.Ellipsis) }
            if (BuiltInPlugin[id]?.disconnects == true) {
                var asking by remember { mutableStateOf(false) }
                OutlinedButton(onClick = { asking = true }) { Text(tr("Disconnect"), maxLines = 1, softWrap = false) }
                if (asking) DisconnectDialog(app, id) { asking = false }
            }
        }
        if (id.isEmpty()) Text(tr("Each source keeps its own numbers here, also when two saw the same steps or workout. Your totals on Home count them once."), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun LatestCard(data: CollectedData, page: String, onPick: (DataKind) -> Unit) {
    val latest = remember(data) { data.kinds.mapNotNull(data::latest) }
    var expanded by rememberSaveable { mutableStateOf(false) }
    val inView = rememberInViewState()
    FitCard(Modifier.staysInViewWithin(inView), padding = 16.dp) {
        latest.take(if (expanded) latest.size else FEW).forEach { v -> LatestRow(v, page) { onPick(v.kind) } }
        if (latest.size > FEW) TextButton(onClick = { if (expanded) inView.collapse { expanded = false } else expanded = true }, modifier = Modifier.staysAtBottom(inView, expanded)) { Text(if (expanded) tr("Show fewer") else tr("Show all {0}", latest.size)) }
    }
}

private const val FEW = 6

@Composable
private fun LatestRow(v: LatestValue, page: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(end = 8.dp)) {
            Text(v.kind.label, style = MaterialTheme.typography.titleSmall)
            val source = v.source.label().takeIf { page.isEmpty() || v.source.pluginId != page || v.source.device != null }
            Text(listOfNotNull(v.day?.let(::dayText) ?: whenText(v.timeMs), source).joinToString(" · "), style = MaterialTheme.typography.bodySmall)
        }
        Text(v.kind.show(v.value), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
    }
}

@Composable
private fun DayRow(kind: DataKind, title: String, d: DataDay, color: Color?) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        color?.let { Dot(it) }
        Column(Modifier.weight(1f).padding(start = if (color != null) 10.dp else 0.dp, end = 8.dp)) {
            Text(title, style = if (color == null) MaterialTheme.typography.titleSmall else MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val names = d.entries.mapNotNull { it.title }.distinct().take(2).joinToString { trData(it) }.ifEmpty { null }
            listOfNotNull(kind.range(d.low, d.high), names).joinToString(" · ").takeIf { it.isNotEmpty() }?.let { Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }
        Text(kind.show(d.value), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
    }
}

/** A value per day; over longer stretches, the average day of each week or month. */
@Composable
private fun DaysChart(kind: DataKind, days: List<DataDay>, range: DataRange, sources: List<DataSource>, palette: Map<DataSource, Color>, hidden: Set<DataSource>, onToggle: (DataSource) -> Unit) {
    val today = LocalDate.now(zone)
    val first = range.days?.let { today.minusDays(it - 1) } ?: (days.lastOrNull()?.date ?: today).let { minOf(it, today.minusDays(6)) }
    val span = ChronoUnit.DAYS.between(first, today).toInt() + 1
    val step = when { span <= 62 -> 1; span <= 430 -> 7; else -> 30 }
    val slots = (span + step - 1) / step
    // Counted back from today, so the last one is always whole.
    fun slotOf(d: LocalDate) = slots - 1 - (ChronoUnit.DAYS.between(d, today) / step).toInt()
    fun startOf(slot: Int) = today.minusDays((slots - slot).toLong() * step - 1)
    val bySource = remember(days, first, today) {
        days.filter { it.date in first..today }.groupBy { it.source }.mapValues { (_, list) ->
            list.groupBy { slotOf(it.date) }.toSortedMap().mapValues { (_, l) ->
                Triple(l.map { it.value }.average(), l.mapNotNull { it.low }.minOrNull(), l.mapNotNull { it.high }.maxOrNull())
            }
        }
    }
    var cursor by remember(kind, range) { mutableStateOf<Int?>(null) }
    val on = sources.filter { it !in hidden }
    val x = { slot: Int -> (slot + 0.5f) / slots }
    val series = on.map { s ->
        ChartSeries(palette.getValue(s), listOf(bySource[s].orEmpty().map { (slot, v) ->
            // Ranges of several sources over each other would only be a blur.
            ChartPoint(x(slot), v.first, v.second.takeIf { on.size == 1 }, v.third.takeIf { on.size == 1 })
        }))
    }
    val short = format(if (span > 330) tr("MMM yyyy") else tr("d MMM"))
    val picked = cursor?.coerceIn(0, slots - 1)
    fun slotText(slot: Int) = if (step == 1) dayText(startOf(slot)) else "${startOf(slot).format(format(tr("d MMM yyyy")))} – ${startOf(slot).plusDays(step - 1L).format(format(tr("d MMM yyyy")))}"
    Text(
        picked?.let(::slotText) ?: tr("Slide a finger over the chart to read a day"),
        style = if (picked == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall,
    )
    val texts = sources.associateWith { s ->
        val v = bySource[s].orEmpty()
        if (picked != null) v[picked]?.let { kind.show(it.first) } ?: "–"
        else if (v.isEmpty()) "–" else tr("avg {0}", kind.show(days.filter { it.source == s && it.date in first..today }.map { it.value }.average()))
    }
    DataChart(
        series, slots.takeIf { kind.adds },
        listOf(x(0) to startOf(0).coerceAtLeast(first).format(short), x(slots / 2) to startOf(slots / 2).format(short), x(slots - 1) to today.format(short)),
        picked?.let(x), description = on.joinToString(". ") { "${kind.label}, ${it.label()}: ${texts.getValue(it)}" },
    ) { cursor = (it * slots).toInt().coerceAtMost(slots - 1) }
    Legend(sources, palette, hidden, texts, onToggle)
    if (step > 1) Text(if (step == 7) tr("Each point is the average day of a week.") else tr("Each point is the average day of 30 days."), style = MaterialTheme.typography.bodySmall)
}

/** The sources with their values. With several, a tap hides or shows one. */
@Composable
private fun Legend(sources: List<DataSource>, palette: Map<DataSource, Color>, hidden: Set<DataSource>, texts: Map<DataSource, String>, onToggle: (DataSource) -> Unit) {
    sources.forEach { s ->
        val on = s !in hidden
        Row(
            Modifier.fillMaxWidth().then(if (sources.size > 1) Modifier.toggleable(on, role = Role.Switch) { onToggle(s) } else Modifier).alpha(if (on) 1f else 0.4f).padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Dot(palette.getValue(s))
            Text(s.label(), style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(horizontal = 10.dp))
            Text(texts[s] ?: "–", style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
        }
    }
    if (sources.size > 1) Text(tr("Tap a source to hide or show it."), style = MaterialTheme.typography.bodySmall)
}

/** One day of one kind of value: how it went over the day, and every reading or recording of it. */
@Composable
fun CollectedDayScreen(app: FitTrackApp, place: DataPlace, onOpenWorkout: (String) -> Unit) {
    val all by app.collected.collectAsStateWithLifecycle()
    val dayStart = remember(place) { place.day.atStartOfDay(zone).toInstant().toEpochMilli() }
    val dayEnd = remember(place) { place.day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() }
    val data by produceState<CollectedData?>(null, all, place) {
        val stored = all ?: return@produceState
        value = withContext(Dispatchers.Default) {
            val mine = if (place.source.isEmpty()) stored else stored.of(place.source)
            app.withReadings(mine, place.source.ifEmpty { null }, dayStart, dayEnd - 1)
        }
    }
    val kind = data?.kind(place.kind)
    val days = remember(data, kind) { if (kind == null) emptyList() else data?.days(kind).orEmpty().filter { it.date == place.day } }
    var hidden by remember { mutableStateOf(emptySet<DataSource>()) }
    var open by remember { mutableStateOf<DataEntry?>(null) }

    DataPage {
        item { ScreenHeader(kind?.label ?: tr("Collected data"), eyebrow = place.day.format(format(tr("EEE d MMM")))) }
        if (data == null) { loading(); return@DataPage }
        if (kind == null || days.isEmpty()) { item { FitCard { Text(tr("No data yet")) } }; return@DataPage }
        // Coloured as on the page before, also when some of them have nothing on this day.
        val palette = colors(data!!.sources(kind), place.source)
        val sources = palette.keys.filter { s -> days.any { it.source == s } }
        val visible = days.filter { it.source !in hidden }
        item(key = "chart") {
            FitCard(padding = 16.dp) { DayChart(kind, days, sources, palette, hidden, dayStart, dayEnd) { s -> hidden = if (s in hidden) hidden - s else hidden + s } }
        }
        item(key = "title") { SectionTitle(tr("Readings")) }
        visible.flatMap { it.entries }.sortedWith(compareByDescending<DataEntry> { it.wholeDay }.thenBy { it.startMs }).forEachIndexed { i, e ->
            item(key = "entry $i") {
                FitCard(padding = 14.dp, onClick = { open = e }) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (sources.size > 1) Dot(palette.getValue(e.source))
                        Column(Modifier.weight(1f).padding(start = if (sources.size > 1) 10.dp else 0.dp, end = 8.dp)) {
                            val time = if (e.wholeDay) tr("Whole day") else spanText(e.startMs, e.endMs)
                            Text(e.title?.let(::trData) ?: time, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOfNotNull(
                                    time.takeIf { e.title != null }, e.source.label().takeIf { sources.size > 1 }, kind.range(e.low, e.high),
                                    readingsText(e.points.size).takeIf { e.points.size > 1 },
                                ).joinToString(" · ").ifEmpty { e.source.label() },
                                style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Text(kind.show(e.value), style = MaterialTheme.typography.titleSmall, maxLines = 1, softWrap = false)
                    }
                }
            }
        }
    }
    open?.let { EntryDialog(app, data!!, it, onOpenWorkout) { open = null } }
}

/** The day by the clock. Kinds that add up get a bar per hour. */
@Composable
private fun DayChart(kind: DataKind, days: List<DataDay>, sources: List<DataSource>, palette: Map<DataSource, Color>, hidden: Set<DataSource>, dayStart: Long, dayEnd: Long, onToggle: (DataSource) -> Unit) {
    val length = dayEnd - dayStart
    var cursor by remember(kind) { mutableStateOf<Long?>(null) }
    fun x(ms: Long) = ((ms - dayStart).toDouble() / length).toFloat().coerceIn(0f, 1f)
    val hours = (length / HOUR).toInt()
    val byHour = remember(days) {
        days.associate { d -> d.source to d.entries.filter { it.sessionId == null && it.points.isNotEmpty() }.flatMap { it.points }.groupBy { ((it.timeEpochMs - dayStart) / HOUR).toInt() }.mapValues { (_, l) -> l.sumOf { it.value } } }
    }
    val traces = remember(days) {
        days.associate { d ->
            d.source to TimelineTrace("", d.entries.filterNot { it.wholeDay }.flatMap { e ->
                // Only an average is known: a level line over its time, a point a minute so that it stays joined.
                e.points.ifEmpty { ((e.startMs..e.endMs step 60_000L) + e.endMs).distinct().map { SeriesRecord.Point(it, e.value) } }
            }.distinctBy { it.timeEpochMs }.sortedBy { it.timeEpochMs })
        }
    }
    val on = sources.filter { it !in hidden }
    val drawn = if (kind.adds) byHour.values.any { it.isNotEmpty() } else traces.values.any { it.points.size > 1 }
    val totals = days.associate { d -> d.source to kind.show(d.value) }
    if (!drawn) { Legend(sources, palette, hidden, totals, onToggle); return }
    val at = cursor
    Text(
        when { at == null -> tr("Slide a finger over the chart to read a moment"); kind.adds -> spanText(at / HOUR * HOUR + dayStart, (at / HOUR + 1) * HOUR + dayStart); else -> timeText(dayStart + at) },
        style = if (at == null) MaterialTheme.typography.bodySmall else MaterialTheme.typography.titleSmall,
    )
    val texts = if (at == null) totals else sources.associateWith { s ->
        (if (kind.adds) byHour[s]?.get((at / HOUR).toInt()) else traces[s]?.at(dayStart + at))?.let(kind::show) ?: "–"
    }
    DataChart(
        on.map { s ->
            ChartSeries(
                palette.getValue(s),
                if (kind.adds) listOf(byHour[s].orEmpty().map { (h, v) -> ChartPoint((h + 0.5f) / hours, v) })
                else traces[s]?.stretches(dayStart, dayEnd, length / 400).orEmpty().map { line -> line.map { ChartPoint(x(it.timeEpochMs), it.value) } },
            )
        },
        hours.takeIf { kind.adds }, listOf(0, 6, 12, 18, 24).map { h -> (h * HOUR.toFloat() / length).coerceAtMost(1f) to timeText(dayStart + h * HOUR) },
        at?.let { it.toFloat() / length }, description = on.joinToString(". ") { "${kind.label}, ${it.label()}: ${texts[it] ?: "–"}" },
    ) { cursor = (it * length).toLong().coerceAtMost(length - 1) }
    Legend(sources, palette, hidden, texts, onToggle)
}

private const val HOUR = 3_600_000L

/** Everything known about one reading or recording: when, by what, the workout, and each single value. */
@Composable
private fun EntryDialog(app: FitTrackApp, data: CollectedData, e: DataEntry, onOpenWorkout: (String) -> Unit, onDismiss: () -> Unit) {
    val records by app.records.live.collectAsStateWithLifecycle()
    val workouts by produceState(emptyList(), records, e) { value = withContext(Dispatchers.Default) { data.workoutsOf(e, records) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text("${e.kind.label}: ${e.kind.show(e.value)}") },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item { Fact(tr("Measured"), if (e.wholeDay) "${dayText(data.dateOf(e))}, ${tr("Whole day").lowercase(I18n.locale)}" else dayText(data.dateOf(e)) + ", " + spanText(e.startMs, e.endMs)) }
                item { Fact(tr("Measured by"), e.source.label()) }
                if (e.savedBy != e.source.pluginId) item { Fact(tr("Saved by"), look(e.savedBy).name) }
                e.title?.takeIf { workouts.isEmpty() }?.let { t -> item { Fact(tr("Entry"), trData(t)) } }
                e.kind.range(e.low, e.high)?.let { item { Fact(tr("Range"), it) } }
                items(e.parts) { (label, minutes) -> Fact(label, "${minutes.roundToInt()} min") }
                if (workouts.isNotEmpty()) item { Text(tr("Workout"), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                items(workouts, key = { it.id }) { w ->
                    val l = look(w.provenance.pluginId)
                    ListRow(l.icon, l.color, trData(w.title), spanText(w.startEpochMs, w.endEpochMs), onClick = { onOpenWorkout(w.id) })
                }
                if (e.points.size > 1) {
                    item { Text(readingsText(e.points.size), style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 8.dp)) }
                    val seconds = format("HH:mm:ss")
                    items(e.points) { p -> Fact(at(p.timeEpochMs).format(seconds), e.kind.show(p.value)) }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}

@Composable
private fun Fact(name: String, value: String) = Row(Modifier.fillMaxWidth()) {
    Text(name, style = MaterialTheme.typography.bodyMedium, color = FitColors.TextSecondary, modifier = Modifier.weight(1f).padding(end = 12.dp))
    Text(value, style = MaterialTheme.typography.bodyMedium, color = FitColors.TextPrimary)
}
