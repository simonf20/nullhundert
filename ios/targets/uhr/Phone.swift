import SwiftUI
import WatchConnectivity
import WatchKit

/// Stand der Messung auf dem iPhone. Alle Texte kommen fertig von dort, auch die Sprache.
@MainActor
final class Phone: NSObject, ObservableObject {
  /// off, wait, ready, running, done oder best
  @Published private(set) var mode = "off"
  @Published private(set) var title = "Nullhundert"
  @Published private(set) var value = "–"
  @Published private(set) var unit = "s"
  @Published private(set) var label = ""
  /// Hinweis zum Zustand, etwa „Handy nicht bewegen“, oder der Vergleich mit dem Bestwert
  @Published private(set) var detail = ""
  @Published private(set) var isOn = false
  @Published private(set) var button = Phone.german ? "Starten" : "Start"
  @Published private(set) var goals: [String] = []
  @Published private(set) var goal = 0
  /// Laufende Werte, etwa „74“, „km/h“ und „3,5“
  @Published private(set) var speed = ""
  @Published private(set) var speedUnit = "km/h"
  @Published private(set) var seconds = ""
  @Published private(set) var forces = ""
  /// G-Kräfte für den Kreis in g, x nach rechts und y nach vorn. push = jetzt, nil solange die Fahrtrichtung fehlt, reach = stärkster Wert je Richtung
  @Published private(set) var push: CGPoint?
  /// push als Zahl
  @Published private(set) var pushText = ""
  @Published private(set) var reach: [CGPoint] = []
  /// Die Punkte selbst, reach ist der Umriss darum
  @Published private(set) var spots: [CGPoint] = []
  /// Höchstwerte als Text: oben Bremsen, links Rechtskurve, rechts Linkskurve, unten Beschleunigen
  @Published private(set) var peaks: [String] = []
  /// GPS, Kalibrierung und OBD während der Messung: Name und 1 = grün, 2 = orange, -1 = rot, 0 = nicht vorhanden
  @Published private(set) var dots: [Dot] = []
  struct Dot: Identifiable, Equatable {
    let id: String
    let state: Int
  }
  /// Hinweis statt des Knopfs, wenn das iPhone nicht mitspielt
  @Published private(set) var hint: String?
  @Published private(set) var waiting = false

  private static let german = Locale.preferredLanguages.first?.hasPrefix("de") ?? false
  /// Steht auf der Seite mit dem G-Kreis, solange nicht gemessen wird
  static let forcesIdle = german ? "Werte während der Messung" : "Values while measuring"
  private static let openPhone = german ? "Nullhundert auf dem iPhone öffnen" : "Open Nullhundert on your iPhone"

  override init() {
    super.init()
    WCSession.default.delegate = self
    WCSession.default.activate()
  }

  func toggle() { command(["command": isOn ? "stop" : "start"]) }
  /// Dasselbe Ziel noch einmal ändert am iPhone nichts, dann käme auch keine Antwort.
  func choose(_ index: Int) {
    guard index != goal else { return }
    command(["command": "goal", "index": index])
  }

  private func command(_ message: [String: Any]) {
    hint = nil
    waiting = true
    WCSession.default.sendMessage(message, replyHandler: { _ in
      Task { @MainActor in
        // Die Antwort heißt nur: angekommen. Bleibt der neue Stand aus, darf iOS die App nicht starten.
        try? await Task.sleep(for: .seconds(4))
        if self.waiting { self.fail() }
      }
    }, errorHandler: { _ in
      Task { @MainActor in self.fail() }
    })
  }

  private func fail() {
    waiting = false
    hint = Self.openPhone
    WKInterfaceDevice.current().play(.failure)
  }

  /// Zeitpunkt des letzten Stands. Der Kontext kann später ankommen als die Nachricht und ist dann veraltet.
  private var stamp = 0.0

  func take(_ values: [String: Any]) {
    // Laufende Werte, die erst nach dem Beenden eintreffen, zählen nicht mehr
    if values["mode"] == nil && !isOn { return }
    if let at = (values["stamp"] as? NSNumber)?.doubleValue {
      if at < stamp { return }
      stamp = at
    }
    if let text = values["speed"] as? String { speed = text }
    if let text = values["speedUnit"] as? String { speedUnit = text }
    if let text = values["seconds"] as? String { seconds = text }
    if let text = values["forces"] as? String { forces = text }
    if let text = values["push"] as? String { push = Self.points(text).first }
    if let text = values["pushText"] as? String { pushText = text }
    if let text = values["reach"] as? String { reach = Self.points(text) }
    if let text = values["spots"] as? String { spots = Self.points(text) }
    if let text = values["peaks"] as? String { peaks = text.split(separator: ";").map(String.init) }
    if let states = values["dots"] as? String, let names = values["dotNames"] as? String {
      dots = zip(names.split(separator: ","), states.split(separator: ",")).map { Dot(id: String($0), state: Int($1) ?? 0) }
    }
    guard let next = values["mode"] as? String else { return }
    waiting = false
    hint = values["hint"] as? String
    title = values["title"] as? String ?? title
    value = values["value"] as? String ?? "–"
    unit = values["unit"] as? String ?? "s"
    label = values["label"] as? String ?? ""
    detail = values["detail"] as? String ?? ""
    isOn = values["on"] as? Bool ?? false
    if !isOn {
      (speed, seconds, forces) = ("", "", "")
      dots = []
      (push, reach, spots, peaks) = (nil, [], [], [])
    }
    button = values["button"] as? String ?? button
    goals = values["goals"] as? [String] ?? []
    goal = values["goal"] as? Int ?? 0
    if next != mode { buzz(next) }
    mode = next
  }

  /// Aus „0.12,-0.50;0.30,0.41“
  private static func points(_ text: String) -> [CGPoint] {
    text.split(separator: ";").compactMap { pair in
      let n = pair.split(separator: ",").compactMap { Double($0) }
      return n.count == 2 ? CGPoint(x: n[0], y: n[1]) : nil
    }
  }

  private func buzz(_ next: String) {
    switch next {
    case "running": WKInterfaceDevice.current().play(.start)
    case "best": WKInterfaceDevice.current().play(.notification)
    case "done": WKInterfaceDevice.current().play(.success)
    case "ready" where mode == "wait": WKInterfaceDevice.current().play(.click)
    default: break
    }
  }
}

extension Phone: WCSessionDelegate {
  nonisolated func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
    let latest = session.receivedApplicationContext
    Task { @MainActor in self.take(latest) }
  }

  nonisolated func session(_ session: WCSession, didReceiveApplicationContext context: [String: Any]) {
    Task { @MainActor in self.take(context) }
  }

  nonisolated func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
    Task { @MainActor in self.take(message) }
  }
}
