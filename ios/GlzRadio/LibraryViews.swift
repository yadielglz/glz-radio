import SwiftUI

struct StationsView: View {
    @Environment(StationStore.self) private var store
    @State private var query = ""
    @State private var savedOnly = false

    var body: some View {
        let visible = (savedOnly ? store.saved : store.stations).filter { $0.matches(query) }
        NavigationStack {
            List {
                ForEach(Band.allCases, id: \.self) { band in
                    let group = visible.filter { $0.band == band }
                    if !group.isEmpty { Section(band.rawValue) { ForEach(group) { StationRow(station: $0) } } }
                }
            }
            .overlay {
                if visible.isEmpty {
                    if query.isEmpty {
                        ContentUnavailableView("No Saved Stations", systemImage: "heart", description: Text("Swipe a station to save it."))
                    } else {
                        ContentUnavailableView.search(text: query)
                    }
                }
            }
            .refreshable { await AppModel.shared.sync(force: true) }
            .navigationTitle("Stations")
            .searchable(text: $query, prompt: "Name, frequency or city")
            .toolbar {
                Toggle("Saved only", systemImage: savedOnly ? "heart.fill" : "heart", isOn: $savedOnly)
            }
        }
    }
}

private struct StationRow: View {
    let station: Station
    @Environment(StationStore.self) private var store
    @Environment(RadioPlayer.self) private var player

    var body: some View {
        let current = station.name == player.station?.name
        let saved = store.isSaved(station)
        Button { player.play(station) } label: {
            HStack(spacing: 12) {
                StationLogo(url: station.logoUrl, size: 44)
                VStack(alignment: .leading, spacing: 2) {
                    HStack(spacing: 5) {
                        Text(station.name).font(.body.weight(current ? .semibold : .regular)).foregroundStyle(current ? Color.accentColor : Color.primary)
                        if saved { Image(systemName: "heart.fill").font(.caption2).foregroundStyle(Color.secondary).accessibilityLabel("Saved") }
                    }
                    Text(station.summary(withCallSign: false)).font(.subheadline).foregroundStyle(Color.secondary)
                }
                .lineLimit(1)
                Spacer(minLength: 0)
                if current, player.state == .playing {
                    Image(systemName: "waveform").symbolEffect(.variableColor.iterative).foregroundStyle(.tint).accessibilityLabel("Playing")
                }
                if let reading = station.frequencyText { Text(reading).monospacedDigit().foregroundStyle(Color.secondary) }
            }
        }
        .swipeActions { saveButton(saved).tint(.pink) }
        .contextMenu {
            saveButton(saved)
            ShareLink(item: station.shareURL)
        }
    }

    private func saveButton(_ saved: Bool) -> some View {
        Button(saved ? "Unsave" : "Save", systemImage: saved ? "heart.slash" : "heart") { store.toggleSaved(station) }
    }
}

struct RecordingsView: View {
    @Environment(StreamRecorder.self) private var recorder

    var body: some View {
        NavigationStack {
            List {
                if let name = recorder.stationName {
                    Section {
                        LabeledContent("Recording \(name)") { Button("Stop", role: .destructive) { recorder.stop() } }
                    }
                }
                ForEach(recorder.recordings) { recording in
                    ShareLink(item: recording.url) {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(recording.name).foregroundStyle(Color.primary)
                            Text(Int64(recording.size), format: .byteCount(style: .file)).font(.subheadline).foregroundStyle(Color.secondary)
                        }
                    }
                }
                .onDelete { offsets in offsets.map { recorder.recordings[$0] }.forEach(recorder.delete) }
            }
            .overlay {
                if recorder.recordings.isEmpty, !recorder.isRecording {
                    ContentUnavailableView("No Recordings", systemImage: "waveform",
                                           description: Text("Recordings also appear in the Files app, under On My iPhone."))
                }
            }
            .navigationTitle("Recordings")
            .onAppear { recorder.reload() }
        }
    }
}

struct SettingsView: View {
    @Environment(\.dismiss) private var dismiss
    @Environment(StationStore.self) private var store

    var body: some View {
        NavigationStack {
            Form {
                Section("Station List") {
                    LabeledContent("Source", value: store.source)
                    LabeledContent("Stations", value: "\(store.stations.count)")
                    Button(store.syncing ? "Refreshing" : "Refresh Now") { Task { await AppModel.shared.sync(force: true) } }
                        .disabled(store.syncing)
                }
                Section { Text("“Play KQ105 on Glz Radio”") } header: { Text("Siri") } footer: {
                    Text("Works with any station name, including while driving with CarPlay.")
                }
                Section { LabeledContent("Version", value: Bundle.main.infoDictionary?["CFBundleShortVersionString"] as? String ?? "") }
            }
            .navigationTitle("Settings")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar { ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } } }
        }
    }
}
