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

/// Zweite Seite: G-Kreis wie unter „Live“. Der Punkt zeigt, wohin es einen drückt: beim Gasgeben nach unten, beim Bremsen nach oben, in der Rechtskurve nach links.
/// Die Fläche zeigt den stärksten Wert je Richtung, außen stehen die Höchstwerte.
struct ForceView: View {
  @ObservedObject var phone: Phone
  private let blue = rgb(0x4C9BFF)
  private let orange = rgb(0xFF9F0A)

  var body: some View {
    VStack(spacing: 1) {
      peak(0)
      HStack(spacing: 3) {
        peak(1, stacked: true)
        circle.aspectRatio(1, contentMode: .fit).frame(maxWidth: .infinity, maxHeight: .infinity)
        peak(2, stacked: true)
      }
      HStack(alignment: .firstTextBaseline) {
        if phone.push != nil {
          (Text(phone.pushText).font(.system(size: 20, weight: .bold)).foregroundColor(orange)
            + Text(" g").font(.system(size: 12)).foregroundColor(.secondary))
            .monospacedDigit().lineLimit(1).minimumScaleFactor(0.6).padding(.leading, 9).frame(maxWidth: .infinity, alignment: .leading)
          peak(3)
          Color.clear.frame(maxWidth: .infinity, maxHeight: 1)
        } else {
          Text(phone.isOn ? phone.title : Phone.forcesIdle).font(.system(size: 13)).foregroundStyle(.secondary).lineLimit(1).minimumScaleFactor(0.7)
        }
      }
    }
    .padding(.horizontal, 2)
    // Der Kreis nutzt auch den unteren Rand, nur die Rundung des Displays bleibt frei
    .padding(.bottom, 12)
    .ignoresSafeArea(edges: .bottom)
  }

  /// Höchstwert an einer Seite des Kreises
  @ViewBuilder private func peak(_ i: Int, stacked: Bool = false) -> some View {
    let value = phone.peaks.indices.contains(i) ? phone.peaks[i] : "–"
    let layout = stacked ? AnyLayout(VStackLayout(spacing: 0)) : AnyLayout(HStackLayout(alignment: .firstTextBaseline, spacing: 3))
    layout {
      Text("max.").font(.system(size: 9)).foregroundStyle(.secondary)
      Text(value).font(.system(size: 13, weight: .semibold)).monospacedDigit()
    }
    .lineLimit(1).fixedSize()
    .frame(width: stacked ? 28 : nil)
    .accessibilityElement(children: .combine)
  }

  /// Weiche geschlossene Linie durch die Punkte, gleich wie outline in gkarte.js
  private func outline(_ all: [CGPoint]) -> Path {
    let n = all.count
    // Griff der Kurve am Punkt p in Richtung seiner Nachbarn, höchstens ein Drittel so lang wie das Stück bis zum nächsten Punkt
    func grip(_ before: CGPoint, _ p: CGPoint, _ after: CGPoint, _ part: Double, _ sign: Double) -> CGPoint {
      let (dx, dy) = (after.x - before.x, after.y - before.y)
      let long = max(0.001, hypot(dx, dy))
      let reach = sign * min(long / 8, part / 3) / long
      return CGPoint(x: p.x + dx * reach, y: p.y + dy * reach)
    }
    var path = Path()
    path.move(to: all[0])
    for i in 0..<n {
      let (a, b, c, d) = (all[(i + n - 1) % n], all[i], all[(i + 1) % n], all[(i + 2) % n])
      let part = hypot(c.x - b.x, c.y - b.y)
      path.addCurve(to: c, control1: grip(a, b, c, part, 1), control2: grip(b, c, d, part, -1))
    }
    path.closeSubpath()
    return path
  }

  private var circle: some View {
    Canvas { context, size in
      let middle = CGPoint(x: size.width / 2, y: size.height / 2)
      let radius = min(size.width, size.height) / 2 - 2
      // Der Ring ist das Ende der Skala (1,2 g), stärkere Kräfte stehen am Rand
      func place(_ p: CGPoint) -> CGPoint {
        let scale = radius / max(1.2, hypot(p.x, p.y))
        return CGPoint(x: middle.x - p.x * scale, y: middle.y + p.y * scale)
      }
      func ring(_ r: Double) -> Path { Path(ellipseIn: CGRect(x: middle.x - r, y: middle.y - r, width: 2 * r, height: 2 * r)) }
      context.fill(ring(radius), with: .color(blue.opacity(0.1)))
      context.stroke(ring(radius), with: .color(blue.opacity(0.6)), lineWidth: 2)
      var grid = ring(radius / 1.2)
      grid.addPath(ring(radius / 2.4))
      grid.move(to: CGPoint(x: middle.x - radius, y: middle.y))
      grid.addLine(to: CGPoint(x: middle.x + radius, y: middle.y))
      grid.move(to: CGPoint(x: middle.x, y: middle.y - radius))
      grid.addLine(to: CGPoint(x: middle.x, y: middle.y + radius))
      context.stroke(grid, with: .color(blue.opacity(0.3)), lineWidth: 1)
      if phone.reach.count > 1 {
        let area = outline(phone.reach.map(place))
        context.fill(area, with: .color(blue.opacity(0.25)))
        context.stroke(area, with: .color(blue), style: StrokeStyle(lineWidth: 2, lineJoin: .round))
        for spot in phone.spots.map(place) { context.fill(Path(ellipseIn: CGRect(x: spot.x - 1.6, y: spot.y - 1.6, width: 3.2, height: 3.2)), with: .color(blue)) }
      }
      if let push = phone.push {
        let p = place(push)
        context.fill(Path(ellipseIn: CGRect(x: p.x - 7, y: p.y - 7, width: 14, height: 14)), with: .color(.black))
        context.fill(Path(ellipseIn: CGRect(x: p.x - 5.5, y: p.y - 5.5, width: 11, height: 11)), with: .color(orange))
      }
    }
    .accessibilityHidden(true)
  }
}

/// Dritte Seite: Ziel beim Messen.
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
