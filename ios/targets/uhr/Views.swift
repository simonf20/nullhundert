import SwiftUI

private func rgb(_ hex: UInt32) -> Color {
  Color(red: Double(hex >> 16 & 255) / 255, green: Double(hex >> 8 & 255) / 255, blue: Double(hex & 255) / 255)
}

/// Verlauf und Schrift wie die Hauptkarte auf dem iPhone, siehe STATES in anzeige.js.
private func colors(_ mode: String) -> (back: LinearGradient, ink: Color) {
  func look(_ stops: [UInt32], _ ink: Color) -> (back: LinearGradient, ink: Color) {
    (LinearGradient(colors: stops.map(rgb), startPoint: .topLeading, endPoint: .bottomTrailing), ink)
  }
  switch mode {
  case "running": return look([0xFFB340, 0xFF9500], rgb(0x1A0F00))
  case "ready": return look([0x238842, 0x14662B], .white)
  case "best": return look([0xE8BC3C, 0xFBE79A, 0xE8BC3C], rgb(0x2A1D00))
  case "wait": return look([0x5C5C62, 0x3A3A3E], .white)
  default: return look([0x1A72EA, 0x004FC0], .white)
  }
}

struct MeasureView: View {
  @ObservedObject var phone: Phone

  private var isRunning: Bool { phone.mode == "running" }
  /// Wie im Auto steht während der Messung die Geschwindigkeit groß da, nach der Fahrt die Zeit.
  private var showsSpeed: Bool { isRunning || (["wait", "ready"].contains(phone.mode) && !phone.speed.isEmpty) }
  /// Kleine Zeilen darunter: in Fahrt die G-Kräfte, sonst Hinweis oder Vergleich
  private var lines: [String] {
    let small = isRunning ? [phone.forces.isEmpty ? phone.label : phone.forces]
      : showsSpeed ? [phone.forces.isEmpty ? phone.detail : phone.forces] : phone.isOn ? [phone.label, phone.detail] : [phone.label]
    return small.filter { !$0.isEmpty }
  }

  var body: some View {
    let look = colors(phone.mode)
    VStack(spacing: 6) {
      VStack(alignment: .leading, spacing: 0) {
        HStack(spacing: 5) {
          if ["done", "best"].contains(phone.mode) { Image(systemName: "checkmark").font(.system(size: 12, weight: .bold)) } else { Circle().frame(width: 7, height: 7) }
          Text(phone.title).font(.system(size: 14, weight: .semibold)).lineLimit(1).minimumScaleFactor(0.7)
        }
        HStack(alignment: .firstTextBaseline, spacing: 4) {
          Text(showsSpeed ? phone.speed : phone.value)
            .font(.system(size: 50, weight: .bold)).monospacedDigit().lineLimit(1).minimumScaleFactor(0.5)
          Text(showsSpeed ? phone.speedUnit : phone.unit).font(.system(size: 15, weight: .semibold))
          Spacer(minLength: 0)
          if isRunning && !phone.seconds.isEmpty {
            Text(phone.seconds).font(.system(size: 24, weight: .bold)).monospacedDigit()
          }
        }
        ForEach(lines, id: \.self) { Text($0).font(.system(size: 13)).lineLimit(2).minimumScaleFactor(0.75) }
      }
      .foregroundStyle(look.ink)
      .frame(maxWidth: .infinity, alignment: .leading)
      .padding(.horizontal, 12)
      .padding(.vertical, 8)
      .background(look.back, in: RoundedRectangle(cornerRadius: 20, style: .continuous))
      .accessibilityElement(children: .combine)

      // Vor der Fahrt zählt, ob alles bereit ist
      if !phone.dots.isEmpty && ["wait", "ready"].contains(phone.mode) {
        HStack(spacing: 9) {
          ForEach(phone.dots) { dot in
            HStack(spacing: 3) {
              Circle().fill(dot.state > 1 ? rgb(0xFF9F0A) : dot.state > 0 ? rgb(0x1FE066) : dot.state < 0 ? rgb(0xFF3B30) : Color(white: 0.4)).frame(width: 6, height: 6)
              Text(dot.id).font(.system(size: 12, weight: .medium)).lineLimit(1)
            }
            .accessibilityElement(children: .combine)
            .accessibilityValue(dot.state == 1 ? "✓" : "–")
          }
        }
      }
      if let hint = phone.hint {
        Text(hint).font(.system(size: 13)).multilineTextAlignment(.center).foregroundStyle(.secondary)
      }
      Button(action: phone.toggle) {
        if phone.waiting { ProgressView() } else { Text(phone.button).fontWeight(.semibold) }
      }
      .buttonStyle(.borderedProminent)
      .tint(phone.isOn ? rgb(0x48484A) : rgb(0x0060DF))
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
