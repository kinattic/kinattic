package app.fittrack.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.UpNext
import app.fittrack.app.plugins.sportPlugins
import app.fittrack.insights.Dashboard
import app.fittrack.plugin.tr
import app.fittrack.ui.EyebrowStyle
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.HeroCard
import app.fittrack.ui.IconBadge
import app.fittrack.ui.SettingNote
import app.fittrack.ui.SettingToggle
import app.fittrack.ui.SettingsSheet

/** The first card of Home: the workout to do next with one button to start it, and the two things people log by hand. */
@Composable
internal fun NextCard(next: UpNext?, onLogFood: (() -> Unit)?, onLogActivity: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (next == null) FitCard(padding = 16.dp) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconBadge(FitIcons.Star, FitColors.Accent)
                Column(Modifier.weight(1f).padding(start = 14.dp)) {
                    Text(tr("No workout planned"), style = MaterialTheme.typography.titleMedium)
                    Text(tr("Star a workout or start a training plan, and it waits here for you."), style = MaterialTheme.typography.bodySmall)
                }
            }
        } else HeroCard(next.brush, Modifier.fillMaxWidth(), onClick = next.open) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(next.eyebrow.uppercase(), style = EyebrowStyle, color = Color.White)
                    Text(next.title, style = MaterialTheme.typography.headlineSmall, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(next.detail, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                }
                IconBadge(next.icon, Color.White)
            }
            Button(
                onClick = next.start, modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
            ) {
                Icon(FitIcons.Play, null, Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(tr("Start workout"), maxLines = 1, softWrap = false)
            }
        }
        if (onLogFood != null || onLogActivity != null) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            onLogFood?.let { LogButton(tr("Log food"), it, Modifier.weight(1f)) }
            onLogActivity?.let { LogButton(tr("Log activity"), it, Modifier.weight(1f)) }
        }
    }
}

@Composable
private fun LogButton(label: String, onClick: () -> Unit, modifier: Modifier) =
    OutlinedButton(onClick = onClick, modifier = modifier.heightIn(min = 48.dp)) { Text(label, maxLines = 1, softWrap = false) }

/** One thing to set up. [needed] ones keep the card on Home; the others are only offered while it is there. */
internal class SetupStep(val label: String, val needed: Boolean, val open: (() -> Unit)?)

/** What the card about setting up needs to know. [onOpen] opens the setting of the given name on the Food tab. */
class Setup(
    val sportsDone: Boolean,
    val hidden: Boolean,
    val sports: @Composable () -> Unit,
    val onSportsDone: () -> Unit,
    val onOpen: (setting: String) -> Unit,
    val onHide: () -> Unit,
) {
    /** The steps not done yet. One without a place to open is the choice of sports, which the card shows itself. */
    internal fun steps(d: Dashboard, food: Boolean): List<SetupStep> = listOfNotNull(
        SetupStep(tr("Choose your sports"), true, null).takeIf { !sportsDone },
        SetupStep(tr("Add your body profile"), true) { onOpen(tr("Body profile")) }.takeIf { food && d.profile == null },
        SetupStep(tr("Log a weigh-in"), true) { onOpen(tr("Weigh-in")) }.takeIf { food && d.weight == null },
        SetupStep(tr("Set a weight goal and deadline"), false) { onOpen(tr("Weight goal")) }.takeIf { food && d.weight?.goal == null },
        SetupStep(tr("Set a daily calorie goal"), true) { onOpen(tr("Daily calorie goal")) }.takeIf { food && d.calorieGoal == null },
    )
}

@Composable
internal fun SetupCard(setup: Setup, steps: List<SetupStep>) {
    var choosing by remember { mutableStateOf(false) }
    FitCard(color = FitColors.CardRaised) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Bolt, FitColors.Warning)
            Column(Modifier.weight(1f).padding(start = 14.dp)) {
                Text(tr("Finish setting up"), style = MaterialTheme.typography.titleMedium)
                Text(tr("Unlock burn estimates and goal projections"), style = MaterialTheme.typography.bodySmall)
            }
        }
        steps.forEach { s ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button, onClick = s.open ?: { choosing = true }), verticalAlignment = Alignment.CenterVertically) {
                Text("○  ${s.label}", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                Text("›", style = MaterialTheme.typography.titleMedium, color = FitColors.TextSecondary)
            }
        }
        TextButton(onClick = setup.onHide) { Text(tr("Hide this card")) }
    }
    if (choosing) SettingsSheet(tr("Your sports"), onDismiss = { choosing = false; setup.onSportsDone() }) {
        setup.sports()
        Button(onClick = { choosing = false; setup.onSportsDone() }, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)) { Text(tr("Done")) }
    }
}

/** The sports to have in the app, each a switch. */
@Composable
internal fun SportSwitches(app: FitTrackApp) {
    val off by app.pluginsOff.collectAsStateWithLifecycle()
    SettingNote(tr("Which of these do you do? The others leave the app, and you can bring them back in Settings, under Plugins."))
    sportPlugins.filter { it.id !in app.failedPlugins }.forEach { p ->
        SettingToggle(p.name, p.id !in off, detail = p.what) { on -> if (!on && app.isBusy(p.id)) app.switchPlugin(p.id, false) else app.setPluginOn(p.id, on) }
    }
}
