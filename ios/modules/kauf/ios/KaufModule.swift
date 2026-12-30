// Nullhundert Pro über StoreKit 2: Einmalkauf und Monatsabo. Wer was besitzt, prüft und merkt sich iOS, auch ohne Netz.
import ExpoModulesCore
import StoreKit
import UIKit

public class KaufModule: Module {
  private var updates: Task<Void, Never>?

  public func definition() -> ModuleDefinition {
    Name("Kauf")

    // Etwas hat sich geändert: gekauft, von den Eltern erlaubt, verlängert oder erstattet
    Events("onChange")

    OnCreate {
      self.updates = Task { [weak self] in
        for await result in StoreKit.Transaction.updates {
          if case .verified(let transaction) = result {
            await transaction.finish()
          }
          self?.sendEvent("onChange", [:])
        }
      }
    }

    OnDestroy {
      self.updates?.cancel()
    }

    /// Gültige Käufe, und ob die App aus TestFlight oder Xcode kommt
    AsyncFunction("state") { () async -> [String: Any] in
      var owned: [[String: Any]] = []
      for await result in StoreKit.Transaction.currentEntitlements {
        guard case .verified(let transaction) = result, transaction.revocationDate == nil else { continue }
        owned.append(["id": transaction.productID, "until": (transaction.expirationDate?.timeIntervalSince1970 ?? 0) * 1000])
      }
      return ["owned": owned, "tester": Self.isTester]
    }

    /// Was im App Store angeboten wird, mit dem Preis in der Währung des Kontos. Leer, solange dort nichts eingerichtet ist.
    AsyncFunction("products") { (ids: [String]) async throws -> [[String: Any]] in
      try await Product.products(for: ids).map { ["id": $0.id, "price": $0.displayPrice] }
    }

    /// Liefert 'done', 'cancelled' oder 'pending' (wartet etwa auf die Eltern)
    AsyncFunction("buy") { (id: String) async throws -> String in
      guard let product = try await Product.products(for: [id]).first else { throw KaufException() }
      switch try await product.purchase() {
      case .success(let result):
        guard case .verified(let transaction) = result else { throw KaufException() }
        await transaction.finish()
        return "done"
      case .pending:
        return "pending"
      default:
        return "cancelled"
      }
    }

    AsyncFunction("restore") { () async throws in
      try await AppStore.sync()
    }

    /// Blatt von Apple zum Kündigen oder Ändern des Abos
    AsyncFunction("manage") { () async throws in
      try await Self.showSubscriptions()
    }
  }

  @MainActor
  private static func showSubscriptions() async throws {
    let scenes = UIApplication.shared.connectedScenes.compactMap { $0 as? UIWindowScene }
    guard let scene = scenes.first(where: { $0.activationState == .foregroundActive }) else { return }
    try await AppStore.showManageSubscriptions(in: scene)
  }

  /// TestFlight legt einen Testbeleg ab, im Simulator gibt es keinen Store
  private static var isTester: Bool {
    #if targetEnvironment(simulator) || DEBUG
    return true
    #else
    return Bundle.main.appStoreReceiptURL?.lastPathComponent == "sandboxReceipt"
    #endif
  }
}

private final class KaufException: Exception {
  override var reason: String {
    "Der App Store hat den Kauf nicht bestätigt"
  }
}
