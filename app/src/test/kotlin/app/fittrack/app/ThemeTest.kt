package app.fittrack.app

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.core.view.WindowCompat
import androidx.test.core.app.ApplicationProvider
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.namedColors
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.PluginColors
import app.fittrack.ui.Appearance
import app.fittrack.ui.ColorPair
import app.fittrack.ui.FitColors
import app.fittrack.ui.ThemeMode
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File

/** The light and the dark look: the choice in the settings, and colours that can be seen in both. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ThemeTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()

    @After fun reset() { Appearance.mode = ThemeMode.SYSTEM }

    private fun bars() = WindowCompat.getInsetsController(compose.activity.window, compose.activity.window.decorView)

    @Test fun `follows the phone until a theme is chosen, and keeps the choice`() {
        compose.waitForIdle()
        assertEquals(ThemeMode.SYSTEM, Appearance.mode)
        assertFalse(FitColors.isDark)
        assertTrue("dark icons on the light look", bars().isAppearanceLightStatusBars)

        // The phone goes dark while the app is open.
        RuntimeEnvironment.setQualifiers("+night")
        compose.activityRule.scenario.onActivity { it.onConfigurationChanged(it.resources.configuration) }
        compose.runOnUiThread { compose.activity.window.decorView.dispatchConfigurationChanged(compose.activity.resources.configuration) }
        compose.waitForIdle()
        assertTrue(FitColors.isDark)
        assertFalse(bars().isAppearanceLightStatusBars)

        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.onNodeWithText(tr("Look and language")).performClick()
        compose.onNodeWithText(tr("Light theme")).performClick()
        compose.waitForIdle()
        assertFalse("chosen over the phone's", FitColors.isDark)

        // As after a restart, and as a backup carries it.
        assertEquals("LIGHT", app.getSharedPreferences(AppLanguage.PREFS, Context.MODE_PRIVATE).getString("theme", null))
        Appearance.mode = ThemeMode.SYSTEM
        AppTheme.init(app)
        assertEquals(ThemeMode.LIGHT, Appearance.mode)

        compose.onNodeWithText(tr("Dark theme")).performClick()
        compose.waitForIdle()
        assertTrue(FitColors.isDark)
    }

    private fun Color.hex() = "#%06X".format(toArgb() and 0xFFFFFF)
    private fun readable(what: String, c: ColorPair) {
        assertTrue("$what, light", PluginColors.contrast(c.light.hex(), PluginColors.LIGHT_CARD) >= PluginColors.MIN_CONTRAST)
        assertTrue("$what, dark", PluginColors.contrast(c.dark.hex(), PluginColors.DARK_CARD) >= PluginColors.MIN_CONTRAST)
    }

    @Test fun `every plugin's colors can be seen on the cards of both themes`() {
        BuiltInPlugin.all.forEach { readable(it.name, it.colors) }
        namedColors.forEach { (name, c) -> readable(name, c) }
        // The plugin checks measure against the cards the app really has.
        compose.runOnUiThread { Appearance.mode = ThemeMode.LIGHT }
        compose.waitForIdle()
        assertEquals(PluginColors.LIGHT_CARD, FitColors.Card.hex())
        compose.runOnUiThread { Appearance.mode = ThemeMode.DARK }
        compose.waitForIdle()
        assertEquals(PluginColors.DARK_CARD, FitColors.Card.hex())
    }

    @Test fun `an installed plugin is shown in the color it brings for the theme`() {
        val root = generateSequence(File("").absoluteFile) { it.parentFile }.first { File(it, "settings.gradle.kts").exists() }
        ContentLibrary.install(ContentPack.parse(File(root, "plugins/examples/tennis.fittrack").readText()))
        val tennis = InstalledPlugin.list().single()
        compose.runOnUiThread { Appearance.mode = ThemeMode.LIGHT }
        compose.waitForIdle()
        assertEquals("#44700B", tennis.color.hex())
        assertEquals(Color.White, tennis.onColor)
        compose.runOnUiThread { Appearance.mode = ThemeMode.DARK }
        compose.waitForIdle()
        assertEquals("#A3E635", tennis.color.hex())
        assertEquals(Color.Black, tennis.onColor)
    }
}
