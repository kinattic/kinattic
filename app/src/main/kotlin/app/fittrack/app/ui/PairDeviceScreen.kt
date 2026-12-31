package app.fittrack.app.ui

import app.fittrack.shared.android.LinkStatus
import app.fittrack.app.plugins.color
import app.fittrack.app.plugins.statusOf
import app.fittrack.plugin.PluginStatus
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.plugins.FormerPlugins
import androidx.compose.runtime.key
import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.content.ContentLibrary
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons

internal data class SourceRow(
    val id: String,
    /** False for a sport or a log, which has nothing to pair. */
    val isDevice: Boolean,
    val name: String,
    val what: String,
    val icon: ImageVector,
    val color: Color,
    val status: PluginStatus,
    val on: Boolean = true,
) {
    val isSetUp get() = on && status.state != PluginStatus.State.NEEDED
}

/** Every source of data, also those that are switched off, with how far each is set up. */
@Composable
internal fun sourceRows(app: FitTrackApp): List<SourceRow> {
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val records by app.records.live.collectAsStateWithLifecycle()
    val rows = BuiltInPlugin.all.mapNotNull { p ->
        p.collects?.let { key(p.id) { SourceRow(p.id, p.isDevice, if (p.isDevice && p.isSport) p.plugin.manifest.name else p.name, it, p.icon, p.color, statusOf(app, p.plugin, records), on = p.id !in off) } }
    }

    // Plugins installed from a file, next to the built-in ones.
    val content by ContentLibrary.state.collectAsStateWithLifecycle()
    val links by app.installedDevices.devices.collectAsStateWithLifecycle()
    val installed = remember(content, links, FitColors.isDark) {
        InstalledPlugin.list().filter { !it.isWatch }.map { plugin ->
            val p = plugin.device
            val link = p?.let { links[it.id] }
            SourceRow(
                plugin.id, p != null, plugin.label, if (p == null) plugin.pack.text(plugin.pack.description) else p.markerLabel.ifEmpty { plugin.pack.text(plugin.pack.description) }, plugin.icon, plugin.color,
                PluginStatus(
                    when { link?.connected == true -> PluginStatus.State.READY; link != null -> PluginStatus.State.PARTIAL; p == null || p.manualEntry -> PluginStatus.State.ALWAYS; else -> PluginStatus.State.NEEDED },
                    when {
                        p == null -> tr("Log one at the top of Home")
                        link != null -> link.name + LinkStatus.words(link.connected)
                        p.connects && p.manualEntry -> tr("Pair it, or type readings in")
                        p.connects -> tr("Not paired yet")
                        else -> tr("Type readings in")
                    },
                ),
            )
        }
    }

    val watches by app.watches.all.collectAsStateWithLifecycle()
    val worn = watches.mapNotNull { w ->
        val look = InstalledPlugin.list().firstOrNull { it.id == w.manifest.id } ?: return@mapNotNull null
        key(w.manifest.id) { SourceRow(look.id, true, look.label, w.manifest.collects.orEmpty(), look.icon, look.color, statusOf(app, w, records)) }
    }
    // Installed, but switched off. One this version of the app cannot use is only on the Plugins page.
    val resting = remember(content, FitColors.isDark) {
        val inUse = InstalledPlugin.list().map { it.id }.toSet()
        val blocked = content.packs.filter { it.blocked }.map { it.id }.toSet()
        InstalledPlugin.list(all = true).filter { it.id !in inUse && it.pack.id !in blocked }.map { p ->
            SourceRow(p.id, p.isWatch || p.device != null, p.label, p.pack.text(p.pack.description), p.icon, p.color, PluginStatus(PluginStatus.State.ALWAYS, ""), on = false)
        }
    }
    // A band that was paired when its plugin was still part of the app.
    val missing = remember(content) { FormerPlugins.missing(content.packs.map { it.id }.toSet()) { app.settingsOf(it) } }.map { f ->
        SourceRow(f.id, true, f.name, tr("Now a plugin of its own, in the file {0}", f.packId + ".fittrack"), FitIcons.Watch, FitColors.Vitals, PluginStatus(PluginStatus.State.NEEDED, tr("Install the file and it goes on as before: what it recorded and the pairing are still here."), tr("Install a plugin")))
    }
    return rows + worn + missing + installed + resting
}

/** The devices to pair that are not paired yet. Another sensor can always be added, whatever there is already. */
@Composable
internal fun devicesToPair(app: FitTrackApp): List<SourceRow> = sourceRows(app).filter { it.isDevice && (!it.isSetUp || it.id == app.sensors.manifest.id) }

/** Everything that can be paired or connected, also what is turned off: picking that turns it on. */
@Composable
fun PairDeviceScreen(app: FitTrackApp, onOpen: (pluginId: String) -> Unit, onOpenPlugins: () -> Unit) {
    val rows = devicesToPair(app)
    SettingsPage(tr("Pair a device")) {
        item {
            FitCard(padding = 8.dp) {
                rows.forEach { r ->
                    SettingsRow(r.icon, r.color, r.name, if (r.on) r.status.detail else tr("Turned off. Tap to turn it on.")) {
                        // One that came as a file has its switch on the Plugins page, where this leads.
                        if (!r.on && BuiltInPlugin[r.id] != null) app.switchPlugin(r.id, true)
                        onOpen(r.id)
                    }
                }
            }
        }
        item { LinkRow(FitIcons.Bolt, tr("Install a plugin"), tr("For devices that are not in this list")) { onOpenPlugins() } }
    }
}
