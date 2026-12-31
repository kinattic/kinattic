package app.fittrack.app.ui

import app.fittrack.app.plugins.failedStatus
import androidx.compose.foundation.lazy.rememberLazyListState
import app.fittrack.ui.ScrollToWanted
import app.fittrack.ui.findable
import app.fittrack.app.plugins.BuiltInPlugin
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.content.InstalledPack
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.isPlugin
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge
import app.fittrack.ui.ScreenHeader
import app.fittrack.ui.SectionTitle
import app.fittrack.ui.ShareContentButton
import app.fittrack.ui.Tag
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysAtTop
import app.fittrack.ui.staysInViewWithin

/** Turn plugins on or off, and add, switch, share or delete content packs. */
@Composable
fun PluginsScreen(app: FitTrackApp, onAddFile: () -> Unit) {
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val content by ContentLibrary.state.collectAsStateWithLifecycle()
    var busy by remember { mutableStateOf<BuiltInPlugin?>(null) }
    var deleting by remember { mutableStateOf<InstalledPack?>(null) }
    var restoring by remember { mutableStateOf<ContentPack?>(null) }
    val restorable = remember(content) { ContentLibrary.restorable }
    val refused by app.updateCheck.refused.collectAsStateWithLifecycle()

    Surface(Modifier.fillMaxSize(), color = FitColors.Background) {
        val list = rememberLazyListState()
        ScrollToWanted("", list)
        LazyColumn(
            Modifier.safeDrawingPadding(), state = list,
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item { ScreenHeader(tr("Plugins"), eyebrow = tr("Settings")) }
            item { SectionTitle(tr("Turn on or off"), Modifier.findable(tr("Turn on or off"))) }
            item {
                Text(
                    tr("Turn off what you don't use and its tab and Home cards go away. Everything it recorded stays in your history and comes back when you turn it on again."),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item {
                FitCard(padding = 16.dp) {
                    BuiltInPlugin.all.forEach { r ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            IconBadge(r.icon, r.color)
                            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                Text(r.name, style = MaterialTheme.typography.titleSmall, modifier = Modifier.findable(r.name))
                                Text(if (r.id in app.failedPlugins) failedStatus().detail else r.what, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(
                                checked = r.id !in off,
                                enabled = r.id !in app.failedPlugins,
                                onCheckedChange = { on -> if (!on && app.isBusy(r.id)) busy = r else app.setPluginOn(r.id, on) },
                                modifier = Modifier.semantics { contentDescription = r.name },
                            )
                        }
                    }
                }
            }
            item { SectionTitle(tr("Plugins you installed")) }
            item {
                Text(
                    tr("New sports and measuring devices, each from one .fittrack file. The app tries every plugin out first and refuses one that does not pass the checks."),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item { OutlinedButton(onClick = onAddFile, modifier = Modifier.fillMaxWidth()) { Text(tr("Install a plugin"), maxLines = 1, softWrap = false) } }
            items(content.packs.filter { it.pack.isPlugin }, key = { "plugin:" + it.id }) { p -> PackCard(p, refused[p.id]) { deleting = p } }
            item { SectionTitle(tr("Content packs")) }
            item {
                Text(
                    tr("Workouts, exercises, foods and activities come in packs. Turning a pack off takes its items out of the lists; your own items and your history are not touched."),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            item { OutlinedButton(onClick = onAddFile, modifier = Modifier.fillMaxWidth()) { Text(tr("Add from a .fittrack file"), maxLines = 1, softWrap = false) } }
            items(content.packs.filter { !it.pack.isPlugin }, key = { it.id }) { p -> PackCard(p, refused[p.id]) { deleting = p } }
            if (restorable.isNotEmpty()) {
                item { SectionTitle(tr("Original content")) }
                item { Text(tr("Files that came with the app and that you deleted or replaced."), style = MaterialTheme.typography.bodyMedium) }
                items(restorable, key = { "original:" + it.id }) { p ->
                    FitCard(padding = 16.dp) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                Text(p.text(p.name), style = MaterialTheme.typography.titleMedium)
                                Text(contentSummary(p), style = MaterialTheme.typography.bodySmall)
                            }
                            OutlinedButton(onClick = { if (content.packs.any { it.id == p.id }) restoring = p else ContentLibrary.restore(p.id) }) {
                                Text(tr("Put back"), maxLines = 1, softWrap = false)
                            }
                        }
                    }
                }
            }
        }
    }

    busy?.let { r ->
        AlertDialog(
            onDismissRequest = { busy = null },
            title = { Text(r.name) },
            text = { Text(tr("Finish what you are recording first, then turn it off.")) },
            confirmButton = { TextButton(onClick = { busy = null }) { Text(tr("Close")) } },
        )
    }
    restoring?.let { p ->
        AlertDialog(
            onDismissRequest = { restoring = null },
            title = { Text(tr("Put back \"{0}\"?", p.text(p.name))) },
            text = { Text(tr("This replaces your own version of this file. To keep yours, share it first.")) },
            confirmButton = { TextButton(onClick = { ContentLibrary.restore(p.id); restoring = null }) { Text(tr("Put back")) } },
            dismissButton = { TextButton(onClick = { restoring = null }) { Text(tr("Cancel")) } },
        )
    }
    deleting?.let { p ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(tr("Delete \"{0}\"?", p.pack.text(p.pack.name))) },
            text = { Text(if (p.pack.isPlugin) tr("What you logged with it stays in your history. Device readings stop counting in your calories until you install it again.") else if (ContentLibrary.isDefault(p.id)) tr("Its items leave your lists. Workouts and meals you already recorded stay. You can put the original back at the end of this page.") else tr("Its items leave your lists. Workouts and meals you already recorded stay. To get it back, open the file again.")) },
            confirmButton = { TextButton(onClick = { ContentLibrary.delete(p.id); deleting = null }) { Text(tr("Delete"), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel")) } },
        )
    }
}

/** "New sport" or "Measuring device: Body temperature". */
internal fun pluginKind(pack: ContentPack): String {
    InstalledPlugins.sports.read(pack).firstOrNull()?.let { return tr("New sport for Log an activity") }
    InstalledPlugins.devices.read(pack).firstOrNull()?.let { return if (it.isWatch) tr("Watch or band") else if (it.isController) tr("Controller for workouts") else tr("Measuring device: {0}", it.markerLabel) }
    return ""
}

/** One line until it is pressed: the list gets long, and most visits are only for a switch. */
@Composable
private fun PackCard(p: InstalledPack, /** Why this version of the app cannot use it. */ refused: String?, onDelete: () -> Unit) {
    val pack = p.pack
    val summary = remember(p) { if (pack.isPlugin) pluginKind(pack) else contentSummary(pack) }
    var open by rememberSaveable { mutableStateOf(false) }
    val inView = rememberInViewState()
    FitCard(Modifier.staysInViewWithin(inView), onClick = { if (open) inView.collapse { open = false } else open = true }, padding = 16.dp) {
        Row(Modifier.staysAtTop(inView), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text(pack.text(pack.name), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(pack.text(pack.name)))
                Text(summary.ifEmpty { tr("Nothing this version of the app can use") }, style = MaterialTheme.typography.bodySmall)
            }
            Icon(
                if (open) FitIcons.ChevronUp else FitIcons.ChevronDown, contentDescription = if (open) tr("Hide details") else tr("Details"),
                tint = FitColors.TextSecondary, modifier = Modifier.padding(end = 12.dp),
            )
            Switch(
                checked = p.enabled,
                enabled = !p.blocked,
                onCheckedChange = { ContentLibrary.setEnabled(p.id, it) },
                modifier = Modifier.semantics { contentDescription = pack.text(pack.name) },
            )
        }
        if (p.blocked) Text(
            tr("Does not work with this version of KinAttic, so it is switched off. Install a newer file of it to use it again.") + refused?.let { "\n" + it }.orEmpty(),
            style = MaterialTheme.typography.bodySmall, color = FitColors.Warning,
        )
        if (open) {
            if (pack.description.isNotBlank()) Text(pack.text(pack.description), style = MaterialTheme.typography.bodyMedium)
            Credits(pack)
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Tag(if (p.bundled || p.byDefault) tr("Included") else tr("Added by you"), if (p.bundled || p.byDefault) FitColors.TextSecondary else FitColors.Accent)
                Row(Modifier.weight(1f), horizontalArrangement = Arrangement.End) {
                    ShareContentButton { pack }
                    if (!p.bundled) IconButton(onClick = onDelete) { Icon(FitIcons.Trash, contentDescription = tr("Delete"), tint = FitColors.TextSecondary) }
                }
            }
        }
    }
}
