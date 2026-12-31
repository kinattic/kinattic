package app.fittrack.app

import android.os.Looper
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.Metric
import app.fittrack.plugin.PluginSettings
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.scale.android.ScaleController
import app.fittrack.scale.android.ScalePlugin
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Any scale plugin can stand behind the Weigh in tab, not only the one that comes with the app. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class WeighTabTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
    private val isTab = SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)

    private fun installScale() {
        compose.runOnUiThread { ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/renpho-scale.fittrack").readText())) }
        compose.waitForIdle()
    }

    private fun tabCount() = compose.onAllNodes(isTab).fetchSemanticsNodes().size
    private fun openTab() { compose.onAllNodes(isTab)[Tab.WEIGH.ordinal].performClick(); compose.waitForIdle() }

    @Test fun `with only the app's own scale the tab is its page as before`() {
        openTab()
        compose.onNodeWithText(tr("Pair your Renpho scale")).assertExists()
        assertEquals(0, compose.onAllNodes(isSelectable() and hasText(tr("Smart scale"))).fetchSemanticsNodes().size)
    }

    @Test fun `an installed scale keeps the tab and Home alive on its own`() {
        val all = tabCount()
        compose.runOnUiThread { app.setPluginOn(ScalePlugin.ID, false) }
        compose.waitForIdle()
        assertEquals("no scale, no tab", all - 1, tabCount())
        installScale()
        val own = InstalledPlugins.devices.items.single()
        compose.runOnUiThread { app.pluginAnswers.setTab(own.provenanceId, false) }
        compose.waitForIdle()
        assertEquals(all, tabCount())
        openTab()
        compose.onNodeWithText(own.label).assertIsDisplayed()

        val heard = ArrayList<Double>()
        val scope = CoroutineScope(Dispatchers.Unconfined)
        scope.launch { app.weighIns.collect { heard += it } }
        app.installedDevices.onReading(own, "QN-Scale", 81.5)
        shadowOf(Looper.getMainLooper()).idle()
        scope.cancel()
        assertEquals(listOf(81.5), heard)
    }

    @Test fun `two scales can be switched between`() {
        installScale()
        openTab()
        val own = InstalledPlugins.devices.items.single()
        compose.onNode(isSelectable() and hasText(tr("Smart scale"))).assertIsSelected()
        compose.onNodeWithText(tr("Pair your Renpho scale")).assertExists()
        compose.onNode(isSelectable() and hasText(own.label)).performClick()
        compose.waitForIdle()
        compose.onNode(isSelectable() and hasText(own.label)).assertIsSelected()
        compose.onNodeWithText(tr("Pair your Renpho scale")).assertDoesNotExist()
    }

    @Test fun `a scale paired by an earlier version and its weigh-ins are still there`() {
        val saved = hashMapOf("scale.address" to "AA:BB", "scale.name" to "QN-Scale", "scale.protocol" to "QN", "scale.extended" to "false", "scale.unit" to "lb")
        val settings = object : PluginSettings {
            override fun getString(key: String): String? = saved[key]
            override fun putString(key: String, value: String?) { if (value == null) saved -= key else saved[key] = value }
        }
        val old = SampleRecord(Provenance(ScalePlugin.ID, "0.1.0", "QN-Scale", "smart_scale"), Metric.BODY_WEIGHT, 1_790_000_000_000, 80.4, "scale-weight-1")
        val c = ScaleController(app, settings, MutableStateFlow(listOf(old)), {}, {}, ScalePlugin.ID, ScalePlugin.VERSION) {}
        assertEquals("QN-Scale", c.pairedName.value)
        assertEquals("AA:BB", c.paired.value?.address)
        assertEquals(listOf(80.4), c.history().map { it.weightKg })
        compose.runOnUiThread { c.forget() }
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(null, c.pairedName.value)
    }
}
