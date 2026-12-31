package app.fittrack.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onChildren
import androidx.compose.ui.test.isToggleable
import app.fittrack.homegym.catalog.Equipment
import app.fittrack.ui.FILTER_BUTTON_TAG
import org.junit.Assert.assertEquals
import app.fittrack.homegym.catalog.MuscleGroup
import app.fittrack.plugin.tr
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Finding exercises by muscle and equipment in "Add exercises". */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xxhdpi")
class ExercisePickerTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    private fun rest() { compose.mainClock.advanceTimeBy(1_000); compose.waitForIdle() }
    private fun tap(text: String) { compose.onAllNodesWithText(text).onFirst().performClick(); rest() }
    private fun shows(text: String) { compose.onAllNodesWithText(text, substring = true).onFirst().assertIsDisplayed() }
    private fun search(text: String) { compose.onAllNodes(hasSetTextAction()).onFirst().performTextReplacement(text); rest() }

    private fun gymTab() {
        rest()
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[Tab.GYM.ordinal].performClick(); rest()
    }
    private fun chip(text: String) = compose.onNode(hasText(text) and SemanticsMatcher.keyIsDefined(SemanticsProperties.Selected))
    private fun openFilters() { compose.onNodeWithTag(FILTER_BUTTON_TAG).onChildren().onFirst().performClick(); rest() }
    private fun closeFilters() { compose.onAllNodesWithText(tr("Show {0} results", 0).substringBefore("0"), substring = true).onFirst().performClick(); rest() }

    @Test
    fun exercisesAreFoundByMuscleAndEquipment() {
        gymTab()
        compose.tapNewRoutine(); rest(); tap(tr("+ Add exercises"))
        // The chips wait behind the filter button, so the list has the page.
        assertEquals(0, compose.onAllNodesWithText(MuscleGroup.CHEST.label).fetchSemanticsNodes().size)
        search(MuscleGroup.TRAPS.label + " Kettlebell")
        shows(MuscleGroup.TRAPS.label + " · ")
        search("")
        openFilters()
        tap(MuscleGroup.CHEST.label)
        // Several muscles at once.
        tap(MuscleGroup.BICEPS.label)
        chip(MuscleGroup.CHEST.label).assertIsSelected()
        chip(MuscleGroup.BICEPS.label).assertIsSelected()
        // Only tools some exercise uses: no exercise of the built-in list needs a mace.
        assertEquals(0, compose.onAllNodesWithText(Equipment.MACE.label).fetchSemanticsNodes().size)
        closeFilters()
        shows(MuscleGroup.CHEST.label + " · " + MuscleGroup.BICEPS.label)
        search("curl"); shows(MuscleGroup.BICEPS.label + " · ")
        search("press"); shows(MuscleGroup.CHEST.label + " · ")
        search("")
        tap(tr("Clear filters"))
        assertEquals(0, compose.onAllNodesWithText(MuscleGroup.CHEST.label + " · " + MuscleGroup.BICEPS.label).fetchSemanticsNodes().size)
        openFilters()
        chip(MuscleGroup.CHEST.label).assertIsNotSelected()
        tap(tr("Barbell")); closeFilters()
        shows(" · " + tr("Barbell"))
    }

    @Test
    fun theLibraryCardShowsEveryExercise() {
        gymTab()
        tap(tr("Exercise library"))
        shows(tr("Name, muscle or equipment"))
        assertEquals(0, compose.onAllNodes(isToggleable()).fetchSemanticsNodes().size)
        assertEquals(0, compose.onAllNodesWithText(tr("Select exercises")).fetchSemanticsNodes().size)
        search("Bench press")
        // A tap on the name (not on "How to") shows the steps.
        tap("Bench Press")
        shows("Lie on the bench with your eyes under the bar")
    }
}
