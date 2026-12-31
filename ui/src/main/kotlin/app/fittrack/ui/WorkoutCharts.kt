package app.fittrack.ui

import androidx.compose.runtime.staticCompositionLocalOf

/** Opens the page of a finished workout over the current one, by the id of its session record. Set by the app. */
val LocalWorkoutCharts = staticCompositionLocalOf<((sessionId: String) -> Unit)?> { null }
