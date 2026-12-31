package app.fittrack.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import app.fittrack.app.plugins.hasPairedDevice
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.homegym.workout.Routine
import app.fittrack.nutrition.FoodEntry
import app.fittrack.nutrition.Meal
import app.fittrack.plugin.latestWeightKg
import app.fittrack.plugin.tr
import app.fittrack.run.Plans
import app.fittrack.run.RunGoal
import app.fittrack.run.RunKind
import app.fittrack.run.android.RunPlugin
import app.fittrack.scale.android.ScalePlugin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** What people do most days takes as few taps as it can: starting the next workout, logging food, weighing in, finding a switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class EverydayTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = compose.activity.application as FitTrackApp
    private val feed = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)

    private fun tab(t: Tab) { compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[t.ordinal].performClick(); compose.waitForIdle() }
    private fun tap(text: String) { compose.onAllNodes(hasText(text) and hasClickAction()).onFirst().performClick(); compose.waitForIdle() }
    private fun scrollTo(text: String) { compose.onAllNodes(feed).onFirst().performScrollToNode(hasText(text)); compose.waitForIdle() }
    /** Text fields in a dialog never go idle under Robolectric, so the clock is stepped by hand. */
    private fun step() = repeat(5) { ShadowLooper.idleMainLooper(); compose.mainClock.advanceTimeBy(200) }
    private fun <T> ui(block: () -> T): T = compose.runOnUiThread(block).also { compose.waitForIdle() }
    private fun entries(): List<FoodEntry> = app.nutrition.entries(app.records.live.value, java.time.LocalDate.now())

    // Home

    @Test fun `a starred routine waits on Home and starts there`() {
        compose.onNodeWithText(tr("No workout planned")).assertExists()
        ui { app.homeGym.controller.run { saveRoutine(Routine("r1", "Push day", emptyList())); favorites.toggle("r1") } }
        compose.onNodeWithText("Push day").assertExists()
        tap(tr("Start workout"))
        assertEquals("Push day", app.homeGym.controller.active.value?.name)
        // With one going on already, the button goes back to it instead of starting another.
        val going = app.homeGym.controller.active.value!!.id
        tab(Tab.DASHBOARD)
        tap(tr("Start workout"))
        assertEquals(going, app.homeGym.controller.active.value?.id)
        ui { app.homeGym.controller.discard() }
    }

    @Test fun `the next run of the training plan comes before favorites`() {
        val plan = Plans.all.first()
        ui { app.homeGym.controller.run { saveRoutine(Routine("r1", "Push day", emptyList())); favorites.toggle("r1") }; app.run.controller.startPlan(plan.id) }
        compose.onNodeWithText(plan.workouts.first().name).assertExists()
        compose.onNodeWithText("Push day").assertDoesNotExist()
        compose.onNodeWithText(plan.workouts.first().name).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(tr("Start outdoors")).assertExists()
    }

    @Test fun `an installed sport the assistant planned for today waits on Home and asks how to play`() {
        val root = generateSequence(java.io.File("").absoluteFile) { it.parentFile }.first { java.io.File(it, "settings.gradle.kts").exists() }
        val plan = """{"format":"fittrack-pack","formatVersion":1,"id":"my-week","name":"Week","content":{"plans":[{"id":"w","title":"Week",
            "days":[{"day":1,"items":[{"type":"sport","ref":"example-tennis","title":"Easy doubles","durationMin":45,"inputs":{"met":"doubles"}}]}]}]}}"""
        ui {
            ContentLibrary.install(ContentPack.parse(java.io.File(root, "plugins/examples/tennis.fittrack").readText()))
            ContentLibrary.install(ContentPack.parse(plan))
        }
        compose.onNodeWithText("Easy doubles").assertExists()
        tap(tr("Start workout"))
        compose.onNodeWithText(tr("Start {0}", "Tennis")).assertExists()
        assertEquals(null, app.liveSports.active.value)
    }

    @Test fun `someone new picks their sports, and is not asked for Bluetooth`() {
        assertFalse(app.hasPairedDevice())
        tap("○  " + tr("Choose your sports"))
        compose.onNode(hasContentDescription(tr("Run")) and isToggleable()).performClick()
        tap(tr("Done"))
        assertFalse(app.isOn(RunPlugin.ID))
        compose.onNodeWithText("○  " + tr("Choose your sports")).assertDoesNotExist()
        // Each of the other steps leads to where it is done.
        tap("○  " + tr("Add your body profile"))
        compose.onNodeWithText(tr("Body profile")).assertExists()
        tab(Tab.DASHBOARD)
        tap(tr("Hide this card"))
        compose.onNodeWithText(tr("Finish setting up")).assertDoesNotExist()
    }

    // Food

    @Test fun `a recent food is logged again to the meal picked, and a delete can be undone`() {
        val food = app.nutrition.catalog().first()
        ui { app.nutrition.logFood(food, 120.0, Meal.BREAKFAST, System.currentTimeMillis()) }
        tab(Tab.NUTRITION)
        tap("${food.name} (120 g)")
        compose.onNodeWithText(tr("Log to which meal?")).assertExists()
        tap(tr("Cancel"))
        assertEquals(1, entries().size)
        // Not the meal of this time of day, so it is the pick that counts.
        val meal = Meal.entries.first { it != Meal.BREAKFAST && it != Meal.forHour(java.time.LocalTime.now().hour) }
        tap("${food.name} (120 g)")
        tap(meal.label)
        compose.onNodeWithText(tr("Log to which meal?")).assertDoesNotExist()
        assertEquals(setOf(Meal.BREAKFAST, meal), entries().map { it.meal }.toSet())
        tap(tr("Undo"))
        assertEquals(1, entries().size)

        compose.onAllNodes(hasContentDescription(tr("Delete"))).onFirst().performClick()
        compose.waitForIdle()
        assertTrue(entries().isEmpty())
        tap(tr("Undo"))
        assertEquals(listOf(120.0), entries().map { it.grams })

        // A tap on the entry itself asks how much it really was.
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(hasAnyDescendant(hasContentDescription(tr("Delete"))) and hasClickAction(), useUnmergedTree = true).onFirst().performClick()
        step()
        compose.onAllNodesWithText(tr("Save")).onFirst().assertExists()
    }

    @Test fun `Log food on Home opens the search for a food`() {
        compose.mainClock.autoAdvance = false
        compose.onAllNodes(hasText(tr("Log food")) and hasClickAction()).onFirst().performClick()
        step()
        compose.onAllNodes(hasSetTextAction()).onFirst().assertExists()
        compose.onAllNodesWithText(tr("Add to {0}", Meal.forHour(java.time.LocalTime.now().hour).label.lowercase())).onFirst().assertExists()
    }

    // Weigh in

    @Test fun `a weight can be typed without any scale`() {
        tab(Tab.WEIGH)
        compose.onNodeWithText(tr("PROBLEM")).assertDoesNotExist()
        scrollTo(tr("Type your weight"))
        compose.onNode(hasSetTextAction()).performTextReplacement("78,4")
        tap(tr("Log"))
        assertEquals(78.4, app.records.live.value.latestWeightKg()!!, 1e-6)
    }

    // Run

    @Test fun `Run opens on the last start, still without GPS`() {
        ui { app.run.controller.run { start(RunKind.WALK, RunGoal.Free); discard() } }
        tab(Tab.RUN)
        compose.onNodeWithText(tr("Outdoor walk")).assertExists()
        compose.onNodeWithText(tr("Searching GPS")).assertDoesNotExist()
    }

    // Settings

    @Test fun `the settings list each activity once, then the devices, and a scale is turned on and off`() {
        compose.onNodeWithContentDescription(tr("Settings")).performClick()
        compose.waitForIdle()
        compose.onNodeWithText(tr("Look and language")).assertHeightIsAtLeast(48.dp)
        fun rows(text: String) = compose.onAllNodes(hasClickAction() and hasText(text)).fetchSemanticsNodes().size
        // Trainer and outdoor rides are one activity.
        listOf("Ride", "Run", "Gym", "Food").forEach { assertEquals(it, 1, rows(tr(it))) }
        assertEquals("nothing is paired", 0, rows(tr("Smart scale")))
        tap(tr("Pair a device"))
        assertEquals(1, rows(tr("Smart scale")))
        assertEquals(1, rows(tr("Smart trainer")))
        compose.runOnUiThread { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.waitForIdle()
        compose.onAllNodes(hasScrollToNodeAction()).onFirst().performScrollToNode(hasText(tr("Backup")))
        compose.onNode(hasText(tr("Plugins")) and hasClickAction()).performScrollTo().performClick()
        compose.waitForIdle()
        val switch = hasContentDescription(tr("Smart scale")) and isToggleable()
        compose.onNode(hasScrollToNodeAction()).performScrollToNode(switch)
        compose.onNode(switch).performClick()
        compose.waitForIdle()
        assertFalse(app.isOn(ScalePlugin.ID))
        compose.onNode(switch).performClick()
        compose.waitForIdle()
        assertTrue(app.isOn(ScalePlugin.ID))
    }
}
