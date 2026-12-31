package app.fittrack.app.map

import android.content.Context
import android.util.Log
import app.fittrack.plugin.PluginSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.maplibre.android.MapLibre
import org.maplibre.android.offline.OfflineManager

/**
 * The person's choice to see routes on a street map. Off until they turn it on: the map server
 * learns which area is looked at, so nothing is asked of it before.
 */
class StreetMaps(private val context: Context, private val settings: PluginSettings) {
    private val _on = MutableStateFlow(settings.getString(KEY) == "true")
    val on: StateFlow<Boolean> = _on

    /** Satellite pictures instead of streets, for every map that shows a route. */
    private val _satellite = MutableStateFlow(settings.getString(SATELLITE) == "true")
    val satellite: StateFlow<Boolean> = _satellite

    fun setSatellite(on: Boolean) {
        if (on == _satellite.value) return
        settings.putString(SATELLITE, on.toString())
        // The map pieces of both looks stay: flipping on the map itself must not load them all again. They go with the main switch.
        _satellite.value = on
    }

    fun set(on: Boolean) {
        settings.putString(KEY, on.toString())
        _on.value = on
        if (!on) forget()
    }

    /** The map pieces kept on the phone say where the person has been, so they go with the switch. */
    private fun forget() {
        runCatching {
            MapLibre.getInstance(context)
            OfflineManager.getInstance(context).clearAmbientCache(null)
        }.onFailure { Log.w("maps", "Could not clear the map cache", it) }
    }

    companion object {
        private const val KEY = "streetMaps"
        private const val SATELLITE = "mapSatellite"

        /**
         * OpenFreeMap's styles for the dark and the light look: OpenStreetMap data, no key, no account. In the code and not in a content
         * file on purpose: a shared file must not be able to send someone's whereabouts to another server.
         */
        private const val STYLES = "https://tiles.openfreemap.org/styles/"
        fun style(dark: Boolean) = STYLES + if (dark) "dark" else "positron"
        const val CREDIT = "OpenFreeMap © OpenMapTiles Data from OpenStreetMap"

        /**
         * EOX's Sentinel-2 cloudless mosaic of 2016: the one free satellite picture of the whole world that needs no key or account and
         * whose licence (CC BY 4.0) lets anyone use it, also outside non-commercial use. Its pixels are 10 m, so a map closer than
         * level 14 only enlarges them. In the code for the same reason as the street styles.
         */
        private const val SATELLITE_TILES = "https://tiles.maps.eox.at/wmts/1.0.0/s2cloudless_3857/default/g/{z}/{y}/{x}.jpg"
        const val SATELLITE_CREDIT = "Sentinel-2 cloudless by EOX IT Services GmbH (Contains modified Copernicus Sentinel data 2016 & 2017)"

        /** A style of its own: one picture layer under the route, nothing else asked of any server. */
        val satelliteStyle = """
            {"version":8,"sources":{"satellite":{"type":"raster","tiles":["$SATELLITE_TILES"],"tileSize":256,"minzoom":0,"maxzoom":14,
            "attribution":"$SATELLITE_CREDIT"}},"layers":[{"id":"satellite","type":"raster","source":"satellite"}]}
        """.trimIndent()
    }
}
