import CarPlay
import Observation

/// The CarPlay app: saved stations, every station by band, and the system Now Playing screen.
/// iOS only connects this scene when the app is signed with com.apple.developer.carplay-audio.
@MainActor
final class CarPlaySceneDelegate: UIResponder, CPTemplateApplicationSceneDelegate {
    private var controller: CPInterfaceController?
    private let saved = CarPlaySceneDelegate.list("Saved", icon: "heart", empty: "Save stations on your iPhone to see them here.")
    private let all = CarPlaySceneDelegate.list("Stations", icon: "radio", empty: "No stations")

    func templateApplicationScene(_ scene: CPTemplateApplicationScene, didConnect interfaceController: CPInterfaceController) {
        controller = interfaceController
        refresh()
        interfaceController.setRootTemplate(CPTabBarTemplate(templates: [all, saved]), animated: false, completion: nil)
        Task { await AppModel.shared.sync() }
    }

    func templateApplicationScene(_ scene: CPTemplateApplicationScene, didDisconnectInterfaceController interfaceController: CPInterfaceController) {
        controller = nil
    }

    private static func list(_ title: String, icon: String, empty: String) -> CPListTemplate {
        let template = CPListTemplate(title: title, sections: [])
        template.tabImage = UIImage(systemName: icon)
        template.emptyViewSubtitleVariants = [empty]
        return template
    }

    /// Rebuilds both lists now, and again whenever anything they show changes.
    private func refresh() {
        guard controller != nil else { return }
        withObservationTracking {
            let model = AppModel.shared
            let playing = model.player.active ? model.player.station : nil
            all.updateSections(Self.sections(model.store.stations, playing: playing, select: select))
            saved.updateSections(Self.sections(model.store.saved, playing: playing, select: select))
        } onChange: { [weak self] in
            Task { @MainActor in self?.refresh() }
        }
    }

    private func select(_ station: Station) {
        AppModel.shared.player.play(station)
        guard let controller, controller.topTemplate !== CPNowPlayingTemplate.shared else { return }
        controller.pushTemplate(CPNowPlayingTemplate.shared, animated: true, completion: nil)
    }

    static func sections(_ stations: [Station], playing: Station?, select: @escaping @MainActor (Station) -> Void) -> [CPListSection] {
        Band.allCases.compactMap { band in
            let items = stations.filter { $0.band == band }.map { station in
                let detail = [station.frequencyText, station.summary(withCallSign: false)].compactMap { $0 }.joined(separator: " · ")
                let item = CPListItem(text: station.name, detailText: detail, image: logos[station.logoUrl] ?? UIImage(named: "AppLogo"))
                item.isPlaying = station == playing
                item.handler = { _, done in
                    select(station)
                    done()
                }
                loadLogo(station.logoUrl, into: item)
                return item
            }
            return items.isEmpty ? nil : CPListSection(items: items, header: band.rawValue, sectionIndexTitle: nil)
        }
    }

    private static var logos: [String: UIImage] = [:]

    private static func loadLogo(_ address: String, into item: CPListItem) {
        guard logos[address] == nil, let url = URL(string: address) else { return }
        Task {
            guard let (data, _) = try? await URLSession.shared.data(from: url),
                  let image = UIImage(data: data)?.preparingThumbnail(of: CPListItem.maximumImageSize) else { return }
            logos[address] = image
            item.setImage(image)
        }
    }
}
