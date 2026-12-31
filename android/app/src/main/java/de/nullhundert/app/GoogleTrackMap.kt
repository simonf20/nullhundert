package de.nullhundert.app

import android.content.Context
import android.os.Bundle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.CircleOptions
import com.google.android.gms.maps.model.JointType
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapColorScheme
import com.google.android.gms.maps.model.PolylineOptions
import com.google.android.gms.maps.model.RoundCap
import kotlin.coroutines.resume
import kotlin.math.cos
import kotlin.math.pow
import kotlinx.coroutines.suspendCancellableCoroutine

/** Die Karte von Google Maps. Es gibt sie nur mit einem Schlüssel beim Bauen (MAPS_API_KEY) und mit Google-Play-Diensten, sonst zeigt TrackMap die Karte von OpenStreetMap. */
object GoogleTrackMap {

    fun usable(context: Context) =
        BuildConfig.GOOGLE_MAPS && GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(context) == ConnectionResult.SUCCESS

    private fun GoogleMap.draw(track: List<TrackPoint>, density: Float) {
        val way = track.map { LatLng(it.lat, it.lon) }
        for ((color, width) in listOf(0xFFFFFFFF to 9f, 0xFF0060DF to 5f)) {
            addPolyline(PolylineOptions().addAll(way).color(color.toInt()).width(width * density).startCap(RoundCap()).endCap(RoundCap()).jointType(JointType.ROUND))
        }
        // Start grün, Ziel rot. Kreise haben ihre Größe in Metern, darum richtet sie sich nach dem Ausschnitt.
        val ends = listOf(way.first() to 0xFF1B7A35, way.last() to 0xFFC4281C).map { (at, color) ->
            addCircle(CircleOptions().center(at).radius(1.0).fillColor(color.toInt()).strokeColor(-1).strokeWidth(3 * density).zIndex(1f))
        }
        fun fit() {
            val meters = 156_543.034 * cos(Math.toRadians(way.first().latitude)) / 2.0.pow(cameraPosition.zoom.toDouble()) // je dp
            for (end in ends) end.radius = 8 * meters
        }
        fit()
        val pr = projection; android.util.Log.i("KARTEP", "${cameraPosition} " + pr.toScreenLocation(way.first()) + pr.toScreenLocation(way.last()))
        setOnCameraIdleListener(::fit)
    }

    @Composable
    fun Show(track: List<TrackPoint>, modifier: Modifier, large: Boolean, covered: () -> Int, car: (() -> Place)?) = BoxWithConstraints(modifier) {
        val dark = isSystemInDarkTheme()
        val context = LocalContext.current
        val density = LocalDensity.current
        val hidden = remember { covered() } // am Anfang, danach bleibt der Ausschnitt
        val view = remember(track, dark, large) {
            // Der verdeckte Teil ist Rand der Karte, so bleibt auch das Zeichen von Google zu sehen. Google zählt den Maßstab um eins höher als MapLibre.
            val camera = Track.camera(track, maxWidth.value, maxHeight.value - with(density) { hidden.toDp().value }, 0f)
            val options = GoogleMapOptions().camera(CameraPosition.fromLatLngZoom(LatLng(camera.lat, camera.lon), (camera.zoom + 1).toFloat()))
                .mapColorScheme(if (dark) MapColorScheme.DARK else MapColorScheme.LIGHT)
                .compassEnabled(large).mapToolbarEnabled(false).zoomControlsEnabled(false).tiltGesturesEnabled(false)
                .scrollGesturesEnabled(large).zoomGesturesEnabled(large).rotateGesturesEnabled(large)
            MapView(context, options).apply {
                onCreate(Bundle())
                isClickable = large
                getMapAsync { map ->
                    map.setPadding(0, 0, 0, hidden)
                    map.draw(track, density.density)
                    postDelayed({ map.snapshot { b -> android.util.Log.i("KARTEP", "bild $b"); b?.let { java.io.File(context.filesDir, "auto_9karte.png").outputStream().use { o -> it.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, o) } } } }, 3000)
                    fun baum(v: android.view.View, t: Int) { android.util.Log.i("KARTEP", " ".repeat(t) + v.javaClass.name + " " + v.width + "x" + v.height + " " + v.visibility); (v as? android.view.ViewGroup)?.let { g -> for (i in 0 until g.childCount) baum(g.getChildAt(i), t + 1) } }
                    postDelayed({ baum(this, 0) }, 2000)
                }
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
        var spot by remember(view) { mutableStateOf<IntOffset?>(null) }
        if (car != null) LaunchedEffect(view) {
            // Hier warten: Ein in der Antwort gestarteter Ablauf käme nach dem Ende dieses Blocks und liefe nie.
            val map = suspendCancellableCoroutine { wait -> view.getMapAsync { if (wait.isActive) wait.resume(it) } }
            fun follow() {
                spot = car().let { map.projection.toScreenLocation(LatLng(it.lat, it.lon)) }.let { IntOffset(it.x, it.y) }
            }
            map.setOnCameraMoveListener(::follow)
            map.setOnMapLoadedCallback(::follow)
            view.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> view.post(::follow) }
            snapshotFlow(car).collect { follow(); android.util.Log.i("KARTEP", "spot $spot ${view.width} ${view.height}") }
        }
        AndroidView({ view }, Modifier.fillMaxSize())
        spot?.let { CarMark(it) }
    }
}
