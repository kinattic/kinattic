package app.fittrack.smarttrainer.android.ui

import app.fittrack.smarttrainer.android.WorkoutLibrary
import app.fittrack.smarttrainer.android.SmartTrainerPlugin
import android.content.Context
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.edit
import app.fittrack.smarttrainer.android.SmartTrainerController
import app.fittrack.smarttrainer.workout.RideDraft
import app.fittrack.smarttrainer.workout.Workout

/** The trainer rides to choose from and what the person set on the Ride tab, kept in the trainer plugin's settings. */
@Stable
class RidesState(private val plugin: SmartTrainerPlugin, context: Context) {
    private val prefs = SmartTrainerPlugin.files(context).settings
    val library = WorkoutLibrary(context)

    var workouts by mutableStateOf(library.all())
        private set
    /** Changes when a ride was finished or deleted, to read the list again. */
    var historyVersion by mutableIntStateOf(0)
        private set
    var useMiles by mutableStateOf(prefs.getBoolean(SmartTrainerController.KEY_MILES, false))
        private set
    /** What a trainer ride shows on the cover screen of a folded phone. */
    var coverView by mutableStateOf(CoverRideView.entries.firstOrNull { it.name == prefs.getString(SmartTrainerController.KEY_COVER_VIEW, null) } ?: CoverRideView.TARGET)
        private set
    /** Starred workouts. */
    var favorites by mutableStateOf(
        workouts.map { it.id }.toSet().let { ids -> prefs.getStringSet(KEY_FAVORITES, null).orEmpty().map { Workout.currentId(it, ids::contains) }.toSet() },
    )
        private set

    fun reload() { workouts = library.all() }
    fun historyChanged() { historyVersion++ }

    fun save(w: Workout) { library.save(w); reload() }
    fun delete(w: Workout) { library.delete(w); reload() }
    fun saveMade(draft: RideDraft, id: String? = null) = runCatching { library.saveMade(draft, id) }.onSuccess { reload() }

    fun setMiles(on: Boolean) { useMiles = on; prefs.edit { putBoolean(SmartTrainerController.KEY_MILES, on) } }
    fun chooseCoverView(v: CoverRideView) { coverView = v; prefs.edit { putString(SmartTrainerController.KEY_COVER_VIEW, v.name) } }
    fun setFtp(watts: Int) = prefs.edit { putString(SmartTrainerController.KEY_FTP, watts.toString()) }
    fun setPowerStep(watts: Int) = prefs.edit { putString(SmartTrainerController.KEY_POWER_STEP, watts.toString()) }
    fun toggleFavorite(w: Workout) {
        favorites = if (w.id in favorites) favorites - w.id else favorites + w.id
        prefs.edit { putStringSet(KEY_FAVORITES, favorites) }
    }

    /** Settings with the weight of the latest weigh-in, when there is one. */
    fun settings(latestKg: Double?) = plugin.rideSettings().let { s -> latestKg?.let { s.copy(riderWeightKg = it) } ?: s }

    private companion object { const val KEY_FAVORITES = "favorite_workouts" }
}
