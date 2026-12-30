package de.nullhundert.app

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource

private const val STYLES = "https://tiles.openfreemap.org/styles/"

private fun empty(dark: Boolean) =
    """{"version":8,"sources":{},"layers":[{"id":"ground","type":"background","paint":{"background-color":"${if (dark) "#22252B" else "#E8EBE4"}"}}]}"""

private fun geometry(type: String, coordinates: JSONArray) =
    JSONObject().put("type", type).put("coordinates", coordinates).toString()

private fun Place.json() = geometry("Point", JSONArray(listOf(lon, lat)))

/** Das weiße Auto auf seinem blauen Punkt */
private fun carImage(context: Context): Bitmap {
    val size = (22 * context.resources.displayMetrics.density).toInt()
    val image = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    ContextCompat.getDrawable(context, R.drawable.profile_car)?.apply {
        setBounds(0, 0, size, size)
        draw(Canvas(image))
    }
    return image
}

private fun Style.draw(track: List<TrackPoint>, car: Place?, context: Context) {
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
    if (car == null) return
    addImage("own-car", carImage(context)) // „car“ gibt es im Stil der Karte schon
    addSource(GeoJsonSource("car", car.json()))
    addLayer(
        CircleLayer("ring", "car").withProperties(
            PropertyFactory.circleColor("#0060DF"), PropertyFactory.circleRadius(15f),
            PropertyFactory.circleStrokeColor("#FFFFFF"), PropertyFactory.circleStrokeWidth(2f)
        )
    )
    addLayer(SymbolLayer("car", "car").withProperties(PropertyFactory.iconImage("own-car"), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true)))
}

/** Der gefahrene Weg auf der Karte, Start grün und Ziel rot. Ohne Netz steht der Weg allein da. large lässt sich bewegen. car liefert den Ort des Autos, das beim Abspielen darauf fährt. */
@Composable
fun TrackMap(track: List<TrackPoint>, modifier: Modifier, large: Boolean, car: (() -> Place)? = null) = BoxWithConstraints(modifier) {
    val dark = isSystemInDarkTheme()
    val context = LocalContext.current
    val width = maxWidth.value
    val height = maxHeight.value
    val view = remember(track, dark, large) {
        MapLibre.getInstance(context)
        val camera = Track.camera(track, width, height)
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
                getMapAsync { map -> map.setStyle(Style.Builder().fromJson(empty(dark))) { it.draw(track, car?.invoke(), context) } }
            }
            getMapAsync { map -> map.setStyle(Style.Builder().fromUri(STYLES + if (dark) "dark" else "liberty")) { it.draw(track, car?.invoke(), context) } }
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
    if (car != null) LaunchedEffect(view) {
        snapshotFlow(car).collect { place -> view.getMapAsync { map -> map.style?.getSourceAs<GeoJsonSource>("car")?.setGeoJson(place.json()) } }
    }
    AndroidView({ view }, Modifier.fillMaxSize())
    Text(
        "© OpenStreetMap, OpenMapTiles, OpenFreeMap",
        Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0xB3FFFFFF), RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 1.dp),
        Color(0xFF33353A), style = MaterialTheme.typography.labelSmall
    )
}
