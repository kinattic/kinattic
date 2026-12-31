package app.fittrack.app.ui

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import app.fittrack.app.plugins.guarded
import app.fittrack.shared.formatDuration
import androidx.compose.runtime.remember
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.plugin.OngoingActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.Tab
import app.fittrack.plugin.tr
import app.fittrack.ui.FitColors
import app.fittrack.ui.LocalCoverScreen
import kotlinx.coroutines.delay

/**
 * Above the bottom bar on every page while a workout goes on somewhere else in the app: what it is,
 * its time, and one tap back to it. A workout whose own page is on screen ([showing]: a tab's name or
 * an installed plugin's id) is left out.
 */
@Composable
internal fun OngoingBar(app: FitTrackApp, showing: String?, onOpenTab: (Tab) -> Unit, onOpenPlugin: (String) -> Unit) {
    val sport by app.liveSports.active.collectAsStateWithLifecycle()
    Column {
        BuiltInPlugin.all.forEach { p ->
            val tab = p.tab ?: return@forEach
            val plugin = app.plugin(p.id) ?: return@forEach
            val ongoing by remember(plugin) { if (p.id in app.failedPlugins) nothing else plugin.guarded("ongoing", nothing) { ongoing } }.collectAsStateWithLifecycle()
            if (showing != tab.name) ongoing?.let { OngoingRow(p.icon, p.color, it.title, secondsOf(it), it.paused) { onOpenTab(tab) } }
        }
        sport?.let { s ->
            val id = s.plugin.provenanceId
            if (showing != id) {
                val look = InstalledPlugin(s.plugin, null)
                OngoingRow(look.icon, look.color, look.label, s.seconds, s.paused) { onOpenPlugin(id) }
            }
        }
    }
}

private val nothing: StateFlow<OngoingActivity?> = MutableStateFlow(null)

/** A gym session reports changes only, not every second, so its clock runs here. */
@Composable
private fun secondsOf(a: OngoingActivity): Long {
    val since = a.sinceEpochMs ?: return a.seconds
    fun elapsed() = ((System.currentTimeMillis() - since) / 1000).coerceAtLeast(0)
    val seconds by produceState(elapsed(), since) { while (true) { value = elapsed(); delay(1000) } }
    return seconds
}

@Composable
private fun OngoingRow(icon: ImageVector, color: Color, title: String, seconds: Long, paused: Boolean, onOpen: () -> Unit) {
    val compact = LocalCoverScreen.current
    Row(
        Modifier.padding(horizontal = 12.dp, vertical = if (compact) 2.dp else 4.dp).fillMaxWidth()
            .clip(RoundedCornerShape(16.dp)).background(FitColors.CardRaised)
            .clickable(role = Role.Button, onClickLabel = tr("Back to the workout"), onClick = onOpen)
            .padding(horizontal = 14.dp, vertical = if (compact) 6.dp else 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(22.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (!compact) Text(if (paused) tr("Paused") else tr("In progress"), style = MaterialTheme.typography.bodySmall, color = if (paused) FitColors.Warning else FitColors.TextSecondary)
        }
        Text(formatDuration(seconds), style = MaterialTheme.typography.titleLarge, color = if (paused) FitColors.Warning else color)
    }
}
