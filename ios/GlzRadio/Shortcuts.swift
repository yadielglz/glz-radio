import AppIntents

/// "Play KQ105 on Glz Radio". Needs no entitlement, so it also covers picking a station in the car.
struct PlayStationIntent: AudioPlaybackIntent {
    static let title: LocalizedStringResource = "Play Station"

    @Parameter(title: "Station") var station: StationEntity

    @MainActor func perform() async throws -> some IntentResult {
        guard let match = AppModel.shared.store.station(named: station.id) else {
            throw $station.needsValueError("Which station?")
        }
        AppModel.shared.player.play(match)
        return .result()
    }
}

struct StationEntity: AppEntity {
    static let typeDisplayRepresentation: TypeDisplayRepresentation = "Station"
    static let defaultQuery = StationQuery()

    let id: String
    var displayRepresentation: DisplayRepresentation { DisplayRepresentation(title: "\(id)") }
}

struct StationQuery: EntityStringQuery {
    @MainActor func entities(for identifiers: [String]) async throws -> [StationEntity] {
        identifiers.compactMap { AppModel.shared.store.station(named: $0) }.map { StationEntity(id: $0.name) }
    }

    @MainActor func entities(matching string: String) async throws -> [StationEntity] {
        AppModel.shared.store.stations.filter { $0.matches(string) }.map { StationEntity(id: $0.name) }
    }

    @MainActor func suggestedEntities() async throws -> [StationEntity] {
        AppModel.shared.store.stations.map { StationEntity(id: $0.name) }
    }
}

struct GlzShortcuts: AppShortcutsProvider {
    static var appShortcuts: [AppShortcut] {
        AppShortcut(
            intent: PlayStationIntent(),
            phrases: ["Play \(\.$station) on \(.applicationName)", "Tune \(.applicationName) to \(\.$station)", "Play \(.applicationName)"],
            shortTitle: "Play Station", systemImageName: "radio")
    }
}
