package de.nullhundert.wear

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.DataMapItem
import com.google.android.gms.wearable.MessageClient
import com.google.android.gms.wearable.Wearable

/** Hauptkarte vom Handy, mode = off, wait, ready, running, done oder best. Alle Texte kommen fertig von dort, auch die Sprache. */
data class Card(
    val mode: String = "off", val title: String = "Nullhundert", val value: String = "–", val unit: String = "s", val label: String = "", val detail: String = "",
    val on: Boolean = false, val button: String? = null, val goals: List<String> = emptyList(), val goal: Int = 0, val hint: String? = null, val goalTitle: String? = null,
)

/** Laufende Werte, etwa „74“, „km/h“, „3,5 s“ und wie weit es bis zum Ziel ist (0 bis 1). lights = GPS, Kalibrierung und OBD mit 1 = grün, 2 = orange, -1 = rot, 0 = nicht vorhanden. circle = G-Kreis */
data class Now(val speed: String = "–", val unit: String = "km/h", val seconds: String = "", val forces: String = "", val share: Float = 0f, val lights: List<Pair<String, Int>> = emptyList(), val circle: Circle = Circle())

/** G-Kreis in g, x nach rechts und y nach vorn. push = jetzt, null solange die Fahrtrichtung fehlt, reach = stärkster Wert je Richtung, peaks = Höchstwerte oben, links, rechts und unten, now = push als Zahl, spots = die Punkte, um die reach der Umriss ist. Die Texte kommen fertig vom Handy */
data class Circle(val push: Offset? = null, val reach: List<Offset> = emptyList(), val peaks: List<String> = emptyList(), val now: String = "", val spots: List<Offset> = emptyList())

/** Verbindung zur App auf dem Handy. Gemessen wird dort, die Uhr zeigt und steuert. */
class Phone(private val context: Context) : DataClient.OnDataChangedListener, MessageClient.OnMessageReceivedListener {

    var card by mutableStateOf(Card())
        private set
    var now by mutableStateOf(Now())
        private set
    var waiting by mutableStateOf(false)
        private set

    private val main = Handler(Looper.getMainLooper())
    private val fail = Runnable {
        waiting = false
        card = card.copy(hint = context.getString(R.string.open_phone))
        buzz(200)
    }

    fun open() {
        Wearable.getDataClient(context).addListener(this)
        Wearable.getMessageClient(context).addListener(this)
        Wearable.getDataClient(context).dataItems.addOnSuccessListener { items ->
            items.filter { it.uri.path == STATE }.forEach { take(DataMapItem.fromDataItem(it).dataMap) }
            items.release()
        }
    }

    fun close() {
        Wearable.getDataClient(context).removeListener(this)
        Wearable.getMessageClient(context).removeListener(this)
        main.removeCallbacks(fail)
        waiting = false
    }

    fun toggle() = send(if (card.on) "stop" else "start")

    /** Dasselbe Ziel noch einmal ändert am Handy nichts, dann käme auch keine Antwort. */
    fun choose(index: Int) {
        if (index != card.goal) send("goal $index")
    }

    /** Bleibt der neue Stand aus, ist das Handy weg oder Android hat den Start dort abgelehnt. */
    private fun send(command: String) {
        card = card.copy(hint = null)
        waiting = true
        main.removeCallbacks(fail)
        main.postDelayed(fail, 5000)
        Wearable.getNodeClient(context).connectedNodes.addOnSuccessListener { nodes ->
            for (node in nodes) Wearable.getMessageClient(context).sendMessage(node.id, COMMAND, command.toByteArray())
        }
    }

    override fun onDataChanged(events: com.google.android.gms.wearable.DataEventBuffer) {
        for (event in events) {
            if (event.type == DataEvent.TYPE_CHANGED && event.dataItem.uri.path == STATE) take(DataMapItem.fromDataItem(event.dataItem).dataMap)
        }
    }

    override fun onMessageReceived(message: com.google.android.gms.wearable.MessageEvent) {
        if (message.path != LIVE) return
        val map = DataMap.fromByteArray(message.data)
        // Was erst nach dem Beenden eintrifft, zählt nicht mehr
        fun points(key: String) = map.getFloatArray(key)?.toList().orEmpty().chunked(2) { Offset(it[0], it[1]) }
        val next = Now(
            map.getString("speed", "–"), map.getString("speedUnit", "km/h"), map.getString("seconds", ""), map.getString("forces", ""), map.getFloat("share", 0f),
            map.getStringArray("lightNames").orEmpty().toList().zip(map.getIntegerArrayList("lights").orEmpty()),
            Circle(points("push").firstOrNull(), points("reach"), map.getStringArray("peaks").orEmpty().toList(), map.getString("pushText", ""), points("spots"))
        )
        main.post { if (card.on) now = next }
    }

    private fun take(map: DataMap) = show(
        Card(
            map.getString("mode", "off"), map.getString("title", ""), map.getString("value", "–"), map.getString("unit", "s"), map.getString("label", ""), map.getString("detail", ""),
            map.getBoolean("on"), map.getString("button"), map.getStringArray("goals")?.toList().orEmpty(), map.getInt("goal"), map.getString("hint"),
            map.getString("goalTitle")
        )
    )

    fun show(next: Card) {
        main.removeCallbacks(fail)
        waiting = false
        val before = card.mode
        card = next
        if (!next.on) now = Now()
        if (next.mode != before) when (next.mode) {
            "running" -> buzz(120)
            "done" -> buzz(80, 80, 80)
            "best" -> buzz(80, 80, 80, 80, 300)
            "ready" -> if (before == "wait") buzz(40)
        }
    }

    /** Abwechselnd an und aus, in ms. */
    private fun buzz(vararg pattern: Long) {
        context.getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createWaveform(longArrayOf(0) + pattern, -1))
    }

    companion object {
        const val STATE = "/state"
        const val LIVE = "/live"
        const val COMMAND = "/command"
    }
}
