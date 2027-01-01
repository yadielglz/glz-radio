import Foundation

enum Band: String, CaseIterable {
    case fm = "FM", am = "AM", online = "Online"
}

struct Station: Codable, Hashable, Identifiable {
    var name: String
    var logoUrl: String
    var streamUrl: String
    var frequency: String
    var callSign: String
    var tagline: String
    var location: String

    var id: String { name.lowercased() + "|" + streamUrl }

    /// "93.7" for FM 93.7, or nil for online stations.
    var frequencyText: String? {
        guard let range = frequency.range(of: #"\d+(\.\d+)?"#, options: .regularExpression) else { return nil }
        return String(frequency[range])
    }

    var frequencyValue: Double? { frequencyText.flatMap(Double.init) }

    /// Anything without a real frequency belongs on the online dial.
    var band: Band {
        guard frequencyValue != nil else { return .online }
        let upper = frequency.uppercased()
        return upper.hasPrefix("FM") ? .fm : upper.hasPrefix("AM") ? .am : .online
    }

    var city: String {
        let raw = location.trimmed
        guard !raw.isEmpty else { return "Puerto Rico" }
        let short = raw.replacingOccurrences(
            of: #",\s*(PR|Puerto Rico|FL|Florida)$"#, with: "", options: [.regularExpression, .caseInsensitive]
        ).trimmed
        return short.isEmpty ? raw : short
    }

    var slug: String { Self.slug(name) }

    var shareURL: URL { URL(string: "https://radio.glztech.com/?station=\(slug)")! }

    static func slug(_ name: String) -> String {
        name.folding(options: .diacriticInsensitive, locale: nil).lowercased()
            .replacingOccurrences(of: "[^a-z0-9]+", with: "-", options: .regularExpression)
            .trimmingCharacters(in: CharacterSet(charactersIn: "-"))
    }

    /// Tagline (or call sign) and city, skipping taglines that only repeat the name.
    func summary(withCallSign: Bool) -> String {
        let line = tagline.trimmed.isEmpty || Self.slug(tagline) == slug ? nil : tagline.trimmed
        let call = callSign.trimmed.isEmpty || Self.slug(callSign) == slug ? nil : callSign.trimmed
        let lead = withCallSign ? [line, call] : [line ?? call]
        return (lead + [city]).compactMap { $0 }.joined(separator: " · ")
    }

    func matches(_ query: String) -> Bool {
        let needle = query.trimmed
        return needle.isEmpty || [name, frequency, callSign, tagline, location].joined(separator: " ")
            .localizedStandardContains(needle)
    }

    static func dialOrder(_ a: Station, _ b: Station) -> Bool {
        func key(_ s: Station) -> (Int, Double, String) {
            (Band.allCases.firstIndex(of: s.band)!, s.frequencyValue ?? 0, s.name.lowercased())
        }
        return key(a) < key(b)
    }
}

/// Reads both the GlzHub payload and the bundled list, following the same rules as Android's StationStore.
enum Catalog {
    private struct Payload: Decodable { let stations: [Entry] }

    private struct Entry: Decodable {
        var name, streamUrl, logoUrl, genre, frequency, callSign, tagline, location: String?
    }

    static func parse(_ data: Data, enrichedBy reference: [Station] = []) -> [Station] {
        let decoder = JSONDecoder()
        let entries = (try? decoder.decode(Payload.self, from: data).stations)
            ?? (try? decoder.decode([Entry].self, from: data)) ?? []
        var seen = Set<String>()
        return entries.compactMap { station(from: $0, reference: reference) }.filter { seen.insert($0.id).inserted }
    }

    private static func station(from entry: Entry, reference: [Station]) -> Station? {
        let stream = entry.streamUrl?.trimmed ?? ""
        let rawName = entry.name?.trimmed ?? ""
        guard !stream.isEmpty, !rawName.isEmpty else { return nil }

        var name = rawName
        var frequency = entry.frequency?.trimmed ?? ""
        if frequency.isEmpty {
            // GlzHub names look like "FM 95.7 | FIDELITY".
            let parts = rawName.split(separator: "|", maxSplits: 1).map { String($0).trimmed }
            if parts.count == 2 {
                if !parts[1].isEmpty { name = parts[1] }
                let prefix = parts[0].uppercased()
                frequency = prefix.hasPrefix("FM") || prefix.hasPrefix("AM") ? prefix : ""
            }
        }

        let ref = reference.first { $0.streamUrl.caseInsensitiveCompare(stream) == .orderedSame }
            ?? reference.first { $0.name.caseInsensitiveCompare(name) == .orderedSame }
            ?? reference.first { $0.band != .online && $0.frequency.caseInsensitiveCompare(frequency) == .orderedSame }

        func pick(_ value: String?, _ fallback: String?) -> String {
            let own = value?.trimmed ?? ""
            return own.isEmpty ? fallback ?? "" : own
        }
        let looksLikeCallSign = name.uppercased().hasSuffix(" AM") || name.uppercased().hasSuffix(" FM")
        return Station(
            name: name,
            logoUrl: pick(entry.logoUrl, ref?.logoUrl),
            streamUrl: stream,
            frequency: frequency,
            callSign: pick(entry.callSign, ref?.callSign ?? (looksLikeCallSign ? name : nil)),
            tagline: pick(entry.tagline, ref?.tagline),
            location: pick(entry.location, ref?.location)
        )
    }
}

extension String {
    var trimmed: String { trimmingCharacters(in: .whitespacesAndNewlines) }
}
