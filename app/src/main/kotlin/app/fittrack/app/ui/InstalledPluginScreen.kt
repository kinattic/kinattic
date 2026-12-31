package app.fittrack.app.ui

import app.fittrack.ui.SettingNote
import app.fittrack.ui.PickableWorkout
import app.fittrack.ui.PickWorkouts
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.PairedDevice
import app.fittrack.app.plugins.LiveSports
import app.fittrack.app.plugins.weekNumbers
import app.fittrack.content.ContentPack
import app.fittrack.plugin.CardNumbers
import app.fittrack.plugin.CardStat
import app.fittrack.plugin.HeartRateEnergy
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Metric
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.tr
import app.fittrack.plugin.trData
import app.fittrack.pluginkit.DevicePlugin
import app.fittrack.pluginkit.Formula
import app.fittrack.pluginkit.InputSpec
import app.fittrack.pluginkit.PluginGuide
import app.fittrack.pluginkit.ResultSpec
import app.fittrack.pluginkit.SportPlugin
import app.fittrack.pluginkit.StatSpec
import app.fittrack.pluginkit.groups
import app.fittrack.pluginkit.number
import app.fittrack.pluginkit.resultsOf
import app.fittrack.shared.android.BlePermissions
import app.fittrack.shared.android.BleScanner
import app.fittrack.shared.android.ScannedDevice
import app.fittrack.shared.formatDuration
import app.fittrack.ui.BarProgress
import app.fittrack.ui.DeleteRowButton
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ListRow
import app.fittrack.ui.LocalWorkoutCharts
import app.fittrack.ui.OnSettingWanted
import app.fittrack.ui.ReorderableFeed
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.SettingSlider
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.SettingsSheet
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow
import app.fittrack.ui.findable
import app.fittrack.ui.rememberFeedState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.catch

private val whenFmt get() = DateTimeFormatter.ofPattern(tr("d MMM") + ", HH:mm", I18n.locale)
private fun whenText(ms: Long) = Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).format(whenFmt)

/** The numbers a plugin asked for, in rows of three. */
@Composable
internal fun PluginStats(pack: ContentPack, stats: List<StatSpec>, values: Map<String, Double>, color: Color) {
    stats.chunked(3).forEach { row ->
        StatRow(Modifier.fillMaxWidth()) {
            row.forEachIndexed { i, s ->
                val shown = s.show(values)
                Stat(pack.text(s.label), shown, unit = pack.text(s.unit).takeIf { it.isNotEmpty() && shown != "–" }, valueSize = 22.sp, color = if (i == 0) color else FitColors.TextPrimary)
            }
        }
    }
}

/** What a sport worked out, under its own headings, without what nothing measured. */
@Composable
internal fun PluginResults(sport: SportPlugin, values: Map<String, Double>, color: Color, groups: Map<String, List<ResultSpec>> = sport.spec.live?.groups.orEmpty()) {
    groups.forEach { (name, results) ->
        val stats = results.filter { it.key in values }.map { StatSpec(it.label, it.key, it.unit, it.decimals) }
        if (stats.isEmpty()) return@forEach
        if (name.isNotEmpty()) Text(sport.pack.text(name), style = MaterialTheme.typography.titleSmall)
        PluginStats(sport.pack, stats, values, color)
    }
}

/** The card of an installed plugin on Home; a plain one if its file does not describe one. A tap opens its page. */
@Composable
internal fun PluginHomeCard(plugin: InstalledPlugin, app: FitTrackApp, onOpen: () -> Unit) {
    val records by app.records.live.collectAsStateWithLifecycle()
    val version by app.pluginAnswers.version.collectAsStateWithLifecycle()
    val values = remember(records, version, plugin) { plugin.values(records, app.answersOf(plugin)) }
    val card = plugin.ui.homeCard
    if (card == null) {
        val m = plugin.device?.spec?.marker
        val numbers = if (m == null) weekNumbers(plugin.sessions(records)) else {
            fun n(key: String) = values[key]?.let { String.format(I18n.locale, "%.${m.decimals}f", it) }
            val unit = plugin.pack.text(m.unit)
            CardNumbers(listOf(CardStat(tr("Latest"), n("latest"), unit), CardStat(tr("7 days"), n("weekAverage"), unit), CardStat(tr("30 days"), n("monthAverage"), unit)))
        }
        NumbersCard(plugin.label, plugin.icon, plugin.color, numbers, onOpen)
        return
    }
    FitCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(plugin.icon, plugin.color)
            Text(plugin.label, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 14.dp))
        }
        PluginStats(plugin.pack, card.stats, values, plugin.color)
        card.progress?.let { p -> BarProgress((Formula.parse(p).evaluate(values) ?: 0.0).coerceIn(0.0, 1.0).toFloat(), plugin.color) }
    }
}

/**
 * The page of an installed plugin: its numbers, a button to log or add a reading, pairing for a
 * Bluetooth device, everything recorded so far, and its settings behind the cog. [onBack] is null
 * when it is shown as a tab of the bottom bar.
 */
@Composable
fun InstalledPluginScreen(app: FitTrackApp, provenanceId: String, onOpenGuide: ((doc: String) -> Unit)? = null, onGone: () -> Unit = {}) {
    val plugin = installedPlugins().firstOrNull { it.id == provenanceId }
    if (plugin == null) { LaunchedEffect(Unit) { onGone() }; return }
    if (plugin.isWatch) { app.watches[plugin.id]?.let { WatchScreen(app, plugin, it.watch, onOpenGuide) }; return }
    val records by app.records.live.collectAsStateWithLifecycle()
    val version by app.pluginAnswers.version.collectAsStateWithLifecycle()
    val values = remember(records, version, plugin) { plugin.values(records, app.answersOf(plugin)) }
    val live by app.liveSports.active.collectAsStateWithLifecycle()
    var adding by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    var planned by remember { mutableStateOf<LiveSports.Planned?>(null) }
    val fromPlan by app.liveSports.planned.collectAsStateWithLifecycle()
    LaunchedEffect(fromPlan, plugin.id) {
        fromPlan?.takeIf { it.provenanceId == plugin.id }?.let { planned = it; starting = live == null; app.liveSports.planned.value = null }
    }
    var settings by remember { mutableStateOf(false) }
    var scanning by remember { mutableStateOf(false) }
    var showAll by remember { mutableStateOf(false) }
    /** Record id and what to call it. */
    var deleting by remember { mutableStateOf<Pair<String, String>?>(null) }
    val device = plugin.device
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { scanning = BlePermissions.hasBluetooth(app) }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        if (scanning && device != null) {
            BackHandler { scanning = false }
            LazyColumn(Modifier.safeDrawingPadding(), contentPadding = PaddingValues(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                item { ScreenHeader(tr("Find a device"), eyebrow = plugin.label) }
                item { DeviceScan(device) { app.installedDevices.pair(device, it.address, it.name); scanning = false } }
            }
            return@Surface
        }
        val sessions = if (device == null) plugin.sessions(records) else emptyList()
        val listed = sessions.take(if (showAll) 100 else 3)
        PickWorkouts(listed.map { it.id }, onDelete = { it.forEach(app::deleteActivity) }) {
            ReorderableFeed(rememberFeedState("plugin.${plugin.id}"), Modifier.safeDrawingPadding()) {
                fixed {
                    ScreenHeader(plugin.label, eyebrow = tr("Plugin")) {
                        if (onOpenGuide != null && plugin.guide.isNotEmpty()) IconButton(onClick = { onOpenGuide(Docs.GUIDE + "#" + PluginGuide.anchor(plugin.pack.id)) }) { Icon(FitIcons.Help, contentDescription = tr("User guide")) }
                        IconButton(onClick = { settings = true }) { Icon(FitIcons.Settings, contentDescription = tr("{0} settings", plugin.label)) }
                    }
                }
                live?.takeIf { it.plugin.provenanceId == plugin.id }?.let { l -> card("live", tr("In progress")) { LiveSportCard(l, app.liveSports) } }
                card("numbers", tr("Summary")) {
                    FitCard(padding = 16.dp) {
                        val stats = plugin.ui.tab?.stats?.takeIf { it.isNotEmpty() } ?: plugin.ui.homeCard?.stats.orEmpty()
                        if (stats.isNotEmpty()) PluginStats(plugin.pack, stats, values, plugin.color)
                        else if (device?.isController == true) Text(plugin.pack.text(plugin.pack.description), style = MaterialTheme.typography.bodyMedium)
                        else if (device != null) Stat(device.markerLabel, values["latest"]?.let(device::format) ?: "–", unit = device.spec.marker!!.unit, color = plugin.color)
                        device?.spec?.effect?.let { e ->
                            Text(plugin.pack.text(e.explanation), style = MaterialTheme.typography.bodySmall)
                            val today = remember(records, version, plugin) { plugin.todayKcal(records) }
                            Text(
                                today?.let { tr("Today: {0} kcal in your calorie balance", (if (it >= 0.5) "+" else "") + it.roundToInt()) }
                                    ?: tr("Add your body profile and a weigh-in so it can count in your calories."),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                        }
                        if (device == null && live == null) Button(
                            onClick = { starting = true }, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = plugin.color, contentColor = plugin.onColor),
                        ) { Text(tr("Start")) }
                        if (device == null) OutlinedButton(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) { Text(tr("Log activity")) }
                        else if (device.manualEntry) Button(
                            onClick = { adding = true }, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = plugin.color, contentColor = plugin.onColor),
                        ) { Text(tr("Add a reading")) }
                    }
                }
                if (device == null && plugin.sport != null) card("week", tr("This week")) { SessionsWeekCard(sessions, tr("Sessions")) }
                if (device?.connects == true) card("device", tr("Device")) {
                    PairingCard(app, device) { if (BlePermissions.hasBluetooth(app)) scanning = true else permissions.launch(BlePermissions.required) }
                }
                if (device != null) section("readings", tr("Readings")) {
                    val readings = device.readings(records).asReversed()
                    if (readings.isNotEmpty()) item { SectionTitle(tr("Readings")) }
                    items(readings.take(100), key = { it.id }) { r ->
                        val text = "${device.format(r.value)} ${device.spec.marker?.unit.orEmpty()}"
                        FitCard(padding = 16.dp) {
                            ListRow(plugin.icon, plugin.color, text, whenText(r.timeEpochMs) + " · " + (r.device ?: tr("typed in")), action = { DeleteRowButton { deleting = r.id to text } })
                        }
                    }
                } else section("recent", tr("Recent activity")) {
                    // Last on the page, three at first, like the sports that come with the app.
                    if (sessions.isNotEmpty()) item { SectionTitle(tr("Recent activity")) }
                    items(listed, key = { it.id }) { s ->
                        val openCharts = LocalWorkoutCharts.current
                        PickableWorkout(s.id, plugin.titleOf(s.title)) {
                            FitCard(padding = 16.dp, onClick = { openCharts?.invoke(s.id) }) {
                                ListRow(
                                    plugin.icon, plugin.color, plugin.titleOf(s.title), (listOf(whenText(s.startEpochMs), formatDuration(s.activeSeconds)) + plugin.sport?.resultsOf(s).orEmpty()).joinToString(" · "),
                                    trailing = s.summary[Metric.ACTIVE_ENERGY_BURNED]?.let { "${it.roundToInt()} kcal" },
                                    action = { DeleteRowButton { deleting = s.id to plugin.titleOf(s.title) } },
                                )
                            }
                        }
                    }
                    if (sessions.size > 3) toggle(if (showAll) tr("Show fewer") else tr("Show all {0}", sessions.size), showAll) { showAll = !showAll }
                }
            }
        }
    }
    if (adding) {
        if (device != null) AddReadingDialog(device, onSave = { app.installedDevices.add(device, it); adding = false }, onDismiss = { adding = false })
        else LogActivityDialog(
            records.latestWeightKg(), HeartRateEnergy.bodyFrom(records, LocalDate.now().year), startWith = plugin.pack.id,
            onSave = { app.logActivity(it); adding = false }, onDismiss = { adding = false },
        )
    }
    if (starting) plugin.sport?.let { sport ->
        StartSportDialog(sport, app.bandSource.connected, onStart = { effort, answers -> app.liveSports.start(sport, effort, answers); starting = false; planned = null }, planned, onDismiss = { starting = false; planned = null })
    }
    OnSettingWanted(plugin.id) { settings = true }
    if (settings) PluginSettingsSheet(plugin, app) { settings = false }
    deleting?.let { (id, what) ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            containerColor = FitColors.Card,
            title = { Text(tr("Delete {0}?", what)) },
            text = { Text(tr("It stops counting in your calories, week and history.")) },
            confirmButton = { TextButton(onClick = { app.deleteActivity(id); deleting = null }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel")) } },
        )
    }
}

private fun InstalledPlugin.titleOf(title: String) = if (title == sport?.spec?.name) label else trData(title)

private fun DevicePlugin.format(v: Double) = String.format(I18n.locale, "%.${spec.marker?.decimals ?: 0}f", v)

@Composable
private fun PairingCard(app: FitTrackApp, device: DevicePlugin, onPair: () -> Unit) {
    val all by app.installedDevices.all.collectAsStateWithLifecycle()
    val paired = all[device.id].orEmpty()
    var renaming by remember { mutableStateOf<PairedDevice?>(null) }
    FitCard(padding = 16.dp) {
        if (paired.isEmpty()) {
            ListRow(FitIcons.Bluetooth, FitColors.TextSecondary, tr("Not paired yet"), device.spec.models.joinToString { device.pack.text(it) })
            OutlinedButton(onClick = onPair) { Text(tr("Pair a device")) }
        }
        paired.forEach { d ->
            ListRow(
                FitIcons.Bluetooth, if (d.connected) FitColors.Nutrition else FitColors.TextSecondary,
                d.shown,
                when {
                    d.connected -> tr("connected")
                    d.stopped -> d.error ?: tr("It did not work")
                    else -> tr("connecting… wake it up")
                },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (d.stopped) OutlinedButton(onClick = { app.installedDevices.retry(device) }) { Text(tr("Try again")) }
                // A controller can have several, each with a name of its own, so each can do something else.
                if (device.isController) TextButton(onClick = { renaming = d }) { Text(tr("Rename")) }
                TextButton(onClick = { app.installedDevices.forget(device, d.address) }) { Text(tr("Forget")) }
            }
        }
        if (paired.isNotEmpty() && device.isController) OutlinedButton(onClick = onPair) { Text(tr("Pair another")) }
    }
    paired.firstOrNull { it.question != null }?.let { d ->
        DeviceQuestionDialog(d.question!!, onAnswer = { app.installedDevices.answer(device, it, d.address) }, onCancel = { app.installedDevices.forget(device, d.address) })
    }
    renaming?.let { d -> RenameDeviceDialog(d, onSave = { app.installedDevices.rename(device, d.address, it); renaming = null }, onDismiss = { renaming = null }) }
}

/** What the person calls one of their controllers, such as "Click left". */
@Composable
private fun RenameDeviceDialog(device: PairedDevice, onSave: (String) -> Unit, onDismiss: () -> Unit) {
    var text by remember(device) { mutableStateOf(device.label.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text(tr("Rename")) },
        text = { OutlinedTextField(text, { text = it.take(40) }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(tr("Name")) }, placeholder = { Text(device.name) }) },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text(tr("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

/** Something the code of a device asks while pairing, such as the number on the device's screen. */
@Composable
internal fun DeviceQuestionDialog(question: String, onAnswer: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember(question) { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = {},
        containerColor = FitColors.Card,
        title = { Text(tr("Pair a device")) },
        text = { OutlinedTextField(text, { text = it.take(100) }, singleLine = true, modifier = Modifier.fillMaxWidth(), label = { Text(question) }) },
        confirmButton = { TextButton(enabled = text.isNotBlank(), onClick = { onAnswer(text.trim()) }) { Text(tr("OK")) } },
        dismissButton = { TextButton(onClick = onCancel) { Text(tr("Cancel")) } },
    )
}

/** A question of a plugin, in the log form or its settings: chips for a choice, a field for a number. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PluginInput(pack: ContentPack, input: InputSpec, answer: String, onAnswer: (String) -> Unit) {
    val label = pack.text(input.label)
    if (input.options.isNotEmpty()) {
        Text(label, style = MaterialTheme.typography.labelLarge, modifier = Modifier.findable(label))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            input.options.forEach { o ->
                FilterChip(selected = o.id == answer, onClick = { onAnswer(o.id) }, label = { Text(pack.text(o.label), maxLines = 1, softWrap = false) })
            }
        }
    } else {
        OutlinedTextField(
            answer, onAnswer, singleLine = true, modifier = Modifier.fillMaxWidth().findable(label),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal), isError = input.number(answer) == null,
            label = { Text(if (input.unit.isBlank()) label else "$label (${pack.text(input.unit)})", maxLines = 1, overflow = TextOverflow.Ellipsis) },
        )
    }
}

/** The plugin's own settings, and whether its card and tab are shown. Changes apply right away, a number once it is valid. */
@Composable
internal fun PluginSettingsSheet(plugin: InstalledPlugin, app: FitTrackApp, onDismiss: () -> Unit) {
    val answers = app.pluginAnswers
    var values by remember { mutableStateOf(app.answersOf(plugin)) }
    var card by remember { mutableStateOf(app.homeCards.choice.value.shows(plugin.id)) }
    var tab by remember { mutableStateOf(answers.showsTab(plugin.id)) }
    fun save(s: InputSpec, answer: String) { if (s.number(answer) != null) answers.set(plugin.id, s.key, answer) }
    // The tab button waits until the sheet closes: taking the tab away closes its page, and this sheet with it.
    SettingsSheet(tr("{0} settings", plugin.label), onDismiss = { answers.setTab(plugin.id, tab); onDismiss() }) {
        plugin.ui.settings.forEach { s ->
            val answer = values[s.key] ?: s.default
            val step = s.sliderStep()
            if (step == null) PluginInput(plugin.pack, s, answer) { values = values + (s.key to it); save(s, it) }
            else SettingSlider(
                plugin.pack.text(s.label), String.format(I18n.locale, if (step < 1) "%.1f" else "%.0f", s.number(answer)), s.number(answer)!!.toFloat(),
                s.min!!.toFloat()..s.max!!.toFloat(), unit = plugin.pack.text(s.unit).ifBlank { null }, color = plugin.color,
                onChange = { v -> values = values + (s.key to String.format(java.util.Locale.ROOT, if (step < 1) "%.1f" else "%.0f", v)) },
                onDone = { save(s, values.getValue(s.key)) },
            )
        }
        if (plugin.device?.isController == true) SettingNote(tr("What each button does is chosen in the settings of each sport, under Controller buttons."))
        if (plugin.device?.isController != true) SettingToggle(tr("Card on Home"), card) { card = it; app.homeCards.set(plugin.id, it) }
        if (plugin.ui.tab != null) SettingToggle(tr("Button in the bottom bar"), tab) { tab = it }
        PluginSwitches(app, listOf(plugin.id))
    }
}

/** How finely a slider sets this number, or null when it needs typing: a choice, no limits, or too wide to aim at. */
private fun InputSpec.sliderStep(): Double? {
    val lo = min ?: return null
    val hi = max ?: return null
    if (options.isNotEmpty() || hi <= lo) return null
    val whole = listOf(lo, hi, default.toDoubleOrNull() ?: return null).all { it % 1.0 == 0.0 } && hi - lo >= 5
    return (if (whole) 1.0 else 0.1).takeIf { (hi - lo) / it <= 500 }
}

@Composable
internal fun AddReadingDialog(plugin: DevicePlugin, onSave: (Double) -> Unit, onDismiss: () -> Unit) {
    var text by remember { mutableStateOf("") }
    val value = text.trim().replace(',', '.').toDoubleOrNull()?.takeIf(plugin::accepts)
    val m = plugin.spec.marker ?: return
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = FitColors.Card,
        title = { Text(tr("Add a reading")) },
        text = {
            OutlinedTextField(
                text, { text = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                label = { Text("${plugin.markerLabel} (${m.unit})") },
                isError = text.isNotBlank() && value == null,
                supportingText = { Text(tr("From {0} to {1}", plugin.format(m.min), plugin.format(m.max))) },
            )
        },
        confirmButton = { TextButton(enabled = value != null, onClick = { value?.let(onSave) }) { Text(tr("Save")) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Cancel")) } },
    )
}

@Composable
private fun DeviceScan(plugin: DevicePlugin, onPick: (ScannedDevice) -> Unit) {
    val context = LocalContext.current
    var found by remember { mutableStateOf(emptyList<ScannedDevice>()) }
    var error by remember { mutableStateOf<String?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(plugin.id, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            BleScanner(context).scanServices(plugin.findServices, plugin.findNames, plugin.findMaker).catch { error = it.message }.collect { found = it }
        }
    }
    Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            error ?: if (found.isEmpty()) if (plugin.isController) tr("Scanning… press a button on the controller.") else tr("Scanning… turn the device on or take a measurement.") else tr("Tap a device to pair it."),
            style = MaterialTheme.typography.bodyMedium,
        )
        found.forEach { d ->
            FitCard(padding = 16.dp, onClick = { onPick(d) }) {
                ListRow(FitIcons.Bluetooth, FitColors.Energy, d.name, plugin.label, trailing = tr("{0} dBm", d.rssi))
            }
        }
    }
}
