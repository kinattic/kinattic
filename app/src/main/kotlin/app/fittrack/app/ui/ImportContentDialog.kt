package app.fittrack.app.ui

import android.util.Log
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import app.fittrack.app.Tab
import app.fittrack.content.ContentException
import app.fittrack.content.ContentLibrary
import app.fittrack.content.ContentPack
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.CheckProgress
import app.fittrack.pluginkit.ConformanceReport
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.PluginConformance
import app.fittrack.pluginkit.isPlugin
import app.fittrack.app.AppLanguage
import app.fittrack.content.LanguagePack
import app.fittrack.plugin.I18n
import app.fittrack.pluginkit.LanguageConformance
import app.fittrack.pluginkit.isLanguagePack
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.fittrack.ui.FitColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private class Preview(val pack: ContentPack, val sections: List<SectionInfo>, val standing: ContentLibrary.Standing, /** Set for a plugin. */ val report: ConformanceReport?)

/**
 * Shows what is inside an opened `.fittrack` file and adds it when the user agrees. Nothing is
 * changed before that, and files the app cannot use only get an explanation. From the first moment to
 * the last something is on screen: reading, checking (plugins are tried out, which takes a while),
 * installing, and for a plugin that it is there now.
 *
 * @param onAdded called with the tab where the new content shows up.
 * @param onOpenPlugin called with the id of a plugin just installed, to show its page.
 */
@Composable
fun ImportContentDialog(load: () -> ContentPack, onAdded: (Tab?) -> Unit, onDismiss: () -> Unit, onOpenPlugin: (String) -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var opened by remember { mutableStateOf<ContentPack?>(null) }
    var checking by remember { mutableStateOf<CheckProgress?>(null) }
    var installing by remember { mutableStateOf(false) }
    var installed by remember { mutableStateOf<ContentPack?>(null) }
    val result by produceState<Result<Preview>?>(null) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                val pack = load().also { opened = it }
                if (pack.isPlugin) return@runCatching Preview(pack, emptyList(), ContentLibrary.standing(pack), PluginConformance.check(pack) { checking = it })
                // Language packs are checked like plugins; a broken one must explain itself, not look empty.
                val report = if (pack.isLanguagePack) LanguageConformance.check(pack) else null
                val sections = sectionInfos.filter { it.usable(pack) > 0 }
                if (sections.isEmpty() && report?.passed != false) throw ContentException(tr("There is nothing in this file that this version of KinAttic can use."))
                Preview(pack, sections, ContentLibrary.standing(pack), report)
            }
        }
    }
    var switchTo by remember { mutableStateOf<LanguagePack?>(null) }
    switchTo?.let { lang ->
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr("Switch to {0}?", lang.name)) },
            text = { Text(tr("The app restarts to switch language. Nothing is lost, but a ride, run or workout in progress stops.")) },
            confirmButton = { TextButton(onClick = { AppLanguage.change(context, lang.tag) }) { Text(tr("Restart")) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Later")) } },
        )
        return
    }
    installed?.let { pack ->
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr("{0} is installed", pack.text(pack.name))) },
            text = { Text(tr("You can open it now. The cog on its page has its Home card and other settings.")) },
            confirmButton = { TextButton(onClick = { onDismiss(); onOpenPlugin(InstalledPlugins.provenanceId(pack.id)) }) { Text(tr("Open")) } },
            dismissButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
        )
        return
    }
    if (installing) { Working(opened, tr("Installing…"), null) {}; return }
    val r = result
    if (r == null) {
        val c = checking
        if (c == null) Working(opened, tr("Opening the file…"), null, onDismiss)
        else Working(opened, tr("Checking {0} of {1}: {2}", c.done + 1, c.of, c.title), c.done.toFloat() / c.of, onDismiss)
        return
    }
    val preview = r.getOrNull()
    if (preview == null) {
        AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(tr("Could not open the file")) },
            text = { Text((r.exceptionOrNull() as? ContentException)?.message ?: tr("This content file is damaged or incomplete.")) },
            confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
        )
        return
    }
    val pack = preview.pack
    if (preview.report?.passed == false) { RefusedPlugin(pack, preview.report, onDismiss); return }
    val older = preview.standing == ContentLibrary.Standing.OLDER
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pack.text(pack.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (pack.description.isNotBlank()) Text(pack.text(pack.description))
                preview.sections.forEach { s ->
                    val names = s.names(pack)
                    Column {
                        Text(s.title, style = MaterialTheme.typography.titleSmall, color = s.color)
                        Text(
                            names.take(SHOWN).joinToString() + if (names.size > SHOWN) " " + tr("and {0} more", names.size - SHOWN) else "",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                }
                preview.report?.takeIf { pack.isLanguagePack }?.let { r ->
                    r.advice.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary) }
                    Text(tr("Passed all {0} checks", r.checks.size), style = MaterialTheme.typography.bodyMedium, color = FitColors.Nutrition)
                }
                preview.report?.takeIf { pack.isPlugin }?.let { r ->
                    Column {
                        Text(pluginKind(pack), style = MaterialTheme.typography.titleSmall, color = FitColors.Accent)
                        InstalledPlugins.devices.read(pack).firstOrNull()?.let { d ->
                            if (d.spec.models.isNotEmpty()) Text(d.spec.models.joinToString { pack.text(it) }, style = MaterialTheme.typography.bodyMedium)
                            d.spec.effect?.let { Text(pack.text(it.explanation), style = MaterialTheme.typography.bodyMedium) }
                        }
                    }
                    Column {
                        Text(tr("What it gets"), style = MaterialTheme.typography.titleSmall, color = FitColors.Accent)
                        pluginReach(pack).forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
                    }
                    Text(tr("Passed all {0} checks", r.checks.size), style = MaterialTheme.typography.bodyMedium, color = FitColors.Nutrition)
                }
                when (preview.standing) {
                    ContentLibrary.Standing.NEW -> null
                    ContentLibrary.Standing.UPDATE -> tr("This replaces the version you have.")
                    ContentLibrary.Standing.SAME -> tr("You already have this. Adding it again brings back anything you removed from it.")
                    ContentLibrary.Standing.OLDER -> tr("You already have a newer version of this pack.")
                }?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.Warning) }
                Credits(pack)
            }
        },
        confirmButton = {
            if (!older) TextButton(onClick = {
                installing = true
                // Named, as the scope of a composable does not promise the main thread after the work, and a toast needs it.
                scope.launch(Dispatchers.Main) {
                    // Finished even when the dialog goes away: half an installation is worse than one nobody waited for.
                    val added = withContext(Dispatchers.IO + NonCancellable) { runCatching { ContentLibrary.install(pack) } }
                    added.exceptionOrNull()?.let { if (it !is ContentException) Log.e("ImportContent", "could not install ${pack.id}", it) }
                    installing = false
                    added.onSuccess { onAdded(preview.sections.firstOrNull()?.tab) }
                    // A new language is only useful once chosen, so offer it straight away.
                    val language = LanguagePack.section.read(pack).firstOrNull()?.takeIf { added.isSuccess && it.tag != I18n.activeTag }
                    when {
                        language != null -> switchTo = language
                        added.isSuccess && pack.isPlugin -> installed = pack
                        else -> {
                            val message = if (added.isSuccess) tr("Added \"{0}\"", pack.text(pack.name)) else (added.exceptionOrNull() as? ContentException)?.message ?: tr("Could not save the content on this phone.")
                            Toast.makeText(context, message, Toast.LENGTH_LONG).show()
                            onDismiss()
                        }
                    }
                }
            }) { Text(if (preview.report != null) tr("Install") else tr("Add")) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(if (older) tr("Close") else tr("Cancel")) } },
    )
}

/** What the app is busy with. [progress] is null when nobody knows how long it takes. A tap beside it does not close it, back does. */
@Composable
private fun Working(pack: ContentPack?, what: String, progress: Float?, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(pack?.let { it.text(it.name) } ?: tr("Content file")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                val bar = Modifier.fillMaxWidth()
                if (progress == null) LinearProgressIndicator(bar) else LinearProgressIndicator(progress = { progress }, modifier = bar)
                // Always room for two lines, so the dialog does not jump from one rule to the next.
                Text(what, style = MaterialTheme.typography.bodyMedium, minLines = 2)
            }
        },
        confirmButton = {},
    )
}

/** Why a plugin was not installed, rule by rule, with the details its author needs. */
@Composable
private fun RefusedPlugin(pack: ContentPack, report: ConformanceReport, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(pack.text(pack.name)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(if (pack.isLanguagePack) tr("This language pack did not pass the checks, so it was not installed.") else tr("This plugin did not pass the checks, so it was not installed."))
                report.failed.forEach { c ->
                    Column {
                        Text("✕ " + c.title, style = MaterialTheme.typography.titleSmall, color = FitColors.Warning)
                        c.problems.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(tr("Close")) } },
    )
}

private const val SHOWN = 6

/** Who made a pack and under which license, when it says so. */
@Composable
fun Credits(pack: ContentPack) {
    val lines = listOfNotNull(
        pack.author.takeIf { it.isNotBlank() }?.let { tr("By {0}", it) },
        listOf(pack.license, pack.licenseUrl).filter { it.isNotBlank() }.joinToString(" · ").takeIf { it.isNotBlank() }?.let { tr("License: {0}", it) },
        pack.attribution.takeIf { it.isNotBlank() },
    )
    if (lines.isNotEmpty()) Text(lines.joinToString("\n"), style = MaterialTheme.typography.bodySmall, color = FitColors.TextSecondary)
}

/** What an installed plugin can see and do, in the words the install page shows. Built from the file, so it always matches what the app gives it. */
internal fun pluginReach(pack: ContentPack): List<String> {
    val lines = ArrayList<String>()
    InstalledPlugins.sports.read(pack).firstOrNull()?.let {
        lines += tr("Your weight, and the time, heart rate and answers of its own workouts, to work out calories")
        lines += tr("Saves its workouts to your history")
    }
    InstalledPlugins.devices.read(pack).firstOrNull()?.let { d ->
        lines += tr("Connects only to the Bluetooth device you pick")
        val code = d.spec.code
        if (d.isWatch) {
            if (code?.script.orEmpty().any { "device.person" in it }) lines += tr("Your body profile (height, weight, birth year and sex), to set up the watch")
            lines += tr("Saves workouts, days and nights from the watch to your history")
        } else if (d.isController) {
            lines += tr("Its buttons act on the workout going on")
        } else {
            lines += tr("Saves its readings to your history")
            if (d.spec.effect != null) lines += tr("Your weight, to work out what its readings change in your calories")
        }
        if (code?.gives.orEmpty().isNotEmpty()) lines += tr("Sends live values to the workout going on")
    }
    lines += tr("It cannot use the internet, your files or what other plugins recorded.")
    return lines
}

