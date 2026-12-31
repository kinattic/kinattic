package app.fittrack.ui

import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import app.fittrack.content.ContentPack
import app.fittrack.plugin.tr

/**
 * Sends a `.fittrack` file through Android's share sheet (WhatsApp, mail, Drive...). Provided by the
 * host app; null (previews, tests) hides the share buttons.
 */
val LocalShareContent = staticCompositionLocalOf<((build: () -> ContentPack) -> Unit)?> { null }

/** The share button every shareable item uses: same icon, same behaviour. */
@Composable
fun ShareContentButton(modifier: Modifier = Modifier, tint: Color = FitColors.TextSecondary, build: () -> ContentPack) {
    val share = LocalShareContent.current ?: return
    IconButton(onClick = { share(build) }, modifier = modifier) { Icon(FitIcons.Share, contentDescription = tr("Share"), tint = tint) }
}
