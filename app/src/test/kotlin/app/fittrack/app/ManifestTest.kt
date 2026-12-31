package app.fittrack.app

import android.appwidget.AppWidgetManager
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.widget.FitTrackWidget
import app.fittrack.app.widget.FitWidgets
import app.fittrack.app.widget.WidgetButton
import app.fittrack.bikeride.android.BikeRidePlugin
import app.fittrack.nutrition.NutritionPlugin
import app.fittrack.plugin.PluginManifest
import app.fittrack.plugin.PluginRole
import app.fittrack.pluginkit.ManifestConformance
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.graphics.luminance
import app.fittrack.app.plugins.color
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf

/** What the plugins that are part of the app say about themselves is complete, and the app shows it. */
@RunWith(RobolectricTestRunner::class)
class ManifestTest {
    private val app = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val manifests get() = app.plugins.map { it.manifest }

    @Test fun `every built-in plugin describes itself completely`() = assertEquals(emptyList<String>(), ManifestConformance.problems(manifests))

    @Test fun `what is missing or does not fit together is found`() {
        val good = manifests.first { it.id == SmartTrainerPlugin.ID }
        fun wrong(what: String, m: PluginManifest) = assertTrue(what, ManifestConformance.problems(m).any { what in it })
        wrong("role", good.copy(roles = emptySet()))
        wrong("produces", good.copy(produces = emptySet()))
        wrong("collects", good.copy(collects = null))
        wrong("no icon", good.copy(look = good.look.copy(icon = "unicorn")))
        wrong("light", good.copy(look = good.look.copy(light = "#FFFFF0")))
        wrong("dark", good.copy(look = good.look.copy(dark = "blue")))
        wrong("needs a tab", good.copy(tab = null))
        assertEquals(emptyList<String>(), ManifestConformance.problems(good.copy(roles = setOf(PluginRole.TOOL), produces = emptySet(), collects = null)))

        val other = good.copy(id = "app.example.other")
        assertEquals(emptyList<String>(), ManifestConformance.problems(listOf(good, other)))
        assertEquals(1, ManifestConformance.problems(listOf(good, good)).size)
        assertEquals(1, ManifestConformance.problems(listOf(good, other.copy(tab = good.tab!!.copy(label = "Bike")))).size)
        assertEquals(1, ManifestConformance.problems(listOf(good, other.copy(start = good.start!!.copy(title = "Bike")))).size)
    }

    @Test fun `white can be read on every start button`() {
        val hard = manifests.filter { m -> m.look.gradient?.toList().orEmpty().any { 1.05 / (color(it)!!.luminance() + 0.05) < 4.5 } }
        assertEquals(emptyList<String>(), hard.map { it.id })
    }

    @Test fun `the widget starts the first three plugins that are on`() {
        fun texts(vararg off: String) = WidgetButton.of(BuiltInPlugin.all) { it !in off }.map { it.tab }
        assertEquals(listOf(Tab.NUTRITION, Tab.GYM, Tab.CYCLING, Tab.RUN, Tab.WEIGH), texts())
        assertEquals("riding outdoors is left", texts(), texts(SmartTrainerPlugin.ID))
        assertEquals(listOf(Tab.GYM, Tab.RUN, Tab.WEIGH), texts(NutritionPlugin.ID, SmartTrainerPlugin.ID, BikeRidePlugin.ID))
    }

    @Test fun `the widget shows their buttons`() {
        val manager = shadowOf(AppWidgetManager.getInstance(app))
        val id = manager.createWidget(FitTrackWidget::class.java, R.layout.widget_fittrack)
        FitWidgets.refresh(app)
        fun shown() = listOf(R.id.widget_btn_1_text, R.id.widget_btn_2_text, R.id.widget_btn_3_text).map { manager.getViewFor(id).findViewById<TextView>(it) }
            .filter { (it.parent as View).visibility == View.VISIBLE }.map { it.text.toString() }
        assertEquals(listOf("+ Food", "Gym", "Ride"), shown())
        app.setPluginOn(NutritionPlugin.ID, false)
        assertEquals(listOf("Gym", "Ride", "Run"), shown())
    }
}
