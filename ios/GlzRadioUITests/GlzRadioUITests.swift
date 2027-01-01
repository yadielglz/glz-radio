import AVFoundation
import XCTest

/// Drives the real app against the live stations, so a failure can also mean a station is down.
final class GlzRadioUITests: XCTestCase {
    private let app = XCUIApplication()

    override func setUp() { continueAfterFailure = true }

    private func snap(_ name: String) {
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = name
        shot.lifetime = .keepAlways
        add(shot)
    }

    private func waitForLive(_ step: String) {
        let live = app.staticTexts["status"].firstMatch
        let done = expectation(for: NSPredicate(format: "label == 'Live'"), evaluatedWith: live)
        XCTAssertEqual(XCTWaiter().wait(for: [done], timeout: 30), .completed, "\(step): never went live")
    }

    func testPlayTuneRecord() {
        app.launch()
        snap("0-launch")
        app.buttons["Play"].firstMatch.tap()
        waitForLive("first station")
        app.buttons["Preset 1, empty"].firstMatch.tap()
        snap("1-listen")

        let tuner = app.descendants(matching: .any)["tuner"].firstMatch
        let before = tuner.value as? String
        tuner.swipeLeft()
        XCTAssertNotEqual(tuner.value as? String, before, "dragging the tape should tune")
        waitForLive("after dragging the tape")
        snap("2-after-drag")

        app.buttons["Record"].firstMatch.tap()
        sleep(6)
        app.buttons["Stop recording"].firstMatch.tap()
        app.swipeUp()
        snap("3-presets")

        app.tabBars.buttons["Stations"].tap()
        snap("4-stations")
        app.tabBars.buttons["Recordings"].tap()
        XCTAssertFalse(app.staticTexts["No Recordings"].waitForExistence(timeout: 2), "the recording should be listed")
        snap("5-recordings")
    }

    /// Plays the whole GlzHub list at once, muted, and names each station that does not start.
    @MainActor func testEveryStationPlays() async throws {
        struct Payload: Decodable { let stations: [Entry] }
        struct Entry: Decodable { let name, streamUrl: String }
        let api = URL(string: "https://glzhub.glztech.com/api/v1/radio/stations")!
        let stations = try JSONDecoder().decode(Payload.self, from: await URLSession.shared.data(from: api).0).stations
        var waiting = stations.compactMap { entry in URL(string: entry.streamUrl).map { (entry.name, AVPlayer(url: $0)) } }
        XCTAssertEqual(waiting.count, stations.count)
        for (_, player) in waiting {
            player.isMuted = true
            player.play()
        }
        for _ in 0..<45 where !waiting.isEmpty {
            try await Task.sleep(for: .seconds(1))
            waiting.removeAll { $0.1.currentTime().seconds > 1 }
        }
        print("STATIONS \(stations.count - waiting.count) of \(stations.count) played")
        for (name, player) in waiting {
            XCTFail("\(name) did not play: \(player.currentItem?.error?.localizedDescription ?? "timed out")")
        }
    }
}
