package app.fittrack.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp

/**
 * Leads from a search result to the setting itself. The page it is on opens the right part
 * ([OnSettingWanted]), scrolls ([ScrollToWanted]) and the setting lights up ([findable]).
 */
@Stable
class SettingFinder {
    /** A setting to show: its [label], and the id of the plugin whose page has it (empty for the app's own pages). */
    class Wanted(val owner: String, val label: String) {
        internal var taken = false
        /** It is on screen. */
        var found = false
            internal set
    }

    var wanted by mutableStateOf<Wanted?>(null)
        private set

    /** What to do once the sheet that is about to open is closed again. */
    private var wayBack: (() -> Unit)? = null

    fun find(owner: String, label: String) { wayBack = null; wanted = Wanted(owner, label) }

    /** Opens the settings of [owner] as a whole. If they are a sheet, [onClosed] runs when it is closed. */
    fun openSettings(owner: String, onClosed: () -> Unit) { wayBack = onClosed; wanted = Wanted(owner, "") }

    internal fun takeWayBack(): (() -> Unit)? = wayBack.also { wayBack = null }

    /** [w] had its time on screen, or the page has no such setting. */
    fun done(w: Wanted) { if (wanted === w) { wanted = null; wayBack = null } }
}

val LocalSettingFinder = staticCompositionLocalOf { SettingFinder() }

/** Runs [open] when a setting of one of [owners] is looked for: opens the sheet or the part of the page it is on. */
@Composable
fun OnSettingWanted(vararg owners: String, open: () -> Unit) {
    val wanted = LocalSettingFinder.current.wanted
    LaunchedEffect(wanted) {
        // With few tabs the same page can be drawn twice, side by side: only the first one answers.
        if (wanted != null && wanted.owner in owners && !wanted.taken) {
            wanted.taken = true
            // Nothing on the page to scroll to.
            if (wanted.label.isEmpty()) wanted.found = true
            open()
        }
    }
}

/** Scrolls a list whose items hold settings themselves until the wanted one of [owner] is drawn. */
@Composable
fun ScrollToWanted(owner: String, list: LazyListState) {
    val wanted = LocalSettingFinder.current.wanted
    LaunchedEffect(wanted) {
        if (wanted == null || wanted.owner != owner) return@LaunchedEffect
        repeat(3) { withFrameNanos {} }
        var next = 0
        while (!wanted.found && next < list.layoutInfo.totalItemsCount) {
            list.scrollToItem(next)
            repeat(2) { withFrameNanos {} }
            next = maxOf(next, list.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0) + 1
        }
        if (!wanted.found) list.scrollToItem(0)
    }
}

/** Marks what shows the setting called [label], so a search can scroll to it and light it up. */
fun Modifier.findable(label: String): Modifier = composed {
    val wanted = LocalSettingFinder.current.wanted?.takeIf { it.label == label }
    val requester = remember { BringIntoViewRequester() }
    LaunchedEffect(wanted) {
        if (wanted != null) {
            wanted.found = true
            withFrameNanos {}
            requester.bringIntoView()
        }
    }
    val light by animateColorAsState(if (wanted != null) FitColors.Accent.copy(alpha = 0.35f) else Color.Transparent, tween(400), label = "found")
    bringIntoViewRequester(requester).background(light, RoundedCornerShape(8.dp)).then(if (wanted != null) Modifier.testTag(FOUND_TAG) else Modifier)
}

/** Tags the setting that is lit, for tests. */
const val FOUND_TAG = "found setting"
