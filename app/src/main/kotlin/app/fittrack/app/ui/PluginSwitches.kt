package app.fittrack.app.ui

import androidx.compose.runtime.remember
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.toast
import app.fittrack.content.ContentLibrary
import app.fittrack.plugin.tr
import app.fittrack.ui.SettingHeading
import app.fittrack.ui.SettingToggle

/** Turns a built-in or installed plugin on or off, and says why not or where to turn it on again. */
internal fun FitTrackApp.switchPlugin(id: String, on: Boolean) {
    if (!on && isBusy(id)) { toast(tr("Finish what you are recording first, then turn it off.")); return }
    val installed = InstalledPlugin.list(all = true).firstOrNull { it.id == id }
    if (installed != null) ContentLibrary.setEnabled(installed.pack.id, on) else setPluginOn(id, on)
    if (!on) toast(tr("Off. Turn it on again in Settings, under Plugins."))
}

/** The switches of [plugin] and of those it shares its tab with, at the end of the settings there. */
@Composable
internal fun PluginSwitches(app: FitTrackApp, plugin: String) = PluginSwitches(app, BuiltInPlugin.all.filter { it.tab == BuiltInPlugin[plugin]?.tab }.map { it.id })

/** The switches of [ids] at the end of a plugin's own settings, so that nobody has to look for them elsewhere. */
@Composable
internal fun PluginSwitches(app: FitTrackApp, ids: List<String>) {
    ControllerButtonsEntries(app, ids.filter { it !in app.failedPlugins })
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    val content by ContentLibrary.state.collectAsStateWithLifecycle()
    // One that comes as a file is off when it is not among those in use.
    val added = remember(content) { InstalledPlugin.list(all = true).associate { it.id to it.label } to InstalledPlugin.list().map { it.id }.toSet() }
    val shown = ids.filter { it !in app.failedPlugins }.mapNotNull { id -> (BuiltInPlugin[id]?.name ?: added.first[id])?.let { id to it } }
    if (shown.isEmpty()) return
    SettingHeading(tr("Turn on or off"))
    shown.forEach { (id, name) ->
        SettingToggle(name, if (id in added.first) id in added.second else id !in off, detail = tr("Off hides its tab and cards. Everything recorded stays.")) { app.switchPlugin(id, it) }
    }
}
