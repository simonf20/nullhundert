import SwiftUI

/// Farben wie die Hauptkarte auf dem iPhone.
private func colors(_ mode: String) -> (back: Color, ink: Color) {
  switch mode {
  case "running": return (Color(red: 1, green: 0.62, blue: 0.04), .black)
  case "ready": return (Color(red: 0.11, green: 0.48, blue: 0.21), .white)
  case "best": return (Color(red: 0.95, green: 0.75, blue: 0.22), .black)
  case "wait": return (Color(white: 0.22), .white)
  default: return (Color(red: 0, green: 0.38, blue: 0.87), .white)
  }
}

struct MeasureView: View {
  @ObservedObject var phone: Phone

  private var isRunning: Bool { phone.mode == "running" }

  var body: some View {
    let look = colors(phone.mode)
    VStack(spacing: 6) {
      VStack(alignment: .leading, spacing: 0) {
        Text(phone.title).font(.system(size: 14, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.7)
        // Im Lauf zählt das Tempo, sonst die Zeit
        HStack(alignment: .firstTextBaseline, spacing: 4) {
          Text(isRunning ? phone.speed : phone.value)
            .font(.system(size: 50, weight: .bold, design: .rounded)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.5)
          Text(isRunning ? phone.speedUnit : phone.unit).font(.system(size: 15, weight: .semibold))
          Spacer(minLength: 0)
          if isRunning && !phone.seconds.isEmpty {
            Text(phone.seconds).font(.system(size: 24, weight: .bold, design: .rounded)).monospacedDigit()
          }
        }
        Text(phone.label).font(.system(size: 13)).lineLimit(2).minimumScaleFactor(0.8)
      }
      .foregroundStyle(look.ink)
      .frame(maxWidth: .infinity, alignment: .leading)
      .padding(.horizontal, 12)
      .padding(.vertical, 8)
      .background(look.back, in: RoundedRectangle(cornerRadius: 18))
      .accessibilityElement(children: .combine)

      if let hint = phone.hint {
        Text(hint).font(.system(size: 13)).multilineTextAlignment(.center).foregroundStyle(.secondary)
      }
      Button(action: phone.toggle) {
        if phone.waiting { ProgressView() } else { Text(phone.button).fontWeight(.semibold) }
      }
      .buttonStyle(.borderedProminent)
      .tint(phone.isOn ? Color(white: 0.3) : Color(red: 0, green: 0.38, blue: 0.87))
      .disabled(phone.waiting)
    }
    .padding(.horizontal, 2)
  }
}

/// Zweite Seite: Ziel beim Messen.
struct GoalView: View {
  @ObservedObject var phone: Phone

  var body: some View {
    List(Array(phone.goals.enumerated()), id: \.offset) { index, name in
      Button { phone.choose(index) } label: {
        HStack {
          Text(name).fontWeight(index == phone.goal ? .semibold : .regular)
          Spacer()
          if index == phone.goal { Image(systemName: "checkmark").foregroundStyle(.blue) }
        }
      }
      .accessibilityAddTraits(index == phone.goal ? .isSelected : [])
    }
  }
}
