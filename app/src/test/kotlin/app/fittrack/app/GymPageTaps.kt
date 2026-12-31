package app.fittrack.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteractionsProvider
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import app.fittrack.plugin.tr

/** "+ Add" of the routines on the Gym page, below its cards; the tabs beside it have one too. */
internal fun SemanticsNodeInteractionsProvider.tapNewRoutine() {
    val gymPage = hasScrollToNodeAction() and SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyDescendant(hasText(tr("Exercise library")))
    onNode(gymPage).performScrollToNode(hasText(tr("+ Add")))
    onNode(hasText(tr("+ Add")) and hasAnyAncestor(gymPage)).performClick()
}
