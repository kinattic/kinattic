package app.fittrack.app.plugins

import app.fittrack.app.Screen
import app.fittrack.app.Tab
import app.fittrack.app.manual.ManualActivityPlugin
import app.fittrack.plugin.PluginManifest
import app.fittrack.sensors.android.SensorsPlugin
import app.fittrack.smarttrainer.android.SmartTrainerPlugin

/**
 * The few places where a plugin uses a page of the app instead of its own. A plugin without an entry opens its tab,
 * or its own page, which it draws itself (app.fittrack.ui.PluginScreens).
 */
internal class PluginPages(
    val opens: Destination? = null,
    val setUpAt: Destination? = null,
    val cardOpens: Destination? = null,
) {
    companion object {
        private val none = PluginPages()

        fun of(m: PluginManifest): PluginPages = all[m.id] ?: none

        private val all = mapOf(
            SmartTrainerPlugin.ID to PluginPages(setUpAt = Destination.ToPage(Screen.DEVICES)),
            SensorsPlugin.ID to PluginPages(opens = Destination.ToPage(Screen.DEVICES)),
            ManualActivityPlugin.ID to PluginPages(opens = Destination.LogForm, cardOpens = Destination.ToTab(Tab.HISTORY)),
        )
    }
}
