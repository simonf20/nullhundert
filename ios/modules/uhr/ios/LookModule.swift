import ExpoModulesCore
import UIKit

/// Größere Schrift in den Umschaltern von iOS. SwiftUI bietet dafür keine Einstellung.
public class LookModule: Module {
  public func definition() -> ModuleDefinition {
    Name("Look")

    OnCreate {
      DispatchQueue.main.async {
        let look = UISegmentedControl.appearance()
        look.setTitleTextAttributes([.font: UIFont.systemFont(ofSize: 17, weight: .medium)], for: .normal)
        look.setTitleTextAttributes([.font: UIFont.systemFont(ofSize: 17, weight: .semibold)], for: .selected)
      }
    }
  }
}
