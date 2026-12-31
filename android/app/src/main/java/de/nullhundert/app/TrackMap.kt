package de.nullhundert.app

import android.graphics.PointF
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.roundToInt
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.LineLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.sources.GeoJsonSource

private const val STYLES = "https://tiles.openfreemap.org/styles/"

private fun empty(dark: Boolean) =
    """{"version":8,"sources":{},"layers":[{"id":"ground","type":"background","paint":{"background-color":"${if (dark) "#22252B" else "#E8EBE4"}"}}]}"""

private fun geometry(type: String, coordinates: JSONArray) =
    JSONObject().put("type", type).put("coordinates", coordinates).toString()

private fun Style.draw(track: List<TrackPoint>) {
    fun at(p: TrackPoint) = JSONArray(listOf(p.lon, p.lat))
    addSource(GeoJsonSource("track", geometry("LineString", JSONArray(track.map(::at)))))
    for ((name, color, width) in listOf(Triple("edge", "#FFFFFF", 9f), Triple("way", "#0060DF", 5f))) {
        addLayer(
            LineLayer(name, "track").withProperties(
                PropertyFactory.lineColor(color), PropertyFactory.lineWidth(width),
                PropertyFactory.lineCap(Property.LINE_CAP_ROUND), PropertyFactory.lineJoin(Property.LINE_JOIN_ROUND)
            )
        )
    }
    for ((name, point, color) in listOf(Triple("from", track.first(), "#1B7A35"), Triple("to", track.last(), "#C4281C"))) {
        addSource(GeoJsonSource(name, geometry("Point", at(point))))
        addLayer(
            CircleLayer(name, name).withProperties(
                PropertyFactory.circleColor(color), PropertyFactory.circleRadius(7f),
                PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(3f)
            )
        )
    }
}

/** Der gefahrene Weg auf der Karte, Start grün und Ziel rot. Ohne Netz steht der Weg allein da. large lässt sich bewegen. car liefert den Ort des Autos, das beim Abspielen darauf fährt. */
@Composable
fun TrackMap(track: List<TrackPoint>, modifier: Modifier, large: Boolean, covered: () -> Int = { 0 }, car: (() -> Place)? = null) =
    if (GoogleTrackMap.usable(LocalContext.current)) GoogleTrackMap.Show(track, modifier, large, covered, car) else OpenTrackMap(track, modifier, large, covered, car)

/** Das Auto als eigenes Zeichen über der Karte, so fährt es ruckelfrei */
@Composable
internal fun CarMark(at: IntOffset) = Box(
    Modifier.offset { IntOffset(at.x - 16.dp.roundToPx(), at.y - 16.dp.roundToPx()) }.size(32.dp)
        .background(Color.White, CircleShape).padding(2.dp).background(Color(0xFF0060DF), CircleShape),
    contentAlignment = Alignment.Center
) { Icon(painterResource(R.drawable.profile_car), null, Modifier.size(20.dp), Color.White) }

/** Karte von OpenStreetMap über OpenFreeMap, ohne Konto und Schlüssel */
@Composable
private fun OpenTrackMap(track: List<TrackPoint>, modifier: Modifier, large: Boolean, covered: () -> Int, car: (() -> Place)?) = BoxWithConstraints(modifier) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val width = maxWidth.value
    val height = maxHeight.value
    val hidden = with(LocalDensity.current) { remember { covered() }.toDp().value } // am Anfang, danach bleibt der Ausschnitt
    val view = remember(track, dark, large) {
        MapLibre.getInstance(context)
        val camera = Track.camera(track, width, height, hidden)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true) // sonst liegt die Karte über allem anderen
            .camera(CameraPosition.Builder().target(LatLng(camera.lat, camera.lon)).zoom(camera.zoom).build())
            .logoEnabled(false).attributionEnabled(false).compassEnabled(large)
            .scrollGesturesEnabled(large).zoomGesturesEnabled(large).rotateGesturesEnabled(large).tiltGesturesEnabled(false)
            .doubleTapGesturesEnabled(large).quickZoomGesturesEnabled(large)
        MapView(context, options).apply {
            onCreate(null)
            var failed = false
            addOnDidFailLoadingMapListener {
                if (failed) return@addOnDidFailLoadingMapListener
                failed = true
                getMapAsync { map -> map.setStyle(Style.Builder().fromJson(empty(dark))) { it.draw(track) } }
            }
            getMapAsync { map -> map.setStyle(Style.Builder().fromUri(STYLES + if (dark) "dark" else "liberty")) { it.draw(track) } }
        }
    }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(view, owner) {
        var started = false
        var resumed = false
        fun follow(state: Lifecycle.State) {
            val shown = state.isAtLeast(Lifecycle.State.STARTED)
            val active = state.isAtLeast(Lifecycle.State.RESUMED)
            if (shown && !started) view.onStart()
            if (active && !resumed) view.onResume()
            if (!active && resumed) view.onPause()
            if (!shown && started) view.onStop()
            started = shown
            resumed = active
        }
        val observer = LifecycleEventObserver { _, event -> follow(event.targetState) }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            follow(Lifecycle.State.CREATED)
            view.onDestroy()
        }
    }
    var spot by remember(view) { mutableStateOf<PointF?>(null) }
    if (car != null) LaunchedEffect(view) {
        view.getMapAsync { map ->
            fun follow() {
                spot = car().let { map.projection.toScreenLocation(LatLng(it.lat, it.lon)) }
            }
            map.addOnCameraMoveListener(::follow)
            map.addOnCameraIdleListener(::follow)
            view.addOnDidFinishLoadingMapListener(::follow)
            view.addOnDidFinishRenderingFrameListener { _, _, _ -> follow() } // auch wenn die Karte höher oder niedriger wird
            launch { snapshotFlow(car).collect { follow() } }
        }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
    spot?.let { CarMark(IntOffset(it.x.roundToInt(), it.y.roundToInt())) }
    Text(
        "© OpenStreetMap, OpenMapTiles, OpenFreeMap",
        Modifier.align(Alignment.BottomEnd).offset { IntOffset(0, -covered()) }.padding(6.dp).background(Color(0xB3FFFFFF), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        Color(0xFF33353A), style = MaterialTheme.typography.labelSmall
    )
}
