package app.fittrack.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performClick
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.nutrition.Nutrients
import app.fittrack.plugin.tr
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Planned meals point at foods by id; the Food tab must show their names. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class MealsToLogTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp

    @Test fun `a planned meal lists its foods by name`() {
        compose.runOnUiThread {
            val arepa = app.nutrition.addCustomFood("Arepa", Nutrients(200.0, 4.0, 40.0, 2.0), 100.0)
            ContentLibrary.install(ContentPack.parse("""
                {"format": "fittrack-pack", "formatVersion": 1, "id": "ai-plan-test", "name": "Plan", "content": {"meals": [
                  {"id": "m1", "name": "Test breakfast", "meal": "BREAKFAST", "foods": [
                    {"foodId": "${arepa.id}", "grams": 100}, {"foodId": "builtin.oats", "grams": 50}, {"foodId": "custom.gone", "grams": 50}]}]}}
            """))
        }
        compose.onNodeWithContentDescription(Tab.NUTRITION.label).performClick()
        val diary = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasScrollToNodeAction() and hasAnyDescendant(hasText(tr("+ Add")))
        compose.onNode(diary).performScrollToNode(hasText(tr("Meals to log")))
        compose.onNodeWithText("Arepa, Oats, dry, " + tr("Unknown food"), substring = true).performScrollTo().assertIsDisplayed()
        listOf("custom.", "builtin.").forEach { assertEquals(0, compose.onAllNodesWithText(it, substring = true).fetchSemanticsNodes().size) }
    }
}
