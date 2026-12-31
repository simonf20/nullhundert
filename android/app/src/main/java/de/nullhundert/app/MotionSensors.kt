package de.nullhundert.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.GnssStatus
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.location.altitude.AltitudeConverter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.io.IOException
import java.util.concurrent.Executors
import kotlin.math.roundToInt

/**
 * Höhe über dem Meer. Android nennt die Höhe über dem Ellipsoid, in Deutschland sind das knapp 50 m mehr.
 * Der Abstand ändert sich unterwegs kaum. Darum reicht er einmal, und die Höhe springt während der Fahrt nicht.
 */
private object SeaLevel {
    private val worker = Executors.newSingleThreadExecutor()

    @Volatile
    private var gap: Double? = null

    @Volatile
    private var busy = false

    /** null, solange der Abstand noch nicht feststeht. Vor Android 14 kennt ihn das System nicht. */
    fun of(context: Context, location: Location): Double? {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE) return location.altitude
        gap?.let { return location.altitude - it }
        if (!busy) {
            busy = true
            val copy = Location(location)
            worker.execute {
                try {
                    AltitudeConverter().addMslAltitudeToLocation(context, copy)
                    if (copy.hasMslAltitude()) gap = copy.altitude - copy.mslAltitudeMeters
                } catch (e: IOException) {
                    Log.w("Nullhundert", "Höhe über dem Meer nicht verfügbar", e)
                } catch (e: IllegalArgumentException) {
                    Log.w("Nullhundert", "Höhe über dem Meer nicht verfügbar", e)
                }
                busy = false
            }
        }
        return null
    }
}

/** Beschleunigungssensor, GPS und auf Wunsch das Barometer, für die Messung im Dienst und für die Seite „Tempo“. */
class MotionSensors(
    context: Context,
    private val onImu: (Imu) -> Unit,
    private val onFix: (Fix) -> Unit,
    /** Manche Geräte lassen die Geschwindigkeit im Stand einfach weg. Während eines Laufs zählen solche Werte nicht. */
    private val needsSpeed: () -> Boolean = { false },
    private val onAir: ((Air) -> Unit)? = null,
    private val onObd: (Double, Map<ObdValue, Double>) -> Unit = { _, _ -> },
    /** Ab jetzt misst ein anderer Sensor die Beschleunigung, true = RaceBox. Seine Achsen liegen anders, darum zählt nichts von vorher. */
    private val onSensor: (Boolean) -> Unit = {},
    /** Während eines Laufs ist das GPS zwar da, kennt aber kein Tempo. Übergibt die Genauigkeit in Metern. */
    private val onWeak: (Double?) -> Unit = {},
) {

    /** Die RaceBox misst die Beschleunigung. Sie ersetzt den Sensor im Handy, solange Werte kommen. */
    private var boxed = false
    private var boxAt = 0L // ms

    /** Externe Geräte. Ihr GPS ersetzt das vom Handy, solange es Werte liefert. */
    private val devices = object : Radio.Listener {
        override fun onFix(fix: Fix) = this@MotionSensors.onFix(fix)
        override fun onForce(sample: Imu) {
            boxAt = SystemClock.elapsedRealtime()
            if (!boxed) {
                boxed = true
                onSensor(true)
            }
            onImu(sample)
        }

        override fun onObd(t: Double, values: Map<ObdValue, Double>) = this@MotionSensors.onObd(t, values)
    }

    private val app = context.applicationContext
    private val sensors = context.getSystemService(SensorManager::class.java)
    private val locations = context.getSystemService(LocationManager::class.java)

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            if (boxed) {
                if (SystemClock.elapsedRealtime() - boxAt < BOX_HOLDS) return
                boxed = false
                onSensor(false)
            }
            val v = event.values
            onImu(Imu(event.timestamp / 1e9, v[0].toDouble(), v[1].toDouble(), v[2].toDouble()))
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val airListener = object : SensorEventListener {
        /** Druck beim Start, dort ist die Höhe 0. */
        var first: Float? = null

        override fun onSensorChanged(event: SensorEvent) {
            val pressure = event.values[0]
            val start = first ?: pressure.also { first = it }
            onAir?.invoke(Air(event.timestamp / 1e9, pressure.toDouble(), SensorManager.getAltitude(start, pressure).toDouble()))
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val satellites = object : GnssStatus.Callback() {
        override fun onSatelliteStatusChanged(status: GnssStatus) {
            used = (0 until status.satelliteCount).count(status::usedInFix)
        }
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (Radio.hasFix) return
            if (!location.hasSpeed() && needsSpeed()) return onWeak(if (location.hasAccuracy()) location.accuracy.toDouble() else null)
            val sigma = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond.toDouble() else 0.5
            val height = if (location.hasAltitude() && location.hasVerticalAccuracy()) SeaLevel.of(app, location) else null
            onFix(
                Fix(
                    location.elapsedRealtimeNanos / 1e9, location.speed.toDouble(), sigma,
                    height, if (height != null) location.verticalAccuracyMeters.toDouble() else null,
                    if (location.hasBearing()) location.bearing.toDouble() else null,
                    // Nur auf etwa 10 km genau, das reicht für das Wetter
                    Place((location.latitude * 10).roundToInt() / 10.0, (location.longitude * 10).roundToInt() / 10.0),
                    if (location.hasAccuracy()) location.accuracy.toDouble() else null,
                    Place(location.latitude, location.longitude), guess = !location.hasSpeed()
                )
            )
        }

        // Vor Android 11 müssen diese Methoden vorhanden sein.
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    /** false heißt: Berechtigung fehlt oder das Gerät hat kein GPS. wasBoxed = Zuletzt maß die RaceBox, dann wartet die App kurz auf sie. */
    fun start(wasBoxed: Boolean = false): Boolean {
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        return try {
            locations.registerGnssStatusCallback(satellites, Handler(Looper.getMainLooper()))
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, locationListener, Looper.getMainLooper())
            // Luftdruck und Höhe sind eine Zugabe. Ohne Barometer misst die App normal weiter.
            airListener.first = null
            boxed = wasBoxed
            boxAt = SystemClock.elapsedRealtime()
            val barometer = if (onAir == null) null else sensors.getDefaultSensor(Sensor.TYPE_PRESSURE)
            if (barometer != null) sensors.registerListener(airListener, barometer, AIR_MICROS)
            Radio.listener = devices
            sensors.registerListener(sensorListener, sensor, SAMPLE_MICROS)
        } catch (e: RuntimeException) {
            Log.w("Nullhundert", "Sensoren nicht verfügbar", e)
            false
        }
    }

    fun stop() {
        if (Radio.listener === devices) Radio.listener = null
        sensors.unregisterListener(sensorListener)
        sensors.unregisterListener(airListener)
        locations.removeUpdates(locationListener)
        locations.unregisterGnssStatusCallback(satellites)
    }

    companion object {
        /** Satelliten, aus denen das GPS im Handy den Ort bestimmt */
        @Volatile
        var used: Int? = null
            private set

        private const val SAMPLE_MICROS = 10_000
        private const val BOX_HOLDS = 2000L // ms
        private const val AIR_MICROS = 200_000
    }
}
