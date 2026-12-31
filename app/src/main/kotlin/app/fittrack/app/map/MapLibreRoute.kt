package app.fittrack.app.map

import android.content.Context
import android.util.Log
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.key
import app.fittrack.ui.SystemBarIcons
import app.fittrack.ui.FitAccents
import app.fittrack.plugin.TrackPoint
import app.fittrack.plugin.tr
import app.fittrack.ui.FitColors
import app.fittrack.ui.FitIcons
import app.fittrack.ui.RouteFinish
import app.fittrack.ui.RouteMap
import app.fittrack.ui.RouteStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.layers.PropertyFactory.circleColor
import org.maplibre.android.style.layers.PropertyFactory.textColor
import org.maplibre.android.style.layers.PropertyFactory.circleRadius
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeColor
import org.maplibre.android.style.layers.PropertyFactory.circleStrokeWidth
import org.maplibre.android.style.layers.PropertyFactory.lineCap
import org.maplibre.android.style.layers.PropertyFactory.lineColor
import org.maplibre.android.style.layers.PropertyFactory.lineJoin
import org.maplibre.android.style.layers.PropertyFactory.lineOpacity
import org.maplibre.android.style.layers.PropertyFactory.lineWidth
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.LineString
import org.maplibre.geojson.Point

/**
 * A still map in the page, so scrolling over it scrolls the page; a tap opens it large, to move and zoom. Streets or satellite pictures,
 * flipped with the button on the map itself; the choice holds for every map.
 */
class MapLibreRoute(
    private val satellite: StateFlow<Boolean> = MutableStateFlow(false),
    private val onSatellite: (Boolean) -> Unit = {},
) : RouteMap {
    @Composable
    override fun Show(track: List<TrackPoint>, color: Color, modifier: Modifier, onReady: () -> Unit) {
        val satellite by this.satellite.collectAsState()
        var ready by remember { mutableStateOf(false) }
        var large by remember { mutableStateOf(false) }
        Box(modifier) {
            Themed(satellite) { MapOf(track, color, satellite, moves = false, Modifier.fillMaxSize().alpha(if (ready) 1f else 0f)) { ready = true; onReady() } }
            if (ready) {
                Credit(satellite, Modifier.align(Alignment.BottomEnd))
                Box(Modifier.matchParentSize().clickable(onClickLabel = tr("Open the map")) { large = true })
                LookButton(satellite, Modifier.align(Alignment.TopStart).padding(8.dp)) { onSatellite(!satellite) }
            }
        }
        if (large) Dialog(onDismissRequest = { large = false }, DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
            SystemBarIcons()
            Box(Modifier.fillMaxSize().background(FitColors.Background)) {
                Themed(satellite) { MapOf(track, color, satellite, moves = true, Modifier.fillMaxSize()) {} }
                Box(Modifier.fillMaxSize().safeDrawingPadding()) {
                    IconButton(onClick = { large = false }, Modifier.align(Alignment.TopEnd).padding(12.dp).background(FitColors.CardRaised, CircleShape)) {
                        Icon(FitIcons.Close, tr("Close"), tint = FitColors.TextPrimary)
                    }
                    Credit(satellite, Modifier.align(Alignment.BottomEnd))
                    LookButton(satellite, Modifier.align(Alignment.TopStart).padding(12.dp)) { onSatellite(!satellite) }
                }
            }
        }
    }
}

/** Like on other map apps: a button in the corner that names the other look and switches to it. */
@Composable
private fun LookButton(satellite: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val other = if (satellite) tr("Streets") else tr("Satellite")
    Row(
        modifier.clip(CircleShape).background(FitColors.CardRaised.copy(alpha = 0.92f)).clickable(onClickLabel = other, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(FitIcons.Layers, null, tint = FitColors.TextPrimary, modifier = Modifier.size(16.dp))
        Text(other, color = FitColors.TextPrimary, fontSize = 12.sp, modifier = Modifier.padding(start = 6.dp))
    }
}

/** A new map when the look changes: its style and colours are set once. */
@Composable
private fun Themed(satellite: Boolean, map: @Composable () -> Unit) = key(FitColors.isDark, satellite) { map() }

/** Naming the makers of the map is the one thing they ask for. */
@Composable
private fun Credit(satellite: Boolean, modifier: Modifier) =
    Text(if (satellite) StreetMaps.SATELLITE_CREDIT else StreetMaps.CREDIT, modifier.background(Color.Black.copy(alpha = 0.45f)).padding(horizontal = 6.dp, vertical = 2.dp), color = FitAccents.Muted.dark, fontSize = 9.sp, lineHeight = 11.sp)

@Composable
private fun MapOf(track: List<TrackPoint>, color: Color, satellite: Boolean, moves: Boolean, modifier: Modifier, onReady: () -> Unit) {
    val context = LocalContext.current
    // Without the viewer (a phone it does not run on) the drawn route stays.
    val holder = remember { runCatching { RouteOnMap(context, color.toArgb(), satellite, moves) }.onFailure { Log.w("maps", "No map viewer", it) }.getOrNull() } ?: return
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(holder, lifecycle) {
        lifecycle.addObserver(holder)
        onDispose { lifecycle.removeObserver(holder); holder.destroy() }
    }
    val ready by rememberUpdatedState(onReady)
    val margin = with(LocalDensity.current) { 32.dp.roundToPx() }
    LaunchedEffect(holder) { holder.load { ready() } }
    LaunchedEffect(holder, track, holder.map) {
        val line = withContext(Dispatchers.Default) { LineString.fromLngLats(track.map { Point.fromLngLat(it.lon, it.lat) }) }
        holder.show(track, line, margin)
    }
    AndroidView({ holder.view }, modifier)
}

/** One map view with a route on it, kept in step with the screen it is on. */
private class RouteOnMap(context: Context, color: Int, private val satellite: Boolean, private val moves: Boolean) : LifecycleEventObserver {
    // First, above everything else here: MapLibre refuses to make even a source before it is set up.
    init { MapLibre.getInstance(context) }

    val view: MapView
    private val route = GeoJsonSource("fittrack-route")
    private val start = GeoJsonSource("fittrack-start")
    private val finish = GeoJsonSource("fittrack-finish")
    private val layers = listOf(
        LineLayer("fittrack-route-glow", route.id).withProperties(
            lineColor(color), lineOpacity(0.3f), lineWidth(12f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        ),
        LineLayer("fittrack-route-line", route.id).withProperties(
            lineColor(color), lineWidth(4f), lineCap(Property.LINE_CAP_ROUND), lineJoin(Property.LINE_JOIN_ROUND),
        ),
        CircleLayer("fittrack-start-dot", start.id).withProperties(circleColor(RouteStart.toArgb()), circleRadius(6f)),
        CircleLayer("fittrack-finish-dot", finish.id).withProperties(
            circleColor(RouteFinish.toArgb()), circleRadius(4f), circleStrokeColor(Color.White.toArgb()), circleStrokeWidth(2f),
        ),
    )

    private val dark = FitColors.isDark

    /** Set once the style is there. */
    var map by mutableStateOf<MapLibreMap?>(null)
        private set
    private var state = Lifecycle.State.CREATED
    private var placed = false

    init {
        val options = MapLibreMapOptions.createFromAttributes(context)
            // A texture scrolls, clips and fades with the page; a surface would not.
            .textureMode(true).logoEnabled(false).attributionEnabled(false).compassEnabled(moves)
            .foregroundLoadColor(FitColors.CardRaised.toArgb())
        view = MapView(context, options)
        view.onCreate(null)
    }

    fun load(onReady: () -> Unit) = view.getMapAsync { m ->
        if (state == Lifecycle.State.DESTROYED) return@getMapAsync
        m.uiSettings.setAllGesturesEnabled(moves)
        // A route of a few metres must not zoom in to a blank.
        m.setMaxZoomPreference(if (satellite) 16.0 else 18.0)
        val look = if (satellite) Style.Builder().fromJson(StreetMaps.satelliteStyle) else Style.Builder().fromUri(StreetMaps.style(dark))
        m.setStyle(look.withSources(route, start, finish).withLayers(*layers.toTypedArray())) { style ->
            // The dark style's names are too dim to read outdoors.
            if (dark) style.layers.filterIsInstance<SymbolLayer>().forEach { it.setProperties(textColor(FitColors.TextSecondary.toArgb())) }
            map = m
            onReady()
        }
    }

    fun show(track: List<TrackPoint>, line: LineString, margin: Int) {
        val m = map ?: return
        if (state == Lifecycle.State.DESTROYED || track.isEmpty()) return
        route.setGeoJson(line)
        start.setGeoJson(line.coordinates().first())
        finish.setGeoJson(line.coordinates().last())
        // Follows a route that is still growing, but leaves a map the person moved where it is.
        if (moves && placed) return
        placed = true
        val bounds = LatLngBounds.from(track.maxOf { it.lat }, track.maxOf { it.lon }, track.minOf { it.lat }, track.minOf { it.lon })
        view.post { if (state != Lifecycle.State.DESTROYED) m.moveCamera(CameraUpdateFactory.newLatLngBounds(bounds, margin)) }
    }

    override fun onStateChanged(source: androidx.lifecycle.LifecycleOwner, event: Lifecycle.Event) = when (event) {
        Lifecycle.Event.ON_START -> { view.onStart(); state = Lifecycle.State.STARTED }
        Lifecycle.Event.ON_RESUME -> { view.onResume(); state = Lifecycle.State.RESUMED }
        Lifecycle.Event.ON_PAUSE -> pause()
        Lifecycle.Event.ON_STOP -> stop()
        else -> Unit
    }

    private fun pause() { if (state == Lifecycle.State.RESUMED) { view.onPause(); state = Lifecycle.State.STARTED } }
    private fun stop() { pause(); if (state == Lifecycle.State.STARTED) { view.onStop(); state = Lifecycle.State.CREATED } }

    fun destroy() {
        if (state == Lifecycle.State.DESTROYED) return
        stop()
        view.onDestroy()
        state = Lifecycle.State.DESTROYED
    }
}
