import AVFoundation
import MediaPlayer
import Observation
import UIKit

/// Live playback, lock screen controls, reconnects and the sleep timer.
@MainActor @Observable
final class RadioPlayer: NSObject {
    enum State: Equatable { case stopped, connecting, playing, retrying }

    private(set) var station: Station?
    private(set) var state = State.stopped
    private(set) var trackTitle: String?
    private(set) var sleepAt: Date?

    /// Playing or still trying to, so the button offers Pause.
    var active: Bool { state != .stopped }

    var status: String {
        switch state {
        case .stopped: "Ready"
        case .connecting: "Connecting"
        case .playing: "Live"
        case .retrying: "Reconnecting"
        }
    }

    @ObservationIgnored var onStep: ((Int) -> Void)?
    @ObservationIgnored var onTuned: ((Station) -> Void)?

    @ObservationIgnored private let player = AVPlayer()
    @ObservationIgnored private var observers: [NSKeyValueObservation] = []
    @ObservationIgnored private var retryTask: Task<Void, Never>?
    @ObservationIgnored private var watchdog: Task<Void, Never>?
    @ObservationIgnored private var sleepTask: Task<Void, Never>?
    @ObservationIgnored private var artworkTask: Task<Void, Never>?
    @ObservationIgnored private var artwork: MPMediaItemArtwork?
    @ObservationIgnored private var attempts = 0
    @ObservationIgnored private var resumeAfterInterruption = false
    @ObservationIgnored private var backgroundTask = UIBackgroundTaskIdentifier.invalid

    private static let stallLimit = Duration.seconds(20)

    override init() {
        super.init()
        observers.append(player.observe(\.timeControlStatus) { [weak self] _, _ in
            Task { @MainActor in self?.playbackChanged() }
        })
        observeNotifications()
        registerRemoteCommands()
    }

    // MARK: Controls

    /// Selects a station without playing it.
    func cue(_ station: Station?) {
        self.station = station
        trackTitle = nil
    }

    func play(_ station: Station) {
        if station != self.station || trackTitle != nil { trackTitle = nil }
        if station.logoUrl != self.station?.logoUrl { artwork = nil }
        self.station = station
        attempts = 0
        onTuned?(station)
        connect(as: .connecting)
        loadArtwork(for: station)
    }

    func toggle() {
        if active { stop() } else if let station { play(station) }
    }

    /// Radio is live, so pausing drops the stream and resuming reconnects at the live edge.
    func stop() {
        retryTask?.cancel()
        watchdog?.cancel()
        resumeAfterInterruption = false
        state = .stopped
        player.pause()
        player.replaceCurrentItem(with: nil)
        endBackgroundTask()
        updateNowPlaying()
    }

    func sleep(afterMinutes minutes: Int?) {
        sleepTask?.cancel()
        sleepAt = minutes.map { Date().addingTimeInterval(Double($0) * 60) }
        guard let minutes else { return }
        sleepTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(minutes * 60))
            guard !Task.isCancelled, let self else { return }
            self.stop()
            self.sleepAt = nil
        }
    }

    // MARK: Connection

    private func connect(as newState: State) {
        retryTask?.cancel()
        guard let station, let url = URL(string: station.streamUrl) else { return stop() }
        state = newState
        do {
            let session = AVAudioSession.sharedInstance()
            try session.setCategory(.playback, mode: .default, policy: .longFormAudio)
            try session.setActive(true)
        } catch {
            // Usually a phone call holding the session. The retry picks it up afterwards.
            return scheduleRetry()
        }

        let item = AVPlayerItem(url: url)
        let output = AVPlayerItemMetadataOutput(identifiers: nil)
        output.setDelegate(self, queue: .main)
        item.add(output)
        observers = Array(observers.prefix(1)) + [item.observe(\.status) { [weak self] item, _ in
            Task { @MainActor in
                guard let self, item === self.player.currentItem, item.status == .failed else { return }
                self.scheduleRetry()
            }
        }]
        player.replaceCurrentItem(with: item)
        player.play()
        startWatchdog()
        updateNowPlaying()
    }

    private func playbackChanged() {
        guard active, player.currentItem != nil else { return }
        switch player.timeControlStatus {
        case .playing:
            watchdog?.cancel()
            attempts = 0
            state = .playing
            endBackgroundTask()
        case .waitingToPlayAtSpecifiedRate:
            if state == .playing { state = .connecting }
            startWatchdog()
        default:
            break
        }
        updateNowPlaying()
    }

    /// Some dead streams never report an error, so waiting too long counts as one.
    private func startWatchdog() {
        watchdog?.cancel()
        watchdog = Task { [weak self] in
            try? await Task.sleep(for: Self.stallLimit)
            if !Task.isCancelled { self?.scheduleRetry() }
        }
    }

    private func scheduleRetry() {
        guard active else { return }
        watchdog?.cancel()
        retryTask?.cancel()
        attempts += 1
        state = .retrying
        updateNowPlaying()
        // No audio is playing now, so ask iOS for a little time to reconnect in the background.
        if backgroundTask == .invalid {
            backgroundTask = UIApplication.shared.beginBackgroundTask { [weak self] in
                MainActor.assumeIsolated { self?.endBackgroundTask() }
            }
        }
        let delay = Self.retryDelay(attempt: attempts)
        retryTask = Task { [weak self] in
            try? await Task.sleep(for: .seconds(delay))
            if !Task.isCancelled { self?.connect(as: .retrying) }
        }
    }

    nonisolated static func retryDelay(attempt: Int) -> Int { min(30, 1 << min(max(attempt, 1), 5)) }

    private func endBackgroundTask() {
        guard backgroundTask != .invalid else { return }
        UIApplication.shared.endBackgroundTask(backgroundTask)
        backgroundTask = .invalid
    }

    // MARK: System events

    private func observeNotifications() {
        let center = NotificationCenter.default
        func on(_ name: Notification.Name, _ handler: @escaping @MainActor (RadioPlayer, Notification) -> Void) {
            center.addObserver(forName: name, object: nil, queue: .main) { [weak self] note in
                MainActor.assumeIsolated { if let self { handler(self, note) } }
            }
        }
        // A live stream has no end; reaching one means the server dropped us.
        for name in [Notification.Name.AVPlayerItemDidPlayToEndTime, .AVPlayerItemFailedToPlayToEndTime] {
            on(name) { player, note in
                if (note.object as? AVPlayerItem) === player.player.currentItem { player.scheduleRetry() }
            }
        }
        on(AVAudioSession.interruptionNotification) { player, note in
            guard let raw = note.userInfo?[AVAudioSessionInterruptionTypeKey] as? UInt else { return }
            if AVAudioSession.InterruptionType(rawValue: raw) == .began {
                let wasActive = player.active
                player.stop()
                player.resumeAfterInterruption = wasActive
            } else {
                let options = AVAudioSession.InterruptionOptions(
                    rawValue: note.userInfo?[AVAudioSessionInterruptionOptionKey] as? UInt ?? 0)
                if player.resumeAfterInterruption, options.contains(.shouldResume), let station = player.station {
                    player.play(station)
                }
                player.resumeAfterInterruption = false
            }
        }
        on(AVAudioSession.routeChangeNotification) { player, note in
            // Headphones unplugged or the car turned off.
            if note.userInfo?[AVAudioSessionRouteChangeReasonKey] as? UInt
                == AVAudioSession.RouteChangeReason.oldDeviceUnavailable.rawValue, player.active { player.stop() }
        }
    }

    private func registerRemoteCommands() {
        let center = MPRemoteCommandCenter.shared()
        func on(_ command: MPRemoteCommand, _ action: @escaping @MainActor (RadioPlayer) -> Void) {
            command.isEnabled = true
            command.addTarget { [weak self] _ in
                Task { @MainActor in if let self { action(self) } }
                return .success
            }
        }
        on(center.playCommand) { if !$0.active { $0.toggle() } }
        on(center.pauseCommand) { $0.stop() }
        on(center.stopCommand) { $0.stop() }
        on(center.togglePlayPauseCommand) { $0.toggle() }
        on(center.nextTrackCommand) { $0.onStep?(1) }
        on(center.previousTrackCommand) { $0.onStep?(-1) }
        center.changePlaybackPositionCommand.isEnabled = false
        center.skipForwardCommand.isEnabled = false
        center.skipBackwardCommand.isEnabled = false
    }

    private func updateNowPlaying() {
        guard let station else { return }
        var info: [String: Any] = [
            MPMediaItemPropertyTitle: trackTitle ?? station.name,
            MPMediaItemPropertyArtist: trackTitle == nil ? station.summary(withCallSign: false) : station.name,
            MPNowPlayingInfoPropertyIsLiveStream: true,
            MPNowPlayingInfoPropertyMediaType: MPNowPlayingInfoMediaType.audio.rawValue,
            MPNowPlayingInfoPropertyPlaybackRate: active ? 1.0 : 0.0,
        ]
        info[MPMediaItemPropertyArtwork] = artwork
        MPNowPlayingInfoCenter.default().nowPlayingInfo = info
        MPNowPlayingInfoCenter.default().playbackState = active ? .playing : .paused
    }

    private func loadArtwork(for station: Station) {
        artworkTask?.cancel()
        artworkTask = Task { [weak self] in
            var logo = UIImage(named: "AppLogo")
            if let url = URL(string: station.logoUrl),
               let (data, _) = try? await URLSession.shared.data(from: url), let image = UIImage(data: data) {
                logo = image
            }
            guard !Task.isCancelled, let self, self.station == station, let logo else { return }
            self.artwork = Self.makeArtwork(logo)
            self.updateNowPlaying()
        }
    }

    /// Nonisolated because the system asks for the image off the main thread.
    private nonisolated static func makeArtwork(_ logo: UIImage) -> MPMediaItemArtwork {
        let side = CGSize(width: 600, height: 600)
        let square = UIGraphicsImageRenderer(size: side).image { context in
            UIColor.white.setFill()
            context.fill(CGRect(origin: .zero, size: side))
            let scale = min(520 / logo.size.width, 520 / logo.size.height)
            let size = CGSize(width: logo.size.width * scale, height: logo.size.height * scale)
            logo.draw(in: CGRect(x: (600 - size.width) / 2, y: (600 - size.height) / 2, width: size.width, height: size.height))
        }
        return MPMediaItemArtwork(boundsSize: side) { _ in square }
    }

    /// Stream titles often arrive empty, as bare dashes, or wrapped in ad markers.
    nonisolated static func cleanTitle(_ raw: String?) -> String? {
        guard let raw = raw?.trimmed, raw.contains(where: \.isLetter) else { return nil }
        if let marked = raw.firstMatch(of: /text="([^"]*)"/) {
            let artist = raw[..<marked.range.lowerBound].trimmingCharacters(in: CharacterSet(charactersIn: " -"))
            let title = String(marked.1).trimmed
            let joined = [artist, title].filter { !$0.isEmpty }.joined(separator: " - ")
            return joined.isEmpty ? nil : joined
        }
        return raw
    }
}

extension RadioPlayer: AVPlayerItemMetadataOutputPushDelegate {
    nonisolated func metadataOutput(
        _ output: AVPlayerItemMetadataOutput, didOutputTimedMetadataGroups groups: [AVTimedMetadataGroup],
        from track: AVPlayerItemTrack?
    ) {
        let items = groups.flatMap(\.items)
        guard let item = items.last(where: { $0.identifier == .icyMetadataStreamTitle || $0.commonKey == .commonKeyTitle })
        else { return }
        Task { @MainActor in
            let title = Self.cleanTitle(try? await item.load(.stringValue))
            // Ignore titles from a station we have already left.
            guard self.player.currentItem?.outputs.contains(output) == true, title != self.trackTitle else { return }
            self.trackTitle = title
            self.updateNowPlaying()
        }
    }
}
