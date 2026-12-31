package de.nullhundert.app

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

/**
 * Meldet, ob das Handy mit Android Auto verbunden ist.
 * Gleiche Schnittstelle wie CarConnection aus Googles Car App Library, nur ohne die Bibliothek.
 */
class CarLink(private val context: Context, private val onChange: (Boolean) -> Unit = {}) {

    private val main = Handler(Looper.getMainLooper())
    private var active = false

    /** Letzter bekannter Stand */
    var linked = false
        private set

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = query()
    }

    fun start() {
        if (active) return
        active = true
        val filter = IntentFilter("androidx.car.app.connection.action.CAR_CONNECTION_UPDATED")
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(receiver, filter)
        }
        query()
    }

    fun stop() {
        if (!active) return
        active = false
        context.unregisterReceiver(receiver)
    }

    /** Die Abfrage geht an Android Auto und kann dauern, darum nicht auf dem Main-Thread. */
    private fun query() {
        Thread {
            val now = readState() == PROJECTION
            main.post {
                if (active) {
                    linked = now
                    onChange(now)
                }
            }
        }.start()
    }

    private fun readState(): Int = try {
        val uri = Uri.parse("content://androidx.car.app.connection")
        context.contentResolver.query(uri, arrayOf(COLUMN), null, null, null)?.use { cursor ->
            val column = cursor.getColumnIndex(COLUMN)
            if (column >= 0 && cursor.moveToNext()) cursor.getInt(column) else 0
        } ?: 0
    } catch (e: RuntimeException) {
        Log.w("Nullhundert", "Verbindung zum Auto nicht lesbar", e)
        0
    }

    private companion object {
        const val COLUMN = "CarConnectionState"
        const val PROJECTION = 2
    }
}
