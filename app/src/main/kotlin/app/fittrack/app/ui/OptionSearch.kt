package app.fittrack.app.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Navigator
import app.fittrack.app.Screen
import app.fittrack.app.docs.DocSearch
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.guarded
import app.fittrack.content.ContentLibrary
import app.fittrack.plugin.PluginOption
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.isPlugin
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge

/**
 * Something the search in the settings can find. [page] is where it is, [words] what else people may call it.
 * [opens] leads to its page; the setting called [label] there then lights up, on the page of plugin [owner].
 */
class OptionEntry(
    val label: String,
    val detail: String,
    val page: String,
    val icon: ImageVector,
    val color: Color,
    val words: String = "",
    val owner: String = "",
    /** False when the page as a whole is what was looked for. */
    val lightsUp: Boolean = true,
    val opens: (Navigator) -> Unit,
)

object OptionSearch {
    private fun watchOptions(app: FitTrackApp, p: InstalledPlugin): List<OptionEntry> {
        val options = app.watches[p.id]?.run { guarded("options", null) { options } } ?: return emptyList()
        val own = p.ui.settings.map { s -> PluginOption(p.pack.text(s.label), s.options.joinToString(" / ") { p.pack.text(it.label) }) }
        return (own + options.options).map { OptionEntry(it.label, it.detail, options.page, p.icon, p.color, it.words, p.id) { nav -> nav.open(Screen.INSTALLED_PLUGIN, plugin = p.id) } }
    }

    /** Every word has to be there; the settings with the words in their name come first, else they stay in order. */
    fun find(all: List<OptionEntry>, query: String): List<OptionEntry> {
        val words = DocSearch.words(query)
        if (words.isEmpty()) return emptyList()
        fun hits(text: String) = DocSearch.fold(text).let { folded -> words.count { it in folded } }
        return all.filter { hits("${it.label} ${it.detail} ${it.page} ${it.words}") == words.size }.sortedByDescending { hits(it.label) }
    }

    /**
     * Everything that can be set beyond the settings pages themselves: what each plugin that is on lists as its options,
     * the settings of installed plugins, and the switches for plugins, content packs and Home cards.
     */
    fun elsewhere(app: FitTrackApp, installed: List<InstalledPlugin>): List<OptionEntry> {
        val off = app.pluginsOff.value
        val own = BuiltInPlugin.all.filter { it.id !in off }.flatMap { p ->
            p.options(app)?.let { o ->
                o.options.map { OptionEntry(it.label, it.detail, it.page ?: o.page, p.icon, p.color, it.words, p.id) { nav -> nav.open(p.opens) } to p.opens }
            }.orEmpty()
        }.distinctBy { (e, opens) -> Triple(e.label, e.page, opens) }.map { it.first } // Two plugins can share a sheet.
        val added = installed.flatMap { p ->
            val page = tr("{0} settings", p.label)
            // The page of a watch has its settings on it, those of the others are behind the cog.
            if (p.isWatch) return@flatMap watchOptions(app, p)
            val labels = p.ui.settings.map { p.pack.text(it.label) } + listOfNotNull(tr("Card on Home"), tr("Button in the bottom bar").takeIf { p.ui.tab != null })
            labels.map { OptionEntry(it, "", page, p.icon, p.color, owner = p.id) { nav -> nav.open(Screen.INSTALLED_PLUGIN, plugin = p.id) } }
        }
        val plugins = tr("Plugins")
        val switches = BuiltInPlugin.all.map { OptionEntry(it.name, tr("Turn on or off"), plugins, it.icon, it.color, it.what) { nav -> nav.open(Screen.PLUGINS) } } +
            ContentLibrary.state.value.packs.map { p ->
                val look = installed.firstOrNull { it.pack.id == p.id }
                OptionEntry(
                    p.pack.text(p.pack.name), if (p.bundled) tr("Turn on or off") else tr("Turn on or off, share or delete"), plugins,
                    look?.icon ?: FitIcons.Bolt, look?.color ?: FitColors.Accent, if (p.pack.isPlugin) "" else contentSummary(p.pack),
                ) { nav -> nav.open(Screen.PLUGINS) }
            }
        val cards = cardChoices(installed, off, app::hasBand) { it.hasCard(app) }.map { c ->
            OptionEntry(c.name, tr("Show its card on Home"), tr("Home cards"), c.icon, c.color) { nav -> nav.open(Screen.HOME_CARDS) }
        }
        // In the settings of each sport that has actions for them.
        val buttons = BuiltInPlugin.all.filter { it.id !in off }.flatMap { p ->
            app.sportActionsOf(p.id).map { sa -> OptionEntry(tr("Controller buttons"), sa.title, tr("{0} settings", p.name), p.icon, p.color, sa.actions.joinToString(" ") { it.label }, p.id) { nav -> nav.open(p.opens) } }
        } + installed.filter { it.sport != null }.flatMap { p ->
            app.sportActionsOf(p.id).map { sa -> OptionEntry(tr("Controller buttons"), sa.title, tr("{0} settings", p.label), p.icon, p.color, owner = p.id) { nav -> nav.open(Screen.INSTALLED_PLUGIN, plugin = p.id) } }
        }
        return own + added + switches + cards + buttons
    }
}

@Composable
internal fun OptionSearchField(query: String, onQuery: (String) -> Unit, onClose: () -> Unit) {
    val focus = remember { FocusRequester() }
    // The keyboard comes up for a new search, not on the way back to its results.
    LaunchedEffect(Unit) { if (query.isEmpty()) focus.requestFocus() }
    OutlinedTextField(
        value = query, onValueChange = onQuery, singleLine = true,
        placeholder = { Text(tr("Search all settings"), maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(FitIcons.Search, contentDescription = null) },
        trailingIcon = { IconButton(onClick = onClose) { Icon(FitIcons.Close, contentDescription = tr("Close search")) } },
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        modifier = Modifier.fillMaxWidth().focusRequester(focus),
    )
}

@Composable
internal fun OptionCard(o: OptionEntry, words: List<String>, onOpen: () -> Unit) {
    FitCard(padding = 14.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(o.icon, o.color)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(o.page, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
                Text(buildAnnotatedString { append(o.label); mark(words) }, style = MaterialTheme.typography.titleMedium)
                if (o.detail.isNotEmpty()) Text(buildAnnotatedString { append(DocSearch.snippet(o.detail, words)); mark(words) }, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
