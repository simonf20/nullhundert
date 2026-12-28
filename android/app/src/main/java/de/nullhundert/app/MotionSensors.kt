package de.nullhundert.app

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Bundle
import android.os.Looper
import android.util.Log

/** Beschleunigungssensor und GPS, für die Messung im Dienst und für die Seite „Tempo“. */
class MotionSensors(
    context: Context,
    private val onImu: (Imu) -> Unit,
    private val onFix: (Fix) -> Unit,
    /** Manche Geräte lassen die Geschwindigkeit im Stand einfach weg. Während eines Laufs zählen solche Werte nicht. */
    private val needsSpeed: () -> Boolean = { false },
) {

    private val sensors = context.getSystemService(SensorManager::class.java)
    private val locations = context.getSystemService(LocationManager::class.java)

    private val sensorListener = object : SensorEventListener {
        override fun onSensorChanged(event: SensorEvent) {
            val v = event.values
            onImu(Imu(event.timestamp / 1e9, v[0].toDouble(), v[1].toDouble(), v[2].toDouble()))
        }

        override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
    }

    private val locationListener = object : LocationListener {
        override fun onLocationChanged(location: Location) {
            if (!location.hasSpeed() && needsSpeed()) return
            val sigma = if (location.hasSpeedAccuracy()) location.speedAccuracyMetersPerSecond.toDouble() else 0.5
            onFix(Fix(location.elapsedRealtimeNanos / 1e9, location.speed.toDouble(), sigma))
        }

        // Vor Android 11 müssen diese Methoden vorhanden sein.
        @Deprecated("Deprecated in Java")
        override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) = Unit
        override fun onProviderEnabled(provider: String) = Unit
        override fun onProviderDisabled(provider: String) = Unit
    }

    /** false heißt: Berechtigung fehlt oder das Gerät hat kein GPS. */
    fun start(): Boolean {
        val sensor = sensors.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return false
        return try {
            locations.requestLocationUpdates(LocationManager.GPS_PROVIDER, 0L, 0f, locationListener, Looper.getMainLooper())
            sensors.registerListener(sensorListener, sensor, SAMPLE_MICROS)
        } catch (e: RuntimeException) {
            Log.w("Nullhundert", "Sensoren nicht verfügbar", e)
            false
        }
    }

    fun stop() {
        sensors.unregisterListener(sensorListener)
        locations.removeUpdates(locationListener)
    }

    private companion object {
        const val SAMPLE_MICROS = 10_000
    }
}
