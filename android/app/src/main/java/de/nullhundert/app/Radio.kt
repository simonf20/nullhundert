package de.nullhundert.app

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Verbindet das GPS-Gerät und den OBD-Adapter über Bluetooth LE, solange die App zu sehen ist, misst oder startklar ist.
 * Alles läuft auf dem Main-Thread. Die Geräte müssen in Android nicht gekoppelt sein.
 */
@SuppressLint("MissingPermission") // allowed prüft das vor jedem Zugriff
object Radio {

    /** Wer die Werte bekommt: Messdienst oder die Seite „Live“. */
    interface Listener {
        fun onFix(fix: Fix)

        /** Beschleunigung der RaceBox */
        fun onForce(sample: Imu)
        fun onObd(t: Double, values: Map<ObdValue, Double>)
    }

    var listener: Listener? = null

    /** Lernt gerade das Gaspedal an, dann bekommt nur er die Fahrzeugdaten. Läuft eine Messung, etwa in Android Auto gestartet, geht sie vor. */
    var teacher: PedalTeacher? = null
        get() = field.takeIf { Runs.phase == Phase.OFF }

    /** Wie oft die Geräte Werte liefern */
    val obdBeat = ObdBeat()
    private var gpsBeat = Beat()
    private val clock get() = SystemClock.elapsedRealtimeNanos() / 1e9
    val obdRate get() = obdBeat.rate(clock)
    val gpsRate get() = gpsBeat.rate(clock)
    fun countObd(values: Map<ObdValue, Double>) = obdBeat.add(clock, values)

    /** Dauer in ms und Größe einer Abfrage, siehe Elm. null ohne verbundenes Auto. */
    val lap: Pair<Double, Int>? get() = elm()?.takeIf { it.lap > 0 }?.let { it.lap to it.batch }

    /** Wann das externe GPS zuletzt etwas geliefert hat, in ms. So lange schweigt das GPS vom Handy. */
    private var fixAt = -EXTERNAL_HOLDS
    val hasFix get() = SystemClock.elapsedRealtime() - fixAt < EXTERNAL_HOLDS

    private val main = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.Main)
    private lateinit var app: Context
    private val adapter: BluetoothAdapter? by lazy { app.getSystemService(BluetoothManager::class.java)?.adapter }
    private val links = HashMap<String, Link>() // nach Adresse
    private var visible = false
    private var measuring = false
    private var waiting = false

    /** Seit wann das Auto nicht mehr antwortet, in ms. 0 = Es antwortet oder war noch nie da. */
    var obdLost = 0L
        private set

    /** Funde der Suche, null ohne Suche. */
    var found: List<Found>? = null
        private set

    val permissions = if (Build.VERSION.SDK_INT >= 31) {
        arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
    } else {
        arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
    }
    val allowed get() = permissions.all { app.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    val exists get() = adapter != null
    val isOn get() = adapter?.isEnabled == true

    fun init(context: Context) {
        if (::app.isInitialized) return
        app = context.applicationContext
        // Bluetooth kann jederzeit aus- und wieder eingeschaltet werden
        app.registerReceiver(object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                if (!isOn) links.values.toList().forEach { it.lost() }
                update()
            }
        }, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
    }

    fun show(on: Boolean) {
        visible = on
        update()
    }

    fun measure(on: Boolean) {
        measuring = on
        update()
    }

    /** Startklar: Die Geräte bleiben auch bei gesperrtem Handy verbunden. */
    fun ready(on: Boolean) {
        waiting = on
        update()
    }

    /** Sucht alle Geräte in der Nähe, für die Auswahl. */
    fun search(on: Boolean) {
        found = if (on) emptyList() else null
        update()
    }

    fun status(device: Device): LinkStatus = when {
        !isOn -> LinkStatus(LinkState.OFF)
        !allowed -> LinkStatus(LinkState.DENIED)
        else -> links[device.address]?.status ?: LinkStatus(LinkState.SEARCH)
    }

    /** Bringt Verbindungen und Suche auf den gewünschten Stand. */
    fun update() {
        if (!::app.isInitialized) return // etwa bei einem Befehl von der Uhr
        val wanted = if (visible || measuring || waiting) listOfNotNull(Runs.gps, Runs.obd) else emptyList()
        for (address in links.keys - wanted.map { it.address }.toSet()) links.remove(address)?.close()
        for (device in wanted) links.getOrPut(device.address) { Link(device) }
        scan()
        Runs.devicesChanged()
    }

    /** Fehler im Auto, null ohne verbundenes Auto. */
    suspend fun readCodes(): Codes? = elm()?.readAll()

    suspend fun clearCodes(): ClearAnswer = elm()?.clear() ?: ClearAnswer(ClearState.SILENT)

    private fun elm() = links[Runs.obd?.address]?.elm

    // --- Suche ---

    private var scanned: Any? = null
    private val scanner = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            main.post { onFound(result) }
        }
    }

    /** Gemerkte Geräte verbinden sich erst, wenn sie in der Nähe zu sehen sind. Das klappt sicherer als blindes Verbinden. */
    private fun scan() {
        val ready = allowed && isOn
        val missing = links.values.filter { !it.connected }.map { it.device.address }
        // Im Hintergrund reicht eine sparsame Suche
        val mode = if (visible || measuring) ScanSettings.SCAN_MODE_LOW_LATENCY else ScanSettings.SCAN_MODE_LOW_POWER
        val target: Any? = if (!ready) null else if (found != null) "alle" else missing.ifEmpty { null }?.let { it to mode }
        if (target == scanned) return
        try {
            val source = adapter?.bluetoothLeScanner
            if (scanned != null && ready) source?.stopScan(scanner)
            scanned = null
            if (target == null || source == null) return
            val filters = if (found != null) null else missing.map { ScanFilter.Builder().setDeviceAddress(it).build() }
            source.startScan(filters, ScanSettings.Builder().setScanMode(mode).build(), scanner)
            scanned = target
        } catch (e: RuntimeException) {
            Log.w(TAG, "Suche nicht möglich", e)
        }
    }

    private fun onFound(result: ScanResult) {
        val address = result.device.address
        links[address]?.connect(result.device)
        val list = found ?: return
        val name = result.scanRecord?.deviceName ?: result.device.name
        if (name.isNullOrEmpty() || list.any { it.address == address }) return
        val obd = Obd.isName(name) || result.scanRecord?.serviceUuids.orEmpty().any { it.uuid == shortUuid("fff0") }
        found = list + Found(address, name, GpsKind.of(name), obd)
        Runs.devicesChanged()
    }

    // --- Verbindung ---

    private class Link(val device: Device) : BluetoothGattCallback() {

        var status = LinkStatus(LinkState.SEARCH)
            private set
        private var gatt: BluetoothGatt? = null
        val connected get() = gatt != null

        /** Android erledigt immer nur einen Auftrag zur selben Zeit. */
        private val jobs = ArrayDeque<(BluetoothGatt) -> Boolean>()
        private var busy = false

        var elm: Elm? = null
            private set
        private var poll: Job? = null
        private var answers: UUID? = null
        private var stream = openStream()

        private fun openStream() = device.kind?.let { kind ->
            GpsStream(kind, {
                fixAt = SystemClock.elapsedRealtime()
                gpsBeat.add(it.t)
                listener?.onFix(it)
            }, { listener?.onForce(it) }) { message, force -> tell(LinkStatus(LinkState.ON, message.satellites, message.fix != null, force)) }
        }

        private fun tell(next: LinkStatus) {
            if (next == status) return
            if (device.kind == null) {
                if (next.state == LinkState.ON) obdLost = 0L else if (status.state == LinkState.ON) obdLost = SystemClock.elapsedRealtime()
            }
            status = next
            Runs.devicesChanged()
        }

        fun connect(target: BluetoothDevice) {
            if (gatt != null) return
            gatt = target.connectGatt(app, false, this, BluetoothDevice.TRANSPORT_LE)
            scan()
        }

        fun close() {
            poll?.cancel()
            poll = null
            elm = null
            jobs.clear()
            busy = false
            gatt?.disconnect()
            gatt?.close()
            gatt = null
        }

        /** Verbindung weg: wieder suchen. */
        fun lost() {
            close()
            stream = openStream()
            tell(LinkStatus(LinkState.SEARCH))
        }

        private fun add(job: (BluetoothGatt) -> Boolean) {
            jobs.addLast(job)
            next()
        }

        private fun next() {
            while (!busy) {
                val job = jobs.removeFirstOrNull() ?: return
                busy = job(gatt ?: return)
            }
        }

        private fun done() {
            busy = false
            next()
        }

        /** Meldungen kommen auf einem eigenen Thread. Veraltete von einer früheren Verbindung fallen weg. */
        private fun on(source: BluetoothGatt, action: () -> Unit) {
            main.post { if (source === gatt) action() }
        }

        override fun onConnectionStateChange(source: BluetoothGatt, code: Int, state: Int) = on(source) {
            if (state == BluetoothProfile.STATE_CONNECTED && code == BluetoothGatt.GATT_SUCCESS) {
                source.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH)
                // GPS-Nachrichten passen so in ein Stück statt in fünf
                if (device.kind == null || !source.requestMtu(247)) source.discoverServices()
            } else if (state == BluetoothProfile.STATE_DISCONNECTED || code != BluetoothGatt.GATT_SUCCESS) {
                lost()
                main.postDelayed({ scan() }, 1000)
            }
        }

        override fun onMtuChanged(source: BluetoothGatt, mtu: Int, code: Int) = on(source) { source.discoverServices() }

        override fun onServicesDiscovered(source: BluetoothGatt, code: Int) = on(source) {
            val all = source.services.flatMap { it.characteristics }.associateBy { it.uuid }
            val kind = device.kind
            if (kind != null) {
                tell(LinkStatus(LinkState.ON))
                kind.shake?.let(all::get)?.let { target -> add { it.readCharacteristic(target) } }
                all[kind.notify]?.let(::subscribe) ?: tell(LinkStatus(LinkState.STRANGE))
                return@on
            }
            val line = Obd.LINES.find { it.first in all && it.second in all } ?: return@on tell(LinkStatus(LinkState.STRANGE))
            answers = line.first
            tell(LinkStatus(LinkState.CAR))
            subscribe(all.getValue(line.first))
            val out = all.getValue(line.second)
            val elm = Elm(
                write = { send(out, it.toByteArray(Charsets.ISO_8859_1)) }, wanted = { if (teacher != null) listOf(ObdValue.PEDAL, ObdValue.RPM) else CarData.asked(measuring) },
                onValues = {
                    val pupil = teacher
                    if (pupil != null) pupil.add(clock, it) else {
                        countObd(it)
                        listener?.onObd(clock, it)
                    }
                },
                onReady = { offers, codes, net ->
                    Runs.saveOffers(offers, codes, net)
                    tell(LinkStatus(LinkState.ON))
                },
                onAlive = { there -> tell(LinkStatus(if (there) LinkState.ON else LinkState.CAR)) }
            )
            this.elm = elm
            poll = scope.launch { elm.run() }
        }

        @Suppress("DEPRECATION") // Die neuen Aufrufe gibt es erst ab Android 13
        private fun subscribe(target: BluetoothGattCharacteristic) = add {
            it.setCharacteristicNotification(target, true)
            val switch = target.getDescriptor(shortUuid("2902")) ?: return@add false
            val notifies = target.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY != 0
            switch.value = if (notifies) BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE else BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
            it.writeDescriptor(switch)
        }

        @Suppress("DEPRECATION")
        private fun send(target: BluetoothGattCharacteristic, bytes: ByteArray) = add {
            val confirmed = target.properties and BluetoothGattCharacteristic.PROPERTY_WRITE != 0
            target.writeType = if (confirmed) BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT else BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
            target.value = bytes
            it.writeCharacteristic(target)
        }

        override fun onDescriptorWrite(source: BluetoothGatt, descriptor: BluetoothGattDescriptor, code: Int) = on(source) { done() }
        override fun onCharacteristicWrite(source: BluetoothGatt, target: BluetoothGattCharacteristic, code: Int) = on(source) { done() }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicRead(source: BluetoothGatt, target: BluetoothGattCharacteristic, code: Int) {
            val bytes = target.value?.copyOf()
            on(source) {
                if (target.uuid == device.kind?.shake && bytes != null && bytes.size >= 2) send(target, shakeAnswer(bytes))
                done()
            }
        }

        @Deprecated("Deprecated in Java")
        @Suppress("DEPRECATION")
        override fun onCharacteristicChanged(source: BluetoothGatt, target: BluetoothGattCharacteristic) {
            val time = SystemClock.elapsedRealtimeNanos() / 1e9
            val bytes = target.value?.copyOf() ?: return
            on(source) {
                if (target.uuid == device.kind?.notify) {
                    stream?.add(bytes, time)
                } else if (target.uuid == answers) {
                    elm?.receive(String(bytes, Charsets.ISO_8859_1))
                }
            }
        }
    }

    private const val TAG = "Nullhundert"
    private const val EXTERNAL_HOLDS = 2000L
}
