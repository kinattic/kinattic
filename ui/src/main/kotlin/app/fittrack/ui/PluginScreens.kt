package app.fittrack.ui

import androidx.compose.runtime.Composable
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import kotlinx.coroutines.flow.StateFlow
import java.io.File

/**
 * The screens a plugin that is part of the app brings itself. The app draws them where the plugin's manifest puts it
 * (its tab, its own page) and hands each one a [PluginUiHost] for what lies outside the plugin. A plugin leaves out
 * what it does not have. Pages where two plugins meet, such as the Ride tab, stay with the app.
 */
interface PluginScreens {
    /** The id of the plugin these are the screens of. */
    val pluginId: String

    /** Its tab, for a plugin whose manifest names one that it does not share. */
    val tab: (@Composable (PluginUiHost) -> Unit)? get() = null

    /** Its own page, when its manifest names no tab or the page is not the tab. */
    val page: (@Composable (PluginUiHost) -> Unit)? get() = null

    /** What it adds to the page of a finished workout it recorded, with all live records; null for nothing. */
    val workoutDetails: (@Composable (session: SessionRecord, all: List<Record>, host: PluginUiHost) -> WorkoutDetails?)? get() = null

    /** Draws [editor] when it is one of this plugin's editors and answers true; false for any other. */
    val editor: (@Composable (editor: EditorState, host: PluginUiHost, close: () -> Unit) -> Boolean)? get() = null
}

/** What the app offers the screens of a plugin. */
interface PluginUiHost {
    /** Every live record, from all plugins. */
    val records: StateFlow<List<Record>>

    fun openDevices()
    fun openAiSettings()
    /** The page of the band or watch that is connected. */
    fun openBand()
    /** Opens [editor] above the page, like every editor of the app. */
    fun edit(editor: EditorState)
    /** Shares a GPX file with another app. */
    fun shareGpx(file: File, name: String, label: String)
    /** Tells the person that what they made could not be saved. */
    fun saveFailed(error: Throwable)

    /** True once when another page asked this plugin to open its screen to add something new, such as a food. */
    fun wantsNew(pluginId: String): Boolean
    /** That screen is open now. */
    fun newOpened(pluginId: String)

    fun isOn(pluginId: String): Boolean
    fun setOn(pluginId: String, on: Boolean)

    /** The paired trainer and sensors, as a card that opens the devices. */
    val pairedDevices: @Composable () -> Unit
    /** The on and off switches of these plugins, at the end of their settings. */
    val switches: @Composable (pluginIds: List<String>) -> Unit
    /** The switches of [pluginId] and of the plugins that share its tab. */
    val tabSwitches: @Composable (pluginId: String) -> Unit
    /** Asks whether to disconnect the plugin [pluginId], which turns it off. */
    val disconnectDialog: @Composable (pluginId: String, onDismiss: () -> Unit) -> Unit
    /** The bands and watches that the app talks to itself, by name, each with a way to its page. */
    val directBands: List<Pair<String, () -> Unit>>
}
