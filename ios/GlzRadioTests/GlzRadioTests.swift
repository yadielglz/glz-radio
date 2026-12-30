import CarPlay
import XCTest
@testable import GlzRadio

final class GlzRadioTests: XCTestCase {
    private let reference = [
        Station(name: "Fidelity", logoUrl: "ref.png", streamUrl: "https://old/fidelity", frequency: "FM 95.7",
                callSign: "WFID FM", tagline: "Tu Vida En Musica", location: "Rio Piedras"),
        Station(name: "Latino 99", logoUrl: "", streamUrl: "https://old/latino", frequency: "Satellite",
                callSign: "", tagline: "Pura Salsa!", location: "Kissimmee, Florida"),
    ]

    private func parse(_ json: String) -> [Station] { Catalog.parse(Data(json.utf8), enrichedBy: reference) }

    func testGlzHubEntryIsSplitAndEnriched() {
        let station = parse(#"{"version":"x","stations":[{"name":"FM 95.7 | FIDELITY","genre":"FM Radio","streamUrl":"https://new/f","logoUrl":null}]}"#)[0]
        XCTAssertEqual(station.name, "FIDELITY")
        XCTAssertEqual(station.band, .fm)
        XCTAssertEqual(station.frequencyText, "95.7")
        XCTAssertEqual(station.callSign, "WFID FM")
        XCTAssertEqual(station.logoUrl, "ref.png")
        XCTAssertEqual(station.summary(withCallSign: true), "Tu Vida En Musica · WFID FM · Rio Piedras")
    }

    func testStationWithoutFrequencyIsOnline() {
        let station = parse(#"[{"name":"LATINO 99","genre":"Radio","streamUrl":"https://new/l"}]"#)[0]
        XCTAssertEqual(station.band, .online)
        XCTAssertNil(station.frequencyText)
        XCTAssertEqual(station.city, "Kissimmee")
    }

    func testIncompleteAndMalformedEntriesAreDropped() {
        XCTAssertEqual(parse(#"[{"name":"No stream"},{"streamUrl":"https://no.name"}]"#), [])
        XCTAssertEqual(parse("<html>"), [])
    }

    func testBundledCatalogLoads() throws {
        let url = try XCTUnwrap(Bundle.main.url(forResource: "stations", withExtension: "json"))
        let stations = Catalog.parse(try Data(contentsOf: url))
        XCTAssertGreaterThan(stations.count, 10)
        XCTAssertEqual(Set(stations.map(\.band)), Set(Band.allCases))
        for station in stations { XCTAssertNotNil(URL(string: station.streamUrl), station.name) }
    }

    func testDialPlacesStationsAtTheirFrequency() throws {
        let tape = DialTape(band: .fm, stations: reference)
        let stop = try XCTUnwrap(tape.stops.first)
        XCTAssertEqual(tape.stops.count, 1)
        XCTAssertEqual(tape.reading(at: stop.position), "95.7")
        XCTAssertEqual(tape.nearest(to: 0)?.station.name, "Fidelity")
    }

    func testRetryDelayBacksOffToThirtySeconds() {
        XCTAssertEqual((1...7).map(RadioPlayer.retryDelay), [2, 4, 8, 16, 30, 30, 30])
    }

    func testStreamTitlesAreCleaned() {
        XCTAssertNil(RadioPlayer.cleanTitle(" - "))
        XCTAssertNil(RadioPlayer.cleanTitle(nil))
        XCTAssertEqual(RadioPlayer.cleanTitle("Willie Colón - Idilio"), "Willie Colón - Idilio")
        XCTAssertEqual(RadioPlayer.cleanTitle(#"Bad Bunny - text="DtMF" song_spot="M""#), "Bad Bunny - DtMF")
    }

    @MainActor func testPresetsAndSavedPersist() throws {
        let suite = "test-\(UUID())"
        let defaults = try XCTUnwrap(UserDefaults(suiteName: suite))
        defer { defaults.removePersistentDomain(forName: suite) }
        let store = StationStore(defaults: defaults)
        let station = try XCTUnwrap(store.stations.last)
        store.setPreset(2, to: station)
        store.toggleSaved(station)
        store.markPlayed(station)
        let reopened = StationStore(defaults: defaults)
        XCTAssertEqual(reopened.presets, ["", "", station.name, "", "", ""])
        XCTAssertTrue(reopened.isSaved(station))
        XCTAssertEqual(reopened.lastStation, station)
        XCTAssertEqual(reopened.neighbor(of: station, offset: 1), reopened.stations.first)
    }

    @MainActor func testCarPlayListGroupsByBandAndPlaysTheTappedStation() throws {
        var picked: Station?
        let sections = CarPlaySceneDelegate.sections(reference, playing: reference[0]) { picked = $0 }
        XCTAssertEqual(sections.map(\.header), ["FM", "Online"])
        let item = try XCTUnwrap(sections[0].items.first as? CPListItem)
        XCTAssertEqual(item.text, "Fidelity")
        XCTAssertTrue(item.isPlaying)
        item.handler?(item) {}
        XCTAssertEqual(picked, reference[0])
    }
}
