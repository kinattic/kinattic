package app.fittrack.app

import android.graphics.Bitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.click
import androidx.compose.ui.test.swipe
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.nutrition.Meal
import app.fittrack.nutrition.Nutrients
import app.fittrack.plugin.GoalRecord
import app.fittrack.plugin.I18n
import app.fittrack.plugin.Metric
import app.fittrack.plugin.ProfileRecord
import app.fittrack.plugin.SampleRecord
import app.fittrack.plugin.tr
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

/** The Weight card on Home: a range of dates instead of one, and numbers that add up. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h1100dp-xxhdpi")
class WeightCardTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val day = 86_400_000L

    @After fun reset() = I18n.use(I18n.Language.EN)

    /** [weights] as days ago to kg, oldest first, with ten days of food that make a deficit. */
    private fun seed(weights: List<Pair<Double, Double>>, language: I18n.Language = I18n.Language.EN) {
        val now = System.currentTimeMillis()
        compose.runOnUiThread {
            I18n.use(language)
            val n = app.nutrition
            n.setProfile(ProfileRecord.Sex.MALE, 1985, 180.0, 1.35)
            n.logWeight(weights.first().second, now - (weights.first().first * day).toLong())
            n.setWeightGoal(74.0, LocalDate.now().plusDays(97))
            weights.drop(1).forEach { (ago, kg) -> n.logWeight(kg, now - (ago * day).toLong()) }
            for (d in 1..10) n.quickAdd("Food", Nutrients(if (d % 2 == 0) 1100.0 else 1600.0, 90.0, 120.0, 40.0), Meal.LUNCH, now - d * day)
        }
        compose.waitUntil(5_000) { app.records.live.value.count { it is SampleRecord && it.metric == Metric.BODY_WEIGHT } == weights.size }
        compose.waitForIdle()
        val page = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        // Home works its cards out in the background, so on a slow machine they come a moment after the records.
        fun scrollTo(m: SemanticsMatcher) {
            compose.waitUntil("$m is on Home", 20_000) { runCatching { compose.onAllNodes(page).onFirst().performScrollToNode(m) }.isSuccess }
            compose.waitForIdle()
        }
        scrollTo(hasText(tr("Weigh-ins")))
        // The first Details button from the top is the weight card's.
        compose.onAllNodesWithText(tr("Details")).onFirst().performScrollTo().performClick()
        compose.waitForIdle()
        // To the card's last line, so all of it is on the screen.
        val last = tr("The projection starts at {0} kg, the middle of your last weigh-ins, so clothes or water on one day count less.").substringBefore("{0}")
        scrollTo(hasText(last, substring = true))
    }

    private fun shown(start: String) = compose.onAllNodesWithText(start, substring = true).fetchSemanticsNodes().size

    private val dressedFirst = listOf(4.0 to 79.8, 3.5 to 79.6, 2.0 to 78.4, 1.0 to 79.0, 0.01 to 78.35)

    @Test fun `a few weigh-ins give a range of dates and what it starts from`() {
        seed(dressedFirst)
        shot("weight-few")
        compose.onNodeWithText("4.4").assertExists()
        assertEquals(1, shown("likely between"))
        assertEquals(1, shown("The projection starts at 78.9 kg"))
        assertEquals(1, shown("Your weigh-ins join in once"))
    }

    @Test fun `after weeks the weigh-ins count too`() {
        seed((21 downTo 0).map { it + 0.01 to 78.4 + it * 0.4 / 7 + if (it > 19) 1.2 else 0.0 })
        shot("weight-weeks")
        assertEquals(1, shown("your weigh-ins and calories together"))
        assertEquals(1, shown("Weigh-ins suggest"))
        assertEquals(0, shown("Your weigh-ins join in once"))
    }

    @Test fun `a saved weigh-in is marked as done with clothes`() {
        seed(dressedFirst)
        assertEquals(1, shown("Weighed with clothes on?"))
        compose.onAllNodesWithText(tr("History ›")).onFirst().performClick()
        compose.waitForIdle()
        val page = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        compose.onAllNodes(page).onFirst().performScrollToNode(hasText("79.8", substring = true) and hasClickAction())
        compose.onAllNodes(hasText("79.8", substring = true) and hasClickAction()).onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithContentDescription(tr("Weighed with clothes on")).onFirst().performScrollTo().performClick()
        compose.waitUntil(5_000) { app.records.live.value.any { it is SampleRecord && it.clothesKg == 1.2 } }
        compose.waitUntil(5_000) { shown("clothes taken off") > 0 }
        compose.waitForIdle()
        shot("weight-clothes")
        assertEquals(1, shown("The scale showed 79.8 kg. The app counts 78.6 kg."))
        val goal = app.records.live.value.filterIsInstance<GoalRecord>().single()
        assertEquals("the goal starts without the clothes too", 78.6, goal.startValue!!, 1e-9)
    }

    @Test fun `a finger on the charts reads each weigh-in`() {
        seed(dressedFirst)
        // Home's chart: the oldest weigh-in sits at its left edge.
        compose.onAllNodesWithContentDescription(tr("Weigh-ins"), useUnmergedTree = true).onFirst().performTouchInput { click(centerLeft) }
        compose.waitForIdle()
        shot("weight-home-read-by-finger")
        assertEquals(1, shown("· 79.8 kg"))
        // Eaten vs burnt: a day's bars under a finger, six days ago with 1100 kcal of food.
        val week = compose.onAllNodesWithContentDescription(tr("Eaten vs burnt"), useUnmergedTree = true).onFirst()
        week.performScrollTo().performTouchInput { click(centerLeft + Offset(width / 14f, 0f)) }
        compose.waitForIdle()
        shot("eaten-burnt-read-by-finger")
        assertEquals(1, shown(": 1100 kcal eaten, "))
        // The same on the body composition page, sliding from right to left.
        compose.onAllNodesWithText(tr("History ›")).onFirst().performClick()
        compose.waitForIdle()
        val chart = compose.onAllNodesWithContentDescription(tr("Weight"), useUnmergedTree = true).onFirst()
        // To the second weigh-in, an eighth of the way in: 79.6 kg, 0.2 kg below the first.
        chart.performTouchInput { swipe(centerRight, centerLeft + Offset(width * 0.13f, 0f), 400) }
        compose.waitForIdle()
        shot("weight-read-by-finger")
        assertEquals(1, shown("−0.2 kg since"))
        chart.performTouchInput { click(centerRight) }
        compose.waitForIdle()
        assertEquals(0, shown("−0.2 kg since"))
        assertEquals(1, shown("kg since"))
        // A finger just past the first point, in the card's edge, still reads the chart: the first weigh-in,
        // and the page stays on Weight instead of turning to the next measurement.
        chart.performTouchInput { click(centerLeft - Offset(10.dp.toPx(), 0f)) }
        compose.waitForIdle()
        assertEquals(0, shown("kg since"))
        assertEquals(0, shown(tr("this month")))
        // A slide that starts past the last point and runs off the edge stays on the chart too.
        chart.performTouchInput { swipe(centerRight + Offset(10.dp.toPx(), 0f), centerRight + Offset(width / 3f, 0f), 300) }
        compose.waitForIdle()
        assertEquals(1, shown("kg since"))
        compose.onAllNodesWithContentDescription(tr("Weight"), useUnmergedTree = true).onFirst().assertExists()
    }

    @Test fun `the edges of a chart never turn the page`() {
        seed(dressedFirst)
        compose.onAllNodesWithText(tr("History ›")).onFirst().performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText(tr("BMI")).onFirst().performClick()
        compose.waitForIdle()
        compose.mainClock.advanceTimeBy(2_000)
        compose.waitForIdle()
        fun chart() = compose.onAllNodesWithContentDescription(tr("BMI"), useUnmergedTree = true).onFirst()
        chart().assertExists()
        // From the first point to the right, which is where the page before lies.
        chart().performTouchInput { swipe(centerLeft, centerLeft + Offset(width / 3f, 0f), 300) }
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        shot("bmi-edge-1")
        chart().assertExists()
        chart().performTouchInput { swipe(centerLeft - Offset(8.dp.toPx(), 0f), centerRight, 200) }
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        chart().assertExists()
        chart().performTouchInput { swipe(centerRight, centerLeft - Offset(16.dp.toPx(), 0f), 150) }
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        chart().assertExists()
        // As a real finger moves: many small steps, a little up and down too, starting on the first point.
        chart().performTouchInput { down(centerLeft); repeat(40) { moveBy(Offset(3f, if (it % 2 == 0) 1f else -1f)) }; up() }
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        chart().assertExists()
        // A tap with a little wobble on the first point.
        chart().performTouchInput { down(centerLeft + Offset(2f, 0f)); moveBy(Offset(2f, 1f)); moveBy(Offset(-1f, 1f)); up() }
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        chart().assertExists()
        assertEquals(0, shown("since 26"))
        // A quick flick that starts on the first point.
        chart().performTouchInput { swipe(centerLeft + Offset(2f, 0f), centerRight, 60) }
        compose.mainClock.advanceTimeBy(2_000); compose.waitForIdle()
        shot("bmi-edge-2")
        chart().assertExists()
    }

    @Test fun `it fits in Spanish`() { seed(dressedFirst, I18n.Language.ES); shot("weight-es"); assertEquals(1, shown("probablemente entre el")) }

    @Test fun `it fits in German`() { seed(dressedFirst, I18n.Language.DE); shot("weight-de"); assertEquals(1, shown("wahrscheinlich zwischen")) }

    private fun shot(name: String) {
        val dir = System.getProperty("fittrack.screenshots")?.let(::File) ?: return
        dir.mkdirs()
        File(dir, "$name.png").outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
