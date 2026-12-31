package app.fittrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.fittrack.plugin.tr

/**
 * What a card explains beyond its numbers, folded away until asked for. [state] is the card's, which has
 * [staysInViewWithin], so the button stays in view while a long explanation scrolls by.
 */
@Composable
fun ColumnScope.Details(state: InViewState, content: @Composable ColumnScope.() -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    if (open) Column(verticalArrangement = Arrangement.spacedBy(10.dp), content = content)
    TextButton(
        onClick = { if (open) state.collapse { open = false } else open = true },
        contentPadding = PaddingValues(0.dp),
        modifier = Modifier.staysAtBottom(state, open),
    ) { Text(if (open) tr("Hide details") else tr("Details"), maxLines = 1, softWrap = false) }
}
