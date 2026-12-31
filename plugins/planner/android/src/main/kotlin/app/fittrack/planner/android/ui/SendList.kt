package app.fittrack.planner.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.planner.android.InfoChoice
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.tr
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.ReorderableColumn

/**
 * "What to send": every piece of information the plugins that are on can attach to a request.
 * The person switches each one on or off and holds and drags to change the order; the AI reads
 * them top to bottom. Collapsed it is one line with the count and the size.
 */
@Composable
internal fun SendList(controller: PlannerController) {
    val items by controller.info.collectAsStateWithLifecycle()
    LaunchedEffect(Unit) { controller.refreshInfo() }
    if (items.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    val sent = items.filter { it.on && !it.empty }

    val summary = tr("{0} of {1} items · about {2} tokens", sent.size, items.size, sent.sumOf { it.tokens })
    FoldingCard(tr("What to send"), summary, showLabel = tr("Choose"), open = open, onOpen = { open = it }) {
        Text(
            tr("Hold and drag to change the order: the AI reads them top to bottom. Tap one to see exactly what is sent."),
            style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary,
        )
        ReorderableColumn(items, id = { it.info.id }, onMove = controller::moveInfo) { item, dragging ->
            InfoRow(item, dragging, onToggle = { controller.setInfoOn(item.info.id, it) })
        }
    }
}

@Composable
private fun InfoRow(item: InfoChoice, dragging: Boolean, onToggle: (Boolean) -> Unit) {
    var preview by remember(item.info.id) { mutableStateOf(false) }
    Surface(
        color = if (dragging) FitColors.Planner.copy(alpha = 0.22f) else FitColors.CardRaised,
        shape = RoundedCornerShape(16.dp),
        shadowElevation = if (dragging) 8.dp else 0.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.clickable(enabled = !item.empty) { preview = !preview }.padding(vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(FitIcons.DragHandle, contentDescription = null, tint = FitColors.TextSecondary, modifier = Modifier.size(20.dp))
                Column(Modifier.weight(1f).padding(horizontal = 10.dp).alpha(if (item.on && !item.empty) 1f else 0.5f)) {
                    Text(item.info.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(item.info.description, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        if (item.empty) tr("Nothing recorded yet") else tr("about {0} tokens", item.tokens),
                        style = MaterialTheme.typography.labelSmall, color = FitColors.TextSecondary,
                    )
                }
                Switch(
                    checked = item.on && !item.empty, onCheckedChange = onToggle, enabled = !item.empty,
                    colors = SwitchDefaults.colors(checkedTrackColor = FitColors.Planner),
                )
            }
            if (preview && !item.empty) {
                Text(
                    item.text, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall,
                    color = FitColors.TextSecondary, maxLines = 14, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = 30.dp, top = 6.dp, end = 8.dp),
                )
            }
        }
    }
}
