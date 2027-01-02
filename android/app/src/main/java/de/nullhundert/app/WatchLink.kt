package de.nullhundert.app

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.google.android.gms.wearable.DataMap
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataMapRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt

/** Hält die App auf der Uhr (Wear OS) auf dem Stand. Ohne Uhr oder Google-Play-Dienste passiert nichts. */
object WatchLink {

    private const val STATE = "/state"
    private const val LIVE = "/live"
    const val COMMAND = "/command"
    private const val EVERY = 250L // ms zwischen zwei laufenden Werten

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())
    private var told = ""
    private val publish = Runnable { state(null) }
    private val onChange: () -> Unit = {
        // Mehrere Änderungen auf einmal ergeben eine Nachricht
        main.removeCallbacks(publish)
        main.post(publish)
    }
    private val tick = object : Runnable {
        override fun run() {
            live()
            if (Runs.phase != Phase.OFF && (Pro.on || Runs.demo)) main.postDelayed(this, EVERY)
        }
    }

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        Runs.addListener(onChange)
        onChange()
    }

    /** hint steht auf der Uhr, wenn ein Befehl nicht geklappt hat. */
    fun state(hint: String?) {
        val texts = Language.wrap(app)
        // Ohne Pro sagt die Uhr nur, wo man es freischaltet. Die Demo zeigt sie trotzdem.
        val locked = !Pro.on && !Runs.demo
        val card = if (locked) MainCard(CardState.OFF, texts.getString(R.string.pro_name), texts.getString(R.string.pro_unlock), null) else MainCard.of(texts, brief = true)
        val on = Runs.phase != Phase.OFF && !locked
        val request = PutDataMapRequest.create(STATE)
        request.dataMap.apply {
            putString("mode", card.state.name.lowercase())
            putString("title", card.title)
            putString("value", card.value)
            putString("unit", card.unit)
            putString("label", listOfNotNull(card.label, card.side?.let { (value, unit) -> "$value $unit" }).joinToString())
            putString("detail", card.detail.orEmpty())
            putBoolean("on", on)
            putString("button", Language.wrap(app).getString(if (on) R.string.watch_stop else R.string.watch_start))
            putStringArray("goals", Runs.splits.map { it.title }.toTypedArray())
            putInt("goal", Runs.splits.indexOf(Runs.main))
            putString("goalTitle", Language.wrap(app).getString(R.string.watch_goal))
            if (hint != null) putString("hint", hint)
        }
        val key = request.dataMap.toString()
        if (key == told && hint == null) return
        told = key
        request.dataMap.putLong("stamp", System.currentTimeMillis())
        Wearable.getDataClient(app).putDataItem(request.asPutDataRequest().setUrgent()).addOnFailureListener { Log.i("Nullhundert", "Keine Uhr", it) }
        main.removeCallbacks(tick)
        if (on) main.post(tick)
    }

    /**
     * G-Kreis: push = was gerade wirkt, fehlt ohne Fahrtrichtung, pushText = dasselbe als Zahl, reach = Umriss der Karte, spots = ihre Punkte, alles als quer, längs in g.
     * peaks = Höchstwerte in der Reihenfolge oben, links, rechts, unten wie neben dem großen Kreis auf dem Handy
     */
    private fun DataMap.putForces(live: Live?) {
        if (live == null) return
        if (live.aligned) {
            putFloatArray("push", floatArrayOf(live.right.toFloat(), live.forward.toFloat()))
            putString("pushText", LivePainter.g(hypot(live.forward, live.right)))
        }
        if (live.map.isNotEmpty()) putFloatArray("reach", GMap.hull(live.map).flatMap { listOf(it.right.toFloat(), it.forward.toFloat()) }.toFloatArray())
        putFloatArray("spots", live.map.flatMap { listOf(it.right.toFloat(), it.forward.toFloat()) }.toFloatArray())
        fun high(most: Double, now: Double, side: (GPoint) -> Double) =
            maxOf(most, live.map.reach(side), if (live.aligned) now else 0.0).let { if (it > 0.005) LivePainter.g(it) else "–" }
        val highest = Runs.highest
        putStringArray("peaks", arrayOf(
            high(highest.brake, -live.forward) { -it.forward }, high(highest.right, live.right) { it.right },
            high(highest.left, -live.right) { -it.right }, high(highest.gas, live.forward) { it.forward }
        ))
    }

    private var nodes = emptyList<String>()
    private var askedAt = 0L

    private fun live() {
        val now = System.currentTimeMillis()
        if (now - askedAt > 10_000) {
            askedAt = now
            Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener { list -> nodes = list.map { it.id } }
        }
        if (nodes.isEmpty()) return
        val live = Runs.live?.current()
        val kmh = live?.takeIf { it.gps }?.kmh
        val goal = Runs.main
        val data = DataMap().apply {
            // Bei einer Strecke als Ziel zählt im Lauf zuerst der Weg
            val way = Runs.watch.meters?.takeIf { goal.isWay && Runs.watch.active }
            val pace = kmh?.let { "${Units.shown(it)}" } ?: "–"
            putString("speed", way?.let { "${it.roundToInt()}" } ?: pace)
            putString("speedUnit", if (way != null) "m" else Units.name)
            val forces = live?.takeIf { it.gps && it.aligned && it.kmh > 3 }
            putString("forces", Spots.hint(Language.wrap(app), Runs.shownPhase) ?: if (way != null) "$pace ${Units.name}" else forces?.let { Language.wrap(app).getString(R.string.car_live_detail, LivePainter.g(it.forward), LivePainter.g(it.right)) }.orEmpty())
            putForces(live)
            putString("seconds", Runs.watch.seconds?.let { "${Garage.decimal(floor(it * 10) / 10, 1)} s" }.orEmpty())
            Lamp.all(Language.wrap(app), live).let { lights ->
                putStringArray("lightNames", lights.map { it.name }.toTypedArray())
                putIntegerArrayList("lights", ArrayList(lights.map { it.state }))
            }
            putFloat("share", min(1.0, if (goal.isWay) (Runs.watch.meters ?: 0.0) / goal.meters else (kmh ?: 0.0) / if (goal.brakes) goal.from else goal.to).toFloat())
        }.toByteArray()
        for (node in nodes) Wearable.getMessageClient(app).sendMessage(node, LIVE, data)
    }
}

/** Befehle von der Uhr. Android startet diesen Dienst auch, wenn die App zu ist. */
class WatchListener : WearableListenerService() {

    override fun onMessageReceived(message: MessageEvent) {
        if (message.path != WatchLink.COMMAND) return
        val words = String(message.data).split(' ')
        Handler(Looper.getMainLooper()).post {
            Runs.init(this)
            WatchLink.init(this)
            when (words[0]) {
                "start" -> start()
                "stop" -> if (Runs.phase != Phase.OFF) MeasureService.stop(this)
                "goal" -> words.getOrNull(1)?.toIntOrNull()?.let(Runs.splits::getOrNull)?.let(Runs::chooseMain)
            }
        }
    }

    /** Ist die App zu, lässt Android den Start nur mit Standort im Hintergrund zu. */
    private fun start() {
        if (!Pro.on) return WatchLink.state(Language.wrap(this).getString(R.string.pro_unlock))
        if (Runs.phase != Phase.OFF || MeasureService.startWaiting()) return
        try {
            MeasureService.start(this)
        } catch (e: RuntimeException) {
            Log.w("Nullhundert", "Start von der Uhr abgelehnt", e)
            WatchLink.state(Language.wrap(this).getString(R.string.watch_open_phone))
        }
    }
}
