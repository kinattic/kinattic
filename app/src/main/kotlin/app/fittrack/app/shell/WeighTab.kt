package app.fittrack.app.shell

import app.fittrack.ui.keepsSwipes
import androidx.compose.runtime.LaunchedEffect
import app.fittrack.ui.LocalSettingFinder
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.plugins.BuiltInPlugin
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.InstalledPluginScreen

private class ScaleChoice(val id: String, val name: String, val paired: Boolean, val page: @Composable () -> Unit)

/** The page of the person's scale, whichever plugin it belongs to. With several plugins on, the one with a paired scale comes first. */
@Composable
internal fun WeighTab(shell: Shell, installed: List<InstalledPlugin>, off: Set<String>, onOpenGuide: (doc: String) -> Unit) {
    val app = shell.app
    val devices by app.installedDevices.devices.collectAsStateWithLifecycle()
    val scales = app.weighInPlugins.filter { it.manifest.id !in off }.mapNotNull { p ->
        val paired by p.pairedScale.collectAsStateWithLifecycle()
        BuiltInPlugin[p.manifest.id]?.let { b -> ScaleChoice(b.id, b.name, paired != null) { b.page?.invoke(rememberUiHost(shell, b.id)) } }
    } + installed.filter { it.device?.isScale == true }.map { p -> ScaleChoice(p.id, p.label, p.device!!.id in devices) { InstalledPluginScreen(app, p.id, onOpenGuide) } }

    var picked by rememberSaveable { mutableStateOf<String?>(null) }
    val wanted = LocalSettingFinder.current.wanted?.owner
    LaunchedEffect(wanted) { if (scales.any { it.id == wanted }) picked = wanted }
    val shown = scales.firstOrNull { it.id == picked } ?: scales.firstOrNull { it.paired } ?: scales.firstOrNull() ?: return
    Column {
        if (scales.size > 1) Row(Modifier.fillMaxWidth().keepsSwipes().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            scales.forEach { s -> FilterChip(selected = s.id == shown.id, onClick = { picked = s.id }, label = { Text(s.name, maxLines = 1) }) }
        }
        key(shown.id) { shown.page() }
    }
}
