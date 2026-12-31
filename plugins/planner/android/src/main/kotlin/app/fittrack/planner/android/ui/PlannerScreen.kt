package app.fittrack.planner.android.ui

import app.fittrack.plugin.plan.PlanAction
import app.fittrack.ui.ChipRows
import app.fittrack.ui.ShareContentButton
import app.fittrack.ui.DeleteButton
import app.fittrack.ui.keepsSwipes
import app.fittrack.ui.OnSettingWanted
import app.fittrack.ui.keepsLongPress
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.planner.Horizon
import app.fittrack.planner.PlanIdea
import app.fittrack.planner.Plan
import app.fittrack.plugin.plan.PlanItem
import app.fittrack.plugin.plan.PlanItemType
import app.fittrack.planner.ProviderId
import app.fittrack.planner.UsageLedger
import app.fittrack.planner.android.PlannerController
import app.fittrack.planner.android.PlannerStatus
import app.fittrack.ui.AttachmentPicker
import app.fittrack.ui.VoiceInputButton
import app.fittrack.ui.VoiceInputStatus
import app.fittrack.ui.rememberVoiceInput
import app.fittrack.ui.BarProgress
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.Tag
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

fun interface PlanActions {
    fun actionsFor(item: PlanItem, plan: Plan): List<PlanAction>

    /** The plan as a file to share, or null when the host cannot make one. */
    fun share(plan: Plan): app.fittrack.content.ContentPack? = null

    /** Whether the plan brings workouts, routines, foods or meals that are not in the app's lists yet. */
    fun canInstall(plan: Plan): Boolean = false

    /** Adds them to the lists (Ride, Run, Gym, Food). Returns a message for the user. */
    fun install(plan: Plan): String? = null
}

private sealed interface Page {
    data object Main : Page
    data class Detail(val id: String) : Page
}

@Composable
fun PlannerScreen(controller: PlannerController, actions: PlanActions, modifier: Modifier = Modifier) {
    var page by remember { mutableStateOf<Page>(Page.Main) }
    var settingsOpen by rememberSaveable { mutableStateOf(false) }
    OnSettingWanted(PlannerController.ID) { settingsOpen = true }
    if (settingsOpen) {
        // The sheet's own window takes back on a phone; this covers back sent to the activity.
        BackHandler { settingsOpen = false }
        PlannerSettingsSheet(controller, onDismiss = { settingsOpen = false })
    }
    Surface(modifier.fillMaxSize(), color = FitColors.Background) {
        when (val p = page) {
            Page.Main -> PlannerMain(controller, actions, onSettings = { settingsOpen = true }, onOpen = { page = Page.Detail(it) })
            is Page.Detail -> {
                BackHandler { page = Page.Main }
                val plans by controller.plans.collectAsStateWithLifecycle()
                val plan = plans.firstOrNull { it.id == p.id }
                if (plan == null) page = Page.Main
                else LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(app.fittrack.ui.FeedSpacing)) {
                    item { ScreenHeader(plan.title, eyebrow = planEyebrow(plan)) { PlanButtons(plan, actions, onDelete = { page = Page.Main; controller.deletePlan(plan.id) }) } }
                    planContent({ content -> item { content() } }, plan, actions)
                    item { Spacer(Modifier.height(24.dp)) }
                }
            }
        }
    }
}

@Composable
private fun PlannerMain(controller: PlannerController, actions: PlanActions, onSettings: () -> Unit, onOpen: (String) -> Unit) {
    val settings by controller.settings.collectAsStateWithLifecycle()
    val connected by controller.connected.collectAsStateWithLifecycle()
    val status by controller.status.collectAsStateWithLifecycle()
    val usage by controller.usage.collectAsStateWithLifecycle()
    val plans by controller.plans.collectAsStateWithLifecycle()
    val files by controller.files.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    var horizon by rememberSaveable { mutableStateOf(Horizon.TODAY) }
    var latestId by rememberSaveable { mutableStateOf<String?>(null) }
    val ready = settings.provider in connected
    val working = status is PlannerStatus.Working

    // Show the plan that just arrived right under the request card.
    LaunchedEffect(plans.firstOrNull()?.id) {
        val newest = plans.firstOrNull()
        if (newest != null && System.currentTimeMillis() - newest.createdEpochMs < 60_000) latestId = newest.id
    }
    LaunchedEffect(Unit) { controller.refreshUsage() }

    ReorderableFeed(rememberFeedState("plan"), Modifier.fillMaxSize()) {
        fixed {
            ScreenHeader(tr("Assistant"), eyebrow = tr("AI")) {
                IconButton(onClick = onSettings) { Icon(FitIcons.Settings, contentDescription = tr("Assistant settings")) }
            }
        }

        if (!ready) card("connect") {
            HeroCard(FitColors.PlannerGradient, Modifier.fillMaxWidth(), onClick = onSettings) {
                Text(tr("Connect an AI provider"), style = MaterialTheme.typography.titleLarge, color = Color.White)
                Text(
                    tr("Use your own Claude, OpenAI, Gemini or OpenRouter account. The assistant reads your profile, weight, workouts and food log ") +
                        tr("to suggest today's workout or build plans for days, weeks or a month."),
                    color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodyMedium,
                )
                Text(tr("Set up  ›"), color = Color.White, fontWeight = FontWeight.Bold)
            }
        }

        card("request") {
            FitCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconBadge(FitIcons.Sparkle, FitColors.Planner)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(tr("How can I help?"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            if (ready) "${modelLabel(settings.provider, settings.model())} · ${settings.provider.label}" else tr("No provider connected"),
                            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
                        )
                    }
                }
                val voice = rememberVoiceInput(text, { text = it }, enabled = !working)
                OutlinedTextField(
                    value = text, onValueChange = { text = it },
                    modifier = Modifier.fillMaxWidth().keepsLongPress(),
                    minLines = 2, maxLines = 6,
                    placeholder = { Text(tr("e.g. Lose 3 kg by March with 3 rides and 2 gym sessions a week, vegetarian meals")) },
                    trailingIcon = { VoiceInputButton(voice) },
                )
                VoiceInputStatus(voice)
                AttachmentPicker(files, controller::setFiles, enabled = !working)
                ChipRows {
                    Horizon.entries.forEach { h -> Chip(h.label, horizon == h) { horizon = h } }
                }
                if (text.isBlank() && files.isEmpty()) {
                    Row(Modifier.keepsSwipes().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlanIdea.section.items.forEach { idea -> Chip("+ ${idea.text}", false) { text = idea.text; horizon = idea.horizon } }
                    }
                }
                if (working) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(22.dp), color = FitColors.Planner, strokeWidth = 2.dp)
                        Text(
                            tr("Working on your request… this can take a minute."),
                            Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.bodyMedium,
                        )
                        TextButton(onClick = controller::cancel) { Text(tr("Cancel")) }
                    }
                } else {
                    // The request text changes the cost by a fraction of a cent, so only recompute on settings changes.
                    val estimate = remember(horizon, settings, connected, files) { if (ready) controller.estimate("", horizon) else null }
                    Button(
                        onClick = { controller.generate(text, horizon) },
                        enabled = ready,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner),
                    ) { Text(tr("Ask the assistant")) }
                    estimate?.let {
                        Text(tr("Costs at most {0} with the current model and limits.", UsageLedger.usd(it)), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                    }
                    ExportPrompt(controller, text, horizon)
                }
            }
        }

        card("send", tr("Send list")) { SendList(controller) }
        card("prompts", tr("Recent prompts")) { RecentPrompts(controller, plans, onUse = { t, h -> text = t; horizon = h }, onOpen = onOpen) }

        (status as? PlannerStatus.Error)?.let { err ->
            card("error") {
                FitCard(color = FitColors.Warning.copy(alpha = 0.12f)) {
                    Text(err.message, style = MaterialTheme.typography.bodyMedium)
                    Row {
                        TextButton(onClick = controller::dismissError) { Text(tr("Dismiss")) }
                        TextButton(onClick = onSettings) { Text(tr("Assistant settings")) }
                    }
                }
            }
        }

        card("spend", tr("Spending")) {
            val limits = settings.limits
            Column(Modifier.padding(horizontal = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    tr("AI spend this month {0} of {1} · {2}/{3} requests today", UsageLedger.usd(usage.costThisMonthUsd), UsageLedger.usd(limits.monthlyBudgetUsd), usage.requestsToday, limits.dailyRequests),
                    style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
                )
                BarProgress((usage.costThisMonthUsd / limits.monthlyBudgetUsd.coerceAtLeast(0.01)).toFloat(), FitColors.Planner, height = 6.dp)
            }
        }

        val latest = plans.firstOrNull { it.id == latestId }
        if (latest != null) section("new", tr("New plans")) {
            item { SectionTitle(tr("New plan")) }
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(latest.title, style = MaterialTheme.typography.headlineSmall)
                        Text(planEyebrow(latest), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                    }
                    PlanButtons(latest, actions, onDelete = { controller.deletePlan(latest.id); latestId = null })
                }
            }
            planContent({ content -> item { content() } }, latest, actions)
        }

        val older = plans.filter { it.id != latest?.id }
        if (older.isNotEmpty()) section("saved", tr("Saved plans")) {
            item { SectionTitle(tr("Saved plans")) }
            item {
                FitCard(padding = 16.dp) {
                    older.forEach { p ->
                        ListRow(
                            icon = FitIcons.Sparkle, color = FitColors.Planner,
                            title = p.title, subtitle = planEyebrow(p),
                            onClick = { onOpen(p.id) },
                        )
                    }
                }
            }
        }
    }
}

/** Share and the trash can, beside the plan's title. */
@Composable
private fun PlanButtons(plan: Plan, actions: PlanActions, onDelete: () -> Unit) {
    ShareContentButton { checkNotNull(actions.share(plan)) }
    DeleteButton(tr("Delete plan"), plan.title, tr("It leaves your saved plans for good. Workouts and meals you logged from it stay."), onDelete, tint = FitColors.TextSecondary)
}

/** Days, meal template and tips, each handed to [item]. */
private fun planContent(item: (@Composable () -> Unit) -> Unit, plan: Plan, actions: PlanActions) {
    if (plan.summary.isNotBlank()) item {
        FitCard(color = FitColors.CardRaised) { Text(plan.summary, style = MaterialTheme.typography.bodyMedium) }
    }
    if (actions.canInstall(plan)) item {
        val context = LocalContext.current
        // Recomposes after installing, since the lists change; the button then goes away.
        app.fittrack.content.ContentLibrary.state.collectAsStateWithLifecycle().value
        FitCard(color = FitColors.Planner.copy(alpha = 0.12f)) {
            Text(tr("This plan brings its own workouts and meals. Add them to your lists to find them on the Ride, Run, Gym and Food tabs."),
                style = MaterialTheme.typography.bodySmall)
            Button(
                onClick = { actions.install(plan)?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() } },
                colors = ButtonDefaults.buttonColors(containerColor = FitColors.Planner),
            ) { Text(tr("Add all to my lists")) }
        }
    }
    plan.days.forEach { day -> item {
        FitCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(dayLabel(day.date, day.day, plan.days.size), style = MaterialTheme.typography.titleMedium)
                    if (day.focus.isNotBlank()) Text(day.focus, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                }
            }
            day.items.forEach { ItemView(it, plan, actions) }
        }
    } }
    if (plan.mealTemplate.isNotEmpty()) {
        item { SectionTitle(tr("Daily meals")) }
        item {
            FitCard {
                Text(tr("Repeat or swap these on any day of the plan."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                plan.mealTemplate.forEach { ItemView(it, plan, actions) }
            }
        }
    }
    if (plan.tips.isNotEmpty()) item {
        FitCard(color = FitColors.CardRaised) {
            Text(tr("Tips"), style = MaterialTheme.typography.titleMedium)
            plan.tips.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
        }
    }
}

@Composable
private fun ItemView(item: PlanItem, plan: Plan, actions: PlanActions) {
    val context = LocalContext.current
    val (icon, color) = style(item.kind)
    Column(Modifier.fillMaxWidth().padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color, size = 36.dp)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(item.title.ifBlank { item.kind.name.lowercase().replaceFirstChar { it.uppercase() } }, style = MaterialTheme.typography.titleSmall)
                subtitle(item)?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary) }
            }
            item.meal?.let { Tag(it.lowercase(), color) }
        }
        details(item).forEach { Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(start = 48.dp)) }
        if (item.notes.isNotBlank()) Text(item.notes, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary, modifier = Modifier.padding(start = 48.dp))
        val list = remember(item, plan) { actions.actionsFor(item, plan) }
        if (list.isNotEmpty()) {
            FlowRow(Modifier.padding(start = 48.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                list.forEach { a ->
                    val onClick = { a.run()?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }; Unit }
                    if (a.primary) Button(onClick = onClick, colors = ButtonDefaults.buttonColors(containerColor = color)) { Text(a.label, maxLines = 1, softWrap = false) }
                    else OutlinedButton(onClick = onClick) { Text(a.label, maxLines = 1, softWrap = false) }
                }
            }
        }
    }
}

private fun style(t: PlanItemType): Pair<ImageVector, Color> = when (t) {
    PlanItemType.RIDE -> FitIcons.Bike to FitColors.Cycling
    PlanItemType.RUN -> FitIcons.Run to FitColors.Running
    PlanItemType.STRENGTH -> FitIcons.Dumbbell to FitColors.Strength
    PlanItemType.MEAL -> FitIcons.Food to FitColors.Nutrition
    PlanItemType.SPORT -> FitIcons.Star to FitColors.Energy
    PlanItemType.CARDIO -> FitIcons.Heart to FitColors.Energy
    PlanItemType.REST -> FitIcons.Clock to FitColors.Weight
    PlanItemType.NOTE -> FitIcons.Bolt to FitColors.Planner
}

private fun subtitle(item: PlanItem): String? {
    val parts = mutableListOf<String>()
    item.durationMin?.takeIf { it > 0 }?.let { parts += "$it min" }
    when (item.kind) {
        PlanItemType.RIDE -> if (item.phases.isNotEmpty()) {
            val max = item.phases.maxOf { it.ftpPercent }.roundToInt()
            parts += tr("{0} steps, up to {1}% FTP", item.phases.size, max)
        }
        PlanItemType.STRENGTH -> if (item.exercises.isNotEmpty()) parts += tr("{0} exercises, {1} sets", item.exercises.size, item.exercises.sumOf { it.sets })
        PlanItemType.MEAL -> {
            item.kcal?.let { parts += "${it.roundToInt()} kcal" }
            item.proteinG?.let { parts += "P ${it.roundToInt()} g" }
            item.carbsG?.let { parts += "C ${it.roundToInt()} g" }
            item.fatG?.let { parts += "F ${it.roundToInt()} g" }
        }
        else -> Unit
    }
    return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
}

private fun details(item: PlanItem): List<String> = when (item.kind) {
    PlanItemType.RIDE -> listOf(item.phases.joinToString("  ·  ") { "${fmtMin(it.minutes)} @ ${it.ftpPercent.roundToInt()}%" })
    PlanItemType.STRENGTH -> item.exercises.map { e ->
        val name = e.name.ifBlank { e.exerciseId }
        val work = when {
            e.durationS != null -> "${e.sets} × ${e.durationS} s"
            e.reps != null -> "${e.sets} × ${e.reps}"
            else -> tr("{0} sets", e.sets)
        }
        val load = e.weightKg?.let { " @ ${fmtKg(it)} kg" }.orEmpty()
        tr("{0}  {1}{2}  · rest {3} s", name, work, load, e.restSeconds)
    }
    PlanItemType.MEAL -> item.foods.map { f -> "${f.name.ifBlank { tr("Unknown food") }}  ${f.grams.roundToInt()} g" + (f.kcal?.let { " · ${it.roundToInt()} kcal" } ?: "") }
    else -> emptyList()
}.filter { it.isNotBlank() }

private fun fmtMin(m: Double) = if (m == Math.floor(m)) "${m.toInt()}′" else String.format(Locale.ROOT, "%.1f′", m)
private fun fmtKg(kg: Double) = if (kg == Math.floor(kg)) kg.toInt().toString() else String.format(Locale.ROOT, "%.1f", kg)

private fun dayLabel(date: String, day: Int, total: Int): String {
    val d = runCatching { LocalDate.parse(date) }.getOrNull() ?: return tr("Day {0}", day)
    val today = LocalDate.now()
    val name = when (d) {
        today -> tr("Today")
        today.plusDays(1) -> tr("Tomorrow")
        else -> d.format(DateTimeFormatter.ofPattern(tr("EEE d MMM"), I18n.locale))
    }
    return if (total > 1) tr("Day {0} · {1}", day, name) else name
}

internal fun planEyebrow(p: Plan): String {
    if (p.provider == null && p.model.isBlank()) return tr("{0} from {1} · shared with you", p.horizon.label, p.startDate)
    val created = java.time.Instant.ofEpochMilli(p.createdEpochMs).atZone(java.time.ZoneId.systemDefault()).toLocalDate()
    val model = p.provider?.let { modelLabel(it, p.model) } ?: p.model
    return tr("{0} from {1} · {2} · {3}", p.horizon.label, p.startDate.ifBlank { created.toString() }, model, UsageLedger.usd(p.costUsd))
}

internal fun modelLabel(provider: ProviderId, model: String): String = provider.option(model)?.label ?: model

@Composable
internal fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected, onClick = onClick, label = { Text(label, maxLines = 1, softWrap = false) }, shape = CircleShape, border = null,
        colors = FilterChipDefaults.filterChipColors(
            containerColor = FitColors.CardRaised, labelColor = FitColors.TextSecondary,
            selectedContainerColor = FitColors.Planner.copy(alpha = 0.25f), selectedLabelColor = FitColors.TextPrimary,
        ),
    )
}
