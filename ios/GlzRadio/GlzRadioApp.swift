import SwiftUI

/// Shared by the iPhone screens, CarPlay and Siri, any of which can start the app on its own.
@MainActor
final class AppModel {
    static let shared = AppModel()

    let store = StationStore()
    let player = RadioPlayer()
    let recorder = StreamRecorder()

    private init() {
        player.cue(store.lastStation)
        player.onStep = { [store, player] offset in
            if let next = store.neighbor(of: player.station, offset: offset) { player.play(next) }
        }
        player.onTuned = { [store] in store.markPlayed($0) }
    }

    func sync(force: Bool = false) async {
        await store.sync(force: force)
        GlzShortcuts.updateAppShortcutParameters()
    }
}

@main
struct GlzRadioApp: App {
    private let model = AppModel.shared
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootView()
                .environment(model.store)
                .environment(model.player)
                .environment(model.recorder)
        }
        .onChange(of: scenePhase, initial: true) { _, phase in
            if phase == .active { Task { await model.sync() } }
        }
    }
}

enum AppTab { case listen, stations, recordings }

private struct RootView: View {
    @Environment(StreamRecorder.self) private var recorder
    @State private var tab = AppTab.listen

    var body: some View {
        @Bindable var recorder = recorder
        TabView(selection: $tab) {
            ListenView()
                .tabItem { Label("Listen", systemImage: "radio") }.tag(AppTab.listen)
            StationsView()
                .safeAreaInset(edge: .bottom) { MiniPlayer { tab = .listen } }
                .tabItem { Label("Stations", systemImage: "list.bullet") }.tag(AppTab.stations)
            RecordingsView()
                .safeAreaInset(edge: .bottom) { MiniPlayer { tab = .listen } }
                .tabItem { Label("Recordings", systemImage: "waveform") }.tag(AppTab.recordings)
                .badge(recorder.isRecording ? "REC" : nil)
        }
        .alert("Recording", isPresented: Binding(get: { recorder.message != nil }, set: { if !$0 { recorder.message = nil } })) {
        } message: { Text(recorder.message ?? "") }
    }
}
