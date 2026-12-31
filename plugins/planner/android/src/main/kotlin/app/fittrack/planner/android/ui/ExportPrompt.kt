package app.fittrack.planner.android.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import app.fittrack.planner.Horizon
import app.fittrack.planner.android.PlannerController
import app.fittrack.plugin.tr
import app.fittrack.ui.FitIcons
import kotlinx.coroutines.launch

/**
 * For when the provider is offline: the whole request (instructions, formats and the picked
 * information, as JSON) goes to the clipboard or the share sheet, to paste into any AI chat.
 */
@Composable
internal fun ExportPrompt(controller: PlannerController, text: String, horizon: Horizon) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // One row in every language: each button takes half and keeps its label on one line.
    val pad = PaddingValues(horizontal = 10.dp, vertical = 8.dp)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(modifier = Modifier.weight(1f), contentPadding = pad, onClick = {
            scope.launch {
                val prompt = controller.exportPrompt(text, horizon)
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText(tr("Assistant prompt"), prompt))
                Toast.makeText(context, tr("Prompt copied. Paste it into any AI chat."), Toast.LENGTH_SHORT).show()
            }
        }) { Text(tr("Copy prompt"), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis) }
        OutlinedButton(modifier = Modifier.weight(1f), contentPadding = pad, onClick = {
            scope.launch {
                val prompt = controller.exportPrompt(text, horizon)
                val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, prompt)
                runCatching { context.startActivity(Intent.createChooser(send, tr("Send the prompt to"))) }
            }
        }) {
            Icon(FitIcons.Share, contentDescription = null, modifier = Modifier.size(18.dp).padding(end = 4.dp))
            Text(tr("Share prompt"), maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
        }
    }
}
