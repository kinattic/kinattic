package app.fittrack.app

import android.content.ComponentName
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.map.MapLibreRoute
import app.fittrack.app.map.StreetMaps
import app.fittrack.plugin.TrackPoint
import app.fittrack.ui.FitTheme
import app.fittrack.ui.LocalRouteMap
import app.fittrack.ui.RouteMap
import app.fittrack.ui.RouteTrace
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.rules.RuleChain
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowLog
import java.io.File

/** Street maps are the person's choice: nothing asks for a map before, and routes show without one. */
@RunWith(RobolectricTestRunner::class)
class StreetMapsTest {
    private val compose = createComposeRule()
    /** The empty page the test draws on is not in the app's manifest. */
    private val blankPage = object : ExternalResource() {
        override fun before() { shadowOf(app.packageManager).addActivityIfNotPresent(ComponentName(app, ComponentActivity::class.java)) }
    }
    @get:Rule val rules: RuleChain = RuleChain.outerRule(blankPage).around(compose)
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val route = listOf(TrackPoint(0, 4.60, -74.08), TrackPoint(1000, 4.61, -74.07))

    @Test fun `maps are off until switched on, and the choice is kept`() {
        val settings = prefsNamed(app, "app.test-maps")
        assertFalse(StreetMaps(app, settings).on.value)
        StreetMaps(app, settings).set(true)
        assertTrue(StreetMaps(app, settings).on.value)
    }

    @Test fun `satellite pictures are a kept choice, streets at first`() {
        val settings = prefsNamed(app, "app.test-satellite")
        assertFalse(StreetMaps(app, settings).satellite.value)
        StreetMaps(app, settings).setSatellite(true)
        assertTrue(StreetMaps(app, settings).satellite.value)
        // The style must be valid JSON with the picture source, so MapLibre draws it.
        val style = org.json.JSONObject(StreetMaps.satelliteStyle)
        assertEquals("raster", style.getJSONObject("sources").getJSONObject("satellite").getString("type"))
    }

    /** The satellite look draws through the same viewer, so a phone without it still gets the route. */
    @Test fun `without a working map viewer a satellite route is still drawn`() {
        compose.setContent { FitTheme { CompositionLocalProvider(LocalRouteMap provides MapLibreRoute(kotlinx.coroutines.flow.MutableStateFlow(true))) { RouteTrace(route) } } }
        compose.waitForIdle()
        assertTrue(ShadowLog.getLogsForTag("maps").any { it.throwable != null })
    }

    @Test fun `a route goes on the map when there is one`() {
        var shown = emptyList<TrackPoint>()
        val map = RouteMap { track, _, modifier, onReady -> shown = track; Box(modifier) { Text("the map") }; onReady() }
        compose.setContent { FitTheme { CompositionLocalProvider(LocalRouteMap provides map) { RouteTrace(route) } } }
        compose.onNodeWithText("the map").assertIsDisplayed()
        assertEquals(route, shown)
    }

    /** There is no native map code on this machine, as on a phone the viewer does not support. */
    @Test fun `without a working map viewer the route is still drawn`() {
        compose.setContent { FitTheme { CompositionLocalProvider(LocalRouteMap provides MapLibreRoute()) { RouteTrace(route) } } }
        compose.waitForIdle()
        // The missing native code must be the only thing in the way: a wrong order of set-up once kept the map off on phones too.
        val why = ShadowLog.getLogsForTag("maps").mapNotNull { it.throwable }
        assertTrue("No attempt to open the map", why.isNotEmpty())
        why.forEach { assertTrue("$it", generateSequence(it) { e -> e.cause }.any { e -> e is LinkageError }) }
    }

    @Test fun `backups leave the seen map out`() {
        File(app.filesDir, "mbgl-offline.db").writeText("tiles")
        File(app.filesDir, "mine.json").writeText("{}")
        val names = Backup.dataFiles(app.filesDir).map { it.name }
        assertTrue("mine.json" in names)
        assertFalse("mbgl-offline.db" in names)
    }
}
