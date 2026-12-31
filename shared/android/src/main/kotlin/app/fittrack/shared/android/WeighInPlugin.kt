package app.fittrack.shared.android

import app.fittrack.plugin.tr
import app.fittrack.plugin.TabPlace
import app.fittrack.plugin.SourcePlugin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

/**
 * A plugin that knows a bathroom scale. The app only goes through this and the plugin's own page, so a plugin
 * for another scale is described in one place. The weigh-ins themselves are ordinary BODY_WEIGHT records.
 */
interface WeighInPlugin : SourcePlugin {
    /** Name of the paired scale, null without one. */
    val pairedScale: StateFlow<String?>

    /** The weight in kg of each weigh-in, as it is saved. */
    val weighIns: Flow<Double>

    companion object {
        /** The tab every scale is on, whichever plugin it belongs to. */
        val TAB get() = TabPlace("WEIGH", tr("Weigh in"), "scale", place = 50)
    }
}
