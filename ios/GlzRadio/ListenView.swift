import AVKit
import SwiftUI

/// Now playing, the tuner and the presets.
struct ListenView: View {
    @Environment(StationStore.self) private var store
    @Environment(RadioPlayer.self) private var player
    @Environment(StreamRecorder.self) private var recorder
    @State private var band = Band.fm
    @State private var preview: DialPreview?
    @State private var showSettings = false

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 24) {
                    nowPlaying
                    tuner
                    transport
                    extras
                    presets
                    if !store.recent.isEmpty { recents }
                }
                .padding(.vertical, 12)
            }
            .background(Color(.systemGroupedBackground))
            .navigationTitle("Glz Radio")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    Button("Settings", systemImage: "gearshape") { showSettings = true }
                }
                ToolbarItem(placement: .topBarTrailing) {
                    if let station = player.station {
                        ShareLink(item: station.shareURL, subject: Text("\(station.name) on Glz Radio"))
                    }
                }
            }
            .sheet(isPresented: $showSettings) { SettingsView() }
        }
        .onChange(of: player.station, initial: true) { _, station in if let station { band = station.band } }
    }

    private var shown: Station? { preview?.station ?? player.station }

    private var nowPlaying: some View {
        VStack(spacing: 12) {
            StationLogo(url: shown?.logoUrl, size: 150).shadow(color: .black.opacity(0.15), radius: 12, y: 6)
            VStack(spacing: 4) {
                Text(shown?.name ?? "Pick a station").font(.title2.bold())
                Text(preview == nil ? player.trackTitle ?? shown?.summary(withCallSign: true) ?? "" : shown?.summary(withCallSign: true) ?? "")
                    .font(.subheadline).foregroundStyle(.secondary)
                StatusLabel()
            }
            .lineLimit(1)
        }
        .padding(.horizontal)
    }

    private var tuner: some View {
        let reading = preview?.reading ?? (shown?.band == band ? shown?.frequencyText : nil)
        return VStack(spacing: 12) {
            Picker("Band", selection: $band) {
                ForEach(Band.allCases, id: \.self) { Text($0.rawValue) }
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            HStack(alignment: .firstTextBaseline, spacing: 6) {
                Text(reading ?? (band == .online ? "Online" : "--"))
                    .font(.system(size: 56, weight: .semibold, design: .rounded)).monospacedDigit()
                if band != .online { Text(band == .fm ? "MHz" : "kHz").font(.title3).foregroundStyle(.secondary) }
            }
            .accessibilityElement(children: .combine)
            TunerTape(band: band, stations: store.stations, current: player.station, preview: $preview) { player.play($0) }
        }
        .padding(.vertical)
        .background(Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 24))
        .clipShape(RoundedRectangle(cornerRadius: 24))
        .padding(.horizontal)
    }

    private var transport: some View {
        HStack(spacing: 44) {
            Button("Previous station", systemImage: "backward.fill") { player.onStep?(-1) }.font(.title)
            Button(player.active ? "Pause" : "Play", systemImage: player.active ? "pause.fill" : "play.fill") { player.toggle() }
                .font(.system(size: 46)).frame(width: 60, height: 56)
            Button("Next station", systemImage: "forward.fill") { player.onStep?(1) }.font(.title)
        }
        .labelStyle(.iconOnly)
        .foregroundStyle(.primary)
        .contentTransition(.symbolEffect(.replace))
    }

    private var extras: some View {
        HStack(spacing: 28) {
            if let station = player.station {
                let saved = store.isSaved(station)
                Button(saved ? "Remove from saved" : "Save station", systemImage: saved ? "heart.fill" : "heart") { store.toggleSaved(station) }
                Button(recorder.isRecording ? "Stop recording" : "Record", systemImage: recorder.isRecording ? "stop.circle.fill" : "record.circle") {
                    if recorder.isRecording { recorder.stop() } else { recorder.start(station) }
                }
                .tint(recorder.isRecording ? .red : nil)
            }
            Menu {
                if let end = player.sleepAt {
                    Section("Stops at \(end.formatted(date: .omitted, time: .shortened))") {
                        Button("Turn Off", role: .destructive) { player.sleep(afterMinutes: nil) }
                    }
                }
                ForEach([15, 30, 45, 60, 90], id: \.self) { minutes in
                    Button("\(minutes) Minutes") { player.sleep(afterMinutes: minutes) }
                }
            } label: { Label("Sleep timer", systemImage: player.sleepAt == nil ? "moon.zzz" : "moon.zzz.fill") }
            RoutePicker().frame(width: 44, height: 44).accessibilityLabel("AirPlay")
        }
        .labelStyle(.iconOnly)
        .font(.title2)
    }

    private var presets: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Presets").font(.title3.bold()).accessibilityAddTraits(.isHeader)
            LazyVGrid(columns: Array(repeating: GridItem(.flexible(), spacing: 10), count: 3), spacing: 10) {
                ForEach(store.presets.indices, id: \.self) { slot in presetKey(slot) }
            }
            Text("Tap an empty preset to store this station. Touch and hold to change one.")
                .font(.footnote).foregroundStyle(.secondary)
        }
        .padding(.horizontal)
    }

    private func presetKey(_ slot: Int) -> some View {
        let station = store.station(named: store.presets[slot])
        let on = station != nil && station?.name == player.station?.name
        return Button {
            if let station { player.play(station) } else { store.setPreset(slot, to: player.station) }
        } label: {
            VStack(spacing: 2) {
                if let station {
                    Text(station.frequencyText ?? "Online").font(.title3.weight(.semibold)).monospacedDigit()
                    Text(station.name).font(.caption).opacity(0.8)
                } else {
                    Image(systemName: "plus").font(.title3)
                }
            }
            .lineLimit(1)
            .padding(.horizontal, 8)
            .frame(maxWidth: .infinity, minHeight: 64)
            .foregroundStyle(on ? AnyShapeStyle(Color(.systemBackground)) : AnyShapeStyle(station == nil ? .secondary : .primary))
            .background(on ? Color.accentColor : Color(.secondarySystemGroupedBackground), in: RoundedRectangle(cornerRadius: 16))
            .contentShape(.contextMenuPreview, RoundedRectangle(cornerRadius: 16))
        }
        .buttonStyle(.plain)
        .contextMenu {
            if let current = player.station {
                Button("Store \(current.name)", systemImage: "square.and.arrow.down") { store.setPreset(slot, to: current) }
            }
            if station != nil {
                Button("Remove", systemImage: "trash", role: .destructive) { store.setPreset(slot, to: nil) }
            }
        }
        .accessibilityLabel("Preset \(slot + 1), \(station?.name ?? "empty")")
        .accessibilityAddTraits(on ? .isSelected : [])
    }

    private var recents: some View {
        VStack(alignment: .leading, spacing: 10) {
            Text("Recently Played").font(.title3.bold()).accessibilityAddTraits(.isHeader).padding(.horizontal)
            ScrollView(.horizontal, showsIndicators: false) {
                HStack(alignment: .top, spacing: 14) {
                    ForEach(store.recent) { station in
                        Button { player.play(station) } label: {
                            VStack(spacing: 6) {
                                StationLogo(url: station.logoUrl, size: 84)
                                Text(station.name).font(.caption).lineLimit(1).frame(width: 84)
                            }
                        }
                        .buttonStyle(.plain)
                    }
                }
                .padding(.horizontal)
            }
        }
    }
}

struct StatusLabel: View {
    @Environment(RadioPlayer.self) private var player

    var body: some View {
        HStack(spacing: 6) {
            switch player.state {
            case .playing: Circle().fill(.red).frame(width: 8, height: 8)
            case .connecting, .retrying: ProgressView().controlSize(.mini)
            case .stopped: EmptyView()
            }
            Text(player.status).font(.footnote.weight(.medium)).foregroundStyle(.secondary).accessibilityIdentifier("status")
        }
        .frame(height: 18)
    }
}

struct StationLogo: View {
    let url: String?
    let size: CGFloat

    var body: some View {
        let shape = RoundedRectangle(cornerRadius: size * 0.2)
        AsyncImage(url: url.flatMap { URL(string: $0) }) { phase in
            (phase.image ?? Image("AppLogo")).resizable().scaledToFit()
        }
        .padding(size * 0.07)
        .frame(width: size, height: size)
        .background(.white, in: shape)
        .clipShape(shape)
        .overlay(shape.stroke(Color(.separator), lineWidth: 0.5))
        .accessibilityHidden(true)
    }
}

/// Shown over the other tabs. Tapping it returns to Listen.
struct MiniPlayer: View {
    let open: () -> Void
    @Environment(RadioPlayer.self) private var player

    var body: some View {
        if let station = player.station {
            HStack(spacing: 12) {
                Button(action: open) {
                    HStack(spacing: 12) {
                        StationLogo(url: station.logoUrl, size: 36)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(station.name).font(.subheadline.weight(.semibold))
                            Text(player.trackTitle ?? player.status).font(.caption).foregroundStyle(.secondary)
                        }
                        .lineLimit(1)
                        Spacer(minLength: 0)
                    }
                    .contentShape(Rectangle())
                }
                Button(player.active ? "Pause" : "Play", systemImage: player.active ? "pause.fill" : "play.fill") { player.toggle() }
                    .labelStyle(.iconOnly).font(.title3).frame(width: 40, height: 44)
            }
            .buttonStyle(.plain)
            .padding(.leading, 12).padding(.trailing, 10).padding(.vertical, 4)
            .modifier(FloatingBar())
            .padding(.horizontal).padding(.bottom, 8)
        }
    }
}

private struct FloatingBar: ViewModifier {
    func body(content: Content) -> some View {
        if #available(iOS 26, *) {
            content.glassEffect(.regular.interactive(), in: .capsule)
        } else {
            content.background(.regularMaterial, in: RoundedRectangle(cornerRadius: 16))
        }
    }
}

private struct RoutePicker: UIViewRepresentable {
    func makeUIView(context: Context) -> AVRoutePickerView {
        let view = AVRoutePickerView()
        view.tintColor = UIColor(named: "AccentColor")
        view.activeTintColor = UIColor(named: "AccentColor")
        return view
    }

    func updateUIView(_ view: AVRoutePickerView, context: Context) {}
}
