package app.fittrack.app

import androidx.activity.compose.setContent
import androidx.compose.runtime.key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.text.TextLayoutResult
import app.fittrack.app.ui.DevicesScreen
import app.fittrack.content.LanguagePack
import app.fittrack.plugin.I18n
import app.fittrack.plugin.SensorDevice
import app.fittrack.plugin.SensorKind
import app.fittrack.plugin.tr
import app.fittrack.shared.android.LinkStatus
import app.fittrack.shared.ble.LiveReadings
import app.fittrack.shared.ble.PairedDevice
import app.fittrack.ui.FitTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The paired devices on a narrow phone, in every language. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w360dp-h1100dp-xxhdpi")
class DevicesScreenTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Before fun languages() = I18n.register(LanguagePack.bundled())
    @After fun reset() { I18n.register(emptyList()); I18n.use(I18n.Language.EN) }

    @Test fun `a long trainer name stays on one line, above the sensors`() {
        listOf(I18n.Language.EN, I18n.Language.ES, I18n.Language.DE).forEach { language ->
            I18n.use(language)
            compose.runOnUiThread {
                compose.activity.setContent {
                    FitTheme { key(language) {
                        DevicesScreen(
                            PairedDevice("T", TRAINER), LinkStatus("T", TRAINER, emptySet(), LinkStatus.State.RECONNECTING), LiveReadings(),
                            listOf(
                                SensorDevice("H", "HRM 200", setOf(SensorKind.HEART_RATE), connected = true),
                                SensorDevice("C", "Zwift Click", setOf(SensorKind.CONTROLLER), error = tr("It answered, but connecting failed. Trying again.")),
                            ),
                            {}, {}, {}, {}, { emptyList() },
                        )
                    } }
                }
            }
            compose.waitForIdle()
            val name = compose.onNodeWithText(TRAINER).fetchSemanticsNode()
            val layout = mutableListOf<TextLayoutResult>().also { name.config[SemanticsActions.GetTextLayoutResult].action!!(it) }.first()
            assertEquals("$language", 1, layout.lineCount)
            assertTrue("$language", name.boundsInRoot.top < compose.onNodeWithText("HRM 200").fetchSemanticsNode().boundsInRoot.top)
        }
    }

    private companion object { const val TRAINER = "VANRYSEL-HT-6472" }
}
