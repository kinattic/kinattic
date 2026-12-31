package app.fittrack.app.shell

import app.fittrack.insights.History
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import app.fittrack.app.FitTrackApp
import app.fittrack.content.ContentLibrary
import app.fittrack.insights.Dashboard
import app.fittrack.insights.DashboardBuilder
import app.fittrack.insights.HistoryBuilder
import app.fittrack.plugin.Record
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn

/** Dashboard recomputed off the main thread whenever the store changes, and each minute so "today" rolls over. */
@Composable
internal fun dashboardState(shell: Shell): State<Dashboard> = summaryState(shell.app, 60_000, shell.lastDashboard, remember { DashboardBuilder() }::build)

/** Whole-history summary, recomputed when the store changes or the day rolls over. */
@Composable
internal fun historyState(shell: Shell): State<History> =
    summaryState(shell.app, 15 * 60_000, shell.lastHistory, remember { HistoryBuilder() }::build, first = emptyList())

/** The newest result of a summary. Its page opens with this: adding everything up again there would hold up the swipe to it. */
internal class Latest<T : Any> { var value: T? = null }

@Composable
private fun <T : Any> summaryState(app: FitTrackApp, everyMs: Long, latest: Latest<T>, build: (List<Record>, Long) -> T, first: List<Record> = app.records.live.value) =
    produceState(initialValue = remember { latest.value ?: build(first, System.currentTimeMillis()) }) {
        val ticks = flow { while (true) { emit(Unit); delay(everyMs) } }
        // Installing, deleting or setting up a device plugin changes the days it measured.
        combine(app.records.live, ticks, ContentLibrary.state, app.pluginAnswers.version) { records, _, _, _ -> build(records, System.currentTimeMillis()) }
            .flowOn(Dispatchers.Default)
            .collect { latest.value = it; value = it }
    }
