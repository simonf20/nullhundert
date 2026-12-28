import AVFoundation
import ExpoModulesCore
import WatchConnectivity

/// Austausch mit der Apple Watch. Was die Werte bedeuten, wissen fern.js und die App auf der Uhr.
public class UhrModule: Module {
  private let partner = Partner()

  public func definition() -> ModuleDefinition {
    Name("Uhr")
    Events("command", "changed")

    OnCreate {
      self.partner.send = { [weak self] name, body in self?.sendEvent(name, body) }
      self.partner.start()
    }

    /// Der neueste Stand kommt auf der Uhr auch dann an, wenn ihre App erst später aufgeht.
    Function("state") { (values: [String: Any]) in self.partner.state(values) }
    /// Laufende Werte, nur solange die App auf der Uhr offen ist.
    Function("live") { (values: [String: Any]) in self.partner.live(values) }
    Function("isOpen") { () -> Bool in self.partner.isOpen }
    Function("isInstalled") { () -> Bool in self.partner.isInstalled }
    Function("inCar") { () -> Bool in
      AVAudioSession.sharedInstance().currentRoute.outputs.contains { $0.portType == .carAudio }
    }
  }
}

final class Partner: NSObject, WCSessionDelegate {
  var send: ((String, [String: Any]) -> Void)?
  private var session: WCSession? { WCSession.isSupported() ? WCSession.default : nil }
  private var latest: [String: Any]?

  var isOpen: Bool { session?.isReachable ?? false }
  var isInstalled: Bool { session?.isWatchAppInstalled ?? false }

  func start() {
    session?.delegate = self
    session?.activate()
  }

  func state(_ values: [String: Any]) {
    latest = values
    push()
  }

  private func push() {
    guard let session, session.activationState == .activated, session.isWatchAppInstalled, let latest else { return }
    try? session.updateApplicationContext(latest)
    // Der Kontext trifft manchmal verzögert ein, bei offener App geht es so sofort
    if session.isReachable { session.sendMessage(latest, replyHandler: nil) }
  }

  func live(_ values: [String: Any]) {
    guard let session, session.activationState == .activated, session.isReachable else { return }
    session.sendMessage(values, replyHandler: nil)
  }

  private func changed() {
    send?("changed", ["open": isOpen, "installed": isInstalled])
  }

  func session(_ session: WCSession, activationDidCompleteWith activationState: WCSessionActivationState, error: Error?) {
    push()
    changed()
  }

  func sessionDidBecomeInactive(_ session: WCSession) {}

  func sessionDidDeactivate(_ session: WCSession) {
    session.activate() // Wechsel auf eine andere Uhr
  }

  func sessionWatchStateDidChange(_ session: WCSession) {
    push()
    changed()
  }

  func sessionReachabilityDidChange(_ session: WCSession) {
    changed()
  }

  func session(_ session: WCSession, didReceiveMessage message: [String: Any]) {
    send?("command", message)
  }

  func session(_ session: WCSession, didReceiveMessage message: [String: Any], replyHandler: @escaping ([String: Any]) -> Void) {
    send?("command", message)
    replyHandler(["ok": true])
  }
}
