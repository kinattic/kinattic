package app.fittrack.app.ui

import app.fittrack.ui.findable
import androidx.compose.material3.Switch
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import app.fittrack.ui.ThemeMode
import app.fittrack.ui.Appearance
import app.fittrack.app.AppTheme
import app.fittrack.plugin.tr

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import app.fittrack.app.AppLanguage
import app.fittrack.plugin.I18n
import app.fittrack.content.LanguagePack
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.material3.FilterChip
import app.fittrack.app.FitTrackApp
import app.fittrack.content.ContentLibrary
import app.fittrack.ui.FitCard
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.IconBadge

/** Theme, language, maps and what Home shows. */
@Composable
fun LookScreen(app: FitTrackApp, onAddFile: () -> Unit, onOpenCards: () -> Unit) = SettingsPage(tr("Look and language")) {
    item { ThemeCard() }
    item { LanguageCard(onAddFile) }
    item { MapsCard(app) }
    item { HomeCardsRow(onOpenCards) }
}

/** Light, dark or like the phone. Applies at once, also during a workout. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThemeCard() {
    val context = LocalContext.current
    FitCard {
        Text(tr("Color theme"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("Color theme")))
        Text(tr("Same as phone follows Android's dark theme setting, also when it changes during the day."), style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            ThemeMode.entries.forEach { m ->
                FilterChip(
                    selected = Appearance.mode == m,
                    onClick = { AppTheme.set(context, m) },
                    label = {
                        Text(
                            when (m) { ThemeMode.SYSTEM -> tr("Same as phone"); ThemeMode.LIGHT -> tr("Light theme"); ThemeMode.DARK -> tr("Dark theme") },
                            maxLines = 1, softWrap = false,
                        )
                    },
                )
            }
        }
    }
}

/**
 * App language: phone default, English and every language pack that is on.
 * Changing it restarts the app.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LanguageCard(onAddFile: () -> Unit) {
    val context = LocalContext.current
    var pending by remember { mutableStateOf<I18n.Choice?>(null) }
    val packs by ContentLibrary.state.collectAsStateWithLifecycle()
    // English plus every language pack that is on (Spanish and German ship as packs), also ones added since the app started.
    val choices = remember(packs) {
        val added = runCatching { LanguagePack.section.items }.getOrDefault(emptyList())
            .filter { it.tag != I18n.Language.EN.tag }.map { I18n.Choice(it.tag, it.name) }.sortedBy { it.name.lowercase() }
        listOf(I18n.Choice("", tr("Phone default")), I18n.Choice(I18n.Language.EN.tag, I18n.Language.EN.nativeName)) + added
    }
    FitCard {
        Text(tr("App language"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.findable(tr("App language")))
        Text(
            tr("Menus, exercise guides, foods and voice coaching use this language. Names you typed yourself stay as they are."),
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
            choices.forEach { c ->
                FilterChip(
                    selected = I18n.chosenTag == c.tag,
                    onClick = { if (c.tag != I18n.chosenTag) pending = c },
                    label = { Text(c.name, maxLines = 1, softWrap = false) },
                )
            }
        }
        Text(
            tr("More languages come as language pack files (.fittrack). Open one from your files or a chat, or add it here. Phrases a pack leaves out show in English."),
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(top = 8.dp),
        )
        TextButton(onClick = onAddFile, contentPadding = PaddingValues(0.dp)) { Text(tr("Add a language pack")) }
    }
    pending?.let { c ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text(tr("Change language?")) },
            text = { Text(tr("The app restarts to switch language. Nothing is lost, but a ride, run or workout in progress stops.")) },
            confirmButton = { TextButton(onClick = { AppLanguage.change(context, c.tag) }) { Text(tr("Restart")) } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text(tr("Cancel")) } },
        )
    }
}

/** The switch for street maps, with what the map server gets to know. */
@Composable
private fun MapsCard(app: FitTrackApp) {
    val on by app.streetMaps.on.collectAsStateWithLifecycle()
    FitCard(padding = 16.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(FitIcons.Route, FitColors.Running)
            Text(tr("Street maps"), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(horizontal = 12.dp).findable(tr("Street maps")))
            Switch(checked = on, onCheckedChange = app.streetMaps::set, modifier = Modifier.semantics { contentDescription = tr("Street maps") })
        }
        Text(
            tr("Shows your GPS routes on a map, with a button on the map to switch to satellite pictures. The maps come over the internet from OpenFreeMap (streets) and EOX (satellite): they see which area you look at, but get no route, name or other data. Off, the route is drawn on the phone alone."),
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
