import CoreBluetooth
import ExpoModulesCore

/// Schlanker Zugang zu Bluetooth LE. Was die Geräte senden, versteht erst geraete.js und obd.js.
public class FunkModule: Module {
  private lazy var radio = Radio { [weak self] name, body in
    self?.sendEvent(name, body)
  }

  public func definition() -> ModuleDefinition {
    Name("Funk")
    Events("state", "found", "link", "data")

    // Erst hier fragt iOS nach der Erlaubnis für Bluetooth
    Function("open") { self.radio.start() }
    Function("scan") { (on: Bool) in self.radio.scan(on) }
    Function("connect") { (id: String) in self.radio.connect(id) }
    Function("disconnect") { (id: String) in self.radio.disconnect(id) }
    Function("notify") { (id: String, characteristic: String) in self.radio.notify(id, characteristic) }
    Function("read") { (id: String, characteristic: String) in self.radio.read(id, characteristic) }
    Function("write") { (id: String, characteristic: String, base64: String) in self.radio.write(id, characteristic, base64) }

    OnDestroy { self.radio.close() }
  }
}

/// Läuft ganz auf einer eigenen Warteschlange. Gewünschte Geräte verbindet es von selbst wieder, sobald sie erreichbar sind.
final class Radio: NSObject, CBCentralManagerDelegate, CBPeripheralDelegate {
  private let queue = DispatchQueue(label: "de.nullhundert.funk")
  private let send: (String, [String: Any]) -> Void
  private var central: CBCentralManager?
  private var wanted = Set<String>()
  private var scanning = false
  private var peripherals: [String: CBPeripheral] = [:]
  private var ready: [String: [String: CBCharacteristic]] = [:]
  private var waiting: [String: Int] = [:] // Dienste, deren Merkmale noch fehlen

  init(send: @escaping (String, [String: Any]) -> Void) {
    self.send = send
  }

  func start() {
    queue.async {
      if let central = self.central {
        self.tell(central.state)
      } else {
        self.central = CBCentralManager(delegate: self, queue: self.queue, options: [CBCentralManagerOptionShowPowerAlertKey: false])
      }
    }
  }

  func close() {
    queue.async {
      self.wanted = []
      self.central?.stopScan()
      self.peripherals.values.forEach { self.central?.cancelPeripheralConnection($0) }
    }
  }

  func scan(_ on: Bool) {
    queue.async {
      self.scanning = on
      guard let central = self.central, central.state == .poweredOn else { return }
      if on { central.scanForPeripherals(withServices: nil) } else { central.stopScan() }
    }
  }

  func connect(_ id: String) {
    queue.async {
      self.wanted.insert(id)
      self.reach(id)
    }
  }

  func disconnect(_ id: String) {
    queue.async {
      self.wanted.remove(id)
      if let peripheral = self.peripherals[id], self.central?.state == .poweredOn { self.central?.cancelPeripheralConnection(peripheral) }
      self.drop(id)
    }
  }

  func notify(_ id: String, _ characteristic: String) {
    with(id, characteristic) { $0.setNotifyValue(true, for: $1) }
  }

  func read(_ id: String, _ characteristic: String) {
    with(id, characteristic) { $0.readValue(for: $1) }
  }

  func write(_ id: String, _ characteristic: String, _ base64: String) {
    guard let data = Data(base64Encoded: base64) else { return }
    with(id, characteristic) { peripheral, target in
      peripheral.writeValue(data, for: target, type: target.properties.contains(.write) ? .withResponse : .withoutResponse)
    }
  }

  private func with(_ id: String, _ characteristic: String, _ action: @escaping (CBPeripheral, CBCharacteristic) -> Void) {
    queue.async {
      guard let peripheral = self.peripherals[id], peripheral.state == .connected, let target = self.ready[id]?[characteristic] else { return }
      action(peripheral, target)
    }
  }

  /// iOS wartet beim Verbinden beliebig lange, bis das Gerät in der Nähe ist.
  private func reach(_ id: String) {
    guard let central, central.state == .poweredOn, let uuid = UUID(uuidString: id) else { return }
    guard let peripheral = peripherals[id] ?? central.retrievePeripherals(withIdentifiers: [uuid]).first else { return }
    peripherals[id] = peripheral
    peripheral.delegate = self
    if peripheral.state != .connected && peripheral.state != .connecting { central.connect(peripheral) }
  }

  private func drop(_ id: String) {
    guard ready.removeValue(forKey: id) != nil else { return }
    send("link", ["id": id, "connected": false])
  }

  private func tell(_ state: CBManagerState) {
    let name = state == .poweredOn ? "on" : state == .poweredOff ? "off" : state == .unauthorized ? "denied" : state == .unsupported ? "missing" : "wait"
    send("state", ["state": name])
  }

  private func text(_ uuid: CBUUID) -> String {
    let short = uuid.uuidString.lowercased()
    return short.count == 4 ? "0000\(short)-0000-1000-8000-00805f9b34fb" : short
  }

  // MARK: Meldungen von iOS

  func centralManagerDidUpdateState(_ central: CBCentralManager) {
    tell(central.state)
    if central.state == .poweredOn {
      if scanning { central.scanForPeripherals(withServices: nil) }
      wanted.forEach(reach)
    } else {
      Array(ready.keys).forEach(drop)
    }
  }

  func centralManager(_ central: CBCentralManager, didDiscover peripheral: CBPeripheral, advertisementData: [String: Any], rssi: NSNumber) {
    let id = peripheral.identifier.uuidString
    peripherals[id] = peripheral // ohne diesen Verweis vergisst iOS das Gerät
    guard let name = advertisementData[CBAdvertisementDataLocalNameKey] as? String ?? peripheral.name, !name.isEmpty else { return }
    let services = (advertisementData[CBAdvertisementDataServiceUUIDsKey] as? [CBUUID] ?? []).map(text)
    send("found", ["id": id, "name": name, "services": services, "rssi": rssi.intValue])
  }

  func centralManager(_ central: CBCentralManager, didConnect peripheral: CBPeripheral) {
    peripheral.discoverServices(nil)
  }

  func centralManager(_ central: CBCentralManager, didFailToConnect peripheral: CBPeripheral, error: Error?) {
    again(peripheral)
  }

  func centralManager(_ central: CBCentralManager, didDisconnectPeripheral peripheral: CBPeripheral, error: Error?) {
    drop(peripheral.identifier.uuidString)
    again(peripheral)
  }

  private func again(_ peripheral: CBPeripheral) {
    let id = peripheral.identifier.uuidString
    guard wanted.contains(id) else { return }
    queue.asyncAfter(deadline: .now() + 1) {
      if self.wanted.contains(id) { self.reach(id) }
    }
  }

  func peripheral(_ peripheral: CBPeripheral, didDiscoverServices error: Error?) {
    let services = peripheral.services ?? []
    if services.isEmpty {
      central?.cancelPeripheralConnection(peripheral)
      return
    }
    waiting[peripheral.identifier.uuidString] = services.count
    services.forEach { peripheral.discoverCharacteristics(nil, for: $0) }
  }

  func peripheral(_ peripheral: CBPeripheral, didDiscoverCharacteristicsFor service: CBService, error: Error?) {
    let id = peripheral.identifier.uuidString
    let left = (waiting[id] ?? 1) - 1
    waiting[id] = left
    guard left == 0 else { return }
    var found: [String: CBCharacteristic] = [:]
    for characteristic in (peripheral.services ?? []).flatMap({ $0.characteristics ?? [] }) { found[text(characteristic.uuid)] = characteristic }
    ready[id] = found
    send("link", ["id": id, "connected": true, "characteristics": Array(found.keys)])
  }

  func peripheral(_ peripheral: CBPeripheral, didUpdateValueFor characteristic: CBCharacteristic, error: Error?) {
    guard error == nil, let value = characteristic.value else { return }
    send("data", [
      "id": peripheral.identifier.uuidString, "characteristic": text(characteristic.uuid), "value": value.base64EncodedString(),
      "time": Date().timeIntervalSince1970,
    ])
  }
}
