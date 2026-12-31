package app.fittrack.nutrition.android

import app.fittrack.shared.android.PluginFiles
import app.fittrack.ui.DeleteRowButton
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.AssistChip
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Box
import app.fittrack.ui.findable
import app.fittrack.ui.ScrollToWanted
import app.fittrack.content.SearchSources
import app.fittrack.ui.LocalSettingFinder
import app.fittrack.ui.OnSettingWanted
import app.fittrack.ui.SearchSourcesSetting
import app.fittrack.ui.SettingLink
import app.fittrack.ui.SettingsSheet
import androidx.compose.foundation.layout.PaddingValues
import app.fittrack.ui.keepsLongPress
import app.fittrack.ui.rememberFeedState
import app.fittrack.ui.ReorderableFeed
import app.fittrack.plugin.I18n

import app.fittrack.plugin.tr

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.RingProgress
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.insights.Records
import app.fittrack.nutrition.Food
import app.fittrack.nutrition.FoodLookup
import app.fittrack.plugin.AiLookupResult
import app.fittrack.ui.AiImportMessage
import app.fittrack.ui.AiQuickImport
import app.fittrack.ui.aiImportCaption
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.fittrack.nutrition.FoodCatalog
import app.fittrack.nutrition.FoodEntry
import app.fittrack.nutrition.Meal
import app.fittrack.nutrition.MealEstimator
import app.fittrack.nutrition.WebFood
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.nutrition.Nutrients
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SessionRecord
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt

private val dayFormat = DateTimeFormatter.ofPattern(tr("EEE d MMM"), I18n.locale)
private val dateFormat = DateTimeFormatter.ofPattern(tr("d MMM yyyy"), I18n.locale)

private fun String.num(): Double? = replace(',', '.').trim().toDoubleOrNull()
private fun Double.fmt(decimals: Int = 0) = if (decimals == 0) roundToInt().toString() else String.format(I18n.locale, "%.${decimals}f", this)

/** The nutrition plugin's own screen: food diary and goals. Hosted by the app as one tab. */
@Composable
fun NutritionScreen(
    plugin: NutritionPlugin,
    modifier: Modifier = Modifier,
    /** Opens the host's AI provider settings, offered when quick import has no provider. */
    onOpenAiSettings: (() -> Unit)? = null,
    /** Opens the search for a food right away, for the meal of this time of day; [onAddOpened] is called once it is open. */
    addFood: Boolean = false,
    onAddOpened: () -> Unit = {},
    /** What the host adds to the end of the settings, such as the plugin's switch. */
    hostSettings: (@Composable () -> Unit)? = null,
) {
    var tab by remember { mutableStateOf(0) }
    var addingTo by remember { mutableStateOf<Meal?>(null) }
    LaunchedEffect(addFood) {
        if (!addFood) return@LaunchedEffect
        tab = 0
        addingTo = Meal.forHour(LocalTime.now().hour)
        onAddOpened()
    }
    var settings by remember { mutableStateOf(false) }
    val finder = LocalSettingFinder.current
    OnSettingWanted(NutritionPlugin.ID) {
        val label = finder.wanted?.label
        if (plugin.goalOptions.any { it.label == label }) tab = 1 else settings = true
    }
    Surface(modifier.fillMaxSize(), color = FitColors.Background) {
        Column {
            ScreenHeader(tr("Food"), Modifier.padding(horizontal = 16.dp), eyebrow = tr("Nutrition")) {
                IconButton(onClick = { settings = true }) { Icon(FitIcons.Settings, contentDescription = tr("Food settings")) }
            }
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(tr("Diary"), tr("Goals & body")).forEachIndexed { i, label ->
                    FilterChip(
                        selected = tab == i, onClick = { tab = i }, label = { Text(label, maxLines = 1, softWrap = false) }, shape = CircleShape, border = null,
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = FitColors.Card, labelColor = FitColors.TextSecondary,
                            selectedContainerColor = FitColors.Nutrition.copy(alpha = 0.22f), selectedLabelColor = FitColors.TextPrimary,
                        ),
                    )
                }
            }
            if (tab == 0) DiaryTab(plugin, addingTo, { addingTo = it }, onOpenAiSettings) else GoalsTab(plugin)
        }
    }
    if (settings) SettingsSheet(tr("Food settings"), onDismiss = { settings = false }) {
        SettingLink(tr("Goals & body"), tr("Weigh-in, weight goal, calories and body profile"), tr("Open"), FitColors.Nutrition) { settings = false; tab = 1 }
        SearchSourcesSetting(plugin.searchSources, FitColors.Nutrition)
        hostSettings?.invoke()
    }
}

@Composable
private fun DiaryTab(plugin: NutritionPlugin, addingTo: Meal?, onAdd: (Meal?) -> Unit, onOpenAiSettings: (() -> Unit)?) {
    val records by plugin.records.collectAsStateWithLifecycle()
    val customFoods by plugin.customFoods.collectAsStateWithLifecycle()
    val content by app.fittrack.content.ContentLibrary.state.collectAsStateWithLifecycle()
    val packFoods = remember(content) { FoodCatalog.foods }
    var day by remember { mutableStateOf(LocalDate.now()) }
    var changing by remember { mutableStateOf<FoodEntry?>(null) }
    var repeating by remember { mutableStateOf<SessionRecord?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    /** Says what was done and offers to take it back. The newest one takes the place of an older one. */
    fun done(what: String, undo: () -> Unit) {
        scope.launch {
            snackbar.currentSnackbarData?.dismiss()
            if (snackbar.showSnackbar(what, actionLabel = tr("Undo"), duration = SnackbarDuration.Long) == SnackbarResult.ActionPerformed) undo()
        }
    }

    val recent = remember(records) { plugin.recentFoods(records) }
    val again = remember(records) { plugin.recentEntries(records) }
    val entries = plugin.entries(records, day)
    val total = entries.fold(Nutrients.ZERO) { a, e -> a + e.nutrients }
    val goal = Records.latestGoal(records, Metric.DIETARY_ENERGY)?.targetValue

    Box {
        ReorderableFeed(rememberFeedState("food")) {
        fixed {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { day = day.minusDays(1) }) { Text("‹") }
                Text(if (day == LocalDate.now()) tr("Today") else day.format(dayFormat), style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f))
                TextButton(onClick = { day = day.plusDays(1) }, enabled = day < LocalDate.now()) { Text("›") }
            }
        }
        card("today", tr("Today")) {
            HeroCard(FitColors.NutritionGradient, Modifier.fillMaxWidth()) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    RingProgress(goal?.let { (total.kcal / it).toFloat() } ?: 0f, Color.White, size = 104.dp, stroke = 10.dp, track = Color.White.copy(alpha = 0.2f)) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            val left = goal?.let { it - total.kcal }
                            Text((left?.let { kotlin.math.abs(it) } ?: total.kcal).fmt(), style = MaterialTheme.typography.headlineSmall, color = Color.White)
                            Text(when { left == null -> tr("EATEN"); left >= 0 -> tr("LEFT"); else -> tr("OVER") }, style = EyebrowStyle.copy(fontSize = 9.sp), color = Color.White.copy(alpha = 0.8f))
                        }
                    }
                    Column(Modifier.weight(1f).padding(start = 18.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        val sub = Color.White.copy(alpha = 0.75f)
                        Stat(tr("Eaten"), total.kcal.fmt(), unit = goal?.let { "/ ${it.fmt()} kcal" } ?: "kcal", valueSize = 22.sp, color = Color.White, labelColor = sub)
                        if (goal == null) Text(tr("Set a daily goal under Goals & body."), color = sub, style = MaterialTheme.typography.bodySmall)
                    }
                }
                StatRow {
                    val sub = Color.White.copy(alpha = 0.75f)
                    Stat(tr("Protein"), total.proteinG.fmt(), unit = "g", valueSize = 18.sp, color = Color.White, labelColor = sub)
                    Stat(tr("Carbs"), total.carbsG.fmt(), unit = "g", valueSize = 18.sp, color = Color.White, labelColor = sub)
                    Stat(tr("Fat"), total.fatG.fmt(), unit = "g", valueSize = 18.sp, color = Color.White, labelColor = sub)
                }
            }
        }
        // Logs the same amount again, to the meal picked in the dialog.
        if (again.isNotEmpty()) card("recent", tr("Recent foods")) {
            FitCard(padding = 16.dp) {
                Text(tr("Log again"), style = MaterialTheme.typography.titleMedium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    again.forEach { entry ->
                        AssistChip(
                            onClick = { repeating = entry },
                            label = { Text(entry.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                        )
                    }
                }
            }
        }
        Meal.entries.forEach { meal ->
            val list = entries.filter { it.meal == meal }
            card("meal.${meal.name}") {
                FitCard(padding = 16.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(FitIcons.Food, FitColors.Nutrition, size = 40.dp)
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            Text(meal.label, style = MaterialTheme.typography.titleMedium)
                            Text("${list.sumOf { it.nutrients.kcal }.fmt()} kcal", style = MaterialTheme.typography.bodySmall)
                        }
                        FilledTonalButton(onClick = { onAdd(meal) }) { Text(tr("+ Add")) }
                    }
                    list.forEach { e -> EntryRow(e, onClick = { changing = e }, onDelete = {
                        plugin.deleteEntry(e.id)?.let { gone -> done(tr("{0} deleted", e.name)) { plugin.restoreEntry(gone) } }
                    }) }
                }
            }
        }
        // Meals from content packs, shared files and AI plans: one tap logs every food of the meal.
        val planned = content.let { app.fittrack.nutrition.MealContent.all }
        if (planned.isNotEmpty()) card("planned", tr("Planned meals")) {
            val context = androidx.compose.ui.platform.LocalContext.current
            FitCard(padding = 16.dp) {
                Text(tr("Meals to log"), style = MaterialTheme.typography.titleMedium)
                Text(tr("From plans and files you added. Logged to the day shown above."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                planned.take(30).forEach { m ->
                    val kcal = app.fittrack.nutrition.MealContent.totals(m, plugin::findFood).kcal
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(m.name, style = MaterialTheme.typography.titleSmall)
                            Text("${m.meal.label} · ${kcal.fmt()} kcal · ${m.foods.joinToString(", ") { app.fittrack.nutrition.MealContent.nameOf(it, plugin::findFood) }}", style = MaterialTheme.typography.bodySmall,
                                maxLines = 2, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis, color = FitColors.TextSecondary)
                        }
                        TextButton(onClick = {
                            val n = plugin.logMeal(m, entryTime(day))
                            android.widget.Toast.makeText(context, if (n > 1) tr("Logged {0} foods to {1}", n, m.meal.label) else tr("Logged {0} food to {1}", n, m.meal.label), android.widget.Toast.LENGTH_SHORT).show()
                        }) { Text(tr("Log")) }
                    }
                }
            }
        }
    }

        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }

    changing?.let { e ->
        val food = e.foodId?.let(plugin::findFood)
        if (food != null) PortionDialog(food, e.grams ?: food.servingG, submit = tr("Save"), onDismiss = { changing = null }) { g -> plugin.changeAmount(e, food, g); changing = null }
        else ChangeEntryDialog(e, onDismiss = { changing = null }) { name, n -> plugin.changeEntry(e, name, n); changing = null }
    }

    repeating?.let { entry ->
        PickMealDialog(entry.title, onDismiss = { repeating = null }) { meal ->
            repeating = null
            val id = plugin.logAgain(entry, meal, entryTime(day))
            done(tr("{0} logged to {1}", entry.title, meal.label)) { plugin.deleteEntry(id) }
        }
    }

    addingTo?.let { meal ->
        AddFoodDialog(
            plugin = plugin,
            meal = meal,
            foods = (customFoods + packFoods).distinctBy { it.id },
            recent = recent,
            timeFor = { entryTime(day) },
            onOpenAiSettings = onOpenAiSettings,
            onDismiss = { onAdd(null) },
        )
    }
}

/** Entries for past days are stamped at noon of that day; today's at the current time. */
private fun entryTime(day: LocalDate): Long =
    if (day == LocalDate.now()) System.currentTimeMillis()
    else day.atTime(LocalTime.NOON).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

@Composable
private fun EntryRow(e: FoodEntry, onClick: () -> Unit, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = tr("Change"), onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f).padding(start = 4.dp, top = 6.dp, bottom = 6.dp)) {
            Text(e.name, style = MaterialTheme.typography.bodyLarge)
            Text("P ${e.nutrients.proteinG.fmt()} · C ${e.nutrients.carbsG.fmt()} · F ${e.nutrients.fatG.fmt()} g", style = MaterialTheme.typography.bodySmall)
        }
        Text("${e.nutrients.kcal.fmt()} kcal", style = MaterialTheme.typography.titleSmall)
        DeleteRowButton(onDelete)
    }
}

/** Asks which meal [food] goes to. The meal of this time of day stands out. */
@Composable
private fun PickMealDialog(food: String, onDismiss: () -> Unit, onPick: (Meal) -> Unit) {
    val now = remember { Meal.forHour(LocalTime.now().hour) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Log to which meal?")) },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(food, Modifier.padding(bottom = 8.dp))
                Meal.entries.forEach { meal ->
                    if (meal == now) FilledTonalButton(onClick = { onPick(meal) }, modifier = Modifier.fillMaxWidth()) { Text(meal.label) }
                    else OutlinedButton(onClick = { onPick(meal) }, modifier = Modifier.fillMaxWidth()) { Text(meal.label) }
                }
            }
        },
    )
}

/** Name and nutrients of an entry that is no food from the lists. */
@Composable
private fun ChangeEntryDialog(e: FoodEntry, onDismiss: () -> Unit, onSave: (String, Nutrients) -> Unit) {
    val fill = remember(e.id) { FormFill(e.name, e.nutrients) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Change entry")) },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                NutrientForm(withName = true, perLabel = tr("this entry"), submit = tr("Save"), fill = fill) { name, n, _ -> onSave(name, n) }
            }
        },
    )
}

private enum class AddMode { SEARCH, QUICK, NEW_FOOD }

/** Values to put in the nutrient form, e.g. from an AI quick import. A new instance resets the form. */
private class FormFill(
    val name: String,
    val nutrients: Nutrients,
    val servingG: Double? = null,
    val servingLabel: String? = null,
    val category: String? = null,
)

@Composable
private fun AddFoodDialog(
    plugin: NutritionPlugin,
    meal: Meal,
    foods: List<Food>,
    recent: List<Pair<Food, Double>>,
    timeFor: () -> Long,
    onOpenAiSettings: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    var mode by remember { mutableStateOf(AddMode.SEARCH) }
    var query by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<Pair<Food, Double>?>(null) }
    var fill by remember { mutableStateOf<FormFill?>(null) }
    /** Set when the person jumps from a search with no match to an AI lookup of the same words. */
    var aiStart by remember { mutableStateOf<String?>(null) }
    /** Same, for the free web lookup. */
    var webStart by remember { mutableStateOf<String?>(null) }
    /** Results of the last free web search on Create, to pick a different match than the first. */
    var webResults by remember { mutableStateOf<List<WebFood>>(emptyList()) }
    val ai = plugin.ai
    val aiReady by (ai?.ready ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val webSearch = remember { plugin.searchSources.search(PluginFiles(context, NutritionPlugin.ID) { emptyList() }.cache("web-foods")) }
    val estimator = remember(webSearch) { MealEstimator(webSearch) }
    fun fillFrom(w: WebFood) {
        fill = FormFill(w.displayName, w.per100g, w.servingG ?: 100.0, w.servingLabel, null)
    }

    picked?.let { (food, grams) ->
        PortionDialog(food, grams, onDismiss = { picked = null }) { g ->
            plugin.logFood(food, g, meal, timeFor()); onDismiss()
        }
        return
    }

    fun switch(to: AddMode) { mode = to; fill = null; aiStart = null; webStart = null; webResults = emptyList() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Add to {0}", meal.label.lowercase())) },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
        text = {
            Column(
                (if (mode == AddMode.SEARCH) Modifier else Modifier.verticalScroll(rememberScrollState())),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    FilterChip(mode == AddMode.SEARCH, onClick = { switch(AddMode.SEARCH) }, label = { Text(tr("Foods"), maxLines = 1, softWrap = false) })
                    FilterChip(mode == AddMode.QUICK, onClick = { switch(AddMode.QUICK) }, label = { Text(tr("Quick add"), maxLines = 1, softWrap = false) })
                    FilterChip(mode == AddMode.NEW_FOOD, onClick = { switch(AddMode.NEW_FOOD) }, label = { Text(tr("Create"), maxLines = 1, softWrap = false) })
                }
                when (mode) {
                    AddMode.SEARCH -> {
                        OutlinedTextField(query, { query = it }, label = { Text(tr("Search foods"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, modifier = Modifier.fillMaxWidth())
                        val shown = if (query.isBlank()) recent + foods.map { it to it.servingG } else FoodCatalog.search(foods, query).map { it to it.servingG }
                        if (query.isNotBlank()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                TextButton(onClick = { switch(AddMode.NEW_FOOD); webStart = query.trim() }) {
                                    Text(tr("Search the web (free)"), color = FitColors.Planner, maxLines = 1, softWrap = false)
                                }
                                if (ai != null) TextButton(onClick = { switch(AddMode.NEW_FOOD); aiStart = query.trim() }) {
                                    Text(tr("✦ Ask AI"), color = FitColors.Planner, maxLines = 1, softWrap = false)
                                }
                            }
                        }
                        LazyColumn(Modifier.heightIn(max = 380.dp)) {
                            if (query.isBlank() && recent.isNotEmpty()) item { Text(tr("Recent"), style = MaterialTheme.typography.labelLarge) }
                            items(shown.distinctBy { it.first.id }) { (f, g) ->
                                Row(Modifier.fillMaxWidth().clickable { picked = f to g }, verticalAlignment = Alignment.CenterVertically) {
                                    Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                                        Text(f.name)
                                        Text("${f.servingLabel} · ${f.portion(f.servingG).kcal.fmt()} kcal · ${tr(f.category)}", style = MaterialTheme.typography.bodySmall)
                                    }
                                    // As much as last time, without the question how much.
                                    if (query.isBlank() && recent.any { it.first.id == f.id }) TextButton(onClick = { plugin.logFood(f, g, meal, timeFor()); onDismiss() }) {
                                        Text("+ ${g.fmt()} g", maxLines = 1, softWrap = false)
                                    }
                                }
                                HorizontalDivider()
                            }
                        }
                    }
                    AddMode.QUICK -> {
                        AiQuickImport(
                            ready = aiReady,
                            placeholder = tr("e.g. 2 eggs, 150 g rice and a banana"),
                            hint = tr("Describe what you ate. Free search adds up each food from public databases (amounts without grams use a typical serving); AI estimates whole dishes better."),
                            onOpenSettings = onOpenAiSettings,
                            freeImport = { q ->
                                val est = estimator.estimate(q, foods)
                                fill = FormFill(est.name, est.total)
                                AiImportMessage(tr("Approximate totals: {0}. Correct anything that looks off before adding.", est.summary()))
                            },
                            freeLabel = tr("Estimate free"),
                        ) { q, files ->
                            if (ai == null) return@AiQuickImport AiImportMessage(tr("No AI provider is set up."), isError = true)
                            when (val r = ai.lookup(FoodLookup.entryRequest(q).copy(attachments = files))) {
                                is AiLookupResult.Failed -> AiImportMessage(r.message, isError = true)
                                is AiLookupResult.Found -> {
                                    val d = FoodLookup.parseEntry(r.json)
                                    if (d == null) AiImportMessage(tr("The answer had no calories. Try describing it differently."), isError = true)
                                    else {
                                        fill = FormFill(d.name, d.nutrients)
                                        AiImportMessage(aiImportCaption(tr("the totals"), r.model, r.costUsd, r.searchedWeb, d.notes))
                                    }
                                }
                            }
                        }
                        NutrientForm(withName = true, perLabel = tr("this entry"), submit = tr("Add"), fill = fill) { name, n, _ ->
                            plugin.quickAdd(name, n, meal, timeFor()); onDismiss()
                        }
                    }
                    AddMode.NEW_FOOD -> {
                        AiQuickImport(
                            ready = aiReady,
                            placeholder = tr("e.g. Quest cookies and cream protein bar"),
                            hint = plugin.searchSources.inUse.joinToString { it.name }.let { names ->
                                if (names.isEmpty()) SearchSources.noneOn()
                                else tr("Type a food or product. Free search looks it up on these sources: {0}. Pick the closest match and correct the values.", names)
                            },
                            initialQuery = (webStart ?: aiStart).orEmpty(),
                            autoStart = aiStart != null,
                            freeAutoStart = webStart != null,
                            onOpenSettings = onOpenAiSettings,
                            freeImport = { q ->
                                val answer = webSearch.lookUp(q)
                                val found = answer.foods
                                val failed = answer.failed.takeIf { it.isNotEmpty() }?.let { " " + tr("Couldn't reach {0}.", it.joinToString()) }.orEmpty()
                                webResults = found
                                val best = found.firstOrNull()
                                if (best == null) AiImportMessage(tr("Nothing found for \"{0}\". Try a shorter or more general name.", q) + failed, isError = true)
                                else {
                                    fillFrom(best)
                                    AiImportMessage(tr("Filled in from {0}. Values are approximate: check them, or tap another match below.", best.source) + failed)
                                }
                            },
                        ) { q, files ->
                            if (ai == null) return@AiQuickImport AiImportMessage(tr("No AI provider is set up."), isError = true)
                            webResults = emptyList()
                            when (val r = ai.lookup(FoodLookup.foodRequest(q).copy(attachments = files))) {
                                is AiLookupResult.Failed -> AiImportMessage(r.message, isError = true)
                                is AiLookupResult.Found -> {
                                    val d = FoodLookup.parseFood(r.json)
                                    if (d == null) AiImportMessage(tr("The answer had no nutrition facts. Try a more specific name."), isError = true)
                                    else {
                                        fill = FormFill(d.name, d.per100g, d.servingG, d.servingLabel, d.category)
                                        AiImportMessage(aiImportCaption(tr("the label"), r.model, r.costUsd, r.searchedWeb, d.notes))
                                    }
                                }
                            }
                        }
                        if (webResults.size > 1) {
                            Text(tr("Other matches"), style = MaterialTheme.typography.labelLarge)
                            Column(Modifier.heightIn(max = 220.dp).verticalScroll(rememberScrollState())) {
                                webResults.forEach { w ->
                                    val chosen = fill?.name == w.displayName && fill?.nutrients == w.per100g
                                    Column(Modifier.fillMaxWidth().clickable { fillFrom(w) }.padding(vertical = 6.dp)) {
                                        Text(w.displayName, color = if (chosen) FitColors.Planner else FitColors.TextPrimary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        Text("${w.per100g.kcal.fmt()} kcal / 100 g · P ${w.per100g.proteinG.fmt()} · C ${w.per100g.carbsG.fmt()} · F ${w.per100g.fatG.fmt()} · ${w.source}",
                                            style = MaterialTheme.typography.bodySmall)
                                    }
                                    HorizontalDivider()
                                }
                            }
                        }
                        NutrientForm(withName = true, perLabel = "100 g", withServing = true, submit = tr("Save food"), fill = fill) { name, n, serving ->
                            val f = fill
                            val sameServing = f?.servingG != null && serving == f.servingG
                            val food = plugin.addCustomFood(
                                name, n, serving ?: 100.0,
                                servingLabel = if (sameServing) f?.servingLabel else null,
                                category = f?.category ?: "My foods",
                            )
                            picked = food to food.servingG
                        }
                    }
                }
            }
        },
    )
}

@Composable
private fun NutrientForm(
    withName: Boolean,
    perLabel: String,
    submit: String,
    withServing: Boolean = false,
    fill: FormFill? = null,
    onSubmit: (String, Nutrients, Double?) -> Unit,
) {
    var name by remember(fill) { mutableStateOf(fill?.name.orEmpty()) }
    var kcal by remember(fill) { mutableStateOf(fill?.nutrients?.kcal?.fmt(1)?.trimZero().orEmpty()) }
    var p by remember(fill) { mutableStateOf(fill?.nutrients?.proteinG?.fmt(1)?.trimZero().orEmpty()) }
    var c by remember(fill) { mutableStateOf(fill?.nutrients?.carbsG?.fmt(1)?.trimZero().orEmpty()) }
    var f by remember(fill) { mutableStateOf(fill?.nutrients?.fatG?.fmt(1)?.trimZero().orEmpty()) }
    var serving by remember(fill) { mutableStateOf(fill?.servingG?.fmt() ?: "100") }
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        if (withName) OutlinedTextField(name, { name = it }, label = { Text(tr("Name"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Text(tr("Per {0}", perLabel), style = MaterialTheme.typography.labelMedium)
        OutlinedTextField(kcal, { kcal = it }, label = { Text(tr("Calories (kcal)"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            OutlinedTextField(p, { p = it }, label = { Text(tr("Protein g"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
            OutlinedTextField(c, { c = it }, label = { Text(tr("Carbs g"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
            OutlinedTextField(f, { f = it }, label = { Text(tr("Fat g"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.weight(1f))
        }
        if (withServing) {
            OutlinedTextField(serving, { serving = it }, label = { Text(tr("Typical serving (g)"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.fillMaxWidth())
            fill?.servingLabel?.let { Text(tr("Serving: {0}", it), style = MaterialTheme.typography.bodySmall) }
        }
        val k = kcal.num()
        Button(
            onClick = { onSubmit(name, Nutrients(k!!, p.num() ?: 0.0, c.num() ?: 0.0, f.num() ?: 0.0), serving.num()) },
            enabled = k != null && k >= 0 && (!withServing || (name.isNotBlank() && (serving.num() ?: 0.0) > 0)),
            modifier = Modifier.fillMaxWidth(),
        ) { Text(submit) }
    }
}

private fun String.trimZero(): String = if (contains('.') || contains(',')) trimEnd('0').trimEnd('.', ',') else this

@Composable
private fun PortionDialog(food: Food, initialGrams: Double, submit: String = tr("Add"), onDismiss: () -> Unit, onAdd: (Double) -> Unit) {
    var grams by remember { mutableStateOf(initialGrams.fmt()) }
    val g = grams.num()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(food.name, Modifier.weight(1f))
                app.fittrack.ui.ShareContentButton { app.fittrack.content.ShareFile().also { FoodCatalog.share(it, food) }.build(food.name) }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(grams, { grams = it }, label = { Text(tr("Amount (g)"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), modifier = Modifier.fillMaxWidth())
                Text(tr("Serving: {0}", food.servingLabel), style = MaterialTheme.typography.bodySmall)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    listOf(0.5 to "½", 1.0 to "1", 1.5 to "1½", 2.0 to "2").forEach { (m, label) ->
                        OutlinedButton(onClick = { grams = (food.servingG * m).fmt() }) { Text(label) }
                    }
                }
                if (g != null) Text(food.portion(g).toString(), style = MaterialTheme.typography.bodyLarge)
            }
        },
        confirmButton = { Button(onClick = { onAdd(g!!) }, enabled = g != null && g > 0) { Text(submit) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GoalsTab(plugin: NutritionPlugin) {
    val records by plugin.records.collectAsStateWithLifecycle()
    val profile = Records.latestProfile(records)
    val weighIns = Records.weighIns(records)
    val weightGoal = Records.latestGoal(records, Metric.BODY_WEIGHT)
    val calorieGoal = Records.latestGoal(records, Metric.DIETARY_ENERGY)
    val num = KeyboardOptions(keyboardType = KeyboardType.Decimal)

    val feed = rememberFeedState("food.goals")
    ScrollToWanted(NutritionPlugin.ID, feed.list)
    ReorderableFeed(feed, contentPadding = PaddingValues(16.dp)) {
        card("weighin") {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Weigh-in"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Weigh-in")))
                    weighIns.lastOrNull()?.let {
                        Text(tr("Last: {0} kg on {1}", it.value.fmt(1), Instant.ofEpochMilli(it.epochMs).atZone(ZoneId.systemDefault()).format(dateFormat)), style = MaterialTheme.typography.bodySmall)
                    }
                    var kg by remember { mutableStateOf("") }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(kg, { kg = it }, label = { Text(tr("Weight (kg)"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.keepsLongPress().weight(1f))
                        Button(onClick = { plugin.logWeight(kg.num()!!); kg = "" }, enabled = (kg.num() ?: 0.0) in 20.0..400.0) { Text(tr("Log")) }
                    }
                }
            }
        }
        card("weight", tr("Weight")) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Weight goal"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Weight goal")))
                    weightGoal?.let { g ->
                        val by = g.targetEpochMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(dateFormat) }
                        val goal = g.targetValue.fmt(1)
                        Text(
                            if (by == null) tr("Current goal: {0} kg", goal) else tr("Current goal: {0} kg by {1}", goal, by),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    var target by remember(weightGoal) { mutableStateOf(weightGoal?.targetValue?.fmt(1).orEmpty()) }
                    var deadline by remember(weightGoal) {
                        mutableStateOf(weightGoal?.targetEpochMs?.let { Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).toLocalDate() })
                    }
                    var picking by remember { mutableStateOf(false) }
                    OutlinedTextField(target, { target = it }, label = { Text(tr("Target weight (kg)"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.keepsLongPress().fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(tr("Deadline: {0}", deadline?.format(dateFormat) ?: "none"), modifier = Modifier.weight(1f))
                        TextButton(onClick = { picking = true }) { Text(tr("Pick date")) }
                        if (deadline != null) TextButton(onClick = { deadline = null }) { Text(tr("Clear")) }
                    }
                    if (weighIns.isEmpty()) Text(tr("Log a weigh-in first so progress has a starting point."), style = MaterialTheme.typography.bodySmall)
                    Button(onClick = { plugin.setWeightGoal(target.num()!!, deadline) }, enabled = (target.num() ?: 0.0) in 20.0..400.0) { Text(tr("Save weight goal")) }
                    if (picking) {
                        val state = rememberDatePickerState(
                            initialSelectedDateMillis = (deadline ?: LocalDate.now().plusWeeks(12)).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
                        )
                        DatePickerDialog(
                            onDismissRequest = { picking = false },
                            confirmButton = {
                                TextButton(onClick = {
                                    state.selectedDateMillis?.let { deadline = Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                                    picking = false
                                }) { Text("OK") }
                            },
                        ) { DatePicker(state) }
                    }
                }
            }
        }
        card("calories", tr("Calories")) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(tr("Daily calorie goal"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Daily calorie goal")))
                    var kcal by remember(calorieGoal) { mutableStateOf(calorieGoal?.targetValue?.fmt().orEmpty()) }
                    val suggestion = plugin.suggestCalorieGoal(records)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(kcal, { kcal = it }, label = { Text(tr("kcal per day"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.keepsLongPress().weight(1f))
                        Button(onClick = { plugin.setCalorieGoal(kcal.num()!!) }, enabled = (kcal.num() ?: 0.0) in 800.0..6000.0) { Text(tr("Save")) }
                    }
                    if (suggestion != null) {
                        Text(tr("Suggested for your weight goal: {0} kcal/day (your estimated burn, minus the deficit the deadline needs, capped at 1 kg/week).", suggestion.fmt()),
                            style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { kcal = suggestion.fmt() }) { Text(tr("Use suggestion")) }
                    } else {
                        Text(tr("Fill in your profile, a weigh-in and a weight goal to get a suggested target."), style = MaterialTheme.typography.bodySmall)
                    }
                }
            }
        }
        card("profile", tr("Profile")) { ProfileCard(profile, onSave = plugin::setProfile) }
    }
}

private val activityLevels = listOf(
    1.2 to tr("Desk job, little walking"),
    1.375 to tr("On my feet some of the day"),
    1.55 to tr("Active job or lots of walking"),
)

@Composable
private fun ProfileCard(profile: ProfileRecord?, onSave: (ProfileRecord.Sex, Int, Double, Double) -> Unit) {
    var sex by remember(profile) { mutableStateOf(profile?.sex ?: ProfileRecord.Sex.MALE) }
    var birthYear by remember(profile) { mutableStateOf(profile?.birthYear?.toString().orEmpty()) }
    var height by remember(profile) { mutableStateOf(profile?.heightCm?.fmt().orEmpty()) }
    var factor by remember(profile) { mutableStateOf(profile?.activityFactor ?: 1.2) }
    val num = KeyboardOptions(keyboardType = KeyboardType.Number)
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(tr("Body profile"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Body profile")))
            Text(tr("Used to estimate how much you burn at rest (Mifflin-St Jeor). Workouts from other plugins are added on top."), style = MaterialTheme.typography.bodySmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                FilterChip(sex == ProfileRecord.Sex.MALE, onClick = { sex = ProfileRecord.Sex.MALE }, label = { Text(tr("Male"), maxLines = 1, softWrap = false) })
                FilterChip(sex == ProfileRecord.Sex.FEMALE, onClick = { sex = ProfileRecord.Sex.FEMALE }, label = { Text(tr("Female"), maxLines = 1, softWrap = false) })
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(birthYear, { birthYear = it }, label = { Text(tr("Birth year"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.keepsLongPress().weight(1f))
                OutlinedTextField(height, { height = it }, label = { Text(tr("Height (cm)"), maxLines = 1, overflow = TextOverflow.Ellipsis) }, singleLine = true, keyboardOptions = num, modifier = Modifier.keepsLongPress().weight(1f))
            }
            Text(tr("Outside workouts, I am…"), style = MaterialTheme.typography.labelLarge)
            activityLevels.forEach { (f, label) ->
                FilterChip(factor == f, onClick = { factor = f }, label = { Text(label, maxLines = 1, softWrap = false) })
            }
            val y = birthYear.toIntOrNull(); val h = height.num()
            Button(
                onClick = { onSave(sex, y!!, h!!, factor) },
                enabled = y != null && y in 1900..LocalDate.now().year - 10 && h != null && h in 100.0..250.0,
            ) { Text(tr("Save profile")) }
        }
    }
}
