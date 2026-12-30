import SwiftUI

/// Where stations sit on a band's tape, in points.
struct DialTape {
    struct Scale { let from, to, perUnit, major, minor, firstLabel, lastLabel: Double }
    struct Stop: Equatable { let station: Station; let position: Double }

    static let onlineStep = 150.0
    let band: Band
    let scale: Scale?
    let stops: [Stop]

    init(band: Band, stations: [Station]) {
        self.band = band
        let scale: Scale? = switch band {
        case .fm: Scale(from: 87, to: 109, perUnit: 112, major: 1, minor: 0.2, firstLabel: 88, lastLabel: 108)
        case .am: Scale(from: 480, to: 1760, perUnit: 1.35, major: 100, minor: 20, firstLabel: 600, lastLabel: 1700)
        case .online: nil
        }
        self.scale = scale
        stops = stations.filter { $0.band == band }.sorted(by: Station.dialOrder).enumerated().map { index, station in
            Stop(station: station, position: scale.map { ((station.frequencyValue ?? $0.from) - $0.from) * $0.perUnit }
                 ?? Double(index + 1) * Self.onlineStep)
        }
    }

    func nearest(to position: Double) -> Stop? {
        stops.min { abs($0.position - position) < abs($1.position - position) }
    }

    func reading(at position: Double) -> String? {
        guard let scale else { return nil }
        let value = scale.from + position / scale.perUnit
        return band == .fm ? String(format: "%.1f", value) : String(Int(value.rounded()))
    }
}

/// What the needle points at while the tape is being dragged.
struct DialPreview: Equatable {
    let reading: String?
    let station: Station?
}

/// A frequency tape that slides under a fixed needle. Drag it, or tap a station on it.
struct TunerTape: View {
    let band: Band
    let stations: [Station]
    let current: Station?
    @Binding var preview: DialPreview?
    let onTune: (Station) -> Void

    @State private var position: Double?
    @State private var dragStart: Double?
    @GestureState private var dragging = false

    var body: some View {
        let tape = DialTape(band: band, stations: stations)
        let index = tape.stops.firstIndex { $0.station.name == current?.name }
        let rest = (index.map { tape.stops[$0] } ?? tape.stops.first)?.position ?? 0
        let shown = position ?? rest

        GeometryReader { geometry in
            TapeCanvas(tape: tape, position: shown)
                .contentShape(Rectangle())
                .onTapGesture { point in
                    let at = shown + point.x - geometry.size.width / 2
                    if let stop = tape.nearest(to: at), abs(stop.position - at) < 44 { onTune(stop.station) }
                }
                .gesture(drag(tape: tape, rest: rest))
        }
        .frame(height: 104)
        .clipped()
        .id(band)
        .animation(dragStart == nil ? .easeInOut(duration: 0.42) : nil, value: shown)
        .sensoryFeedback(.selection, trigger: preview?.station) { _, new in new != nil }
        // Also fires when the scroll view takes the touch over, so the tape never stays half dragged.
        .onChange(of: dragging) { _, isDragging in if !isDragging { release(tape) } }
        .accessibilityElement()
        .accessibilityLabel("Tuner")
        .accessibilityIdentifier("tuner")
        .accessibilityValue(current.map { "\($0.frequency) \($0.name)" } ?? "No station")
        .accessibilityAdjustableAction { direction in
            let next = (index ?? 0) + (direction == .increment ? 1 : -1)
            if tape.stops.indices.contains(next) { onTune(tape.stops[next].station) }
        }
    }

    private func drag(tape: DialTape, rest: Double) -> some Gesture {
        DragGesture(minimumDistance: 8)
            .updating($dragging) { _, state, _ in state = true }
            .onChanged { value in
                guard let first = tape.stops.first, let last = tape.stops.last else { return }
                if dragStart == nil {
                    // Leave mostly vertical drags to the page.
                    guard abs(value.translation.width) > abs(value.translation.height) else { return }
                    dragStart = rest + value.translation.width
                }
                let next = min(max((dragStart ?? rest) - value.translation.width, first.position - 50), last.position + 50)
                position = next
                preview = DialPreview(reading: tape.reading(at: next), station: tape.nearest(to: next)?.station)
            }
    }

    private func release(_ tape: DialTape) {
        guard dragStart != nil else { return }
        let target = position.flatMap(tape.nearest(to:))
        dragStart = nil
        position = nil
        preview = nil
        if let target, target.station.name != current?.name { onTune(target.station) }
    }
}

private struct TapeCanvas: View, Animatable {
    let tape: DialTape
    var position: Double

    var animatableData: Double {
        get { position }
        set { position = newValue }
    }

    var body: some View {
        Canvas { context, size in
            let ink = Color.primary
            let center = size.width / 2
            func x(_ point: Double) -> Double { center + point - position }
            func fill(_ rect: CGRect, _ color: Color) { context.fill(Path(rect), with: .color(color)) }

            if let scale = tape.scale {
                let perMajor = Int((scale.major / scale.minor).rounded())
                let origin = Int((scale.from / scale.minor).rounded())
                for i in 0...Int(((scale.to - scale.from) / scale.minor).rounded()) {
                    let at = x(Double(i) * scale.minor * scale.perUnit)
                    guard at > -40, at < size.width + 40 else { continue }
                    let whole = (origin + i) % perMajor == 0
                    let width = whole ? 2.0 : 1.0
                    fill(CGRect(x: at - width / 2, y: 0, width: width, height: whole ? 24 : 12), whole ? .secondary : Color(.tertiaryLabel))
                    let value = scale.from + Double(i) * scale.minor
                    if whole, value > scale.firstLabel - 0.01, value < scale.lastLabel + 0.01 {
                        context.draw(
                            Text(String(Int(value.rounded()))).font(.system(size: 13).monospacedDigit()).foregroundStyle(.secondary),
                            at: CGPoint(x: at, y: 27), anchor: .top)
                    }
                }
            }

            let under = tape.nearest(to: position)
            for (index, stop) in tape.stops.enumerated() {
                let at = x(stop.position)
                guard at > -200, at < size.width + 200 else { continue }
                // A label may only grow into the space its neighbours leave.
                let left = index > 0 ? stop.position - tape.stops[index - 1].position : .infinity
                let right = index + 1 < tape.stops.count ? tape.stops[index + 1].position - stop.position : .infinity
                let room = min(max(min(left, right) - 8, 36), 150)
                let font = Font.system(size: tape.scale == nil ? 15 : 13, weight: stop == under ? .semibold : .regular)
                let label = fitted(stop.station.name, font: font, ink: ink, room: room, in: context)
                let height = label.measure(in: size).height
                let top = size.height - height - 11
                context.fill(Path(ellipseIn: CGRect(x: at - 4, y: top - 11, width: 8, height: 8)), with: .color(stop == under ? .red : .accentColor))
                context.draw(label, at: CGPoint(x: at, y: top), anchor: .top)
            }

            context.fill(Path(roundedRect: CGRect(x: center - 1.5, y: 0, width: 3, height: size.height - 40), cornerRadius: 1.5), with: .color(.red))
        }
    }

    /// Canvas text wraps instead of truncating, so shorten it by hand.
    private func fitted(_ name: String, font: Font, ink: Color, room: Double, in context: GraphicsContext) -> GraphicsContext.ResolvedText {
        func resolve(_ text: String) -> GraphicsContext.ResolvedText {
            context.resolve(Text(text).font(font).foregroundStyle(ink))
        }
        let unlimited = CGSize(width: CGFloat.infinity, height: .infinity)
        var text = resolve(name)
        var kept = name
        while text.measure(in: unlimited).width > room, kept.count > 1 {
            kept = String(kept.dropLast()).trimmed
            text = resolve(kept + "…")
        }
        return text
    }
}
