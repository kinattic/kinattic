package app.fittrack.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.contentColorFor
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.takeOrElse
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect

/**
 * A bottom sheet that also works on the cover screen of a folded Flip.
 *
 * On the cover a sheet in its own window can end up out of sight (the window takes the size
 * of the main screen) while it still catches every touch: the app looks frozen until back is
 * pressed. So in cover mode the sheet is drawn as a full page inside the app's own window,
 * with what it holds on top and the buttons [content] puts last at the bottom of the glass.
 * Back closes it, as on the phone.
 *
 * Everywhere else it is the usual sheet, fully open, closed by dragging it down, tapping
 * outside or back.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FitSheet(onDismissRequest: () -> Unit, containerColor: Color = FitColors.Card, content: @Composable ColumnScope.() -> Unit) {
    val host = LocalCoverPages.current
    if (LocalCoverScreen.current && host != null) {
        CoverPage(host, onDismissRequest, containerColor, content)
        return
    }
    ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = containerColor,
        content = content,
    )
}

/** One page drawn over the whole cover window. */
internal class CoverPageEntry(val content: @Composable () -> Unit)

/** The pages open on the cover, last on top. Null outside cover mode. */
internal val LocalCoverPages = staticCompositionLocalOf<SnapshotStateList<CoverPageEntry>?> { null }

/** Gives [content] a place for cover pages and draws them over it. */
@Composable
internal fun CoverPageHost(content: @Composable () -> Unit) {
    val pages = remember { mutableStateListOf<CoverPageEntry>() }
    CompositionLocalProvider(LocalCoverPages provides pages) {
        Box(Modifier.fillMaxSize()) {
            content()
            pages.forEach { it.content() }
        }
    }
}

@Composable
private fun CoverPage(host: SnapshotStateList<CoverPageEntry>, onDismiss: () -> Unit, color: Color, content: @Composable ColumnScope.() -> Unit) {
    val dismiss by rememberUpdatedState(onDismiss)
    val body by rememberUpdatedState(content)
    val entry = remember {
        CoverPageEntry {
            BackHandler { dismiss() }
            // The page sits straight under the theme, outside any Surface, so it must set the text colour
            // itself (as a sheet's own Surface does on the phone), or plain text comes out black.
            val textColor = MaterialTheme.colorScheme.contentColorFor(color).takeOrElse { FitColors.TextPrimary }
            CompositionLocalProvider(LocalContentColor provides textColor) {
            Column(
                Modifier.fillMaxSize().testTag(COVER_PAGE_TAG).background(color)
                    // Touches stop here: nothing under the page reacts.
                    .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
                    .safeDrawingPadding().padding(top = 12.dp),
            ) { body() }
            }
        }
    }
    // Only while its page is in sight: a tab next door is stopped, and its sheet must not show over this one.
    LifecycleStartEffect(host, entry) {
        host.add(entry)
        onStopOrDispose { host.remove(entry) }
    }
}

/** Test tag of a sheet drawn as a page on the cover screen. */
const val COVER_PAGE_TAG = "cover-page"
