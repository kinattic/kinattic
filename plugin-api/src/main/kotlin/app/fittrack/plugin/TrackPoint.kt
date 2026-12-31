package app.fittrack.plugin

import kotlinx.serialization.Serializable

/** A point of a route: time, place in degrees and altitude in metres. Kept for the map, the charts and GPX export. */
@Serializable
data class TrackPoint(val t: Long, val lat: Double, val lon: Double, val alt: Double? = null)
