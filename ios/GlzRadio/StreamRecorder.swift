import Foundation
import Observation

struct Recording: Identifiable {
    let url: URL
    let size: Int
    let date: Date
    var id: URL { url }
    var name: String { url.deletingPathExtension().lastPathComponent }
}

/// Saves the raw stream to Documents, over its own connection so playback is unaffected.
@MainActor @Observable
final class StreamRecorder {
    private(set) var stationName: String?
    private(set) var recordings: [Recording] = []
    var message: String?

    @ObservationIgnored private var download: StreamDownload?

    var isRecording: Bool { stationName != nil }

    init() { reload() }

    func start(_ station: Station) {
        guard !isRecording, let url = URL(string: station.streamUrl) else { return }
        stationName = station.name
        let stamp = Date().formatted(.verbatim(
            "\(year: .defaultDigits)-\(month: .twoDigits)-\(day: .twoDigits) \(hour: .twoDigits(clock: .twentyFourHour, hourCycle: .zeroBased)).\(minute: .twoDigits).\(second: .twoDigits)",
            timeZone: .current, calendar: Calendar(identifier: .gregorian)))
        let safeName = station.name.replacingOccurrences(of: #"[/:\\]"#, with: "-", options: .regularExpression)
        let base = URL.documentsDirectory.appending(path: "\(safeName) \(stamp)")
        download = StreamDownload(url: url, base: base) { [weak self] problem in
            Task { @MainActor in self?.finished(problem) }
        }
    }

    func stop() { download?.cancel() }

    func delete(_ recording: Recording) {
        try? FileManager.default.removeItem(at: recording.url)
        reload()
    }

    func reload() {
        let keys: [URLResourceKey] = [.fileSizeKey, .creationDateKey]
        let files = (try? FileManager.default.contentsOfDirectory(
            at: .documentsDirectory, includingPropertiesForKeys: keys, options: .skipsHiddenFiles)) ?? []
        recordings = files.filter { StreamDownload.extensions.contains($0.pathExtension) }.map { url in
            let values = try? url.resourceValues(forKeys: Set(keys))
            return Recording(url: url, size: values?.fileSize ?? 0, date: values?.creationDate ?? .distantPast)
        }.sorted { $0.date > $1.date }
    }

    private func finished(_ problem: String?) {
        stationName = nil
        download = nil
        message = problem
        reload()
    }
}

/// All state is touched only on the session's serial delegate queue.
private final class StreamDownload: NSObject, URLSessionDataDelegate, @unchecked Sendable {
    static let extensions = ["mp3", "aac", "ogg"]

    private let base: URL
    private let done: @Sendable (String?) -> Void
    private var file: FileHandle?
    private var problem: String?
    private var task: URLSessionDataTask?

    init(url: URL, base: URL, done: @escaping @Sendable (String?) -> Void) {
        self.base = base
        self.done = done
        super.init()
        let session = URLSession(configuration: .ephemeral, delegate: self, delegateQueue: nil)
        task = session.dataTask(with: url)
        task?.resume()
        session.finishTasksAndInvalidate()
    }

    func cancel() { task?.cancel() }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive response: URLResponse,
                    completionHandler: @escaping (URLSession.ResponseDisposition) -> Void) {
        let type = response.mimeType?.lowercased() ?? ""
        let ext = type.contains("aac") ? "aac" : type.contains("ogg") ? "ogg" : type.contains("mpeg") && !type.contains("url") ? "mp3" : nil
        guard (response as? HTTPURLResponse)?.statusCode == 200, let ext else {
            problem = "This station can't be recorded."
            return completionHandler(.cancel)
        }
        let target = base.appendingPathExtension(ext)
        FileManager.default.createFile(atPath: target.path, contents: nil)
        file = try? FileHandle(forWritingTo: target)
        if file == nil { problem = "Couldn't create the recording file." }
        completionHandler(file == nil ? .cancel : .allow)
    }

    func urlSession(_ session: URLSession, dataTask: URLSessionDataTask, didReceive data: Data) {
        do { try file?.write(contentsOf: data) } catch {
            problem = "Recording stopped: the iPhone may be out of space."
            dataTask.cancel()
        }
    }

    func urlSession(_ session: URLSession, task: URLSessionTask, didCompleteWithError error: Error?) {
        try? file?.close()
        // Only the user's own Stop ends a recording cleanly.
        if problem == nil, (error as? URLError)?.code != .cancelled {
            problem = file == nil ? "Couldn't reach the station to record it."
                : "The station dropped the connection. The recording up to that point was saved."
        }
        done(problem)
    }
}
