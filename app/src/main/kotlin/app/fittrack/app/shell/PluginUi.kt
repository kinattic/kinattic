package app.fittrack.app.shell

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.Over
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.DisconnectDialog
import app.fittrack.app.ui.PluginSwitches
import app.fittrack.plugin.Record
import app.fittrack.ui.EditorState
import app.fittrack.ui.PluginUiHost
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/** What the app offers the screens of its plugins, from the page that draws them. [onOpenPlugin] opens another plugin's page from there. */
private class ShellUiHost(private val shell: Shell, private val pluginId: String?, private val off: Set<String>, private val onOpenPlugin: (id: String) -> Unit) : PluginUiHost {
    private val app get() = shell.app
    override val records: StateFlow<List<Record>> get() = app.recordsFor(pluginId)

    override fun openDevices() = shell.openDevices()
    override fun openAiSettings() = shell.openAiSettings()
    override fun openBand() = shell.nav.openOver(Over.BAND)
    override fun edit(editor: EditorState) = shell.nav.edit(editor)
    override fun shareGpx(file: File, name: String, label: String) = shell.files.gpx(file, name, label)
    override fun saveFailed(error: Throwable) = shell.saveFailed(error)

    override fun wantsNew(pluginId: String) = pluginId == BuiltInPlugin.food?.id && shell.nav.toAddFood
    override fun newOpened(pluginId: String) { if (pluginId == BuiltInPlugin.food?.id) shell.nav.toAddFood = false }

    override fun isOn(pluginId: String) = pluginId !in off
    override fun setOn(pluginId: String, on: Boolean) = app.setPluginOn(pluginId, on)

    override val pairedDevices: @Composable () -> Unit = { PairedDevices(shell) }
    override val switches: @Composable (List<String>) -> Unit = { ids -> PluginSwitches(app, ids) }
    override val tabSwitches: @Composable (String) -> Unit = { id -> PluginSwitches(app, id) }
    override val disconnectDialog: @Composable (String, () -> Unit) -> Unit = { id, onDismiss -> DisconnectDialog(app, id, onDismiss) }
    override val directBands: List<Pair<String, () -> Unit>>
        get() = app.bandPlugins.filter { it.direct }.map { p -> p.manifest.name to { onOpenPlugin(p.manifest.id) } }
}

/** The host for the screens of the plugin [pluginId] drawn on this page: they see only the records it may read. */
@Composable
internal fun rememberUiHost(shell: Shell, pluginId: String?, onOpenPlugin: (id: String) -> Unit = {}): PluginUiHost {
    val off by shell.app.pluginsOff.collectAsStateWithLifecycle()
    return remember(shell, pluginId, off, onOpenPlugin) { ShellUiHost(shell, pluginId, off, onOpenPlugin) }
}
