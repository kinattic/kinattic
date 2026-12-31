package app.fittrack.app.ui

import app.fittrack.ui.PickableWorkout
import app.fittrack.ui.PickWorkouts
import app.fittrack.ui.DeleteRowButton
import app.fittrack.app.plugins.UpNext
import app.fittrack.shared.android.WeighInPlugin
import app.fittrack.plugin.Metric
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.shared.formatDuration
import app.fittrack.app.HomeOrder
import app.fittrack.ui.FeedSpacing
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableRow
import app.fittrack.ui.ReorderableFeed
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr
import app.fittrack.plugin.trData

import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import app.fittrack.ui.BarProgress
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.DeleteWorkoutDialog
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.Details
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysInViewWithin
import app.fittrack.ui.RingProgress
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import java.time.LocalDateTime
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import app.fittrack.ui.readsByFinger
import app.fittrack.ui.reachesOut
import app.fittrack.ui.CHART_REACH
import app.fittrack.ui.nearestIndex
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.app.Tab
import app.fittrack.app.manual.ManualActivityPlugin
import app.fittrack.insights.Dashboard
import app.fittrack.insights.DaySummary
import app.fittrack.insights.Projection
import app.fittrack.insights.Vitals
import app.fittrack.insights.WeightRange
import app.fittrack.insights.WeightStatus
import app.fittrack.plugin.ActivityType
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private val IntakeColor get() = FitColors.Nutrition
private val BurnColor get() = FitColors.Energy
private val GoalLineColor = Color(0xFF8A8A94)

private val dateFmt = DateTimeFormatter.ofPattern(tr("d MMM yyyy"), I18n.locale)
private fun Double.k() = roundToInt().toString()
private fun Double.kg() = String.format(I18n.locale, "%.1f", this)
private fun fmtDate(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(dateFmt)
/** Without the year when it is this year's, to leave room in a list row. */
private fun fmtShortDate(ms: Long): String {
    val d = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault())
    return if (d.year == LocalDateTime.now().year) d.format(DateTimeFormatter.ofPattern(tr("d MMM"), I18n.locale)) else fmtDate(ms)
}

/** The app's home screen: a feed of cards built from every plugin's data in the shared store. */
@Composable
fun DashboardScreen(
    dashboard: Dashboard,
    pluginNames: Map<String, String>,
    onOpenTab: (Tab) -> Unit,
    onOpenVitals: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    /** "Home cards": which plugins have a card on Home. */
    onOpenCards: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenHistory: () -> Unit = {},
    onOpenBody: () -> Unit = {},
    latestWeightKg: Double? = null,
    /** Body facts for calories from a heart rate, or null without a profile. */
    latestBody: app.fittrack.plugin.HeartRateEnergy.Body? = null,
    onLogActivity: (app.fittrack.plugin.SessionRecord) -> Unit = {},
    /** Deletes a workout of any plugin, from the "Recent activity" list. */
    onDeleteWorkout: (app.fittrack.plugin.SessionRecord) -> Unit = {},
    /** Opens the charts of a workout in that list. */
    onOpenWorkout: (app.fittrack.plugin.SessionRecord) -> Unit = {},
    /** The plugin cards the person switched on, by plugin id and in their order. */
    pluginCards: List<Pair<String, @Composable () -> Unit>> = emptyList(),
    /** The workout to start with, if there is one planned or starred. */
    upNext: UpNext? = null,
    onLogFood: () -> Unit = {},
    setup: Setup? = null,
    /** The bottom bar's buttons in the person's order, which the start cards follow at first. */
    tabs: List<Tab> = Tab.entries,
    /** Installed plugins, for their start cards. */
    installed: List<InstalledPlugin> = emptyList(),
    onOpenPlugin: (InstalledPlugin) -> Unit = {},
    /** Whether a plugin is on; cards of plugins that are off are left out. */
    isOn: (pluginId: String) -> Boolean = { true },
    /** Open the form to log an activity, then call [onLogFormOpened]. */
    openLogForm: Boolean = false,
    onLogFormOpened: () -> Unit = {},
) {
    // Where food is logged, if a plugin for it is on.
    val food = BuiltInPlugin.food?.takeIf { isOn(it.id) }?.tab
    // The tab is there while any plugin with a scale is on.
    val scale = tabs.firstOrNull { it.name == WeighInPlugin.TAB.key }
    val now = LocalDateTime.now()
    var logging by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    val greeting = when (now.hour) { in 5..11 -> tr("Good morning"); in 12..17 -> tr("Good afternoon"); else -> tr("Good evening") }
    val feed = rememberFeedState(HomeOrder.PAGE)
    val canLog = isOn(ManualActivityPlugin.ID)
    androidx.compose.runtime.LaunchedEffect(openLogForm) {
        if (!openLogForm) return@LaunchedEffect
        if (canLog) logging = true
        onLogFormOpened()
    }
    val picks = dashboard.recentSessions
    PickWorkouts(picks.map { it.id }, onDelete = { ids -> picks.filter { it.id in ids }.forEach(onDeleteWorkout) }) {
        ReorderableFeed(feed, Modifier.fillMaxSize()) {
            fixed {
                androidx.compose.foundation.layout.Column {
                    // The app's own logo and name, only here on Home.
                    app.fittrack.ui.AppBrand(androidx.compose.ui.res.stringResource(app.fittrack.app.R.string.app_name), Modifier.padding(top = 16.dp))
                    ScreenHeader(greeting, eyebrow = now.format(headerFmt)) {
                        IconButton(onClick = onOpenHelp) { Icon(FitIcons.Help, contentDescription = tr("Help")) }
                        IconButton(onClick = onOpenSettings) { Icon(FitIcons.Settings, contentDescription = tr("Settings")) }
                    }
                }
            }
            moreCards(tr("Plugin cards on Home"), onOpenCards)
            // The order here is the one Home starts with; keep it in step with HomeOrder.
            card(HomeOrder.NEXT, tr("Up next")) { NextCard(upNext, onLogFood.takeIf { food != null }, { logging = true }.takeIf { canLog }) }
            val steps = setup?.steps(dashboard, food != null).orEmpty()
            if (setup != null && !setup.hidden && steps.any { it.needed }) card(HomeOrder.SETUP, tr("Getting started")) { SetupCard(setup, steps) }
            card(HomeOrder.TODAY, tr("Today")) { if (food != null) TodayCard(dashboard) else TodayBurnCard(dashboard) }
            pluginCards.forEach { (id, card) -> card(HomeOrder.plugin(id)) { card() } }
            card(HomeOrder.START, tr("Quick start")) { QuickStartRow(tabs, isOn, onOpenTab, installed, onOpenPlugin) }
            card(HomeOrder.WEEK, tr("Your week")) { Titled({ SectionTitle(tr("Your week")) }) { WeekSummaryCard(dashboard) } }
            if (food != null) card(HomeOrder.ENERGY, tr("Calories this week")) { WeekEnergyCard(dashboard.days, dashboard.calorieGoal) }
            val weight = scale ?: food
            dashboard.weight?.takeIf { weight != null }?.let { w -> card(HomeOrder.WEIGHT, tr("Weight")) { WeightCard(w, { weight?.let(onOpenTab) }, onHistory = onOpenBody.takeIf { dashboard.body != null }, clothesHint = dashboard.body?.measurements?.none { it.clothesKg > 0 } == true) } }
            // Right under the weight goal, above the workouts: the newest weigh-in's full body composition.
            dashboard.body?.takeIf { scale != null }?.let { b -> card(HomeOrder.BODY, tr("Body composition")) { BodyCompositionCard(b, hasProfile = dashboard.profile != null, onClick = onOpenBody) } }
            card(HomeOrder.RECENT, tr("Recent activity")) {
                Titled({ SectionTitle(tr("Recent activity"), action = tr("All history"), onAction = onOpenHistory) }) { ActivityCard(dashboard, pluginNames, onDeleteWorkout, onOpenWorkout) }
            }
        }
    }
    // Hosted outside the list so it survives the card scrolling away under the keyboard.
    if (logging) LogActivityDialog(latestWeightKg, latestBody, onSave = { onLogActivity(it); logging = false }, onDismiss = { logging = false })
}

private val headerFmt = DateTimeFormatter.ofPattern(tr("EEEE, d MMMM"), I18n.locale)


@Composable
private fun TodayCard(d: Dashboard) {
    val t = d.today
    val goal = d.calorieGoal
    HeroCard(FitColors.HeroGradient, Modifier.fillMaxWidth(), deep = false) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            RingProgress(
                progress = goal?.let { (t.intakeKcal / it).toFloat() } ?: 0f,
                color = if (goal != null && t.intakeKcal > goal) FitColors.Warning else FitColors.Nutrition,
                size = 132.dp, stroke = 12.dp,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    val left = goal?.let { it - t.intakeKcal }
                    Text((left?.let { abs(it) } ?: t.intakeKcal).k(), fontSize = 30.sp, fontWeight = FontWeight.Black)
                    Text(
                        when { left == null -> tr("KCAL EATEN"); left >= 0 -> tr("KCAL LEFT"); else -> tr("KCAL OVER") },
                        style = EyebrowStyle.copy(fontSize = 9.sp), color = FitColors.TextSecondary,
                    )
                }
            }
            Column(Modifier.weight(1f).padding(start = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Stat(tr("Eaten"), t.intakeKcal.k(), unit = "kcal", valueSize = 22.sp, color = FitColors.Nutrition)
                Stat(tr("Workouts"), t.activeKcal.k(), unit = "kcal", valueSize = 22.sp, color = FitColors.Energy)
                Stat(tr("Balance"), t.balanceKcal?.let { (if (it > 0) "+" else "") + it.k() } ?: "–", unit = "kcal", valueSize = 22.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Macro(tr("Protein"), t.proteinG, FitColors.Strength, Modifier.weight(1f))
            Macro(tr("Carbs"), t.carbsG, FitColors.Warning, Modifier.weight(1f))
            Macro(tr("Fat"), t.fatG, FitColors.Weight, Modifier.weight(1f))
        }
        t.burnKcal?.let {
            Text(
                tr("Estimated burn {0} kcal: {1} resting and daily life + {2} workouts", it.k(), t.baselineKcal!!.k(), t.activeKcal.k()) +
                    if (abs(t.markerKcal) >= 0.5) " " + tr("({0} kcal from your device readings)", (if (t.markerKcal > 0) "+" else "") + t.markerKcal.k()) else "",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Today without the food log: only what was burnt. */
@Composable
private fun TodayBurnCard(d: Dashboard) {
    HeroCard(FitColors.HeroGradient, Modifier.fillMaxWidth(), deep = false) {
        StatRow(Modifier.fillMaxWidth()) {
            Stat(tr("Workouts"), d.today.activeKcal.k(), unit = "kcal", color = FitColors.Energy)
            d.today.burnKcal?.let { Stat(tr("Burnt"), it.k(), unit = "kcal") }
        }
    }
}

@Composable
private fun Macro(label: String, grams: Double, color: Color, modifier: Modifier) {
    val total = 150.0 // scale for the bar only: a typical day's grams of the largest macro
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.labelMedium, color = FitColors.TextSecondary, modifier = Modifier.weight(1f))
            Text("${grams.k()} g", style = MaterialTheme.typography.labelMedium)
        }
        BarProgress((grams / total).toFloat(), color, height = 6.dp)
    }
}

/** A title and its card, which move together. */
@Composable
private fun Titled(title: @Composable () -> Unit, card: @Composable () -> Unit) =
    Column(verticalArrangement = Arrangement.spacedBy(FeedSpacing)) { title(); card() }

private class StartCard(val id: String, val title: String, val subtitle: String, val icon: ImageVector, val brush: Brush, val open: () -> Unit)

/**
 * Big start cards, as the plugins that are on describe them (see [app.fittrack.plugin.StartButton]). They start in the
 * order of the bottom bar, with an installed sport that has no button there last, until the person drags one sideways.
 */
@Composable
private fun QuickStartRow(tabs: List<Tab>, isOn: (String) -> Boolean, onTab: (Tab) -> Unit, plugins: List<InstalledPlugin>, onPlugin: (InstalledPlugin) -> Unit) {
    fun plugin(p: InstalledPlugin) = StartCard(p.id, p.label, tr("Plugin"), p.icon, FitColors.gradient(p.color)) { onPlugin(p) }
    fun builtIn(t: Tab): List<StartCard> {
        val owners = BuiltInPlugin.all.filter { it.tab == t && it.plugin.manifest.start != null }
        // With all of them off the tab is there for a plugin from a file, which then takes over their button too.
        return owners.filter { isOn(it.id) }.ifEmpty { owners }.groupBy { it.plugin.manifest.start!!.key }.map { (key, sharing) ->
            val starts = sharing.map { it.plugin.manifest.start!! }
            StartCard(key, starts[0].title, starts.map { it.detail }.distinct().joinToString(" · "), t.icon, sharing[0].gradient) { onTab(t) }
        }
    }
    val cards = tabs.flatMap { t -> builtIn(t).ifEmpty { listOfNotNull(plugins.firstOrNull { it.id == t.name }?.let(::plugin)) } } +
        plugins.filter { p -> p.sport != null && tabs.none { it.name == p.id } }.map(::plugin)
    ReorderableRow(HomeOrder.START_CARDS, cards, key = { it.id }) { c -> QuickCard(c.title, c.subtitle, c.icon, c.brush, c.open) }
}

@Composable
private fun QuickCard(title: String, subtitle: String, icon: ImageVector, brush: Brush, onClick: () -> Unit) {
    HeroCard(brush, Modifier.width(156.dp).height(150.dp), onClick = onClick, padding = 18.dp) {
        IconBadge(icon, Color.White, filled = true, size = 40.dp)
        Spacer(Modifier.weight(1f))
        Text(subtitle.uppercase(), style = EyebrowStyle.copy(fontSize = 10.sp), color = Color.White.copy(alpha = 0.8f))
        Text(title, style = MaterialTheme.typography.titleLarge, color = Color.White)
    }
}

@Composable
private fun WeekSummaryCard(d: Dashboard) {
    FitCard {
        StatRow(Modifier.fillMaxWidth()) {
            Stat(tr("Workouts"), d.week.sumOf { it.sessions }.toString())
            Stat(tr("Active time"), formatDuration(d.week.sumOf { it.activeSeconds }))
            Stat(tr("Burnt"), d.week.sumOf { it.activeKcal }.k(), unit = "kcal", color = FitColors.Energy)
        }
        d.week.forEach {
            ListRow(
                it.activity.icon, it.activity.color, it.activity.label,
                (if (it.sessions == 1) tr("{0} session · {1}", it.sessions, formatDuration(it.activeSeconds)) else tr("{0} sessions · {1}", it.sessions, formatDuration(it.activeSeconds))),
                trailing = "${it.activeKcal.k()} kcal",
            )
        }
        if (d.week.isEmpty()) Text(tr("No workouts in the last 7 days. Pick a ride or a gym routine to get going."), style = MaterialTheme.typography.bodySmall)
    }
}

@Composable
private fun Legend(color: Color, label: String, dashed: Boolean = false) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(width = 14.dp, height = 10.dp)) {
            if (dashed) drawLine(color, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(6f, 4f)))
            else drawRoundRect(color, cornerRadius = CornerRadius(2.dp.toPx()))
        }
        Spacer(Modifier.width(4.dp))
        Text(label, style = MaterialTheme.typography.bodySmall)
        Spacer(Modifier.width(12.dp))
    }
}

/** Intake vs estimated burn for the last 7 days, with the calorie goal as a reference line. */
@Composable
private fun WeekEnergyCard(days: List<DaySummary>, goal: Double?) {
    FitCard {
        run {
            Text(tr("Eaten vs burnt"), style = MaterialTheme.typography.titleMedium)
            Row {
                Legend(IntakeColor, tr("Eaten"))
                Legend(BurnColor, tr("Burnt"))
                if (goal != null) Legend(GoalLineColor, tr("Goal"), dashed = true)
            }
            val maxV = max(days.maxOf { max(it.intakeKcal, it.burnKcal ?: 0.0) }, goal ?: 0.0).coerceAtLeast(500.0) * 1.1
            val onSurface = MaterialTheme.colorScheme.onSurfaceVariant
            // The day under a finger, read in place of the average below.
            var picked by remember(days) { mutableStateOf<Int?>(null) }
            val label = tr("Eaten vs burnt")
            Canvas(
                Modifier.fillMaxWidth().height(140.dp).semantics { contentDescription = label }
                    .reachesOut().readsByFinger(days.size, start = CHART_REACH, end = CHART_REACH) { picked = (it * days.size).toInt().coerceIn(0, days.lastIndex) }
                    .padding(horizontal = CHART_REACH),
            ) {
                val slot = size.width / days.size
                picked?.let { drawRect(onSurface.copy(alpha = 0.12f), Offset(slot * it, 0f), Size(slot, size.height)) }
                val barW = min(slot * 0.32f, 18.dp.toPx())
                val gap = 2.dp.toPx()
                fun y(v: Double) = size.height - (size.height * v / maxV).toFloat()
                drawLine(onSurface.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
                days.forEachIndexed { i, d ->
                    val cx = slot * i + slot / 2
                    bar(IntakeColor, cx - gap / 2 - barW, barW, y(d.intakeKcal))
                    d.burnKcal?.let { bar(BurnColor, cx + gap / 2, barW, y(it)) }
                }
                goal?.let {
                    drawLine(GoalLineColor, Offset(0f, y(it)), Offset(size.width, y(it)), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f)))
                }
            }
            Row(Modifier.fillMaxWidth()) {
                days.forEach {
                    Text(it.date.dayOfWeek.getDisplayName(TextStyle.SHORT, I18n.locale), style = MaterialTheme.typography.labelSmall,
                        modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
                }
            }
            val logged = days.filter { it.foodEntries > 0 }
            val day = picked?.let { days.getOrNull(it) }
            if (day != null) {
                val name = day.date.format(DateTimeFormatter.ofPattern(tr("EEE d MMM"), I18n.locale))
                val burnt = day.burnKcal
                Text(
                    if (burnt != null) tr("{0}: {1} kcal eaten, {2} kcal burnt", name, day.intakeKcal.k(), burnt.k()) else tr("{0}: {1} kcal eaten", name, day.intakeKcal.k()),
                    style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold,
                )
            } else if (logged.isNotEmpty()) {
                val avgIn = logged.map { it.intakeKcal }.average()
                val bal = logged.mapNotNull { it.balanceKcal }
                Text(
                    tr("Average on logged days: {0} kcal eaten", avgIn.k()) +
                        (if (bal.isNotEmpty()) tr(", {0} kcal {1} per day", abs(bal.average()).k(), if (bal.average() < 0) tr("deficit") else tr("surplus")) else ""),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
    }
}

private fun DrawScope.bar(color: Color, x: Float, w: Float, top: Float) {
    if (size.height - top < 1f) return
    val r = min(4.dp.toPx(), w / 2)
    // Rounded top, square base anchored to the baseline.
    drawRoundRect(color, Offset(x, top), Size(w, size.height - top), CornerRadius(r))
    drawRect(color, Offset(x, max(top, size.height - r)), Size(w, min(r, size.height - top)))
}

@Composable
private fun WeightCard(w: WeightStatus, onClick: () -> Unit, onHistory: (() -> Unit)? = null, clothesHint: Boolean = false) {
    val goal = w.goal
    val p = w.projection
    val inView = rememberInViewState()
    FitCard(Modifier.staysInViewWithin(inView), onClick = onClick) {
        run {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(FitIcons.Scale, FitColors.Weight)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(tr("Weight"), style = MaterialTheme.typography.titleMedium)
                    goal?.targetEpochMs?.let { Text(tr("Goal by {0}", fmtDate(it)), style = MaterialTheme.typography.bodySmall) }
                }
                // Same link as the body composition card: opens the body history on Weight.
                onHistory?.let {
                    Text(
                        tr("History ›"),
                        style = MaterialTheme.typography.labelLarge,
                        color = FitColors.Accent,
                        modifier = Modifier.clip(CircleShape).clickable(onClick = it).padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            StatRow(Modifier.fillMaxWidth()) {
                Stat(tr("Now"), w.currentKg.kg(), unit = "kg", color = FitColors.Weight)
                Stat(tr("Goal"), goal?.targetValue?.kg() ?: "–", unit = "kg")
                Stat(tr("To go"), goal?.let { abs(it.targetValue.shown() - w.currentKg.shown()).kg() } ?: "–", unit = "kg")
            }
            w.progress?.let {
                BarProgress(it.toFloat(), FitColors.Weight)
                Text(tr("{0}% of the way from {1} kg", (it * 100).roundToInt(), goal!!.startValue!!.kg()), style = MaterialTheme.typography.bodySmall)
            }
            Row {
                Legend(IntakeColor, tr("Weigh-ins"))
                if (p != null && goal != null) Legend(BurnColor, tr("Projection"), dashed = true)
                if (goal != null) Legend(GoalLineColor, tr("Goal"), dashed = true)
            }
            WeightChart(w)
            ProjectionText(w)
            if (p != null || clothesHint) Details(inView) {
                if (p != null) ProjectionDetails(w, p)
                if (clothesHint) Text(tr("Weighed with clothes on? Open History, tap the weigh-in and switch it on."), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

/** What the projection comes down to, in one or two lines. The rest is in [ProjectionDetails]. */
@Composable
private fun ProjectionText(w: WeightStatus) {
    val p = w.projection
    val goal = w.goal
    if (p == null) {
        Text(tr("Projection appears after 3 weigh-ins over a week, or 3 days of food logging with your profile set."), style = MaterialTheme.typography.bodySmall)
        return
    }
    if (goal == null) return
    val target = goal.targetValue.kg()
    val earliest = p.earliestEpochMs
    val latest = p.latestEpochMs
    val line = when {
        p.reached -> tr("Goal reached. Nice work.")
        p.reachEpochMs != null && earliest != null && latest != null -> tr("You reach {0} kg around {1}, likely between {2} and {3}.", target, fmtDate(p.reachEpochMs!!), fmtShortDate(earliest), fmtShortDate(latest))
        p.reachEpochMs != null -> tr("At this pace you reach {0} kg around {1}.", target, fmtDate(p.reachEpochMs!!))
        p.towardsTarget -> tr("At this pace your weight levels off before {0} kg.", target)
        else -> tr("At this pace you're not moving toward {0} kg yet.", target)
    }
    Text(line, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    if (!p.reached) when (p.outlook(goal)) {
        Projection.Outlook.ON_TRACK -> Text(tr("On track for your deadline."), style = MaterialTheme.typography.bodySmall)
        Projection.Outlook.LIKELY -> Text(tr("Probably in time for your deadline, but not certain."), style = MaterialTheme.typography.bodySmall)
        Projection.Outlook.BEHIND -> p.atDeadline?.let { Text(tr("Behind: {0} to {1} kg expected on your deadline.", it.low.kg(), it.high.kg()), style = MaterialTheme.typography.bodySmall) }
        null -> {}
    }
}

/** Where the projection comes from and how sure it is. */
@Composable
private fun ProjectionDetails(w: WeightStatus, p: Projection) {
    val goal = w.goal
    val small = MaterialTheme.typography.bodySmall
    val earliest = p.earliestEpochMs
    if (goal != null && !p.reached && p.reachEpochMs != null && earliest != null && p.latestEpochMs == null) {
        Text(tr("It could be as early as {0}, but at a slower pace you would not get there.", fmtDate(earliest)), style = small)
    }
    val source = when (p.method) {
        Projection.Method.WEIGH_IN_TREND -> tr("your weigh-in trend (last 4 weeks)")
        Projection.Method.ENERGY_BALANCE -> tr("calories eaten vs. burnt (last 2 weeks)")
        Projection.Method.BOTH -> tr("your weigh-ins and calories together")
    }
    Text(
        tr("Current pace: {0} (likely {1} to {2}), from {3}.", "${p.kgPerWeek.signed()} ${tr("kg/week")}", p.lowKgPerWeek.signed(), p.highKgPerWeek.signed(), source),
        style = small,
    )
    if (p.method == Projection.Method.BOTH) {
        listOf(tr("Weigh-ins suggest") to w.trendKgPerWeek, tr("Calorie log suggests") to w.balanceKgPerWeek).forEach { (label, v) ->
            v?.let { Text("$label ${it.signed()} ${tr("kg/week")}.", style = small) }
        }
    }
    if (p.method == Projection.Method.ENERGY_BALANCE) Text(tr("Your weigh-ins join in once there are 3 over at least a week."), style = small)
    if (goal != null && !p.reached) {
        Text(tr("The projection starts at {0} kg, the middle of your last weigh-ins, so clothes or water on one day count less.", p.startKg.kg()), style = small)
    }
}

/** With its sign and two decimals, as a pace is written. */
private fun Double.signed() = "${if (this < 0) "−" else "+"}${String.format(I18n.locale, "%.2f", abs(this))}"

/** As the card shows it, so that the numbers next to each other add up. */
private fun Double.shown() = (this * 10).roundToInt() / 10.0

/** Weigh-ins as a line, the goal as a dashed reference, and the projection with its probable range up to the goal or deadline. */
@Composable
private fun WeightChart(w: WeightStatus) {
    val pts = w.history.takeLast(60)
    val goal = w.goal
    val p = w.projection?.takeIf { goal != null }
    val now = System.currentTimeMillis()
    // From the last weigh-in on; the curve and its range stop at the goal.
    val path: List<Pair<Long, WeightRange>> = if (p != null && goal != null) {
        val until = when {
            p.reached -> goal.targetEpochMs
            else -> listOfNotNull(p.latestEpochMs, goal.targetEpochMs).minOrNull()
        } ?: (now + 56L * 86_400_000)
        val end = until.coerceIn(now + 86_400_000, now + 365L * 86_400_000)
        val target = goal.targetValue
        fun stop(kg: Double) = when {
            p.reached -> kg
            p.startKg > target -> max(kg, target)
            else -> min(kg, target)
        }
        (0..PATH_STEPS).map { i ->
            val t = p.startEpochMs + (end - p.startEpochMs) * i / PATH_STEPS
            t to p.at(t).let { WeightRange(stop(it.kg), stop(it.low), stop(it.high)) }
        }
    } else emptyList()
    val t0 = pts.first().epochMs
    val t1 = max(path.lastOrNull()?.first ?: pts.last().epochMs, t0 + 86_400_000)
    val values = pts.map { it.value } + listOfNotNull(goal?.targetValue) + path.flatMap { listOf(it.second.low, it.second.high) }
    val lo = values.min() - 1; val hi = values.max() + 1
    val axis = MaterialTheme.colorScheme.onSurfaceVariant
    val card = FitColors.Card
    // The weigh-in under a finger, read below the chart.
    var picked by remember(pts) { mutableStateOf<Int?>(null) }
    val places = remember(pts, t0, t1) { pts.map { (it.epochMs - t0).toFloat() / (t1 - t0).toFloat() } }
    val label = tr("Weigh-ins")
    Box {
        Canvas(Modifier.fillMaxWidth().height(160.dp).semantics { contentDescription = label }.reachesOut().readsByFinger(pts, t0, t1, start = CHART_REACH, end = CHART_REACH) { picked = nearestIndex(places, it) }.padding(horizontal = CHART_REACH)) {
            fun x(t: Long) = size.width * (t - t0).toFloat() / (t1 - t0).toFloat()
            fun y(v: Double) = size.height - (size.height * (v - lo) / (hi - lo)).toFloat()
            drawLine(axis.copy(alpha = 0.3f), Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx())
            if (path.isNotEmpty()) {
                val area = Path()
                path.forEachIndexed { i, (t, r) -> if (i == 0) area.moveTo(x(t), y(r.high)) else area.lineTo(x(t), y(r.high)) }
                path.asReversed().forEach { (t, r) -> area.lineTo(x(t), y(r.low)) }
                area.close()
                drawPath(area, BurnColor.copy(alpha = 0.2f))
            }
            goal?.let { drawLine(GoalLineColor, Offset(0f, y(it.targetValue)), Offset(size.width, y(it.targetValue)), 2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f))) }
            if (path.isNotEmpty()) {
                val line = Path()
                // Up to the goal; only the range goes on from there.
                val reach = p?.reachEpochMs?.takeIf { !p.reached } ?: Long.MAX_VALUE
                path.filter { it.first < reach }.forEachIndexed { i, (t, r) -> if (i == 0) line.moveTo(x(t), y(r.kg)) else line.lineTo(x(t), y(r.kg)) }
                if (reach <= path.last().first) goal?.let { line.lineTo(x(reach), y(it.targetValue)) }
                drawPath(line, BurnColor, style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))))
            }
            for (i in 1 until pts.size) {
                drawLine(IntakeColor, Offset(x(pts[i - 1].epochMs), y(pts[i - 1].value)), Offset(x(pts[i].epochMs), y(pts[i].value)), 2.dp.toPx())
            }
            pts.forEach { drawCircle(IntakeColor, 4.dp.toPx(), Offset(x(it.epochMs), y(it.value))) }
            picked?.let { pts.getOrNull(it) }?.let { pt ->
                val c = Offset(x(pt.epochMs), y(pt.value))
                drawLine(axis.copy(alpha = 0.7f), Offset(c.x, 0f), Offset(c.x, size.height), 1.dp.toPx())
                drawCircle(card, 7.dp.toPx(), c)
                drawCircle(IntakeColor, 5.dp.toPx(), c)
            }
        }
    }
    val shown = picked?.let { pts.getOrNull(it) }
    if (shown != null) Text(
        "${fmtDate(shown.epochMs)} · ${shown.value.kg()} kg",
        style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold, color = IntakeColor,
        modifier = Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center,
    ) else Row(Modifier.fillMaxWidth()) {
        Text(fmtDate(t0), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f))
        Text("${lo.kg()}–${hi.kg()} kg", style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(fmtDate(t1), style = MaterialTheme.typography.labelSmall, modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.End)
    }
}

private const val PATH_STEPS = 48

internal val ActivityType.label get() = when (this) {
    ActivityType.CYCLING_INDOOR -> tr("Indoor cycling")
    ActivityType.CYCLING -> tr("Cycling")
    ActivityType.RUNNING -> tr("Running")
    ActivityType.WALKING -> tr("Walking")
    ActivityType.STRENGTH -> tr("Strength")
    ActivityType.OTHER -> tr("Other")
    ActivityType.MEAL -> tr("Meal")
    ActivityType.SLEEP -> tr("Sleep")
    ActivityType.SWIMMING -> tr("Swimming")
    ActivityType.HIKING -> tr("Hiking")
}

internal val ActivityType.icon get() = when (this) {
    ActivityType.CYCLING_INDOOR, ActivityType.CYCLING -> FitIcons.Bike
    ActivityType.STRENGTH -> FitIcons.Dumbbell
    ActivityType.MEAL -> FitIcons.Food
    ActivityType.SLEEP -> FitIcons.Moon
    ActivityType.RUNNING -> FitIcons.Run
    ActivityType.WALKING, ActivityType.HIKING -> FitIcons.Steps
    else -> FitIcons.Flame
}

internal val ActivityType.color get() = when (this) {
    ActivityType.CYCLING_INDOOR, ActivityType.CYCLING -> FitColors.Cycling
    ActivityType.STRENGTH -> FitColors.Strength
    ActivityType.MEAL -> FitColors.Nutrition
    ActivityType.SLEEP -> FitColors.Vitals
    ActivityType.RUNNING -> FitColors.Running
    else -> FitColors.Energy
}

@Composable
private fun ActivityCard(d: Dashboard, pluginNames: Map<String, String>, onDelete: (app.fittrack.plugin.SessionRecord) -> Unit, onOpen: (app.fittrack.plugin.SessionRecord) -> Unit) {
    var deleting by remember { mutableStateOf<app.fittrack.plugin.SessionRecord?>(null) }
    val plugins = installedPlugins().associateBy { it.id }
    FitCard {
        if (d.recentSessions.isEmpty()) Text(tr("Your rides and gym sessions show up here."), style = MaterialTheme.typography.bodySmall)
        d.recentSessions.forEach { s ->
            val kcal = app.fittrack.insights.Energy.activeKcal(s)?.let { "${it.k()} kcal" }
            PickableWorkout(s.id, trData(s.title), inCard = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ListRow(
                        plugins[s.provenance.pluginId]?.icon ?: s.activity.icon, plugins[s.provenance.pluginId]?.color ?: s.activity.color, trData(s.title),
                        "${fmtShortDate(s.startEpochMs)} · ${formatDuration(s.activeSeconds)} · ${pluginNames[s.provenance.pluginId] ?: s.provenance.pluginId}",
                        Modifier.weight(1f),
                        trailing = kcal,
                        onClick = { onOpen(s) },
                    )
                    DeleteRowButton { deleting = s }
                }
            }
        }
    }
    deleting?.let { s -> DeleteWorkoutDialog(trData(s.title), onDelete = { onDelete(s) }) { deleting = null } }
}

/**
 * Steps, resting heart rate, the band's newest heart rate of the last day ([latestHeartRate]) and
 * last night's sleep, with a 7-day steps strip.
 */
@Composable
internal fun VitalsCard(v: Vitals, source: String, latestHeartRate: Double? = null, onClick: () -> Unit) {
    FitCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Watch, FitColors.Vitals)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(tr("From your band"), style = MaterialTheme.typography.titleMedium)
                Text(source, style = MaterialTheme.typography.bodySmall)
            }
        }
        StatRow {
            Stat(tr("Steps today"), v.stepsToday?.let { String.format(I18n.locale, "%,d", it.roundToInt()) } ?: "–", color = FitColors.Vitals)
            Stat(if (v.restingIsLowest) tr("Lowest HR") else tr("Resting HR"), v.restingHeartRate?.k() ?: "–", unit = "bpm", color = FitColors.Strength)
            Stat(tr("Latest HR"), latestHeartRate?.k() ?: "–", unit = "bpm", color = FitColors.Strength)
            val sleepMin = v.lastSleep?.let { it.summary[app.fittrack.plugin.Metric.SLEEP_DURATION] ?: (it.activeSeconds / 60.0) }
            Stat(tr("Sleep"), sleepMin?.let { "${(it / 60).toInt()}h ${(it % 60).roundToInt()}m" } ?: "–")
        }
        v.lastActivity?.let { a ->
            val kind = if (a.tags["run_kind"] == "treadmill") tr("Treadmill run") else a.activity.label
            val km = a.summary[app.fittrack.plugin.Metric.DISTANCE]?.takeIf { it >= 50 }?.let { String.format(I18n.locale, "%.2f km", it / 1000) }
            val hr = a.summary[app.fittrack.plugin.Metric.HEART_RATE_AVG]?.let { "${it.roundToInt()} bpm" }
            Text(tr("Last activity on the band"), style = MaterialTheme.typography.labelMedium, color = FitColors.TextSecondary)
            ListRow(
                a.activity.icon, a.activity.color, trData(a.title),
                listOfNotNull(kind.takeIf { !it.equals(trData(a.title), ignoreCase = true) }, Instant.ofEpochMilli(a.startEpochMs).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern(tr("d MMM") + " HH:mm", I18n.locale)), formatDuration(a.activeSeconds), km, hr).joinToString(" · "),
                trailing = app.fittrack.insights.Energy.activeKcal(a)?.let { "${it.k()} kcal" },
            )
        }
        if (v.stepsByDay.any { it > 0 }) {
            val maxSteps = v.stepsByDay.max().coerceAtLeast(1.0)
            val days = v.stepsByDay.size
            // The day under a finger, read below the bars.
            var picked by remember(v.stepsByDay) { mutableStateOf<Int?>(null) }
            val shade = FitColors.TextPrimary.copy(alpha = 0.08f)
            val label = tr("Steps")
            Canvas(
                Modifier.fillMaxWidth().height(48.dp).semantics { contentDescription = label }
                    .reachesOut().readsByFinger(days, start = CHART_REACH, end = CHART_REACH) { picked = (it * days).toInt().coerceIn(0, days - 1) }
                    .padding(horizontal = CHART_REACH),
            ) {
                val slot = size.width / v.stepsByDay.size
                picked?.let { drawRect(shade, Offset(slot * it, 0f), Size(slot, size.height)) }
                val barW = min(slot * 0.5f, 22.dp.toPx())
                v.stepsByDay.forEachIndexed { i, steps ->
                    val h = (size.height * steps / maxSteps).toFloat()
                    bar(FitColors.Vitals.copy(alpha = if (i == (picked ?: v.stepsByDay.lastIndex)) 1f else 0.55f), slot * i + (slot - barW) / 2, barW, size.height - h)
                }
            }
            picked?.let { i ->
                val date = java.time.LocalDate.now().minusDays((days - 1 - i).toLong()).format(DateTimeFormatter.ofPattern(tr("EEE d MMM"), I18n.locale))
                Text("$date: " + tr("{0} steps", String.format(I18n.locale, "%,d", v.stepsByDay[i].roundToInt())), style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Bold, color = FitColors.Vitals)
            }
        }
        v.avgSleepMinutes?.let {
            Text(tr("Average sleep this week: {0} h {1} min", (it / 60).toInt(), (it % 60).roundToInt()), style = MaterialTheme.typography.bodySmall)
        }
    }
}
