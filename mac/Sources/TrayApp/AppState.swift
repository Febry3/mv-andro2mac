import AppKit
import Foundation
import SwiftUI
import TrayCore

@MainActor
final class AppState: ObservableObject {
    static let shared = AppState()

    @Published private(set) var paired = false
    @Published private(set) var phoneLabel: String?
    @Published private(set) var advertising = false
    @Published private(set) var statusMessage: String?
    @Published private(set) var offer: PairingOffer?
    @Published private(set) var secondsRemaining = 0

    let macId: Data
    let store: KeychainPairingStore
    let offers = PairingOfferStore()
    let recent: RecentItemsStore
    let notchModel: NotchModel
    let notch: NotchPanelController

    private var server: TrayServer?
    private var statsSampler: SystemStatsSampler?
    private var clipboardWatcher: ClipboardWatcher?
    private var expiryTimer: Timer?
    private let keychainQueue = DispatchQueue(label: "dev.febry.tray.keychain")
    private var refreshGeneration = 0

    init() {
        let macId = MacIdentity.load()
        let store = KeychainPairingStore()
        let recent = RecentItemsStore()
        let model = NotchModel()
        let notch = NotchPanelController(model: model)
        self.macId = macId
        self.store = store
        self.recent = recent
        self.notchModel = model
        self.notch = notch

        let watcher = ClipboardWatcher()

        let sink = TrayClipboardSink { prepared in
            let item: RecentItem
            switch prepared {
            case .text(let text):
                item = .text(text)
            case .image(let png, _):
                let thumbnail = try? ImageTranscoder.thumbnailPNG(
                    from: png,
                    mime: "image/png"
                )
                item = .image(png: png, thumbnailPNG: thumbnail)
            }

            recent.add(item)
            let items = recent.items
            DispatchQueue.main.async {
                model.recent = items
                notch.arrive(item)
                watcher.acknowledgeCurrentContents()
            }
        }

        watcher.onCopy = { item in
            // Do not create a second row for the same content, including when
            // Tray itself has just written an item from the phone.
            guard recent.items.first?.content != item.content else { return }
            recent.add(item)
            model.recent = recent.items
        }

        let source = PasteboardSource()
        let server = TrayServer(
            store: store,
            offers: offers,
            sink: sink,
            source: source,
            macId: macId
        )
        server.statusChanged = { [weak self] advertising, message in
            self?.advertising = advertising
            self?.statusMessage = message
        }
        server.pairingChanged = { [weak self] in
            DispatchQueue.main.async {
                self?.refresh()
            }
        }
        self.server = server

        let statsSampler = SystemStatsSampler()
        statsSampler.onSample = { [weak self] sample in
            DispatchQueue.main.async {
                self?.notchModel.stats = sample
            }
        }
        self.statsSampler = statsSampler
        self.clipboardWatcher = watcher

        model.onPairingSelected = { [weak self] in
            guard let self, !self.paired else { return }
            self.beginPairing(pinNotch: true)
        }
        model.onClipboardSelected = { [weak self] in
            self?.notch.setPinned(false)
        }
        model.onSystemSelected = { [weak self] in
            self?.notch.setPinned(false)
        }
        model.onCopyItem = { [weak self] item in
            self?.copyToPasteboard(item)
        }
        model.onDeleteItem = { [weak self] item in
            self?.deleteRecent(item)
        }
        model.onCancelPair = { [weak self] in
            self?.closePairing()
        }
        model.onClear = { [weak self] in
            self?.clearRecent()
        }
        model.onUnpair = { [weak self] in
            self?.unpair()
        }

        refresh()
        DispatchQueue.main.async { [weak self] in
            self?.notch.start()
            self?.server?.start()
            self?.statsSampler?.start()
            self?.clipboardWatcher?.start()
        }
    }

    func refresh() {
        refreshGeneration += 1
        let generation = refreshGeneration
        let store = self.store
        keychainQueue.async { [weak self] in
            let pairing = store.load()
            DispatchQueue.main.async {
                guard let self, self.refreshGeneration == generation else { return }
                self.apply(pairing)
            }
        }
    }

    private func apply(_ pairing: StoredPairing?) {
        paired = pairing != nil
        phoneLabel = pairing?.phoneLabel
        notchModel.paired = paired
        notchModel.phoneLabel = phoneLabel

        if paired && notchModel.pairingActive {
            closePairing()
            notchModel.paired = paired
            notchModel.phoneLabel = phoneLabel
        }
    }

    func beginPairing(pinNotch: Bool = true) {
        let current: PairingOffer
        if let existing = offer,
           existing.expiresAt > Date(),
           !existing.used {
            current = existing
        } else {
            stopExpiryTimer()
            current = offers.create()
            offer = current
            startExpiryTimer()
        }

        secondsRemaining = max(
            0,
            Int(current.expiresAt.timeIntervalSinceNow.rounded(.up))
        )
        notchModel.pairingActive = true
        notchModel.pairingExpired = false
        notchModel.pairingSeconds = secondsRemaining
        notchModel.pairingURI = PairingURI(
            macId: macId,
            pairingId: current.pairingId,
            key: current.key
        ).string

        if pinNotch {
            notchModel.page = .pairing
            notch.setPinned(true)
        }
    }

    func ensureOffer() {
        if offer == nil {
            beginPairing(pinNotch: false)
        }
    }

    func closePairing() {
        stopExpiryTimer()
        offers.discard()
        offer = nil
        secondsRemaining = 0
        notchModel.pairingActive = false
        notchModel.pairingURI = nil
        notchModel.pairingSeconds = 0
        notchModel.pairingExpired = false
        notchModel.page = .clipboard
        notch.setPinned(false)
    }

    func unpair() {
        try? store.delete()
        closePairing()
        clearRecent()
        refresh()
    }

    func clearRecent() {
        recent.clear()
        notchModel.recent = []
        notchModel.highlightID = nil
    }

    private func deleteRecent(_ item: RecentItem) {
        guard recent.remove(id: item.id) else { return }
        notchModel.recent = recent.items
        if notchModel.highlightID == item.id {
            notchModel.highlightID = nil
        }
    }

    /// Restores a gallery row to the general pasteboard without turning it into
    /// a new history row. The user can then paste normally with Command-V.
    private func copyToPasteboard(_ item: RecentItem) {
        let received: ReceivedItem
        switch item.content {
        case .text(let text):
            received = .text(text)
        case .image(let png):
            received = .image(png, mime: "image/png")
        }

        do {
            try PasteboardSink().write(received)
            clipboardWatcher?.acknowledgeCurrentContents()
            notchModel.highlightID = item.id
            DispatchQueue.main.asyncAfter(deadline: .now() + 1.2) { [weak self] in
                guard let self, self.notchModel.highlightID == item.id else { return }
                self.notchModel.highlightID = nil
            }
        } catch {
            // Leave the current clipboard untouched if the write fails.
        }
    }

    private func startExpiryTimer() {
        expiryTimer = Timer.scheduledTimer(withTimeInterval: 1, repeats: true) {
            [weak self] _ in
            Task { @MainActor in
                self?.tick()
            }
        }
    }

    private func tick() {
        guard let offer else { return }
        let remaining = Int(offer.expiresAt.timeIntervalSinceNow.rounded(.up))
        secondsRemaining = max(0, remaining)
        notchModel.pairingSeconds = secondsRemaining
        notchModel.pairingExpired = remaining <= 0
        if remaining <= 0 {
            stopExpiryTimer()
        }
    }

    private func stopExpiryTimer() {
        expiryTimer?.invalidate()
        expiryTimer = nil
    }
}
