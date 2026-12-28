import ExpoModulesCore
import UIKit

/// Fläche für Regler: Solange der Finger darauf liegt, rollt die Seite nicht und das Blatt lässt sich nicht wegziehen.
public class GriffModule: Module {
  public func definition() -> ModuleDefinition {
    Name("Griff")
    View(GriffView.self) {}
  }
}

final class GriffView: ExpoView, UIGestureRecognizerDelegate {
  required init(appContext: AppContext? = nil) {
    super.init(appContext: appContext)
    // Greift sofort beim Berühren. Wer ziehen will, muss auf das Scheitern warten, und das kommt nie.
    let hold = UILongPressGestureRecognizer(target: self, action: #selector(held))
    hold.minimumPressDuration = 0
    hold.cancelsTouchesInView = false
    hold.delaysTouchesEnded = false
    hold.delegate = self
    addGestureRecognizer(hold)
  }

  @objc private func held() {}

  func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldBeRequiredToFailBy other: UIGestureRecognizer) -> Bool {
    other is UIPanGestureRecognizer
  }

  func gestureRecognizer(_ recognizer: UIGestureRecognizer, shouldRecognizeSimultaneouslyWith other: UIGestureRecognizer) -> Bool {
    !(other is UIPanGestureRecognizer)
  }
}
