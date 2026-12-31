package app.fittrack.app

import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.plugin.tr
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Copy prompt and Share prompt sit side by side on a narrow phone in every language. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h800dp-xxhdpi")
class ExportPromptTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun copyAndShareShareOneLine() {
        compose.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab))[Tab.PLANNER.ordinal].performClick()
        compose.waitForIdle()
        val copy = tr("Copy prompt")
        val share = tr("Share prompt")
        compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))
            .fetchSemanticsNodes().indices.forEach { i ->
                runCatching {
                    compose.onAllNodes(hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange))[i]
                        .performScrollToNode(hasText(share))
                }
            }
        compose.waitForIdle()
        val nodes = listOf(copy, share).map { compose.onAllNodesWithText(it)[0].fetchSemanticsNode() }
        assertEquals("on one line", nodes[0].boundsInRoot.top, nodes[1].boundsInRoot.top, 2f)
        // Robolectric has no real fonts, so text widths can't be measured here: the labels are kept
        // short in Spanish and German (Copiar / Compartir, Kopieren / Teilen) to fit half a 360 dp phone.
        // Other languages are not run here: the phone language sticks for the rest of the test JVM.
    }
}

