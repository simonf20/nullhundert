import ExpoModulesCore
import UIKit

/// Fläche für Regler: Solange der Finger darauf liegt, rollt die Seite nicht und das Blatt lässt sich nicht wegziehen.
/// Mit sideways gilt das nur beim Ziehen nach links oder rechts, sobald die Richtung feststeht.
public class GriffModule: Module {
  public func definition() -> ModuleDefinition {
    Name("Griff")
    View(GriffView.self) {
      Prop("sideways") { (view: GriffView, on: Bool) in view.sideways = on }
    }
  }
}

final class GriffView: ExpoView, UIGestureRecognizerDelegate {
  private let hold = UILongPressGestureRecognizer()
  private let pull = UIPanGestureRecognizer()
  var sideways = false {
    didSet {
      hold.isEnabled = !sideways
      pull.isEnabled = sideways
    }
  }

  required init(appContext: AppContext? = nil) {
    super.init(appContext: appContext)
    // Greift sofort beim Berühren. Wer ziehen will, muss auf das Scheitern warten, und das kommt nie.
    hold.minimumPressDuration = 0
    pull.isEnabled = false
    for each in [hold, pull] {
      each.addTarget(self, action: #selector(held))
      each.cancelsTouchesInView = false
      each.delaysTouchesEnded = false
      each.delegate = self
      addGestureRecognizer(each)
    }
  }

  @objc private func held() {}

  /// Gleiche Regel wie in anzeige.js und umschalter.js: Der größere Anteil der Bewegung zählt.
  override func gestureRecognizerShouldBegin(_ recognizer: UIGestureRecognizer) -> Bool {
    guard recognizer === pull else { return true }
    let way = pull.translation(in: self)
    return abs(way.x) > abs(way.y)
  }

  func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
    other is UIPanGestureRecognizer
  }

  func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
    !(other is UIPanGestureRecognizer)
  }
}
