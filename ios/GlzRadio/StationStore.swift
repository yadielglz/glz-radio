import Foundation
import Observation

@MainActor @Observable
final class StationStore {
    static let presetSlots = 6
    private static let sources = [
        ("GlzHub", "https://glzhub.glztech.com/api/v1/radio/stations"),
        ("Glz web list", "https://radio.glztech.com/stations.json"),
    ]

    private(set) var stations: [Station]
    private(set) var source: String
    private(set) var syncing = false
    /// Presets, saved and recent stations are kept by name, so they survive stream address changes.
    private(set) var presets: [String]
    private(set) var savedNames: Set<String>
    private var recentNames: [String]

    @ObservationIgnored private let defaults: UserDefaults
    @ObservationIgnored private let bundled: [Station]
    @ObservationIgnored private var lastSync = Date.distantPast

    init(defaults: UserDefaults = .standard) {
        self.defaults = defaults
        let bundled = Bundle.main.url(forResource: "stations", withExtension: "json")
            .flatMap { try? Data(contentsOf: $0) }.map { Catalog.parse($0) } ?? []
        self.bundled = bundled
        let cached = defaults.data(forKey: "catalog").map { Catalog.parse($0, enrichedBy: bundled) } ?? []
        stations = (cached.isEmpty ? bundled : cached).sorted(by: Station.dialOrder)
        source = cached.isEmpty ? "Bundled list" : defaults.string(forKey: "catalogSource") ?? "Saved list"
        let slots = defaults.stringArray(forKey: "presets") ?? []
        presets = (0..<Self.presetSlots).map { $0 < slots.count ? slots[$0] : "" }
        savedNames = Set(defaults.stringArray(forKey: "saved") ?? [])
        recentNames = defaults.stringArray(forKey: "recent") ?? []
    }

    var recent: [Station] { recentNames.compactMap(station(named:)) }
    var lastStation: Station? { recent.first ?? stations.first }
    var saved: [Station] { stations.filter(isSaved) }

    func station(named name: String) -> Station? {
        stations.first { $0.name.caseInsensitiveCompare(name) == .orderedSame }
    }

    func neighbor(of station: Station?, offset: Int) -> Station? {
        guard !stations.isEmpty else { return nil }
        guard let index = stations.firstIndex(where: { $0.name == station?.name }) else { return stations.first }
        return stations[(index + offset + stations.count) % stations.count]
    }

    func isSaved(_ station: Station) -> Bool { savedNames.contains(station.name.lowercased()) }

    func toggleSaved(_ station: Station) {
        let key = station.name.lowercased()
        if savedNames.remove(key) == nil { savedNames.insert(key) }
        defaults.set(savedNames.sorted(), forKey: "saved")
    }

    func setPreset(_ slot: Int, to station: Station?) {
        presets[slot] = station?.name ?? ""
        defaults.set(presets, forKey: "presets")
    }

    func markPlayed(_ station: Station) {
        recentNames.removeAll { $0.caseInsensitiveCompare(station.name) == .orderedSame }
        recentNames = Array(([station.name] + recentNames).prefix(10))
        defaults.set(recentNames, forKey: "recent")
    }

    /// Automatic syncs run at most every 15 minutes.
    func sync(force: Bool = false) async {
        guard !syncing, force || Date().timeIntervalSince(lastSync) > 900 else { return }
        syncing = true
        defer { syncing = false }
        for (label, address) in Self.sources {
            var request = URLRequest(url: URL(string: address)!, cachePolicy: .reloadIgnoringLocalCacheData, timeoutInterval: 8)
            request.setValue("application/json", forHTTPHeaderField: "Accept")
            guard let (data, response) = try? await URLSession.shared.data(for: request),
                  (response as? HTTPURLResponse)?.statusCode == 200 else { continue }
            let fresh = Catalog.parse(data, enrichedBy: bundled)
            guard !fresh.isEmpty else { continue }
            stations = fresh.sorted(by: Station.dialOrder)
            source = label
            lastSync = Date()
            defaults.set(data, forKey: "catalog")
            defaults.set(label, forKey: "catalogSource")
            return
        }
    }
}
