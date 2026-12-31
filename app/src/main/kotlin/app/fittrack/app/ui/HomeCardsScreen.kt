package app.fittrack.app.ui

import app.fittrack.plugin.SessionRecord
import app.fittrack.app.plugins.weekNumbers
import app.fittrack.app.plugins.answer
import app.fittrack.ui.findable
import app.fittrack.app.HomeOrder
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.plugin.CardNumbers
import app.fittrack.insights.Dashboard
import app.fittrack.insights.DashboardBuilder
import app.fittrack.insights.Vitals
import app.fittrack.plugin.tr
import app.fittrack.ui.BarProgress
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ReorderableColumn
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.Stat
import app.fittrack.ui.StatRow

/** A plugin that can have a card on Home, as the list to choose from shows it. */
class CardChoice(val id: String, val name: String, val icon: ImageVector, val color: Color)

/** Every plugin that is on and [hasCard]: the built-in ones as listed in the settings, then the installed ones. */
internal fun cardChoices(installed: List<InstalledPlugin>, off: Set<String>, hasBand: (id: String) -> Boolean = { true }, hasCard: (BuiltInPlugin) -> Boolean = { true }): List<CardChoice> =
    BuiltInPlugin.all.filter { it.id !in off && hasCard(it) }.map { CardChoice(it.id, it.name, it.icon, it.color) } +
        installed.filter { it.device?.isController != true && (!it.isWatch || hasBand(it.id)) }.map { CardChoice(it.id, it.label, it.icon, it.color) }

/** [cardChoices] as things stand now: a band's card comes and goes with the band. */
@Composable
internal fun currentCardChoices(app: FitTrackApp, installed: List<InstalledPlugin>, off: Set<String>): List<CardChoice> {
    val records by app.records.live.collectAsStateWithLifecycle()
    val watches by app.watches.all.collectAsStateWithLifecycle()
    val direct = remember(watches) { app.bandPlugins }.map { key(it.manifest.id) { it.shown.collectAsStateWithLifecycle().value.connected } }
    return remember(installed, off, records, direct) { cardChoices(installed, off, app::hasBand) { it.hasCard(app) } }
}

/** The look all plugin cards on Home share. */
@Composable
internal fun NumbersCard(name: String, icon: ImageVector, color: Color, numbers: CardNumbers, onOpen: () -> Unit) {
    FitCard(onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon, color)
            Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 14.dp))
        }
        StatRow(Modifier.fillMaxWidth()) {
            numbers.stats.forEachIndexed { i, s ->
                Stat(s.label, s.value ?: "–", unit = s.unit.takeIf { s.value != null }, valueSize = 22.sp, color = if (i == 0) color else FitColors.TextPrimary)
            }
        }
        numbers.progress?.let { BarProgress(it.coerceIn(0.0, 1.0).toFloat(), color) }
    }
}

/** The card of one plugin on Home, or null when it has nothing to draw yet (a band that sent nothing). */
internal fun homeCard(c: CardChoice, app: FitTrackApp, d: Dashboard, installed: List<InstalledPlugin>, onOpen: () -> Unit): (@Composable () -> Unit)? {
    installed.firstOrNull { it.id == c.id }?.let { p -> return if (p.isWatch) bandCard(p.id)(app, d, onOpen) else { { PluginHomeCard(p, app, onOpen) } } }
    val plugin = BuiltInPlugin[c.id] ?: return null
    if (plugin.isBand) return bandCard(c.id)(app, d, onOpen)
    return {
        val records by app.records.live.collectAsStateWithLifecycle()
        val now = remember(d, records) { System.currentTimeMillis() }
        val numbers = plugin.plugin.answer("homeNumbers", records, null) { homeNumbers(it, now) }
        NumbersCard(c.name, c.icon, c.color, numbers ?: remember(records, now) { weekNumbers(records.filterIsInstance<SessionRecord>().filter { it.provenance.pluginId == c.id }, now) }, onOpen)
    }
}

/** The card of a band, watch or ring: its day, once it sent anything. */
internal fun bandCard(id: String): (FitTrackApp, Dashboard, () -> Unit) -> (@Composable () -> Unit)? = card@{ app, d, onOpen ->
    val plugin = app.bandPlugins.firstOrNull { it.manifest.id == id } ?: return@card null
    val v = vitals(app, d, id) ?: return@card null
    {
        val band by plugin.shown.collectAsStateWithLifecycle()
        VitalsCard(v, band.name, band.heartRate, onOpen)
    }
}

/**
 * With one band the card shows all there is, also from before it was paired. With more, each shows its own;
 * what came from none of them (steps the phone counted) is on the first one's.
 */
private fun vitals(app: FitTrackApp, d: Dashboard, id: String): Vitals? {
    val there = app.bandPlugins.map { it.manifest.id }.filter { app.hasBand(it) }
    if (there.size < 2) return d.vitals
    val first = id == there.first()
    val own = app.records.live.value.filter { r -> r.provenance.pluginId.let { if (first) it == id || it !in there else it == id } }
    return DashboardBuilder().vitals(own, d.days.map { it.date }, System.currentTimeMillis())
}

/** "Home cards": a switch per plugin, and hold and drag for the order. */
@Composable
fun HomeCardsScreen(app: FitTrackApp) {
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val choice by app.homeCards.choice.collectAsStateWithLifecycle()
    val installed = installedPlugins()
    val all = currentCardChoices(app, installed, off)
    app.pageOrders.changes.collectAsStateWithLifecycle().value
    val ids = HomeOrder.arrange(app.pageOrders, choice.arrange(all.map { it.id }))
    val rows = ids.map { id -> all.first { it.id == id } }

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ScreenHeader(tr("Home cards"), eyebrow = tr("Settings"))
            Text(tr("Switch on the plugins you want to see on Home. Hold and drag to change the order, here or on Home itself."), style = MaterialTheme.typography.bodyMedium)
            ReorderableColumn(rows, id = { it.id }, onMove = { from, to -> HomeOrder.save(app.pageOrders, ids.toMutableList().apply { add(to, removeAt(from)) }) }) { c, dragging ->
                Surface(
                    color = if (dragging) FitColors.Accent.copy(alpha = 0.22f) else FitColors.Card,
                    shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(FitIcons.DragHandle, contentDescription = null, tint = FitColors.TextSecondary, modifier = Modifier.padding(end = 10.dp).size(20.dp))
                        IconBadge(c.icon, c.color)
                        Text(c.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.weight(1f).padding(horizontal = 12.dp).findable(c.name))
                        Switch(choice.shows(c.id), { app.homeCards.set(c.id, it) }, Modifier.semantics { contentDescription = c.name })
                    }
                }
            }
        }
    }
}

/** The way to [HomeCardsScreen], on Home and in the settings. */
@Composable
internal fun HomeCardsRow(onOpen: () -> Unit) {
    FitCard(padding = 16.dp, onClick = onOpen) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Star, FitColors.Accent)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(tr("Home cards"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Home cards")))
                Text(tr("Choose which plugins show a card on Home, and their order"), style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}
