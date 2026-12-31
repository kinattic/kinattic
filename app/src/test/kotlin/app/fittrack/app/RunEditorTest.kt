package app.fittrack.app

import androidx.activity.ComponentDialog
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.tr
import app.fittrack.run.MadeRuns
import app.fittrack.run.PlanDraft
import app.fittrack.run.Plans
import app.fittrack.run.RunDraft
import app.fittrack.run.RunWorkouts
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowDialog
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/** Runs and training plans made in the editors: written from the run settings, kept as installed content. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class RunEditorTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()
    private val app get() = ApplicationProvider.getApplicationContext<FitTrackApp>()
    private val controller get() = app.run.controller

    /** Text fields in a dialog never go idle under Robolectric, so the clock is stepped by hand. */
    private fun step() = repeat(5) {
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        compose.mainClock.advanceTimeBy(200)
    }

    private fun back() {
        compose.runOnUiThread { (ShadowDialog.getShownDialogs().last { it.isShowing } as ComponentDialog).onBackPressedDispatcher.onBackPressed() }
        step()
    }

    /** Steps until [text] is there, or gone: a busy machine takes a few more frames to open or close a window. */
    private fun await(text: String, there: Boolean = true) {
        repeat(40) {
            if (compose.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() == there) return
            Thread.sleep(50)
            step()
        }
        throw AssertionError("\"$text\" is ${if (there) "missing" else "still there"}")
    }

    private fun tap(text: String) { compose.onNodeWithText(text).performSemanticsAction(SemanticsActions.OnClick); step() }

    private fun openSettings() {
        compose.onNodeWithContentDescription(tr("Run")).performClick()
        compose.waitForIdle()
        compose.onNodeWithContentDescription(tr("Run settings")).performClick()
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
    }

    private fun type(field: String, text: String) {
        compose.onNode(hasSetTextAction() and hasText(tr(field))).performTextReplacement(text)
        step()
    }

    @Test
    fun runMadeFromTheRunSettings() {
        openSettings()
        tap(tr("Create a run")); await(tr("Run name"))
        compose.onNodeWithText(tr("Save run")).assertIsNotEnabled()
        type("Run name", "Track night")
        tap("+ " + tr("Walk"))
        compose.onNodeWithText(tr("Save run")).assertIsEnabled()
        tap(tr("Save run")); await(tr("Save run"), there = false)
        val made = MadeRuns.runList().single()
        assertEquals("Track night", made.name)
        assertEquals(12, made.steps.size)
        // Back in the run settings, which list it now.
        assertTrue(compose.onAllNodesWithText("Track night").fetchSemanticsNodes().isNotEmpty())
    }

    @Test
    fun planMixesRunsFromTheListWithNewOnes() {
        openSettings()
        tap(tr("Create a training plan")); await(tr("Plan name"))
        type("Plan name", "Autumn")
        compose.onNodeWithText(tr("Save training plan")).assertIsNotEnabled()
        tap(tr("+ Add a run")); await(tr("Write a new run"))
        tap(RunWorkouts["tempo-20"]!!.name); await(tr("Plan name"))
        tap(tr("+ Add a run")); await(tr("Write a new run"))
        tap(tr("Write a new run")); await(tr("Run name"))
        type("Run name", "Only here")

        // Back goes one step at a time, and asks before the new run is lost.
        back(); await(tr("Discard your changes?"))
        tap(tr("Keep editing")); await(tr("Discard your changes?"), there = false)
        tap(tr("Use in the plan")); await(tr("Plan name"))
        tap(tr("Duplicate"))
        tap(tr("Save training plan")); await(tr("Save training plan"), there = false)

        val plan = MadeRuns.planList().single()
        assertEquals(listOf(2, 2), plan.weeks.map { it.size })
        assertEquals(listOf(RunWorkouts["tempo-20"]!!.name, "Only here"), plan.weeks[1].map { it.name })
        assertEquals(4, plan.workouts.map { it.id }.toSet().size)
        assertTrue("a run written for a plan stays out of the workout list", MadeRuns.runList().isEmpty())
    }

    @Test
    fun backAsksBeforeLosingThePlan() {
        openSettings()
        tap(tr("Create a training plan")); await(tr("Plan name"))
        type("Plan name", "Half done")
        tap(tr("+ Add a run")); await(tr("Write a new run"))
        back(); await("Half done")
        back(); await(tr("Discard your changes?"))
        tap(tr("Discard")); await(tr("Plan name"), there = false)
        assertTrue(MadeRuns.planList().isEmpty())
    }

    @Test
    fun deletingThePlanBeingFollowedLeavesIt() {
        val easy = RunWorkouts["easy-30"]!!.copy(id = "")
        val id = MadeRuns.save(PlanDraft("Autumn", weeks = listOf(listOf(easy), listOf(easy))))
        controller.startPlan(id)
        assertEquals("Autumn", controller.plan()?.name)
        val file = File(app.filesDir, "content/packs/$id.json")
        assertEquals(id, ContentPack.parse(file.readText()).id)
        controller.deletePlan(id)
        assertNull(controller.plan())
        assertNull(controller.settings.value.planId)
        assertFalse(file.exists())
    }

    @Test
    fun comeBackFromABackupUnderTheirOwnHeadings() {
        val draft = RunDraft.starter().copy(name = "Track night")
        val run = MadeRuns.save(draft)
        val plan = MadeRuns.save(PlanDraft("Autumn", level = "Advanced", weeks = listOf(listOf(draft.toWorkout("")))))
        val out = ByteArrayOutputStream()
        Backup.export(app, out)
        controller.deleteWorkout(run); controller.deletePlan(plan)
        assertNull(RunWorkouts[run]); assertNull(Plans[plan])
        val report = Backup.restore(app, ByteArrayInputStream(out.toByteArray()))
        ContentLibrary.start(app.filesDir)
        assertEquals(draft, RunDraft.from(MadeRuns.run(run)!!))
        assertEquals("Advanced", MadeRuns.plan(plan)!!.level)
        fun line(name: String) = report.lines.single { it.name == name }
        assertEquals(tr("My runs"), line("Track night").group)
        assertEquals(tr("My training plans"), line("Autumn").group)
        assertEquals(Backup.Fate.RESTORED, line("Autumn").fate)
    }
}
