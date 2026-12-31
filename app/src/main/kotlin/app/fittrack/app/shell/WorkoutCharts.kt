package app.fittrack.app.shell

import app.fittrack.plugin.TrackPoint
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.fittrack.app.FitTrackApp
import app.fittrack.app.WorkoutTimelines
import app.fittrack.app.prefsSettings
import app.fittrack.app.ui.WorkoutChartsScreen
import app.fittrack.app.ui.InstalledPlugin
import app.fittrack.app.ui.PluginResults
import app.fittrack.plugin.tr
import app.fittrack.pluginkit.BandReplay
import app.fittrack.pluginkit.InstalledPlugins
import app.fittrack.pluginkit.SportPlugin
import app.fittrack.pluginkit.savedResults
import app.fittrack.insights.WorkoutTimeline
import app.fittrack.insights.Records
import app.fittrack.plugin.Provenance
import app.fittrack.plugin.Record
import app.fittrack.plugin.SessionRecord
import app.fittrack.ui.WorkoutDetails
import app.fittrack.ui.maxHeartRate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Values the person switched off in the charts of a workout. */
private const val CHART_PREFS = "app.charts"
/** Not "hidden", which may hold what earlier versions hid on their own: every measurement starts visible. */
private const val KEY_HIDDEN_LANES = "hiddenLanes"
/** Not "together", which was on for everybody at first: every sport starts with a chart per value. */
private const val KEY_TOGETHER = "oneChart"

/** The page of a finished workout of any sport, with what the sport adds to it. */
@Composable
internal fun FinishedWorkout(shell: Shell, id: String, finished: Boolean = false, onClose: () -> Unit) = WorkoutCharts(
    shell.app, id, onExport = shell::share,
    details = { s, all -> shell.workoutDetails(s, all) },
    onDone = onClose.takeIf { finished },
    onDelete = { shell.deleteWorkout(it); onClose() },
)

/** The page of one workout. Read again when the store changes, as a band sync can add heart rate. */
@Composable
internal fun WorkoutCharts(
    app: FitTrackApp, id: String, onExport: ((SessionRecord, List<TrackPoint>) -> Unit)? = null,
    /** What the sport adds, from the session and all records. */
    details: @Composable (SessionRecord, List<Record>) -> WorkoutDetails? = { _, _ -> null },
    onDone: (() -> Unit)? = null,
    onDelete: (SessionRecord) -> Unit,
) {
    val timelines = remember { WorkoutTimelines(app) }
    val records by app.records.live.collectAsStateWithLifecycle()
    // A workout that is updated (by a sync, or with the band's heart rate) keeps the part before the "~".
    val session = remember(records, id) {
        val sessions = records.filterIsInstance<SessionRecord>()
        sessions.firstOrNull { it.id == id } ?: sessions.firstOrNull { it.id.substringBefore('~') == id.substringBefore('~') }
    } ?: return
    val added = details(session, records) ?: remember { WorkoutDetails() }
    val timeline by produceState<WorkoutTimeline?>(null, session, records, added.version) {
        value = withContext(Dispatchers.Default) { timelines.load(session, records) }
    }
    val route by produceState(emptyList<TrackPoint>(), session, records, added.version) {
        value = withContext(Dispatchers.Default) { timelines.route(session, records) }
    }
    val settings = remember { prefsSettings(app, CHART_PREFS) }
    var hidden by remember { mutableStateOf(settings.getString(KEY_HIDDEN_LANES)?.split('\n')?.filter { it.isNotBlank() }?.toSet().orEmpty()) }
    var together by remember { mutableStateOf(settings.getString(KEY_TOGETHER) == "true") }
    val sport = remember(session) { InstalledPlugins.sports.items.firstOrNull { it.provenanceId == session.provenance.pluginId } }
    val results = remember(session, sport) { sport?.savedResults(session).orEmpty() }
    WorkoutChartsScreen(
        session, timeline,
        hidden, onHiddenChange = { hidden = it; settings.putString(KEY_HIDDEN_LANES, it.joinToString("\n")) },
        together, onTogetherChange = { together = it; settings.putString(KEY_TOGETHER, it.toString()) },
        onDelete = { onDelete(session) },
        details = added,
        miles = remember(session) { timelines.miles(session) },
        maxHr = remember(records) { maxHeartRate(records) },
        onDone = onDone,
        route = route,
        onShareRoute = onExport?.let { { it(session, route) } },
        results = if (sport != null && results.isNotEmpty()) ({
            PluginResults(sport, results, InstalledPlugin(sport, null).color)
            bandNote(sport, session)?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }) else null,
        bandWorkouts = remember(session, records) {
            if (session.provenance.deviceKind == Provenance.KIND_AGGREGATOR) emptyList() else Records.shownOnce(Records.bandCopies(session, records))
        },
    )
}

/** Where the movement of a session played without the phone comes from. */
private fun bandNote(sport: SportPlugin, s: SessionRecord): String? = when (s.tags[BandReplay.FROM_TAG]) {
    BandReplay.From.GPS.name -> tr("Distance and speed come from your band's GPS.")
    BandReplay.From.SPEED.name -> tr("Distance and speed come from the workout on your band.")
    BandReplay.From.STEPS.name -> tr("Distance and speed come from the steps your band saved. Start an outdoor run on the band next time, and they come from its GPS.")
    else -> if (BandReplay.concerns(sport, s)) tr("Played without the phone. This is updated once your band has synced its recording.") else null
}
