package de.nullhundert.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.res.Resources
import android.content.pm.PackageManager
import android.media.MediaDescription
import android.media.MediaMetadata
import android.media.browse.MediaBrowser.MediaItem
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.media.MediaBrowserService
import android.util.Log
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.floor
import kotlin.math.roundToInt

/** Misst im Hintergrund und liefert Android Auto Listen, Zustand und Ergebnis. */
class MeasureService : MediaBrowserService() {

    private lateinit var session: MediaSession
    private var announcer: Announcer? = null

    /** Vordergrunddienst läuft. Nur dann darf die App den Standort im Hintergrund nutzen. */
    private var started = false

    /** Startklar nach dem Verlassen der App: Der Dienst läuft im Vordergrund weiter, darf also den Standort nutzen, misst aber nicht. */
    private var waiting = false
    private var linked = false
    private var usedAt = 0L
    private val waitTick = object : Runnable {
        override fun run() {
            if (!waiting) return
            val now = SystemClock.elapsedRealtime()
            // Nur mit Android Auto, eine kurze Unterbrechung ist erlaubt
            if (linked) usedAt = now
            if (now - usedAt > GAP) {
                endWaiting()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            } else handler.postDelayed(this, 30_000)
        }
    }
    private val awake by lazy {
        getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "nullhundert:messung").apply { setReferenceCounted(false) }
    }
    private var caller = SpotCaller()
    private var paused = false

    /** Simulierte Fahrt statt der Sensoren */
    private var demo: Demo? = null
    private var demoTime = 0L
    private var samples = 0
    private val demoTick = object : Runnable {
        override fun run() {
            val now = SystemClock.elapsedRealtime()
            val goesOn = demo?.advance((now - demoTime) / 1000.0) ?: return
            demoTime = now
            if (goesOn) handler.postDelayed(this, 50) else endFromCar()
        }
    }

    /** Android hat den Start im Auto abgelehnt, dann hilft nur das Handy. */
    private var carStartFailed = false

    /** Lauf, der gerade im Auto-Player steht. Sonst zeigt er den Zustand. */
    private var shownRun: SavedRun? = null

    private val measurer = Measurer(splits = { Split.measured(Runs.splits) }, onPhase = { onPhase(it) }, onRun = { result, recording -> onRun(result, recording) }, launch = { Runs.launch })
    private val live = LiveTracker()
    private var shownSince = 0L

    /** Zeichnet die ganze Fahrt auf, auch über eine Pause im Auto hinweg. */
    private var recorder: DriveRecorder? = null
    private var driveSaved = 0L
    private var carDrawn = 0L
    private var startedAt = 0L // Beginn der Messung, für das letzte Ergebnis

    private val handler = Handler(Looper.getMainLooper())
    private val autoStop = AutoStop()
    private val carLink by lazy {
        CarLink(this) { on ->
            linked = on
            autoStop.linkChanged(on, SystemClock.elapsedRealtime())
            checkAutoStop()
        }
    }
    private val autoStopTick = object : Runnable {
        override fun run() {
            if (!checkAutoStop() && started) handler.postDelayed(this, 10_000)
        }
    }

    private val sensors by lazy {
        MotionSensors(
            this,
            onImu = ::onImu,
            onFix = ::onFix,
            needsSpeed = { measurer.phase == Phase.RUNNING },
            onAir = ::onAir,
            onObd = ::onObd,
            onSensor = ::onSensor,
            onWeak = { live.onWeak(it) }
        )
    }

    private fun onImu(sample: Imu) {
        live.onImu(sample)
        measurer.onImu(sample)
        val watch = Runs.watch
        val was = watch.active
        watch.update(sample.t, live.kmh, if (measurer.phase == Phase.RUNNING) measurer.start else null, Runs.main, Runs.rollout)
        if (watch.active != was) {
            if (watch.active) Runs.hill.enter() else Runs.hill.leave(watch.seconds != null)
            Runs.timing = watch.active
            if (watch.active && measurer.phase != Phase.RUNNING) beginRun()
            showInCar()
        }
        // Ohne frisches GPS, etwa im Tunnel, gilt die letzte Genauigkeit nicht mehr
        if (++samples % 100 == 0 && !live.current().gps && Runs.accuracy != null) {
            Runs.accuracy = null
            showInCar()
        }
        if (samples % 5 == 0) {
            ShiftTone.update(live)
            Runs.watchEffort(live)
        }
    }

    private fun onSensor(boxed: Boolean) {
        Runs.boxed = boxed
        live.moved(boxed)
        if (measurer.phase != Phase.OFF) measurer.begin()
    }

    private fun onAir(air: Air) {
        measurer.onAir(air)
        Runs.trip.onAir(air)
        Runs.hill.onAir(air)
        recorder?.onAir(air)
    }

    /** Ein neuer Lauf beginnt: altes Ergebnis weg, Spitzenwerte von vorn. */
    private fun beginRun() {
        shownRun = null
        Runs.clearFinished()
        live.resetPeaks()
        Runs.log.resetPeaks()
        Runs.effort.resetPeak()
    }

    private fun saveDrive() {
        driveSaved = SystemClock.elapsedRealtime()
        recorder?.let(Runs::saveDrive)
        Runs.saveTrip()
    }

    private fun onObd(t: Double, values: Map<ObdValue, Double>) {
        if (demo != null) Radio.countObd(values)
        val fix = CarData.take(t, values)
        recorder?.onObd(CarData.latest, Runs.shownValues(), CarData.gross)
        if (fix != null) measurer.onFix(fix)
    }

    private fun onFix(raw: Fix) {
        if (raw.between) {
            live.quick(raw)
            watchSpot(raw)
            return measurer.onFix(raw)
        }
        val fix = CarData.fix(raw)
        Runs.gpsSource = fix.source
        live.onFix(fix)
        watchSpot(fix)
        Runs.trip.onFix(fix)
        Runs.hill.onFix(fix)
        Runs.watchMaxima(fix)
        recorder?.onFix(fix)
        if (SystemClock.elapsedRealtime() - driveSaved > SAVE_DRIVE) saveDrive()
        val meters = fix.accuracy?.let { ceil(it).toInt() }
        val wasPoor = Runs.poorGps
        // War es im Lauf einmal zu ungenau, bleibt der Hinweis bis zum Ende stehen
        Runs.accuracy = if (wasPoor && measurer.phase == Phase.RUNNING) max(Runs.accuracy ?: 0, meters ?: 0) else meters
        if (Runs.poorGps != wasPoor) showInCar()
        if (fix.speed > 2) autoStop.active(SystemClock.elapsedRealtime())
        measurer.onFix(fix)
        Runs.publish(measurer.phase, (fix.speed * 3.6).roundToInt())
        refreshCarLive()
        checkAutoStop()
    }

    /** Wie weit es noch bis zum gemerkten Startpunkt ist, mit Ansage beim Näherkommen. */
    private fun watchSpot(fix: Fix) {
        val spot = Runs.spot ?: return
        if (measurer.phase == Phase.RUNNING || Runs.watch.active) return
        val near = Spots.approach(spot, fix) ?: return
        Runs.near = near
        val meters = caller.next(near) ?: return
        // Beim ersten Mal auch, was dort zuletzt gemessen wurde
        val before = if (meters > 0 && !caller.told) Runs.all.find { it.time == spot.time } else null
        caller.told = true
        val voice = announcer?.takeIf { Runs.voice } ?: return
        val words = if (meters > 0) getString(R.string.say_spot_in, meters) else getString(if (spot.rolling) R.string.say_spot_go else R.string.spot_title)
        voice.say(listOfNotNull(words, before?.let { getString(R.string.say_spot_last, voice.result(it)) }).joinToString(". "))
    }

    private var knownRuns = ""
    private var knownSplits = ""
    private var knownLanguage: Locale? = null
    private var knownLock = false
    private val onRunsChange: () -> Unit = {
        if (locked != knownLock) {
            knownLock = locked
            for (list in listOf(ROOT, TAB_MEASURE, TAB_SPLITS, TAB_RUNS, TAB_BEST)) notifyChildrenChanged(list)
            showInCar()
        }
        val splitsKey = "${Runs.main.key} ${Runs.splits} ${Units.name} ${Runs.rollout}"
        val runsKey = Runs.own.let { "${it.size} ${it.firstOrNull()?.time} ${Runs.car?.id} $splitsKey" }
        if (runsKey != knownRuns) {
            knownRuns = runsKey
            notifyChildrenChanged(TAB_RUNS)
            notifyChildrenChanged(TAB_BEST)
        }
        if (splitsKey != knownSplits) {
            knownSplits = splitsKey
            notifyChildrenChanged(TAB_SPLITS)
            showInCar()
        }
        if (Language.locale != knownLanguage) {
            knownLanguage = Language.locale
            createChannel()
            for (list in listOf(ROOT, TAB_MEASURE, TAB_SPLITS, TAB_RUNS, TAB_BEST)) notifyChildrenChanged(list)
            showInCar()
            if (started) {
                getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification())
            }
        }
    }

    /** Alle Texte dieses Dienstes in der gewählten Sprache. */
    override fun getResources(): Resources = Language.resources(baseContext)

    override fun onCreate() {
        super.onCreate()
        Runs.init(this)
        Radio.init(this)
        WatchLink.init(this)
        ShiftTone.init(this)
        instance = this
        knownLanguage = Language.locale
        knownLock = locked
        Runs.addListener(onRunsChange)
        createChannel()

        session = MediaSession(this, "Nullhundert")
        session.setCallback(object : MediaSession.Callback() {
            override fun onPlay() = playFromCar()
            override fun onPause() = pause()
            override fun onStop() = pause()
            override fun onSkipToNext() = shiftGoal(1)
            override fun onSkipToPrevious() = shiftGoal(-1)
            override fun onPlayFromSearch(query: String?, extras: Bundle?) = playFromCar()

            override fun onPlayFromMediaId(mediaId: String?, extras: Bundle?) {
                if (mediaId == END_ID) {
                    endFromCar()
                    return
                }
                if (mediaId == VOICE_ID || mediaId == LIVE_ID) {
                    // Nur umschalten, die Messung bleibt, wie sie ist
                    if (mediaId == VOICE_ID) Runs.voice = !Runs.voice else Runs.carLive = !Runs.carLive
                    notifyChildrenChanged(TAB_MEASURE)
                    showInCar()
                    return
                }
                val split = Runs.splits.find { it.key == mediaId }
                if (split != null) Runs.chooseMain(split)
                val run = mediaId?.let { Runs.find(it) }
                if (run != null) {
                    show(run)
                } else {
                    playFromCar()
                }
            }
        })
        session.isActive = true
        showInCar()
        sessionToken = session.sessionToken
    }

    /** Ein zweiter Aufruf ändert nur den Namen. */
    private fun createChannel() = getSystemService(NotificationManager::class.java).createNotificationChannel(
        NotificationChannel(CHANNEL, getString(R.string.channel_measure), NotificationManager.IMPORTANCE_LOW)
    )

    override fun onDestroy() {
        instance = null
        endWaiting()
        stopMeasuring()
        Runs.removeListener(onRunsChange)
        session.release()
        super.onDestroy()
    }

    // --- Starten und beenden ---

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            endFromCar()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_REST) {
            endWaiting()
            if (!started) {
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        val ready = intent?.action == ACTION_READY && !started
        try {
            startForeground(NOTIFICATION_ID, buildNotification(ready))
        } catch (e: RuntimeException) {
            Log.w(TAG, "Vordergrunddienst abgelehnt", e)
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_READY) {
            if (ready && hidden) beginWaiting() else if (ready) {
                // Schon wieder zurück in der App
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
            return START_NOT_STICKY
        }
        carStartFailed = false
        val fresh = !started
        val kind = intent?.getStringExtra(EXTRA_DEMO)
        if (fresh && kind != null) {
            demo = Demo(DemoKind.valueOf(kind), Runs.main, Runs.car, Runs.freshLoad, Runs.demoGps, Runs.demoObd, { onImu(it) }, ::onFix, ::onAir, ::onObd, ::onSensor)
            Runs.demo = true
        }
        prepare()
        // Nach einem Start im Auto läuft die Messung schon
        if (fresh || paused) resume()
        return START_NOT_STICKY
    }

    /** Startklar bleiben: Geräte bleiben verbunden, und die Messung lässt sich im Auto und auf der Uhr starten. */
    private fun beginWaiting() {
        waiting = true
        usedAt = SystemClock.elapsedRealtime()
        Radio.ready(true)
        carLink.start()
        handler.removeCallbacks(waitTick)
        handler.postDelayed(waitTick, 30_000)
        showInCar()
    }

    private fun endWaiting() {
        if (!waiting) return
        waiting = false
        handler.removeCallbacks(waitTick)
        Radio.ready(false)
        if (!started) carLink.stop()
        showInCar()
    }

    private fun prepare() {
        if (started) return
        started = true
        paused = true
        startedAt = System.currentTimeMillis()
        if (demo == null) Radio.measure(true)
        announcer = Announcer(this)
        caller = SpotCaller()
        autoStop.begin(SystemClock.elapsedRealtime())
        endWaiting()
        carLink.start()
        handler.postDelayed(autoStopTick, 10_000)
        notifyChildrenChanged(TAB_MEASURE)
    }

    /** Auto und Uhr gehören zu Pro. Die Demo zeigt sie trotzdem. */
    private val locked get() = !Pro.on && demo == null

    private fun playFromCar() {
        if (locked) return showInCar()
        autoStop.active(SystemClock.elapsedRealtime())
        if (!started) startFromCar()
        resume()
    }

    /**
     * Start ohne Handy. Braucht den Standort im Hintergrund.
     * startForeground kommt zuerst: Lehnt Android ab, gibt es nur eine Ausnahme und keinen Absturz.
     */
    private fun startFromCar() {
        if (!waiting && !canStartInCar(this)) return
        try {
            startForeground(NOTIFICATION_ID, buildNotification())
            if (!waiting) startService(Intent(this, MeasureService::class.java).setAction(ACTION_START))
            prepare()
        } catch (e: RuntimeException) {
            Log.w(TAG, "Start im Auto abgelehnt", e)
            stopForeground(STOP_FOREGROUND_REMOVE)
            carStartFailed = true
        }
    }

    private fun endFromCar() {
        // Ist die App nicht zu sehen, wartet sie danach auf den nächsten Start
        val waits = started && hidden && wantsReady(this)
        if (waits) Radio.ready(true) // sonst trennen sich die Geräte kurz und müssen sich neu verbinden
        stopMeasuring(waits)
        if (waits) {
            beginWaiting()
            getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, buildNotification(true))
        } else {
            endWaiting()
            stopSelf()
        }
    }

    private fun checkAutoStop(): Boolean {
        if (!started) return false
        val due = autoStop.isDue(SystemClock.elapsedRealtime(), Runs.idleMinutes, Runs.stopOnDisconnect)
        if (due) endFromCar()
        return due
    }

    /** keep = Der Dienst bleibt im Vordergrund. */
    private fun stopMeasuring(keep: Boolean = false) {
        handler.removeCallbacks(demoTick)
        demo = null
        sensors.stop()
        measurer.stop()
        saveDrive()
        recorder = null
        Runs.closeDrive()
        stopWatch()
        announcer?.close()
        announcer = null
        val wasStarted = started
        if (started && !keep) stopForeground(STOP_FOREGROUND_REMOVE)
        started = false
        if (wasStarted) CarData.remember() // solange der Adapter noch verbunden ist
        Radio.measure(false)
        if (awake.isHeld) awake.release()
        Runs.near = null
        Runs.relearn = null
        if (!waiting) carLink.stop()
        handler.removeCallbacks(autoStopTick)
        if (wasStarted) notifyChildrenChanged(TAB_MEASURE)
        paused = false
        Runs.live = null
        shownRun = null
        Runs.demo = false
        Runs.accuracy = null
        Runs.gpsSource = null
        Runs.boxed = false
        Runs.log.reset()
        Runs.publish(Phase.OFF, null)
        showInCar()
    }

    private fun stopWatch() {
        Runs.watch.reset()
        Runs.hill.reset()
        Runs.effort.reset()
        Runs.timing = false
    }

    private fun resume() {
        shownRun = null
        if (started && paused) {
            paused = false
            live.keeps = demo == null
            live.draws = true
            if (demo != null) live.reset() else {
                live.restart(Runs.lastTracker ?: live, renew = true)
                Runs.lastTracker = live
            }
            if (demo != null) {
                demoTime = SystemClock.elapsedRealtime()
                handler.post(demoTick)
            } else if (!sensors.start(live.onBox)) {
                stopMeasuring()
                stopSelf()
                return
            }
            // Sonst schläft der Sensor bei gesperrtem Handy ein
            awake.acquire(LONGEST)
            Runs.relearn = {
                if (measurer.phase != Phase.RUNNING) {
                    live.calibrate()
                    measurer.begin()
                }
            }
            Runs.beginTrip()
            Runs.log.reset()
            CarData.recall()
            Runs.live = live
            if (recorder == null) {
                recorder = DriveRecorder(System::currentTimeMillis)
                driveSaved = SystemClock.elapsedRealtime()
            }
            Runs.boxed = live.onBox
            measurer.begin()
        }
        showInCar()
    }

    private fun pause() {
        if (started && !paused) {
            paused = true
            handler.removeCallbacks(demoTick)
            if (awake.isHeld) awake.release()
            sensors.stop()
            measurer.stop()
            saveDrive()
            CarData.remember()
            stopWatch()
            Runs.live = null
            Runs.accuracy = null
        }
        showInCar()
    }

    // --- Ereignisse aus der Messung ---

    private fun onPhase(phase: Phase) {
        Runs.publish(phase, if (phase == Phase.OFF) null else Runs.speed)
        // Das Ergebnis bleibt stehen, bis der nächste Lauf beginnt.
        if (phase == Phase.RUNNING) {
            beginRun()
            live.launch(measurer.start)
        }
        showInCar()
    }

    private fun onRun(result: RunResult, recording: Recording) {
        val run = Runs.add(result, recording, live.forces(recording.samples, result.begin, result.begin + (result.curve.size - 1) * 0.1))
        show(run)
        if (Runs.voice) announcer?.announce(run)
        WeatherLoader.update()
    }

    // --- Anzeige im Auto ---

    private fun show(run: SavedRun) {
        shownRun = run
        shownSince = SystemClock.elapsedRealtime()
        showInCar()
    }

    /** Live-Bild höchstens einmal pro Sekunde. Ein Ergebnis bleibt vorher eine Weile stehen und danach, solange das Auto steht. */
    private fun refreshCarLive() {
        if (!Runs.carLive || !started || paused) return
        val now = SystemClock.elapsedRealtime()
        val run = shownRun
        if (run != null && (now - shownSince < Runs.SHOW_RESULT || (live.current().kmh <= 3 && run.time >= startedAt))) {
            // Nach der Weile sagt die kleine Zeile, dass es weitergehen kann
            if (now - shownSince > Runs.SHOW_RESULT && now - carDrawn > 5000) showInCar()
            return
        }
        if (now - carDrawn < 900) return
        shownRun = null
        showInCar()
    }

    private var goalUntil = 0L
    private val redraw = Runnable { showInCar() }

    /** Vor und Zurück wechseln das Ziel. Es steht kurz groß da, die Messung läuft weiter. */
    private fun shiftGoal(by: Int) {
        if (locked) return
        val list = Runs.splits
        goalUntil = SystemClock.elapsedRealtime() + SHOW_GOAL
        Runs.chooseMain(list[(list.indexOf(Runs.main) + by).mod(list.size)])
        showInCar()
        handler.removeCallbacks(redraw)
        handler.postDelayed(redraw, SHOW_GOAL + 50)
    }

    /** Die gewählten Werte, siehe CarValue */
    private fun carLine(snapshot: Live, seconds: Double?, way: String?) =
        CarValue.line(this, Runs.carValues, seconds, way, snapshot, Runs.hill.view().grade, Runs.carObdNow())

    private fun showInCar() {
        val goal = Runs.main.takeIf { SystemClock.elapsedRealtime() < goalUntil }
        val run = shownRun.takeIf { !locked }
        val snapshot = if (run == null && !locked && Runs.carLive && started && !paused) live.current().takeIf { it.gps && Runs.phase != Phase.OFF } else null
        val phase = Runs.shownPhase
        val look = when {
            run != null -> if (run.isBest && run.gap() != null) CardState.BEST else CardState.DONE
            !started || paused -> CardState.WAIT
            phase == Phase.RUNNING -> CardState.RUNNING
            phase.canGo -> CardState.READY
            else -> CardState.WAIT
        }
        carDrawn = SystemClock.elapsedRealtime()
        val title: String
        val detail: String
        if (goal != null) {
            title = "${getString(R.string.car_goal)} ${goal.title}"
            detail = Runs.bestRun(goal, Runs.counted(Runs.own))?.text(goal)?.let { "${getString(if (goal.brakes) R.string.best_braking else R.string.best_time)}: $it" }.orEmpty()
        } else if (run != null) {
            title = run.headlineText
            val again = started && !paused && measurer.phase.canGo
            val late = SystemClock.elapsedRealtime() - shownSince > Runs.SHOW_RESULT
            detail = run.comparison(this).takeUnless { again && late } ?: when {
                again -> getString(R.string.car_ready_again)
                else -> run.summary().ifEmpty { run.date() }
            }
        } else if (snapshot != null) {
            // Im Lauf stehen Zeit und zweiter Wert darunter. Ist das Ziel eine Strecke, zählt zuerst der Weg.
            val way = "${Runs.watch.meters?.roundToInt() ?: 0} m"
            val pace = "${Units.shown(snapshot.kmh)} ${Units.name}"
            title = if (Runs.main.isWay && Runs.watch.active) way else pace
            // Im Stand zählt der Hinweis, in Fahrt die G-Kräfte. „Anhalten“ wäre dann eine falsche Anweisung.
            val driving = snapshot.kmh > 3
            // Bei Zielen aus der Fahrt sieht man sonst nicht, worauf die App wartet
            val label = Runs.main.label
            val doing = when {
                phase == Phase.RUNNING && !phase.isEarly -> getString(R.string.car_running, label)
                phase.canGo && !phase.isEarly -> getString(R.string.car_ready_for, label)
                else -> phase.title(this)
            }
            val last = Runs.own.firstOrNull()?.takeIf { it.time >= startedAt && phase != Phase.RUNNING }
            val spot = Spots.hint(this, phase)
            detail = if (spot != null) spot else (if (phase.canGo || !driving) "$doing · " else "") + if (Runs.watch.active) {
                carLine(snapshot, floor((Runs.watch.seconds ?: 0.0) * 10) / 10, if (Runs.main.isWay) pace else way).ifEmpty { label }
            } else if (last != null && !Runs.poorGps && (phase.canGo || !driving)) {
                getString(R.string.car_last, last.headlineText)
            } else if (driving && !Runs.poorGps && !phase.isEarly) {
                carLine(snapshot, null, null).ifEmpty { phase.brief(this) }
            } else {
                phase.brief(this)
            }
        } else if (locked) {
            title = getString(R.string.pro_name)
            detail = getString(R.string.pro_unlock)
        } else if (!started && (waiting || (!carStartFailed && canStartInCar(this)))) {
            title = getString(R.string.app_name)
            detail = getString(R.string.car_play_starts)
        } else if (!started) {
            title = getString(R.string.car_start_on_phone)
            detail = getString(R.string.car_start_on_phone_detail)
        } else if (paused) {
            title = getString(R.string.car_paused)
            detail = getString(R.string.car_paused_detail)
        } else {
            title = Runs.shownPhase.title(this)
            detail = Runs.shownPhase.brief(this)
        }
        session.setMetadata(
            MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_MEDIA_ID, run?.id ?: STATUS_ID)
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, detail)
                .putBitmap(
                    MediaMetadata.METADATA_KEY_ALBUM_ART,
                    when {
                        goal != null -> CurvePainter.goal(goal, getString(R.string.car_goal), 480)
                        run != null -> CurvePainter.cover(run, 480, Palette.car(look))
                        snapshot != null -> LivePainter.car(snapshot, 480, Palette.car(look), Runs.watch.meters.takeIf { Runs.main.isWay && Runs.watch.active }, if (phase == Phase.RUNNING) emptyList() else Lamp.all(this, snapshot))
                        else -> CurvePainter.status(Runs.shownPhase.canGo, 320)
                    }
                )
                .build()
        )
        val state = if (started && !paused) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_STOP or
                        PlaybackState.ACTION_SKIP_TO_NEXT or PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_PLAY_FROM_MEDIA_ID or PlaybackState.ACTION_PLAY_FROM_SEARCH
                )
                .setState(
                    state, PlaybackState.PLAYBACK_POSITION_UNKNOWN,
                    if (state == PlaybackState.STATE_PLAYING) 1f else 0f, SystemClock.elapsedRealtime()
                )
                .build()
        )
    }

    override fun onGetRoot(clientPackageName: String, clientUid: Int, rootHints: Bundle?): BrowserRoot {
        return BrowserRoot(ROOT, null)
    }

    override fun onLoadChildren(parentId: String, result: Result<MutableList<MediaItem>>) {
        // Ohne Pro steht dort nur, wo man es freischaltet
        val items = if (locked) mutableListOf<MediaItem>().apply {
            if (parentId == ROOT) add(tab(TAB_MEASURE, R.string.car_tab_measure, "ic_measure")) else add(
                MediaItem(
                    MediaDescription.Builder().setMediaId(STATUS_ID).setTitle(getString(R.string.pro_name)).setSubtitle(getString(R.string.pro_unlock))
                        .setIconBitmap(CurvePainter.status(false, 128)).build(),
                    MediaItem.FLAG_PLAYABLE
                )
            )
        } else when (parentId) {
            ROOT -> mutableListOf(
                tab(TAB_MEASURE, R.string.car_tab_measure, "ic_measure"),
                tab(TAB_SPLITS, R.string.car_tab_splits, "ic_splits"),
                tab(TAB_BEST, R.string.car_tab_best, "ic_best"),
                tab(TAB_RUNS, R.string.car_tab_runs, "ic_runs")
            )
            TAB_MEASURE -> mutableListOf(
                MediaItem(
                    MediaDescription.Builder()
                        .setMediaId(STATUS_ID)
                        .setTitle(getString(R.string.car_tab_measure))
                        .setSubtitle(getString(R.string.phase_ready_detail))
                        .setIconBitmap(CurvePainter.status(true, 128))
                        .build(),
                    MediaItem.FLAG_PLAYABLE
                ),
                MediaItem(
                    MediaDescription.Builder()
                        .setMediaId(LIVE_ID)
                        .setTitle(getString(R.string.car_live))
                        .setSubtitle(getString(if (Runs.carLive) R.string.car_on else R.string.car_off))
                        .setIconBitmap(CurvePainter.status(Runs.carLive, 128))
                        .build(),
                    MediaItem.FLAG_PLAYABLE
                )
            ).apply {
                add(
                    MediaItem(
                        MediaDescription.Builder()
                            .setMediaId(VOICE_ID)
                            .setTitle(getString(R.string.voice))
                            .setSubtitle(getString(if (Runs.voice) R.string.car_on else R.string.car_off))
                            .setIconBitmap(CurvePainter.status(Runs.voice, 128))
                            .build(),
                        MediaItem.FLAG_PLAYABLE
                    )
                )
                if (started) add(
                    MediaItem(
                        MediaDescription.Builder()
                            .setMediaId(END_ID)
                            .setTitle(getString(R.string.stop))
                            .setSubtitle(getString(R.string.car_end_detail))
                            .setIconBitmap(CurvePainter.status(false, 128))
                            .build(),
                        MediaItem.FLAG_PLAYABLE
                    )
                )
            }
            TAB_SPLITS -> Runs.splits.mapTo(mutableListOf()) { split ->
                MediaItem(
                    MediaDescription.Builder()
                        .setMediaId(split.key)
                        .setTitle(split.title)
                        .setSubtitle(if (split == Runs.main) getString(R.string.goal) else "")
                        .setIconBitmap(CurvePainter.status(split == Runs.main, 128))
                        .build(),
                    MediaItem.FLAG_PLAYABLE
                )
            }
            // Bester Lauf je Abschnitt, antippen zeigt ihn groß
            TAB_BEST -> Runs.splits.mapNotNull { split -> Runs.bestRun(split, Runs.counted(Runs.own))?.let { split to it } }.mapTo(mutableListOf()) { (split, run) ->
                MediaItem(
                    MediaDescription.Builder()
                        .setMediaId(run.id)
                        .setTitle("${split.label} in ${run.text(split)}")
                        .setSubtitle(run.date())
                        .setIconBitmap(CurvePainter.cover(run.about(split), 128))
                        .build(),
                    MediaItem.FLAG_PLAYABLE
                )
            }
            TAB_RUNS -> Runs.own.take(12).mapTo(mutableListOf()) { run ->
                MediaItem(
                    MediaDescription.Builder()
                        .setMediaId(run.id)
                        .setTitle(run.headlineText)
                        .setSubtitle(listOf(run.date(), run.summary()).filter { it.isNotEmpty() }.joinToString(" · "))
                        .setIconBitmap(CurvePainter.status(false, 128))
                        .build(),
                    MediaItem.FLAG_PLAYABLE
                )
            }
            else -> mutableListOf()
        }
        result.sendResult(items)
    }

    private fun tab(id: String, titleRes: Int, icon: String) = MediaItem(
        MediaDescription.Builder()
            .setMediaId(id)
            .setTitle(getString(titleRes))
            .setIconUri(Uri.parse("android.resource://$packageName/drawable/$icon"))
            .build(),
        MediaItem.FLAG_BROWSABLE
    )

    private fun buildNotification(ready: Boolean = false): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
        )
        fun action(name: Int, what: String, code: Int): Notification.Action {
            val intent = Intent(this, MeasureService::class.java).setAction(what)
            val flags = PendingIntent.FLAG_IMMUTABLE
            val target = if (what == ACTION_START) PendingIntent.getForegroundService(this, code, intent, flags) else PendingIntent.getService(this, code, intent, flags)
            return Notification.Action.Builder(null, getString(name), target).build()
        }
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_measure)
            .setContentTitle(getString(if (ready) R.string.app_name else R.string.phase_running))
            .setContentText(getString(if (ready) R.string.ready_text else if (live.onBox || Runs.gps?.let { it.kind == GpsKind.RACEBOX && Radio.status(it).state == LinkState.ON } == true) R.string.still_box else R.string.still_phone))
            .setContentIntent(open)
            .apply {
                if (ready) {
                    addAction(action(R.string.start, ACTION_START, 1))
                    addAction(action(R.string.ready_end, ACTION_REST, 2))
                } else addAction(action(R.string.stop, ACTION_STOP, 3))
            }
            .build()
    }

    companion object {
        private const val TAG = "Nullhundert"
        private const val SAVE_DRIVE = 60_000L // ms, damit nach einem Absturz fast alles da ist
        private const val ACTION_START = "de.nullhundert.app.START"
        private const val ACTION_STOP = "de.nullhundert.app.STOP"
        private const val ACTION_READY = "de.nullhundert.app.READY"
        private const val ACTION_REST = "de.nullhundert.app.REST"
        private const val EXTRA_DEMO = "demo"
        private const val LONGEST = 12 * 3_600_000L // ms, danach darf das Handy auf jeden Fall wieder schlafen
        private var instance: MeasureService? = null

        /** Die App ist gerade nicht zu sehen. */
        private var hidden = false
        private const val ROOT = "root"
        private const val TAB_MEASURE = "measure"
        private const val TAB_SPLITS = "splits"
        private const val TAB_RUNS = "runs"
        private const val TAB_BEST = "best"
        private const val VOICE_ID = "voice"
        private const val STATUS_ID = "status"
        private const val SHOW_GOAL = 3000L // ms
        private const val LIVE_ID = "live"
        private const val END_ID = "end"
        private const val CHANNEL = "measure"
        private const val NOTIFICATION_ID = 1

        /** Vor Android 10 gab es keine eigene Berechtigung für den Hintergrund. */
        fun canStartInCar(context: Context): Boolean {
            fun granted(name: String) = context.checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED
            return granted(Manifest.permission.ACCESS_FINE_LOCATION) &&
                (Build.VERSION.SDK_INT < 29 || granted(BACKGROUND_LOCATION))
        }

        private const val GAP = 120_000L // ms, so lange darf Android Auto kurz weg sein

        /** Kennt die Verbindung schon, bevor die App verlassen wird */
        private var link: CarLink? = null

        /** Startklar bleibt die App nur, solange Android Auto verbunden ist. */
        private fun wantsReady(context: Context) = Runs.stay && (link?.linked == true || instance?.linked == true) &&
            context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED

        /** Beim Verlassen der App. Android zählt sie da noch als sichtbar, darum darf der Dienst starten und den Standort nutzen. */
        fun leave(context: Context) {
            hidden = true
            if (instance?.started == true || !wantsReady(context)) return
            try {
                context.startForegroundService(Intent(context, MeasureService::class.java).setAction(ACTION_READY))
            } catch (e: RuntimeException) {
                Log.w(TAG, "Startklar abgelehnt", e)
            }
        }

        fun comeBack(context: Context) {
            hidden = false
            if (link == null) link = CarLink(context.applicationContext).also { it.start() }
            if (instance?.waiting == true) context.startService(Intent(context, MeasureService::class.java).setAction(ACTION_REST))
        }

        /** Start aus dem Hintergrund, etwa von der Uhr. false, wenn die App nicht startklar ist. */
        fun startWaiting(): Boolean {
            val service = instance?.takeIf { it.waiting } ?: return false
            service.playFromCar()
            return service.started
        }

        const val BACKGROUND_LOCATION = "android.permission.ACCESS_BACKGROUND_LOCATION"

        /** Mit demo läuft eine simulierte Fahrt. */
        fun start(context: Context, demo: DemoKind? = null) {
            context.startForegroundService(
                Intent(context, MeasureService::class.java).setAction(ACTION_START).putExtra(EXTRA_DEMO, demo?.name)
            )
        }

        fun stop(context: Context) {
            context.startService(Intent(context, MeasureService::class.java).setAction(ACTION_STOP))
        }
    }
}
