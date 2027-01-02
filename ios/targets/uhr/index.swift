import SwiftUI

@main
struct UhrApp: App {
  @StateObject private var phone = Phone()

  var body: some Scene {
    WindowGroup {
      TabView {
        MeasureView(phone: phone)
        ForceView(phone: phone)
        if !phone.goals.isEmpty { GoalView(phone: phone) }
      }
      .tabViewStyle(.verticalPage)
    }
  }
}
