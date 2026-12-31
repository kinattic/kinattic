package app.fittrack.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.fittrack.plugin.tr

/*
 * Filters of a long list (user, Dec 30: the chips took half the page, "a filter button instead").
 * The list keeps the page: a search field with [FilterButton] beside it, [FilterSummary] under it
 * while filters are on, and the chips themselves in [FilterSheet]. Use this for any list whose
 * filters need more than two rows of chips.
 */

/** The button beside a search field that opens the filters; shows how many are on. */
@Composable
fun FilterButton(active: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(modifier.testTag(FILTER_BUTTON_TAG)) {
        IconButton(onClick = onClick) {
            Icon(FitIcons.Filter, tr("Filters"), tint = if (active > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
        if (active > 0) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp).size(18.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primary),
            contentAlignment = Alignment.Center,
        ) { Text("$active", color = MaterialTheme.colorScheme.onPrimary, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1) }
    }
}

/** One line naming the filters that are on, with a way to clear them; nothing while none is on. */
@Composable
fun FilterSummary(names: List<String>, onClear: () -> Unit, modifier: Modifier = Modifier) {
    if (names.isEmpty()) return
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(
            names.joinToString(" · "), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
        TextButton(onClick = onClear) { Text(tr("Clear filters"), maxLines = 1, softWrap = false) }
    }
}

/** The filters in a sheet: groups of chips, "Clear filters" and a button that shows the [shown] results. */
@Composable
fun FilterSheet(shown: Int, onClear: () -> Unit, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    FitSheet(onDismissRequest = onDismiss) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 16.dp).navigationBarsPadding()) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Filters"), Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                TextButton(onClick = onClear) { Text(tr("Clear filters"), maxLines = 1, softWrap = false) }
            }
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) { content() }
            Button(onClick = onDismiss, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(tr("Show {0} results", shown), maxLines = 1, softWrap = false)
            }
        }
    }
}

/** A titled group of filter chips in a [FilterSheet]; several can be on, none means all. */
@Composable
fun <T : Any> FilterGroup(title: String, options: List<T>, chosen: Set<T>, label: (T) -> String, onChoose: (Set<T>) -> Unit) {
    Text(title, style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(top = 8.dp))
    ChipRows(spacing = 6.dp) {
        options.forEach { o -> FilterChip(selected = o in chosen, onClick = { onChoose(chosen.toggled(o)) }, label = { Text(label(o), maxLines = 1, softWrap = false) }) }
    }
}

/** Test tag of [FilterButton]. */
const val FILTER_BUTTON_TAG = "filter-button"
