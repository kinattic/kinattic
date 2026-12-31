package app.fittrack.app.ui

import androidx.compose.foundation.lazy.LazyListScope
import app.fittrack.app.Screen
import androidx.compose.material3.IconButton
import androidx.compose.material3.Icon
import app.fittrack.app.docs.DocSearch
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.activity.compose.BackHandler
import app.fittrack.ui.ScrollToWanted
import app.fittrack.ui.findable
import androidx.compose.ui.semantics.contentDescription
import app.fittrack.ui.Appearance
import androidx.compose.runtime.key
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import app.fittrack.app.Tab
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.statusOf
import app.fittrack.plugin.PluginStatus
import app.fittrack.shared.android.LinkStatus
import app.fittrack.ui.SectionTitle
import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.fittrack.app.Backup
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import app.fittrack.app.FitTrackApp
import app.fittrack.content.ContentLibrary
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ScreenHeader

/** A line of the settings page. */
private class SettingsEntry(val key: String, val icon: ImageVector, val color: Color, val title: String, val detail: String, /** Null for what is not a device. */ val connected: Boolean? = null, /** For a list of examples, which may be cut off. */ val oneLine: Boolean = false, val onOpen: () -> Unit)

/**
 * The settings in three parts: each activity once, each paired device, and the rest of the app. One tap leads to the
 * settings of an activity or to the page of a device. The search covers every single setting.
 */
@Composable
fun SettingsScreen(
    app: FitTrackApp,
    onOpenPage: (Screen) -> Unit,
    /** The settings of a sport, of Food or of the assistant. */
    onOpenSettingsOf: (pluginId: String) -> Unit,
    onOpenSource: (pluginId: String) -> Unit,
    onOpenData: () -> Unit,
    onOpenGuide: (doc: String) -> Unit,
    onOpenOption: (OptionEntry) -> Unit,
) {
    // Null while the search is closed.
    var typed by rememberSaveable { mutableStateOf<String?>(null) }
    val query = typed.orEmpty()
    val found = if (query.isEmpty()) emptyList() else searched(app, query, onOpenSource)
    val activities = activityEntries(app, onOpenSettingsOf)
    val devices = deviceEntries(app, onOpenSource)
    val assistant = assistantEntry(app, onOpenSettingsOf)
    BackHandler(enabled = typed != null) { typed = null }

    SettingsPage(
        tr("Settings"), eyebrow = tr("App"),
        action = { if (typed == null) IconButton(onClick = { typed = "" }) { Icon(FitIcons.Search, contentDescription = tr("Search all settings")) } },
    ) {
        if (typed != null) item(key = "search") { OptionSearchField(query, onQuery = { typed = it }, onClose = { typed = null }) }
        if (query.isNotEmpty()) {
            val words = DocSearch.words(query)
            if (words.isNotEmpty() && found.isEmpty()) item { Text(tr("Nothing found. Try fewer or shorter words."), color = FitColors.TextSecondary) }
            items(found) { o -> OptionCard(o, words) { onOpenOption(o) } }
            return@SettingsPage
        }
        if (activities.isNotEmpty()) {
            item { SectionTitle(tr("Activities")) }
            item { EntriesCard(activities) }
        }
        item { SectionTitle(tr("Devices")) }
        item {
            EntriesCard(devices + SettingsEntry("pair", FitIcons.Bluetooth, FitColors.Accent, tr("Pair a device"), tr("Trainer, heart rate strap, scale, band or watch")) { onOpenPage(Screen.PAIR_DEVICE) })
        }
        item { SectionTitle(tr("App")) }
        item {
            EntriesCard(
                listOfNotNull(
                    SettingsEntry("look", FitIcons.Moon, FitColors.Accent, tr("Look and language"), tr("Color theme, app language, street maps and Home cards")) { onOpenPage(Screen.LOOK) },
                    assistant,
                    SettingsEntry("data", FitIcons.Chart, FitColors.Accent, tr("All data"), tr("What your devices and activities recorded")) { onOpenData() },
                    SettingsEntry("plugins", FitIcons.Bolt, FitColors.Accent, tr("Plugins"), tr("Turn sports and devices on or off, and add new ones")) { onOpenPage(Screen.PLUGINS) },
                    SettingsEntry("backup", FitIcons.Upload, FitColors.Accent, tr("Backup"), tr("Save everything to a file, restore it, or start over")) { onOpenPage(Screen.BACKUP) },
                ),
            )
        }
        item { GuideCard(onOpenGuide) }
    }
}

/** What can be set in [plugins], in a few words. */
private fun settingsIn(app: FitTrackApp, plugins: List<BuiltInPlugin>) = plugins.flatMap { it.options(app)?.options.orEmpty() }.map { it.label }.distinct().joinToString()

/** Every activity that is on, once: plugins that share a tab share their settings too. */
@Composable
private fun activityEntries(app: FitTrackApp, onOpen: (pluginId: String) -> Unit): List<SettingsEntry> {
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val records by app.records.live.collectAsStateWithLifecycle()
    val food = BuiltInPlugin.food
    val own = Tab.entries.mapNotNull { tab ->
        val on = BuiltInPlugin.all.filter { it.tab == tab && it.id !in off && it.id !in app.failedPlugins && (it.isSport || it === food) }
        val first = on.firstOrNull() ?: return@mapNotNull null
        key(tab.name) {
            // Food asks for what the calories need. What a sport asks for is a device, which has its own place below.
            val missing = if (first === food) statusOf(app, first.plugin, records).takeIf { it.state == PluginStatus.State.NEEDED }?.detail else null
            SettingsEntry(tab.name, tab.icon, first.color, tab.label, missing ?: settingsIn(app, on), oneLine = missing == null) { onOpen(first.id) }
        }
    }
    val added = installedPlugins().filter { it.device == null }.map { p ->
        SettingsEntry(p.id, p.icon, p.color, p.label, (p.ui.settings.map { p.pack.text(it.label) } + tr("Card on Home")).joinToString(), oneLine = true) { onOpen(p.id) }
    }
    return own + added
}

/** Every device that is paired, by its own name, and the apps that speak for one. */
@Composable
private fun deviceEntries(app: FitTrackApp, onOpen: (pluginId: String) -> Unit): List<SettingsEntry> {
    val live by app.sensors.hub.devices.collectAsStateWithLifecycle()
    val own by app.sensors.hub.paired.collectAsStateWithLifecycle()
    val sensors = app.sensors.manifest.id
    return sourceRows(app).filter { it.isDevice && it.isSetUp }.flatMap { r ->
        if (r.id == sensors) own.map { s ->
            val now = live.firstOrNull { it.address == s.address }
            val connected = now?.connected == true
            val state = now?.error?.takeIf { !connected }?.let { " · $it" } ?: LinkStatus.words(connected)
            SettingsEntry("sensor:" + s.address, r.icon, r.color, s.name, s.kinds.joinToString { it.label } + state, connected) { onOpen(r.id) }
        } else listOf(SettingsEntry(r.id, r.icon, r.color, r.name, r.status.detail, connected = (r.status.state == PluginStatus.State.READY).takeIf { r.status.state != PluginStatus.State.ALWAYS }) { onOpen(r.id) })
    }
}

@Composable
private fun assistantEntry(app: FitTrackApp, onOpen: (pluginId: String) -> Unit): SettingsEntry? {
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val records by app.records.live.collectAsStateWithLifecycle()
    val p = BuiltInPlugin.all.firstOrNull { it.collects == null && it.tab != null && it.id !in off && it.id !in app.failedPlugins } ?: return null
    return SettingsEntry(p.id, p.icon, p.color, p.name, statusOf(app, p.plugin, records).detail) { onOpen(p.id) }
}

@Composable
private fun EntriesCard(entries: List<SettingsEntry>) {
    FitCard(padding = 8.dp) {
        entries.forEach { e -> key(e.key) { SettingsRow(e.icon, e.color, e.title, e.detail, e.connected, e.oneLine, e.onOpen) } }
    }
}

/** A line in a card of the settings that leads to a page. [connected] adds the dot of a device. */
@Composable
internal fun SettingsRow(icon: ImageVector, color: Color, title: String, detail: String, connected: Boolean? = null, oneLine: Boolean = false, onOpen: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onOpen).heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        IconBadge(icon, color)
        Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodySmall, maxLines = if (oneLine) 1 else 3, overflow = TextOverflow.Ellipsis)
        }
        if (connected != null) Box(Modifier.padding(end = 8.dp).size(8.dp).clip(CircleShape).background(if (connected) FitColors.Nutrition else FitColors.Outline))
        Text("›", style = MaterialTheme.typography.titleLarge, color = FitColors.TextSecondary)
    }
}

@Composable
private fun searched(app: FitTrackApp, query: String, onOpenSource: (String) -> Unit): List<OptionEntry> {
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val content by ContentLibrary.state.collectAsStateWithLifecycle()
    val sensors by app.sensors.hub.devices.collectAsStateWithLifecycle()
    val sources = sourceRows(app).filter { it.on && it.isDevice }.map { r ->
        val page = if (r.isSetUp) tr("Devices") else tr("Pair a device")
        OptionEntry(r.name, r.what, page, r.icon, r.color, "${r.status.detail} ${r.status.button} ${tr("pair connect device Bluetooth")}", lightsUp = false) { onOpenSource(r.id) }
    }
    val elsewhere = remember(content, off, sensors, FitColors.isDark) { OptionSearch.elsewhere(app, InstalledPlugin.list()) }
    return OptionSearch.find(pageEntries() + sources + elsewhere, query)
}

/** The settings of the app itself, for the search. */
private fun pageEntries(): List<OptionEntry> {
    fun entries(page: String, screen: Screen, vararg all: List<Any>) = all.map { (label, detail, icon, words) ->
        OptionEntry(label as String, detail as String, page, icon as ImageVector, FitColors.Accent, words as String) { it.open(screen) }
    }
    return entries(
        tr("Look and language"), Screen.LOOK,
        listOf(tr("Color theme"), listOf(tr("Same as phone"), tr("Light theme"), tr("Dark theme")).joinToString(), FitIcons.Moon, tr("Appearance") + " " + tr("night mode black white")),
        listOf(tr("App language"), tr("Add a language pack"), FitIcons.Book, tr("translation") + " English Español Deutsch"),
        listOf(tr("Street maps"), tr("Shows your GPS routes on a street map"), FitIcons.Route, tr("Maps")),
        listOf(tr("Home cards"), tr("Choose which plugins show a card on Home, and their order"), FitIcons.Star, ""),
    ) + OptionEntry(tr("All data"), tr("What your devices and activities recorded"), tr("App"), FitIcons.Chart, FitColors.Accent, tr("Collected data"), lightsUp = false) {
        it.open(Screen.DATA)
    } + entries(
        tr("Plugins"), Screen.PLUGINS,
        listOf(tr("Turn on or off"), tr("Also workout, exercise and food packs: add, remove and share them"), FitIcons.Bolt, tr("Install a plugin")),
    ) + entries(
        tr("Backup"), Screen.BACKUP,
        listOf(tr("Back up all data"), listOf(tr("Export backup"), tr("Restore")).joinToString(), FitIcons.Upload, tr("Backup and restore")),
        listOf(tr("Reset the app"), tr("Erases everything and starts over"), FitIcons.Trash, tr("delete wipe clear all data factory reset")),
    ) + OptionEntry(
        tr("User guide"), tr("Every screen and setting explained, how plugins work, compatible devices and troubleshooting"), tr("Help"), FitIcons.Book, FitColors.Accent, tr("Quick start"), lightsUp = false,
    ) { it.open(Screen.DOCS, plugin = Docs.GUIDE) }
}

/** A page of the settings: its title and a list, which scrolls to a setting picked in the search. */
@Composable
internal fun SettingsPage(title: String, eyebrow: String = tr("Settings"), action: @Composable () -> Unit = {}, content: LazyListScope.() -> Unit) {
    val list = rememberLazyListState()
    ScrollToWanted("", list)
    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        LazyColumn(
            Modifier.safeDrawingPadding(), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ScreenHeader(title, eyebrow = eyebrow) { action() } }
            content()
        }
    }
}

/** A row that leads to another page. */
@Composable
internal fun LinkRow(icon: ImageVector, title: String, detail: String, onOpen: () -> Unit) {
    FitCard(padding = 16.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, FitColors.Accent)
            Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(title))
                Text(detail, style = MaterialTheme.typography.bodySmall)
            }
            Text("›", style = MaterialTheme.typography.titleLarge, color = FitColors.TextSecondary)
        }
    }
}

/** The user guide and quick start, readable offline: the last entry of the settings page. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun GuideCard(onOpen: (doc: String) -> Unit) {
    FitCard(padding = 16.dp, onClick = { onOpen(Docs.GUIDE) }) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Book, FitColors.Accent)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(tr("User guide"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("User guide")))
                Text(tr("Every screen and setting explained, how plugins work, compatible devices and troubleshooting"), style = MaterialTheme.typography.bodySmall)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { onOpen(Docs.GUIDE) }) { Text(tr("User guide"), maxLines = 1, softWrap = false) }
            OutlinedButton(onClick = { onOpen(Docs.QUICK_START) }) { Text(tr("Quick start"), maxLines = 1, softWrap = false) }
        }
    }
}

internal val PluginStatus.button get() = action ?: tr("Open")
