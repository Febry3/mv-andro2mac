import AppKit
import Foundation
import SwiftUI
import TrayCore

@MainActor
final class AppState: ObservableObject {
    @Published private(set) var paired = false
    @Published private(set) var phoneLabel: String?
    @Published private(set) var advertising = false
    @Published private(set) var statusMessage: String?
    @Published private(set) var offer: PairingOffer?
    @Published private(set) var secondsRemaining = 0

    let macId: Data
    let store: KeychainPairingStore
    let offers = PairingOfferStore()

    private var server: TrayServer?
    private let panel = ArrivalPanelController()
    private var expiryTimer: Timer?

    init() {
        let macId = MacIdentity.load()
        let store = KeychainPairingStore()
        self.macId = macId
        self.store = store

        let sink = ArrivalNotifyingSink(inner: PasteboardSink()) { [weak self] kind in
            DispatchQueue.main.async {
                self?.panel.show(kind: kind)
            }
        }
        let server = TrayServer(
            store: store,
            offers: offers,
            sink: sink,
            macId: macId
        )
        server.statusChanged = { [weak self] advertising, message in
            self?.advertising = advertising
            self?.statusMessage = message
        }
        server.pairingChanged = { [weak self] in
            self?.refresh()
        }
        self.server = server
        refresh()
        server.start()
    }

    func refresh() {
        let pairing = store.load()
        paired = pairing != nil
        phoneLabel = pairing?.phoneLabel
    }

    func beginPairing() {
        stopExpiryTimer()
        let newOffer = offers.create()
        offer = newOffer
        secondsRemaining = Int(Limits.pairingOfferLifetime)
        expiryTimer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) {
            [weak self] _ in
            Task { @MainActor in
                self?.tick()
            }
        }
    }

    func ensureOffer() {
        if offer == nil {
            beginPairing()
        }
    }

    func closePairing() {
        stopExpiryTimer()
        offers.discard()
        offer = nil
    }

    func unpair() {
        try? store.delete()
        offers.discard()
        offer = nil
        stopExpiryTimer()
        refresh()
    }

    private func tick() {
        guard let offer else { return }
        let remaining = Int(offer.expiresAt.timeIntervalSinceNow.rounded(.up))
        secondsRemaining = max(0, remaining)
        if remaining <= 0 {
            stopExpiryTimer()
        }
    }

    private func stopExpiryTimer() {
        expiryTimer?.invalidate()
        expiryTimer = nil
    }
}
