package app.fittrack.planner.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.planner.Horizon
import app.fittrack.planner.Plan
import app.fittrack.planner.PromptEntry
import app.fittrack.planner.PromptOutcome
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.I18n
import app.fittrack.plugin.tr
import app.fittrack.ui.DeleteRowButton
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.rememberInViewState
import app.fittrack.ui.staysAtTop
import app.fittrack.ui.staysInViewWithin
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import androidx.compose.foundation.layout.ColumnScope

/**
 * "Recent prompts": the last 20 requests, failed ones too, collapsed to one line until tapped.
 * Tapping a prompt puts its text and horizon back in the request box.
 */
@Composable
internal fun RecentPrompts(controller: PlannerController, plans: List<Plan>, onUse: (String, Horizon) -> Unit, onOpen: (String) -> Unit) {
    val prompts by controller.prompts.collectAsStateWithLifecycle()
    if (prompts.isEmpty()) return
    var open by rememberSaveable { mutableStateOf(false) }
    val failed = prompts.count { it.outcome == PromptOutcome.FAILED }

    val summary = if (failed > 0) tr("{0} saved · {1} failed", prompts.size, failed) else tr("{0} saved", prompts.size)
    FoldingCard(tr("Recent prompts"), summary, showLabel = tr("Show"), open = open, onOpen = { open = it }) {
        Text(tr("Tap one to put it back in the request box."), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
        prompts.forEach { p ->
            PromptRow(p, plan = p.planId?.let { id -> plans.firstOrNull { it.id == id } }, onUse = { onUse(p.text, p.horizon) }, onOpen = onOpen,
                onDelete = { controller.deletePrompt(p.id) })
        }
    }
}

/**
 * A card of the Assistant page that opens and closes by its title: [summary] under the title, and
 * [content] while [open]. The icon says [showLabel] to screen readers while it is closed.
 */
@Composable
internal fun FoldingCard(title: String, summary: String, showLabel: String, open: Boolean, onOpen: (Boolean) -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val inView = rememberInViewState()
    FitCard(Modifier.staysInViewWithin(inView), padding = 16.dp) {
        Row(Modifier.staysAtTop(inView).fillMaxWidth().clickable { if (open) inView.collapse { onOpen(false) } else onOpen(true) }, verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(summary, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
            }
            Icon(if (open) FitIcons.ChevronUp else FitIcons.ChevronDown, contentDescription = if (open) tr("Hide") else showLabel, tint = FitColors.TextSecondary)
        }
        if (open) content()
    }
}

@Composable
private fun PromptRow(p: PromptEntry, plan: Plan?, onUse: () -> Unit, onOpen: (String) -> Unit, onDelete: () -> Unit) {
    val (label, color) = when (p.outcome) {
        PromptOutcome.DONE -> tr("Answered") to FitColors.Planner
        PromptOutcome.FAILED -> tr("Failed") to FitColors.Warning
        PromptOutcome.CANCELLED -> tr("Cancelled") to FitColors.TextSecondary
        PromptOutcome.WAITING -> tr("Waiting for reply") to FitColors.TextSecondary
    }
    Row(Modifier.fillMaxWidth().clickable(onClick = onUse).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(p.text.ifBlank { tr("(no request text)") }, style = MaterialTheme.typography.bodyMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text("${p.horizon.label} · ${time(p.epochMs)} · $label", style = MaterialTheme.typography.labelSmall, color = color, maxLines = 1, softWrap = false)
            if (p.files.isNotEmpty()) {
                Text(tr("With {0} (files are not kept, attach them again)", p.files.joinToString()), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            p.message?.takeIf { p.outcome == PromptOutcome.FAILED }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        if (plan != null) TextButton(onClick = { onOpen(plan.id) }) { Text(tr("Open"), maxLines = 1, softWrap = false) }
        DeleteRowButton(onDelete)
    }
}

private fun time(epochMs: Long): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.SHORT).withLocale(I18n.locale).format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()))
